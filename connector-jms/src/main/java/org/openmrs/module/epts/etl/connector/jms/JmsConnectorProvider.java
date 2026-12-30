package org.openmrs.module.epts.etl.connector.jms;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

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
 * Provider of the JMS connector, discovered through {@code META-INF/services}.
 */
public final class JmsConnectorProvider implements ConnectorProvider {

	private static final Set<ConnectorCapability> CAPABILITIES = Collections
			.unmodifiableSet(EnumSet.of(ConnectorCapability.READ, ConnectorCapability.BATCH_READ,
					ConnectorCapability.WRITE, ConnectorCapability.BATCH_WRITE, ConnectorCapability.TRANSACTIONS,
					ConnectorCapability.STREAM, ConnectorCapability.ACKNOWLEDGEMENT));

	private final JmsConnections connections;

	public JmsConnectorProvider() {
		this.connections = new JmsConnections();
	}

	@Override
	public ConnectorType getType() {
		return ConnectorType.JMS;
	}

	@Override
	public Set<ConnectorCapability> getCapabilities() {
		return CAPABILITIES;
	}

	@Override
	public <T extends EtlDatabaseObject> ConnectorRecordWriter<T> createWriter(ConnectorWriterContext context) {
		ConnectorResource resource = context.getResource();

		return new JmsConnectorRecordWriter<>(resource, settingsOf(resource), this.connections);
	}

	@Override
	public <T extends EtlDatabaseObject> ConnectorMessageReader<T> openMessageReader(
			ConnectorReaderContext<T> context) {
		ConnectorResource resource = context.getResource();
		ConnectorResourceConfiguration configuration = resource.unwrap(ConnectorResourceConfiguration.class);
		MessageRecordCodec codec;

		JmsConnectorRecordReader.validateSourceProperties(configuration);

		codec = MessageRecordCodec.forReader(configuration, context.getPrimaryDataSource());

		return new JmsConnectorRecordReader<>(resource, codec, settingsOf(resource), this.connections);
	}

	@Override
	public void close() {
		this.connections.closeAll();
	}

	private static JmsClientSettings settingsOf(ConnectorResource resource) {
		return new JmsClientSettings(resource.getEndpoint().unwrap(ConnectorEndpointConfiguration.class));
	}
}
