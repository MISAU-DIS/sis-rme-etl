package org.openmrs.module.epts.etl.connector.file;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

import org.openmrs.module.epts.etl.conf.destination.CsvDestinationConfiguration;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.capability.ConnectorCapability;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordWriter;
import org.openmrs.module.epts.etl.connector.spi.ConnectorProvider;
import org.openmrs.module.epts.etl.connector.spi.ConnectorReaderContext;
import org.openmrs.module.epts.etl.connector.spi.ConnectorWriterContext;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;

/** Built-in provider of JSON, CSV and SQL dump files. */
public final class FileConnectorProvider implements ConnectorProvider {

	private static final Set<ConnectorCapability> CAPABILITIES = Collections
			.unmodifiableSet(EnumSet.of(ConnectorCapability.READ, ConnectorCapability.BATCH_READ,
					ConnectorCapability.WRITE, ConnectorCapability.BATCH_WRITE));

	@Override
	public ConnectorType getType() {
		return ConnectorType.FILE;
	}

	@Override
	public Set<ConnectorCapability> getCapabilities() {
		return CAPABILITIES;
	}

	@Override
	public <T extends EtlDatabaseObject> ConnectorRecordReader<T> createReader(ConnectorReaderContext<T> context) {
		return new FileConnectorRecordReader<>(context.getResource(), context.getPrimaryDataSource(),
				context.getSupportingConnection());
	}

	@Override
	public <T extends EtlDatabaseObject> ConnectorRecordWriter<T> createWriter(ConnectorWriterContext context) {
		return new FileConnectorRecordWriter<>(context.getResource(),
				context.getDataConfiguration() instanceof CsvDestinationConfiguration
						? (CsvDestinationConfiguration) context.getDataConfiguration()
						: null);
	}
}
