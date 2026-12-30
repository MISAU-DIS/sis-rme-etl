package org.openmrs.module.epts.etl.connector.kafka;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.MockConsumer;
import org.apache.kafka.clients.consumer.OffsetResetStrategy;
import org.apache.kafka.clients.producer.MockProducer;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;
import org.openmrs.module.epts.etl.connector.messaging.ConnectorDeliveryBatch;
import org.openmrs.module.epts.etl.connector.messaging.MessageConnectorReadException;
import org.openmrs.module.epts.etl.connector.messaging.MessageRecordCodec;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;

class KafkaConnectorRecordReaderTest {

	private static final TopicPartition PARTITION = new TopicPartition("patient.events", 0);

	private MockConsumer<String, String> consumer;

	private MockProducer<String, String> producer;

	private int offset;

	@BeforeEach
	void createClients() {
		this.consumer = new MockConsumer<>(OffsetResetStrategy.EARLIEST);
		this.producer = new MockProducer<>(true, new StringSerializer(), new StringSerializer());
		this.offset = 0;
	}

	@Test
	void readsTheMessagesWithTheirMetadataAndCommitsOnAcknowledge() throws Exception {
		KafkaConnectorRecordReader<EtlDatabaseObject> reader = this.reader(Collections.emptyMap(), "_topic",
				"_partition:java.lang.Integer", "_offset:java.lang.Long", "_key", "_operation");
		ConnectorDeliveryBatch<EtlDatabaseObject> batch;
		EtlDatabaseObject record;

		this.add("p-1", "{\"patientUuid\":\"patient-1\"}", "UPDATE");

		batch = reader.poll(10, 0);

		assertEquals(1, batch.getRecords().size());
		record = batch.getRecords().get(0);
		assertEquals("patient-1", record.getFieldValue("patientUuid"));
		assertEquals("patient.events", record.getFieldValue("_topic"));
		assertEquals(0, record.getFieldValue("_partition"));
		assertEquals(0L, record.getFieldValue("_offset"));
		assertEquals("p-1", record.getFieldValue("_key"));
		assertEquals("UPDATE", record.getFieldValue("_operation"));

		batch.acknowledge();

		assertEquals(1L, this.consumer.committed(Collections.singleton(PARTITION)).get(PARTITION).offset());
	}

	@Test
	void deliversAtMostTheRequestedRecordsAndKeepsTheRest() throws Exception {
		KafkaConnectorRecordReader<EtlDatabaseObject> reader = this.reader(Collections.emptyMap());
		ConnectorDeliveryBatch<EtlDatabaseObject> batch;

		for (int i = 0; i < 5; i++) {
			this.add(null, "{\"patientUuid\":\"patient-" + i + "\"}", null);
		}

		batch = reader.poll(2, 0);
		assertEquals(2, batch.getRecords().size());
		batch.acknowledge();
		assertEquals(2L, this.consumer.committed(Collections.singleton(PARTITION)).get(PARTITION).offset());

		batch = reader.poll(10, 0);
		assertEquals(3, batch.getRecords().size());
		assertEquals("patient-2", batch.getRecords().get(0).getFieldValue("patientUuid"));
		batch.acknowledge();
		assertEquals(5L, this.consumer.committed(Collections.singleton(PARTITION)).get(PARTITION).offset());
	}

	@Test
	void aRejectedBatchIsReadAgain() throws Exception {
		KafkaConnectorRecordReader<EtlDatabaseObject> reader = this.reader(Collections.emptyMap());
		ConnectorDeliveryBatch<EtlDatabaseObject> batch;

		this.add(null, "{\"patientUuid\":\"patient-1\"}", null);
		this.add(null, "{\"patientUuid\":\"patient-2\"}", null);

		batch = reader.poll(1, 0);
		batch.reject();

		assertEquals(0L, this.consumer.position(PARTITION));
		assertTrue(this.consumer.committed(Collections.singleton(PARTITION)).isEmpty()
				|| this.consumer.committed(Collections.singleton(PARTITION)).get(PARTITION) == null);
	}

	@Test
	void aBatchMustBeConfirmedBeforeTheNextPoll() throws Exception {
		KafkaConnectorRecordReader<EtlDatabaseObject> reader = this.reader(Collections.emptyMap());

		this.add(null, "{\"patientUuid\":\"patient-1\"}", null);
		reader.poll(10, 0);

		assertThrows(IllegalStateException.class, () -> reader.poll(10, 0));
	}

