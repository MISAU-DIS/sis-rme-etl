package org.openmrs.module.epts.etl.connector.jms;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.jms.BytesMessage;
import javax.jms.Connection;
import javax.jms.Destination;
import javax.jms.JMSException;
import javax.jms.Message;
import javax.jms.MessageConsumer;
import javax.jms.MessageProducer;
import javax.jms.Session;
import javax.jms.TextMessage;
import javax.jms.Topic;

import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;
import org.openmrs.module.epts.etl.connector.messaging.AbstractMessageConnectorRecordWriter;
import org.openmrs.module.epts.etl.connector.messaging.ConnectorAcknowledgement;
import org.openmrs.module.epts.etl.connector.messaging.ConnectorDeliveryBatch;
import org.openmrs.module.epts.etl.connector.messaging.ConnectorMessageReader;
import org.openmrs.module.epts.etl.connector.messaging.MessageConnectorReadException;
import org.openmrs.module.epts.etl.connector.messaging.MessageRecordCodec;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.EtlLogger;

/**
 * Consumes the queue or topic named by the resource in a local transaction: the
 * engine acknowledgement commits the session, after the destinations committed
 * the batch; a rejected batch is rolled back and delivered again by the broker.
 * The delivery is therefore at-least-once.
 * <p>
 * A topic is read with a durable subscription when the resource has
 * {@code subscription} (the connector then needs {@code clientId}); otherwise
 * only the messages published while the ETL runs are received. The resource
 * {@code selector} filters the messages. The fields
 * {@value #DESTINATION_FIELD}, {@value #MESSAGE_ID_FIELD},
 * {@value #CORRELATION_ID_FIELD}, {@value #TIMESTAMP_FIELD},
 * {@value #REDELIVERED_FIELD} and {@value #PROPERTY_FIELD_PREFIX}&lt;name&gt;,
 * when declared in the {@code jsonDataSource}, receive the metadata of the
 * message. A message that cannot be decoded stops the operation, unless the
 * resource has a {@code deadLetter} queue: then it is sent there in the same
 * transaction.
 */
public final class JmsConnectorRecordReader<T extends EtlDatabaseObject> implements ConnectorMessageReader<T> {

	public static final String DESTINATION_FIELD = "_destination";

	public static final String MESSAGE_ID_FIELD = "_messageId";

	public static final String CORRELATION_ID_FIELD = "_correlationId";

	public static final String TIMESTAMP_FIELD = "_timestamp";

	public static final String REDELIVERED_FIELD = "_redelivered";

	public static final String PROPERTY_FIELD_PREFIX = "_property_";

	public static final String PROPERTY_SUBSCRIPTION = "subscription";

	public static final String PROPERTY_SELECTOR = "selector";

	public static final Set<String> RESOURCE_PROPERTIES = Collections.unmodifiableSet(new HashSet<>(
			Arrays.asList(JmsDestinations.PROPERTY_DESTINATION_TYPE, PROPERTY_SUBSCRIPTION, PROPERTY_SELECTOR)));

	public static final String ERROR_PROPERTY = "etlError";

	public static final String SOURCE_PROPERTY = "etlSource";

	private static final EtlLogger LOG = EtlLogger.getLogger(JmsConnectorRecordReader.class);

	private final ConnectorResource resource;

	private final MessageRecordCodec codec;

	private final JmsClientSettings settings;

	private final JmsConnections connections;

	private final Session session;

	private final MessageConsumer consumer;

	private final String deadLetterQueue;

	private MessageProducer deadLetterProducer;

	private boolean unconfirmed;

	private boolean closed;

	JmsConnectorRecordReader(ConnectorResource resource, MessageRecordCodec codec, JmsClientSettings settings,
			JmsConnections connections) {
		ConnectorResourceConfiguration configuration = resource.unwrap(ConnectorResourceConfiguration.class);
		Object deadLetter = configuration.getProperties().get(MessageRecordCodec.PROPERTY_DEAD_LETTER);
		String type;
		Connection connection;
		Session opened = null;

		validateSourceProperties(configuration);

		this.resource = resource;
		this.codec = codec;
		this.settings = settings;
		this.connections = connections;
		this.deadLetterQueue = deadLetter == null || String.valueOf(deadLetter).trim().isEmpty() ? null
				: String.valueOf(deadLetter).trim();

		type = JmsDestinations.typeOf(resource.getName(), configuration.getProperties());
		connection = connections.get(settings);

		try {
			opened = connection.createSession(true, Session.SESSION_TRANSACTED);

			this.session = opened;
			this.consumer = this.createConsumer(configuration, type);
		} catch (JMSException | RuntimeException e) {
			closeQuietly(opened);
			connections.discard(settings);

			throw new MessageConnectorReadException("Unable to consume the JMS resource " + resource.getName(), e);
		}
	}

