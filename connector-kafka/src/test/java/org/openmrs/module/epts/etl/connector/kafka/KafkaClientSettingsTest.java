package org.openmrs.module.epts.etl.connector.kafka;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.Map;
import java.util.Properties;

import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.connector.conf.ConnectorEndpointConfiguration;

class KafkaClientSettingsTest {

	@Test
	void usesTheUriAsBootstrapServersAndEnforcesSafeDelivery() {
		Properties producer = new KafkaClientSettings(KafkaTestSupport.endpoint(KafkaTestSupport.properties()))
				.producerProperties();

		assertEquals("broker-1:9092,broker-2:9092", producer.getProperty("bootstrap.servers"));
		assertEquals("all", producer.getProperty("acks"));
		assertEquals("true", producer.getProperty("enable.idempotence"));
		assertFalse(producer.containsKey("security.protocol"));
	}

	@Test
	void mapsTheCredentialsToSasl() {
		ConnectorEndpointConfiguration endpoint = KafkaTestSupport.endpoint(KafkaTestSupport.properties());
		Properties producer;

		endpoint.setUserName("etl");
		endpoint.setPassword("se\"cret");

		producer = new KafkaClientSettings(endpoint).producerProperties();

		assertEquals("SASL_SSL", producer.getProperty("security.protocol"));
		assertEquals("SCRAM-SHA-512", producer.getProperty("sasl.mechanism"));
		assertEquals("org.apache.kafka.common.security.scram.ScramLoginModule required username=\"etl\" "
				+ "password=\"se\\\"cret\";", producer.getProperty("sasl.jaas.config"));
	}

	@Test
	void appliesTheClientPropertiesToBothClients() {
		Map<String, Object> properties = KafkaTestSupport.properties();
		KafkaClientSettings settings;
		Properties consumer;

		properties.put("clientProperties", Collections.singletonMap("client.id", "etl"));
		properties.put("consumerProperties", Collections.singletonMap("max.poll.records", 50));
		settings = new KafkaClientSettings(KafkaTestSupport.endpoint(properties));

		consumer = settings.consumerProperties("etl-group", "earliest");

		assertEquals("etl", settings.producerProperties().getProperty("client.id"));
		assertEquals("etl", consumer.getProperty("client.id"));
		assertEquals("50", consumer.getProperty("max.poll.records"));
		assertEquals("etl-group", consumer.getProperty("group.id"));
		assertEquals("false", consumer.getProperty("enable.auto.commit"));
		assertEquals("read_committed", consumer.getProperty("isolation.level"));
		assertEquals("earliest", consumer.getProperty("auto.offset.reset"));
	}

	@Test
	void rejectsUnsafeUnknownAndManagedSettings() {
		assertTrue(this.failure("producerProperties", Collections.singletonMap("acks", "0")).contains("acks=all"));
		assertTrue(this.failure("producerProperties", Collections.singletonMap("transactional.id", "x"))
				.contains("transactional.id"));
		assertTrue(this.failure("producerProperties", Collections.singletonMap("no.such.setting", "x"))
				.contains("Unknown Kafka property"));
		assertTrue(this.failure("consumerProperties", Collections.singletonMap("enable.auto.commit", "true"))
				.contains("managed"));
		assertTrue(this.failure("unknownProperty", "x").contains("Unknown property"));
	}

	@Test
	void requiresTheBootstrapServers() {
		ConnectorEndpointConfiguration endpoint = KafkaTestSupport.endpoint(KafkaTestSupport.properties());

		endpoint.setUri(" ");

		assertThrows(IllegalArgumentException.class, () -> new KafkaClientSettings(endpoint));
	}

	private String failure(String property, Object value) {
		Map<String, Object> properties = KafkaTestSupport.properties();

		properties.put(property, value);

		return assertThrows(IllegalArgumentException.class,
				() -> new KafkaClientSettings(KafkaTestSupport.endpoint(properties))).getMessage();
	}
}
