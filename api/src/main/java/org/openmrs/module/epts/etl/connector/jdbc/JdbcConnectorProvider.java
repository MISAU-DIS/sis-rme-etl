package org.openmrs.module.epts.etl.connector.jdbc;

import java.util.Set;

import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.capability.ConnectorCapability;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordWriter;
import org.openmrs.module.epts.etl.connector.spi.ConnectorProvider;
import org.openmrs.module.epts.etl.connector.spi.ConnectorReaderContext;
import org.openmrs.module.epts.etl.connector.spi.ConnectorWriterContext;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;

/** Built-in provider of relational databases. */
public final class JdbcConnectorProvider implements ConnectorProvider {

	@Override
	public ConnectorType getType() {
		return ConnectorType.JDBC;
	}

	@Override
	public Set<ConnectorCapability> getCapabilities() {
		return JdbcConnectorEndpoint.CAPABILITIES;
	}

	@Override
	public <T extends EtlDatabaseObject> ConnectorRecordReader<T> createReader(ConnectorReaderContext<T> context) {

		if (!(context.getSupportingConnection() instanceof OpenConnection)) {
			throw new IllegalArgumentException("A JDBC reader requires an OpenConnection");
		}

		return new JdbcConnectorRecordReader<>(context.getResource(), context.getSearchParams(),
				(OpenConnection) context.getSupportingConnection());
	}

	@Override
	public <T extends EtlDatabaseObject> ConnectorRecordWriter<T> createWriter(ConnectorWriterContext context) {

		if (!(context.getDestinationConnection() instanceof OpenConnection)) {
			throw new IllegalArgumentException("A JDBC writer requires an OpenConnection");
		}

		if (context.getTableConfiguration() == null) {
			throw new IllegalArgumentException("A JDBC writer requires its physical table configuration");
		}

		return new JdbcConnectorRecordWriter<>(context.getResource(), context.getTableConfiguration(),
				(OpenConnection) context.getDestinationConnection());
	}
}
