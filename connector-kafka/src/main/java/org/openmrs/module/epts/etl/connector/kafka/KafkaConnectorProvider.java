package org.openmrs.module.epts.etl.connector.kafka;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;
import java.util.function.Function;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.Producer;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.capability.ConnectorCapability;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordWriter;
import org.openmrs.module.epts.etl.connector.conf.ConnectorEndpointConfiguration;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;
import org.openmrs.module.epts.etl.connector.messaging.ConnectorMessageReader;
import org.openmrs.module.epts.etl.connector.messaging.MessageRecordCodec;
import org.openmrs.module.epts.etl.connector.spi.ConnectorProvider;
import org.openmrs.module.epts.etl.connector.spi.ConnectorReaderContext;
import org.openmrs.module.epts.etl.connector.spi.ConnectorWriterContext;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;

/**
 * Provider of the KAFKA connector, discovered through
 * {@code META-INF/services}.
 */
public final class KafkaConnectorProvider implements ConnectorProvider {

	private static final Set<ConnectorCapability> CAPABILITIES = Collections.unmodifiableSet(
			EnumSet.of(ConnectorCapability.READ, ConnectorCapability.BATCH_READ, ConnectorCapability.WRITE,
					ConnectorCapability.BATCH_WRITE, ConnectorCapability.STREAM, ConnectorCapability.ACKNOWLEDGEMENT));

	private final KafkaProducers producers;

	private final Function<java.util.Properties, Consumer<String, String>> consumerFactory;

	public KafkaConnectorProvider() {
		this(new KafkaProducers(), KafkaConsumer::new);
	}

	KafkaConnectorProvider(KafkaProducers producers,
			Function<java.util.Properties, Consumer<String, String>> consumerFactory) {
		this.producers = producers;
		this.consumerFactory = consumerFactory;
	}

	@Override
	public ConnectorType getType() {
		return ConnectorType.KAFKA;
	}

	@Override
	public Set<ConnectorCapability> getCapabilities() {
		return CAPABILITIES;
	}

	@Override
	public <T extends EtlDatabaseObject> ConnectorRecordWriter<T> createWriter(ConnectorWriterContext context) {
		ConnectorResource resource = context.getResource();

		return new KafkaConnectorRecordWriter<>(resource, settingsOf(resource), this.producers);
	}

	@Override
	public <T extends EtlDatabaseObject> ConnectorMessageReader<T> openMessageReader(
			ConnectorReaderContext<T> context) {
		ConnectorResource resource = context.getResource();
		ConnectorResourceConfiguration configuration = resource.unwrap(ConnectorResourceConfiguration.class);
		KafkaClientSettings settings = settingsOf(resource);
		MessageRecordCodec codec;
		Producer<String, String> deadLetterProducer;
		Consumer<String, String> consumer;

		KafkaConnectorRecordReader.validateSourceProperties(configuration);

		codec = MessageRecordCodec.forReader(configuration, context.getPrimaryDataSource());
		deadLetterProducer = configuration.getProperties().get(MessageRecordCodec.PROPERTY_DEAD_LETTER) == null ? null
				: this.producers.get(settings);
		consumer = this.consumerFactory
				.apply(settings.consumerProperties(KafkaConnectorRecordReader.groupIdOf(configuration, settings),
						KafkaConnectorRecordReader.startFromOf(configuration)));

		return new KafkaConnectorRecordReader<>(resource, codec, settings, consumer, deadLetterProducer);
	}

	@Override
	public void close() {
		this.producers.closeAll();
	}

	private static KafkaClientSettings settingsOf(ConnectorResource resource) {
		return new KafkaClientSettings(resource.getEndpoint().unwrap(ConnectorEndpointConfiguration.class));
	}
}
