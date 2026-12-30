package org.openmrs.module.epts.etl.connector.kafka;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRebalanceListener;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.header.Header;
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
 * Consumes the topic named by the resource with a consumer group. The offsets
 * are committed when the engine acknowledges a batch, after the destinations
 * committed it; a rejected batch is read again. The delivery is therefore
 * at-least-once.
 * <p>
 * The fields {@value #TOPIC_FIELD}, {@value #PARTITION_FIELD},
 * {@value #OFFSET_FIELD}, {@value #KEY_FIELD} and {@value #TIMESTAMP_FIELD},
 * when declared in the {@code jsonDataSource}, receive the metadata of the
 * message. A tombstone (null value) is skipped. A message that cannot be
 * decoded stops the operation, unless the resource has a {@code deadLetter}
 * topic: then it is published there and skipped.
 */
public final class KafkaConnectorRecordReader<T extends EtlDatabaseObject> implements ConnectorMessageReader<T> {

	public static final String TOPIC_FIELD = "_topic";

	public static final String PARTITION_FIELD = "_partition";

	public static final String OFFSET_FIELD = "_offset";

	public static final String KEY_FIELD = "_key";

	public static final String TIMESTAMP_FIELD = "_timestamp";

	public static final String PROPERTY_GROUP_ID = "groupId";

	public static final String PROPERTY_START_FROM = "startFrom";

	public static final Set<String> RESOURCE_PROPERTIES = Collections
			.unmodifiableSet(new HashSet<>(Arrays.asList(PROPERTY_GROUP_ID, PROPERTY_START_FROM)));

	public static final String ERROR_HEADER = "etl-error";

	private static final EtlLogger LOG = EtlLogger.getLogger(KafkaConnectorRecordReader.class);

	private final ConnectorResource resource;

	private final MessageRecordCodec codec;

	private final KafkaClientSettings settings;

	private final Consumer<String, String> consumer;

	private final Producer<String, String> deadLetterProducer;

	private final String deadLetterTopic;

	/** Records received from Kafka but not yet delivered to the engine. */
	private final LinkedList<ConsumerRecord<String, String>> pending;

	/**
	 * First offset of each partition in the batch waiting for confirmation, to read
	 * it again on reject.
	 */
	private Map<TopicPartition, Long> unconfirmedFirstOffsets;

	private boolean closed;

	/**
	 * @param deadLetterProducer the producer of the dead-letter topic; required
	 *                           when the resource has {@code deadLetter}
	 */
	KafkaConnectorRecordReader(ConnectorResource resource, MessageRecordCodec codec, KafkaClientSettings settings,
			Consumer<String, String> consumer, Producer<String, String> deadLetterProducer) {
		Object deadLetter = resource.unwrap(ConnectorResourceConfiguration.class).getProperties()
				.get(MessageRecordCodec.PROPERTY_DEAD_LETTER);

		this.resource = resource;
		this.codec = codec;
		this.settings = settings;
		this.consumer = consumer;
		this.deadLetterTopic = deadLetter == null || String.valueOf(deadLetter).trim().isEmpty() ? null
				: String.valueOf(deadLetter).trim();
		this.deadLetterProducer = deadLetterProducer;
		this.pending = new LinkedList<>();

		if (this.deadLetterTopic != null && this.deadLetterProducer == null) {
			throw new IllegalArgumentException("A deadLetter topic requires a producer");
		}

		this.consumer.subscribe(Collections.singletonList(resource.getName()), new ConsumerRebalanceListener() {

			@Override
			public void onPartitionsRevoked(Collection<TopicPartition> partitions) {
				KafkaConnectorRecordReader.this.dropPending(partitions);
			}

			@Override
			public void onPartitionsAssigned(Collection<TopicPartition> partitions) {
			}
		});
	}

	@Override
	public synchronized ConnectorDeliveryBatch<T> poll(int maxRecords, long timeoutMillis) {
		List<ConsumerRecord<String, String>> received;
		List<T> records;
		Map<TopicPartition, Long> firstOffsets;
		Map<TopicPartition, Long> nextOffsets;

		if (this.closed) {
			throw new IllegalStateException("The Kafka reader of " + this.resource.getName() + " is closed");
		}

		if (this.unconfirmedFirstOffsets != null) {
			throw new IllegalStateException("The previous batch of " + this.resource.getName() + " was not confirmed");
		}

		if (this.pending.isEmpty()) {

			for (ConsumerRecord<String, String> record : this.consumer.poll(
					Duration.ofMillis(timeoutMillis > 0 ? timeoutMillis : this.settings.getPollTimeoutMillis()))) {
				this.pending.add(record);
			}
		}

		received = new ArrayList<>();

		while (!this.pending.isEmpty() && received.size() < maxRecords) {
			received.add(this.pending.removeFirst());
		}

		if (received.isEmpty()) {
			return ConnectorDeliveryBatch.empty();
		}

		records = new ArrayList<>();
		firstOffsets = new LinkedHashMap<>();
		nextOffsets = new LinkedHashMap<>();

		try {

			for (ConsumerRecord<String, String> record : received) {
				TopicPartition partition = new TopicPartition(record.topic(), record.partition());
				T decoded = this.decode(record);

				firstOffsets.putIfAbsent(partition, record.offset());
				nextOffsets.put(partition, record.offset() + 1);

				if (decoded != null) {
					records.add(decoded);
				}
			}
		} catch (RuntimeException e) {
			// Nothing of this poll is delivered: read it again after the restart
			this.rewind(received);

			throw e;
		}

		this.unconfirmedFirstOffsets = firstOffsets;

		return new ConnectorDeliveryBatch<>(records, new ConnectorAcknowledgement() {

			@Override
			public void acknowledge() {
				KafkaConnectorRecordReader.this.commit(nextOffsets);
			}

			@Override
			public void reject() {
				KafkaConnectorRecordReader.this.rewind(firstOffsets);
			}
		});
	}

	@SuppressWarnings("unchecked")
	private T decode(ConsumerRecord<String, String> record) {
		Map<String, Object> metadata;
		String description = record.topic() + "-" + record.partition() + "@" + record.offset();

		if (record.value() == null) {
			LOG.debug("Skipping the tombstone " + description);

			return null;
		}

		metadata = new LinkedHashMap<>();
		metadata.put(TOPIC_FIELD, record.topic());
		metadata.put(PARTITION_FIELD, record.partition());
		metadata.put(OFFSET_FIELD, record.offset());
		metadata.put(KEY_FIELD, record.key());
		metadata.put(TIMESTAMP_FIELD, new Date(record.timestamp()));

		try {
			return (T) this.codec.decode(record.value(),
					this.header(record, KafkaConnectorRecordWriter.OPERATION_HEADER), metadata, description);
		} catch (RuntimeException e) {

			if (this.deadLetterTopic == null) {
				throw new MessageConnectorReadException("Unable to read the message " + description
						+ "; configure the resource property deadLetter to set such messages aside", e);
			}

			this.sendToDeadLetter(record, e);

			return null;
		}
	}

	private String header(ConsumerRecord<String, String> record, String name) {
		Header header = record.headers().lastHeader(name);

		return header == null || header.value() == null ? null : new String(header.value(), StandardCharsets.UTF_8);
	}

	private void sendToDeadLetter(ConsumerRecord<String, String> record, RuntimeException failure) {
		ProducerRecord<String, String> deadLetter = new ProducerRecord<>(this.deadLetterTopic, record.key(),
				record.value());

		for (Header header : record.headers()) {
			deadLetter.headers().add(header);
		}

		deadLetter.headers().add(ERROR_HEADER, String.valueOf(failure.getMessage()).getBytes(StandardCharsets.UTF_8));
		deadLetter.headers().add("etl-source",
				(record.topic() + "-" + record.partition() + "@" + record.offset()).getBytes(StandardCharsets.UTF_8));

		try {
			this.deadLetterProducer.send(deadLetter).get(this.settings.getConfirmationTimeoutMillis(),
					TimeUnit.MILLISECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();

			throw new MessageConnectorReadException("Interrupted while sending a message to " + this.deadLetterTopic,
					e);
		} catch (Exception e) {
			throw new MessageConnectorReadException(
					"Unable to send the unreadable message to the deadLetter topic " + this.deadLetterTopic, e);
		}

		LOG.warn("Message " + record.topic() + "-" + record.partition() + "@" + record.offset() + " sent to "
				+ this.deadLetterTopic + ": " + failure.getMessage());
	}

	private synchronized void commit(Map<TopicPartition, Long> nextOffsets) {
		Map<TopicPartition, OffsetAndMetadata> offsets = new LinkedHashMap<>();

		this.unconfirmedFirstOffsets = null;

		for (Map.Entry<TopicPartition, Long> entry : nextOffsets.entrySet()) {
			offsets.put(entry.getKey(), new OffsetAndMetadata(entry.getValue()));
		}

		try {
			this.consumer.commitSync(offsets, Duration.ofMillis(this.settings.getConfirmationTimeoutMillis()));
		} catch (RuntimeException e) {
			throw new MessageConnectorReadException(
					"Unable to commit the offsets of " + this.resource.getName() + "; the batch may be delivered again",
					e);
		}
	}

	private synchronized void rewind(Map<TopicPartition, Long> firstOffsets) {
		Map<TopicPartition, Long> seekTo = new LinkedHashMap<>(firstOffsets);

		this.unconfirmedFirstOffsets = null;

		// The records already fetched after the batch are fetched again from the
		// rewound position
		for (ConsumerRecord<String, String> record : this.pending) {
			seekTo.putIfAbsent(new TopicPartition(record.topic(), record.partition()), record.offset());
		}

		this.pending.clear();

		for (Map.Entry<TopicPartition, Long> entry : seekTo.entrySet()) {

			if (this.consumer.assignment().contains(entry.getKey())) {
				this.consumer.seek(entry.getKey(), entry.getValue());
			}
		}
	}

	private void rewind(List<ConsumerRecord<String, String>> received) {
		Map<TopicPartition, Long> firstOffsets = new LinkedHashMap<>();

		for (ConsumerRecord<String, String> record : received) {
			firstOffsets.putIfAbsent(new TopicPartition(record.topic(), record.partition()), record.offset());
		}

		this.rewind(firstOffsets);
	}

	private void dropPending(Collection<TopicPartition> partitions) {
		Iterator<ConsumerRecord<String, String>> iterator = this.pending.iterator();

		while (iterator.hasNext()) {
			ConsumerRecord<String, String> record = iterator.next();

			if (partitions.contains(new TopicPartition(record.topic(), record.partition()))) {
				iterator.remove();
			}
		}
	}

	@Override
	public synchronized void close() {

		if (this.closed) {
			return;
		}

		this.closed = true;
		this.pending.clear();
		this.consumer.close(Duration.ofMillis(this.settings.getConfirmationTimeoutMillis()));
	}

	/**
	 * @return the consumer group of the resource: its property groupId, else the
	 *         one of the connector
	 */
	static String groupIdOf(ConnectorResourceConfiguration resource, KafkaClientSettings settings) {
		Object groupId = resource.getProperties().get(PROPERTY_GROUP_ID);

		if (groupId != null && !String.valueOf(groupId).trim().isEmpty()) {
			return String.valueOf(groupId).trim();
		}

		if (settings.getGroupId() != null) {
			return settings.getGroupId();
		}

		throw new IllegalArgumentException("The KAFKA source '" + resource.getName()
				+ "' requires a consumer group: set groupId on the resource or on the connector");
	}

	/**
	 * @return earliest (the default) or latest
	 */
	static String startFromOf(ConnectorResourceConfiguration resource) {
		Object startFrom = resource.getProperties().get(PROPERTY_START_FROM);
		String value = startFrom == null ? "earliest" : String.valueOf(startFrom).trim().toLowerCase();

		if (!"earliest".equals(value) && !"latest".equals(value)) {
			throw new IllegalArgumentException(
					"The startFrom of the KAFKA source '" + resource.getName() + "' must be earliest or latest");
		}

		return value;
	}

	static void validateSourceProperties(ConnectorResourceConfiguration resource) {
		AbstractMessageConnectorRecordWriter.validateResourceProperties(resource, AbstractMessageConnectorRecordWriter
				.union(MessageRecordCodec.SOURCE_RESOURCE_PROPERTIES, RESOURCE_PROPERTIES));
	}
}
