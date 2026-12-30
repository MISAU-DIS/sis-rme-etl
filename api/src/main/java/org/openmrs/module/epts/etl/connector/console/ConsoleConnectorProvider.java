package org.openmrs.module.epts.etl.connector.console;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.capability.ConnectorCapability;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordWriter;
import org.openmrs.module.epts.etl.connector.spi.ConnectorProvider;
import org.openmrs.module.epts.etl.connector.spi.ConnectorWriterContext;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;

/** Built-in provider that prints the destination records. */
public final class ConsoleConnectorProvider implements ConnectorProvider {

	private static final Set<ConnectorCapability> CAPABILITIES = Collections
			.unmodifiableSet(EnumSet.of(ConnectorCapability.WRITE, ConnectorCapability.BATCH_WRITE));

	@Override
	public ConnectorType getType() {
		return ConnectorType.CONSOLE;
	}

	@Override
	public Set<ConnectorCapability> getCapabilities() {
		return CAPABILITIES;
	}

	@Override
	public <T extends EtlDatabaseObject> ConnectorRecordWriter<T> createWriter(ConnectorWriterContext context) {
		return new ConsoleConnectorRecordWriter<>(context.getResource());
	}
}
