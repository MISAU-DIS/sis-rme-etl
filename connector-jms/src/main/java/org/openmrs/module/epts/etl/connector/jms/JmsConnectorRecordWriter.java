package org.openmrs.module.epts.etl.connector.jms;

import java.util.Collections;
import java.util.List;

import javax.jms.Connection;
import javax.jms.DeliveryMode;
import javax.jms.JMSException;
import javax.jms.MessageProducer;
import javax.jms.Session;
import javax.jms.TextMessage;

import org.openmrs.module.epts.etl.conf.interfaces.BaseConfiguration;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorWriteRequest;
import org.openmrs.module.epts.etl.connector.messaging.AbstractMessageConnectorRecordWriter;
import org.openmrs.module.epts.etl.connector.messaging.MessageConnectorWriteException;
import org.openmrs.module.epts.etl.connector.messaging.OutgoingMessage;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.pojo.generic.EtlOperationResultHeader;

/**
 * Publishes records to the queue or topic named by the resource, as persistent
 * text messages, in a local transaction committed once per batch. Each message
 * carries its operation in the property {@value #OPERATION_PROPERTY}; the value
 * of the resource {@code keyField} goes in {@value #KEY_PROPERTY} and in
 * {@code JMSXGroupID}, so brokers that support message groups keep the order of
 * the messages of the same key.
 */
public final class JmsConnectorRecordWriter<T extends EtlDatabaseObject>
		extends AbstractMessageConnectorRecordWriter<T> {

	public static final String OPERATION_PROPERTY = "etlOperation";

	public static final String KEY_PROPERTY = "etlKey";

	private final JmsClientSettings settings;

	private final JmsConnections connections;

	private final String destinationType;

	private Session session;

	private MessageProducer producer;

	JmsConnectorRecordWriter(ConnectorResource resource, JmsClientSettings settings, JmsConnections connections) {
		super(resource, Collections.singleton(JmsDestinations.PROPERTY_DESTINATION_TYPE));

		this.settings = settings;
		this.connections = connections;
		this.destinationType = JmsDestinations.typeOf(resource.getName(), this.getConfiguration().getProperties());
	}

	@Override
	public synchronized EtlOperationResultHeader<EtlDatabaseObject> write(ConnectorWriteRequest<T> request) {
		List<OutgoingMessage> messages = this.encode(request);

		if (messages.isEmpty()) {
			return this.success(request);
		}

		try {
			this.open();

			for (OutgoingMessage message : messages) {
				TextMessage text = this.session.createTextMessage(message.getPayload());

				text.setStringProperty(OPERATION_PROPERTY, message.getOperation().name());

				if (message.getKey() != null) {
					text.setStringProperty(KEY_PROPERTY, message.getKey());
					text.setStringProperty("JMSXGroupID", message.getKey());
				}

				this.producer.send(text);
			}

			this.session.commit();

			return this.success(request);
		} catch (JMSException | RuntimeException e) {
			this.rollbackAndClose(e);

			throw new MessageConnectorWriteException("JMS publication to " + this.getResource().getName()
					+ " failed; the outcome of the commit may be unknown", e);
		}
	}

	private void open() throws JMSException {
		Connection connection;

		if (this.producer != null) {
			return;
		}

		connection = this.connections.get(this.settings);

		this.session = connection.createSession(true, Session.SESSION_TRANSACTED);
		this.producer = this.session.createProducer(
				JmsDestinations.create(this.session, this.destinationType, this.getResource().getName()));
		this.producer.setDeliveryMode(DeliveryMode.PERSISTENT);
	}

	private void rollbackAndClose(Exception failure) {

		if (this.session != null) {

			try {
				this.session.rollback();
			} catch (JMSException | RuntimeException e) {
				failure.addSuppressed(e);

				// The connection is probably broken: the next writer opens a new one
				this.connections.discard(this.settings);
			}
		}

		try {
			this.closeSession();
		} catch (JMSException | RuntimeException e) {
			failure.addSuppressed(e);
		}
	}

	private void closeSession() throws JMSException {
		Session current = this.session;

		this.producer = null;
		this.session = null;

		if (current != null) {
			current.close();
		}
	}

	@Override
	public synchronized void finalizeCapability(BaseConfiguration openedFrom) {

		if (!this.markAsClosed()) {
			return;
		}

		try {
			this.closeSession();
		} catch (JMSException e) {
			throw new MessageConnectorWriteException(
					"Unable to close the JMS writer of " + this.getResource().getName(), e);
		}
	}

	@Override
	public <N> N unwrap(Class<N> type) {

		if (type != null && this.session != null && type.isInstance(this.session)) {
			return type.cast(this.session);
		}

		throw new IllegalArgumentException(
				"JMS writer cannot be unwrapped as " + (type == null ? "null" : type.getName()));
	}
}
