package org.openmrs.module.epts.etl.connector.spi;

import java.sql.Connection;

import org.openmrs.module.epts.etl.conf.datasource.PrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.engine.AbstractEtlSearchParams;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;

/** What a provider receives to create a source reader. */
public final class ConnectorReaderContext<T extends EtlDatabaseObject> {

	private final ConnectorResource resource;

	private final AbstractEtlSearchParams<T> searchParams;

	private final Connection supportingConnection;

	public ConnectorReaderContext(ConnectorResource resource, AbstractEtlSearchParams<T> searchParams,
			Connection supportingConnection) {
		this.resource = resource;
		this.searchParams = searchParams;
		this.supportingConnection = supportingConnection;
	}

	public ConnectorResource getResource() {
		return this.resource;
	}

	public AbstractEtlSearchParams<T> getSearchParams() {
		return this.searchParams;
	}

	/**
	 * @return the connection opened for the reader: the source JDBC connection for
	 *         JDBC resources, the ETL state connection for the others. It may be
	 *         null.
	 */
	public Connection getSupportingConnection() {
		return this.supportingConnection;
	}

	public PrimaryDataSourceConfiguration getPrimaryDataSource() {
		return this.searchParams == null ? null : this.searchParams.getPrimaryDataSource();
	}
}