	private MessageConsumer createConsumer(ConnectorResourceConfiguration configuration, String type)
			throws JMSException {
		Destination destination = JmsDestinations.create(this.session, type, this.resource.getName());
		Object subscription = configuration.getProperties().get(PROPERTY_SUBSCRIPTION);
		Object selector = configuration.getProperties().get(PROPERTY_SELECTOR);
		String filter = selector == null ? null : String.valueOf(selector);

		if (subscription != null) {

			if (!JmsDestinations.TOPIC.equals(type)) {
				throw new IllegalArgumentException("subscription applies only to a TOPIC resource");
			}

			if (this.settings.getClientId() == null) {
				throw new IllegalArgumentException("A durable subscription requires clientId on the JMS connector '"
						+ this.settings.getEndpoint().getId() + "'");
			}

			return this.session.createDurableSubscriber((Topic) destination, String.valueOf(subscription), filter,
					false);
		}

		return this.session.createConsumer(destination, filter);
	}

	@Override
	public synchronized ConnectorDeliveryBatch<T> poll(int maxRecords, long timeoutMillis) {
		List<T> records = new ArrayList<>();
		int received = 0;
		Message message;

		if (this.closed) {
			throw new IllegalStateException("The JMS reader of " + this.resource.getName() + " is closed");
		}

		if (this.unconfirmed) {
			throw new IllegalStateException("The previous batch of " + this.resource.getName() + " was not confirmed");
		}

		try {
			message = this.consumer
					.receive(timeoutMillis > 0 ? timeoutMillis : this.settings.getReceiveTimeoutMillis());

			while (message != null) {
				T decoded = this.decode(message);

				received++;

				if (decoded != null) {
					records.add(decoded);
				}

				message = received < maxRecords ? this.consumer.receiveNoWait() : null;
			}
		} catch (JMSException | RuntimeException e) {
			this.rollbackQuietly(e);

			throw e instanceof MessageConnectorReadException ? (MessageConnectorReadException) e
					: new MessageConnectorReadException("Unable to receive from " + this.resource.getName(), e);
		}

		if (received == 0) {
			return ConnectorDeliveryBatch.empty();
		}

		this.unconfirmed = true;

		return new ConnectorDeliveryBatch<>(records, new ConnectorAcknowledgement() {

			@Override
			public void acknowledge() {
				JmsConnectorRecordReader.this.complete(true);
			}

			@Override
			public void reject() {
				JmsConnectorRecordReader.this.complete(false);
			}
		});
	}

	@SuppressWarnings("unchecked")
	private T decode(Message message) throws JMSException {
		String description = this.resource.getName() + "/" + message.getJMSMessageID();
		String payload;

		try {
			payload = this.payloadOf(message);

			return (T) this.codec.decode(payload,
					message.getStringProperty(JmsConnectorRecordWriter.OPERATION_PROPERTY), this.metadataOf(message),
					description);
		} catch (RuntimeException e) {

			if (this.deadLetterQueue == null) {
				throw new MessageConnectorReadException("Unable to read the message " + description
						+ "; configure the resource property deadLetter to set such messages aside", e);
			}

			this.sendToDeadLetter(message, e);

			return null;
		}
	}

	private String payloadOf(Message message) throws JMSException {

		if (message instanceof TextMessage) {
			return ((TextMessage) message).getText();
		}

		if (message instanceof BytesMessage) {
			BytesMessage bytes = (BytesMessage) message;
			byte[] content = new byte[(int) bytes.getBodyLength()];

			bytes.readBytes(content);

			return new String(content, StandardCharsets.UTF_8);
		}

		throw new MessageConnectorReadException(
				"Unsupported JMS message type " + message.getClass().getSimpleName() + "; use text messages");
	}

