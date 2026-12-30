package org.openmrs.module.epts.etl.connector.kafka;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.apache.kafka.clients.producer.MockProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorWriteMode;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorWriteRequest;
import org.openmrs.module.epts.etl.connector.messaging.MessageConnectorWriteException;
import org.openmrs.module.epts.etl.model.pojo.generic.GenericDatabaseObject;

class KafkaConnectorRecordWriterTest {

	@Test
	void publishesTheJsonTheKeyAndTheOperation() {
		MockProducer<String, String> producer = this.producer(true);
		KafkaConnectorRecordWriter<GenericDatabaseObject> writer = this.writer(producer,
				Collections.singletonMap("keyField", "patientUuid"));
		ProducerRecord<String, String> sent;

		writer.write(this.request(ConnectorWriteMode.INSERT));

		sent = producer.history().get(0);
		assertEquals("patient.events", sent.topic());
		assertEquals("patient-1", sent.key());
		assertEquals("{\"patientUuid\":\"patient-1\"}", sent.value());
		assertEquals("INSERT", new String(sent.headers().lastHeader("etl-operation").value(), StandardCharsets.UTF_8));
	}

	@Test
	void publishesUpdatesAndDeletesAsTombstones() {
		MockProducer<String, String> producer = this.producer(true);
		KafkaConnectorRecordWriter<GenericDatabaseObject> writer = this.writer(producer,
				Collections.singletonMap("keyField", "patientUuid"));

		writer.write(this.request(ConnectorWriteMode.UPDATE));
		writer.write(this.request(ConnectorWriteMode.DELETE_ALL));

		assertEquals("UPDATE", new String(producer.history().get(0).headers().lastHeader("etl-operation").value(),
				StandardCharsets.UTF_8));
		assertEquals("patient-1", producer.history().get(1).key());
		assertNull(producer.history().get(1).value());
	}

	@Test
	void aDeleteWithoutKeyFieldFails() {
		KafkaConnectorRecordWriter<GenericDatabaseObject> writer = this.writer(this.producer(true),
				Collections.emptyMap());

		assertThrows(MessageConnectorWriteException.class,
				() -> writer.write(this.request(ConnectorWriteMode.DELETE_ALL)));
	}

	@Test
	void waitsForTheBrokerAndReportsAnAsynchronousFailure() throws Exception {
		CountDownLatch sent = new CountDownLatch(1);
		MockProducer<String, String> producer = new MockProducer<String, String>(false, new StringSerializer(),
				new StringSerializer()) {

			@Override
			public synchronized Future<RecordMetadata> send(ProducerRecord<String, String> record) {
				Future<RecordMetadata> future = super.send(record);

				sent.countDown();

				return future;
			}
		};
		KafkaConnectorRecordWriter<GenericDatabaseObject> writer = this.writer(producer, Collections.emptyMap());
		ExecutorService executor = Executors.newSingleThreadExecutor();

		try {
			Future<?> result = executor.submit(() -> writer.write(this.request(ConnectorWriteMode.INSERT)));
			ExecutionException failure;

			assertTrue(sent.await(2, TimeUnit.SECONDS));
			assertFalse(result.isDone());

			producer.errorNext(new IllegalStateException("broker refused"));

			failure = assertThrows(ExecutionException.class, () -> result.get(2, TimeUnit.SECONDS));
			assertTrue(failure.getCause() instanceof MessageConnectorWriteException);
		} finally {
			executor.shutdownNow();
		}
	}

	@Test
	void aTimeoutIsNotASuccess() {
		KafkaConnectorRecordWriter<GenericDatabaseObject> writer = this.writer(this.producer(false),
				Collections.emptyMap());

		assertThrows(MessageConnectorWriteException.class, () -> writer.write(this.request(ConnectorWriteMode.INSERT)));
	}

	@Test
	void sharesTheProducerOfTheConnectorAndClosesItWithTheProvider() {
		MockProducer<String, String> producer = this.producer(true);
		KafkaProducers producers = new KafkaProducers(properties -> producer);
		KafkaConnectorRecordWriter<GenericDatabaseObject> first = this.writer(producers, Collections.emptyMap());
		KafkaConnectorRecordWriter<GenericDatabaseObject> second = this.writer(producers, Collections.emptyMap());

		first.write(this.request(ConnectorWriteMode.INSERT));
		second.write(this.request(ConnectorWriteMode.INSERT));
		first.finalizeCapability(null);

		assertSame(first.unwrap(MockProducer.class), second.unwrap(MockProducer.class));
		assertFalse(producer.closed());
		assertThrows(IllegalStateException.class, () -> first.write(this.request(ConnectorWriteMode.INSERT)));

		producers.closeAll();

		assertTrue(producer.closed());
	}

	private MockProducer<String, String> producer(boolean autoComplete) {
		return new MockProducer<>(autoComplete, new StringSerializer(), new StringSerializer());
	}

	private KafkaConnectorRecordWriter<GenericDatabaseObject> writer(MockProducer<String, String> producer,
			Map<String, Object> resourceProperties) {
		return this.writer(new KafkaProducers(properties -> producer), resourceProperties);
	}

	private KafkaConnectorRecordWriter<GenericDatabaseObject> writer(KafkaProducers producers,
			Map<String, Object> resourceProperties) {
		ConnectorResource resource = KafkaTestSupport.resource(KafkaTestSupport.endpoint(KafkaTestSupport.properties()),
				EtlSide.DST, resourceProperties);

		return new KafkaConnectorRecordWriter<>(resource,
				new KafkaClientSettings(KafkaTestSupport.endpoint(KafkaTestSupport.properties())), producers);
	}

	private ConnectorWriteRequest<GenericDatabaseObject> request(ConnectorWriteMode mode) {
		return new ConnectorWriteRequest<>(mode, Collections.singletonList(KafkaTestSupport.record("patient-1")));
	}
}
