package org.openmrs.module.epts.etl.connector.kafka;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.function.Function;

import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.Producer;

/**
 * Producers shared by the writers of the same connector. A Kafka producer is
 * thread safe and expensive to open, so one producer per connector serves every
 * item and thread until the provider is closed.
 */
final class KafkaProducers {

	private final Map<Properties, Producer<String, String>> producers;

	private final Function<Properties, Producer<String, String>> factory;

	KafkaProducers() {
		this(KafkaProducer::new);
	}

	KafkaProducers(Function<Properties, Producer<String, String>> factory) {
		this.producers = new HashMap<>();
		this.factory = factory;
	}

	synchronized Producer<String, String> get(KafkaClientSettings settings) {
		Properties properties = settings.producerProperties();
		Producer<String, String> producer = this.producers.get(properties);

		if (producer == null) {
			producer = this.factory.apply(properties);

			this.producers.put(properties, producer);
		}

		return producer;
	}

	synchronized void closeAll() {

		for (Producer<String, String> producer : this.producers.values()) {
			producer.close(Duration.ofSeconds(30));
		}

		this.producers.clear();
	}
}