	private Map<String, Object> metadataOf(Message message) throws JMSException {
		Map<String, Object> metadata = new LinkedHashMap<>();
		Enumeration<?> names = message.getPropertyNames();

		metadata.put(DESTINATION_FIELD, this.resource.getName());
		metadata.put(MESSAGE_ID_FIELD, message.getJMSMessageID());
		metadata.put(CORRELATION_ID_FIELD, message.getJMSCorrelationID());
		metadata.put(TIMESTAMP_FIELD, message.getJMSTimestamp() == 0 ? null : new Date(message.getJMSTimestamp()));
		metadata.put(REDELIVERED_FIELD, message.getJMSRedelivered());

		while (names.hasMoreElements()) {
			String name = String.valueOf(names.nextElement());

			metadata.put(PROPERTY_FIELD_PREFIX + name, message.getObjectProperty(name));
		}

		return metadata;
	}

	private void sendToDeadLetter(Message message, RuntimeException failure) throws JMSException {

		if (this.deadLetterProducer == null) {
			this.deadLetterProducer = this.session.createProducer(this.session.createQueue(this.deadLetterQueue));
		}

		// A received message is read-only: the dead letter is a copy with the error
		this.deadLetterProducer.send(this.copyWithError(message, failure));

		LOG.warn("Message " + message.getJMSMessageID() + " of " + this.resource.getName() + " sent to "
				+ this.deadLetterQueue + ": " + failure.getMessage());
	}

	private Message copyWithError(Message message, RuntimeException failure) throws JMSException {
		Message copy;
		Enumeration<?> names = message.getPropertyNames();

		if (message instanceof TextMessage) {
			copy = this.session.createTextMessage(((TextMessage) message).getText());
		} else if (message instanceof BytesMessage) {
			BytesMessage bytes = (BytesMessage) message;
			BytesMessage target = this.session.createBytesMessage();
			byte[] content = new byte[(int) bytes.getBodyLength()];

			bytes.reset();
			bytes.readBytes(content);
			target.writeBytes(content);
			copy = target;
		} else {
			copy = this.session.createMessage();
		}

		while (names.hasMoreElements()) {
			String name = String.valueOf(names.nextElement());

			if (!name.startsWith("JMSX")) {
				copy.setObjectProperty(name, message.getObjectProperty(name));
			}
		}

		copy.setJMSCorrelationID(message.getJMSCorrelationID());
		copy.setStringProperty(ERROR_PROPERTY, String.valueOf(failure.getMessage()));
		copy.setStringProperty(SOURCE_PROPERTY, this.resource.getName() + "/" + message.getJMSMessageID());

		return copy;
	}

	private synchronized void complete(boolean acknowledge) {
		this.unconfirmed = false;

		try {

			if (acknowledge) {
				this.session.commit();
			} else {
				this.session.rollback();
			}
		} catch (JMSException e) {
			this.connections.discard(this.settings);

			throw new MessageConnectorReadException("Unable to " + (acknowledge ? "commit" : "roll back")
					+ " the batch of " + this.resource.getName() + "; it may be delivered again", e);
		}
	}

	private void rollbackQuietly(Exception failure) {

		try {
			this.session.rollback();
		} catch (JMSException | RuntimeException e) {
			failure.addSuppressed(e);
		}
	}

	@Override
	public synchronized void close() {

		if (this.closed) {
			return;
		}

		this.closed = true;

		// Closing a transacted session rolls back what was not committed
		closeQuietly(this.session);
	}

	static void validateSourceProperties(ConnectorResourceConfiguration configuration) {
		AbstractMessageConnectorRecordWriter.validateResourceProperties(configuration,
				AbstractMessageConnectorRecordWriter.union(MessageRecordCodec.SOURCE_RESOURCE_PROPERTIES,
						RESOURCE_PROPERTIES));
	}

	private static void closeQuietly(Session session) {

		if (session == null) {
			return;
		}

		try {
			session.close();
		} catch (JMSException | RuntimeException e) {
			LOG.debug("Failed to close a JMS session: " + e.getMessage());
		}
	}
}