	@Test
	void skipsTombstonesButCommitsThem() throws Exception {
		KafkaConnectorRecordReader<EtlDatabaseObject> reader = this.reader(Collections.emptyMap());
		ConnectorDeliveryBatch<EtlDatabaseObject> batch;

		this.add("p-1", null, null);

		batch = reader.poll(10, 0);
		batch.acknowledge();

		assertTrue(batch.getRecords().isEmpty());
		assertEquals(1L, this.consumer.committed(Collections.singleton(PARTITION)).get(PARTITION).offset());
	}

	@Test
	void anUnreadableMessageStopsTheReading() throws Exception {
		KafkaConnectorRecordReader<EtlDatabaseObject> reader = this.reader(Collections.emptyMap());

		this.add(null, "{not json", null);

		assertThrows(MessageConnectorReadException.class, () -> reader.poll(10, 0));
		assertEquals(0L, this.consumer.position(PARTITION));
	}

	@Test
	void anUnreadableMessageGoesToTheDeadLetterTopic() throws Exception {
		KafkaConnectorRecordReader<EtlDatabaseObject> reader = this
				.reader(Collections.singletonMap("deadLetter", "patient.events.dlt"));
		ConnectorDeliveryBatch<EtlDatabaseObject> batch;

		this.add(null, "{not json", null);
		this.add(null, "{\"patientUuid\":\"patient-2\"}", null);

		batch = reader.poll(10, 0);

		assertEquals(1, batch.getRecords().size());
		assertEquals("patient.events.dlt", this.producer.history().get(0).topic());
		assertEquals("{not json", this.producer.history().get(0).value());
		assertTrue(this.producer.history().get(0).headers().lastHeader("etl-error") != null);
	}

	@Test
	void requiresAConsumerGroupAndAValidStartFrom() {
		ConnectorResourceConfiguration resource = new ConnectorResourceConfiguration();
		KafkaClientSettings settings = new KafkaClientSettings(
				KafkaTestSupport.endpoint(KafkaTestSupport.properties()));
		Map<String, Object> properties = new HashMap<>();

		resource.setName("patient.events");

		assertThrows(IllegalArgumentException.class, () -> KafkaConnectorRecordReader.groupIdOf(resource, settings));
		assertEquals("earliest", KafkaConnectorRecordReader.startFromOf(resource));

		properties.put("groupId", "etl");
		properties.put("startFrom", "beginning");
		resource.setProperties(properties);

		assertEquals("etl", KafkaConnectorRecordReader.groupIdOf(resource, settings));
		assertThrows(IllegalArgumentException.class, () -> KafkaConnectorRecordReader.startFromOf(resource));
	}

	private KafkaConnectorRecordReader<EtlDatabaseObject> reader(Map<String, Object> resourceProperties,
			String... metadataFields) throws Exception {
		ConnectorResource resource = KafkaTestSupport.resource(KafkaTestSupport.endpoint(KafkaTestSupport.properties()),
				EtlSide.SRC, resourceProperties);
		KafkaConnectorRecordReader<EtlDatabaseObject> reader;
		Map<TopicPartition, Long> beginning = new HashMap<>();

		reader = new KafkaConnectorRecordReader<>(resource,
				MessageRecordCodec.forReader(resource.unwrap(ConnectorResourceConfiguration.class),
						KafkaTestSupport.source(metadataFields)),
				new KafkaClientSettings(KafkaTestSupport.endpoint(KafkaTestSupport.properties())), this.consumer,
				resourceProperties.containsKey("deadLetter") ? this.producer : null);

		beginning.put(PARTITION, 0L);
		this.consumer.rebalance(Collections.singletonList(PARTITION));
		this.consumer.updateBeginningOffsets(beginning);
		this.consumer.seek(PARTITION, 0);

		return reader;
	}

	private void add(String key, String value, String operation) {
		ConsumerRecord<String, String> record = new ConsumerRecord<>(PARTITION.topic(), PARTITION.partition(),
				this.offset++, key, value);

		if (operation != null) {
			record.headers().add("etl-operation", operation.getBytes(StandardCharsets.UTF_8));
		}

		this.consumer.addRecord(record);
	}

}
