package org.openmrs.module.epts.etl.connector.spi;

import java.sql.Connection;

import org.openmrs.module.epts.etl.conf.AbstractTableConfiguration;
import org.openmrs.module.epts.etl.conf.destination.DestinationDataConfiguration;
import org.openmrs.module.epts.etl.connector.ConnectorResource;

/** What a provider receives to create a destination writer. */
public final class ConnectorWriterContext {

	private final ConnectorResource resource;

	private final AbstractTableConfiguration tableConfiguration;

	private final Connection destinationConnection;

	private final DestinationDataConfiguration dataConfiguration;

	public ConnectorWriterContext(ConnectorResource resource, AbstractTableConfiguration tableConfiguration,
			Connection destinationConnection, DestinationDataConfiguration dataConfiguration) {
		this.resource = resource;
		this.tableConfiguration = tableConfiguration;
		this.destinationConnection = destinationConnection;
		this.dataConfiguration = dataConfiguration;
	}

	public ConnectorResource getResource() {
		return this.resource;
	}

	/**
	 * @return the physical table of a JDBC destination; null for the other
	 *         connectors
	 */
	public AbstractTableConfiguration getTableConfiguration() {
		return this.tableConfiguration;
	}

	public Connection getDestinationConnection() {
		return this.destinationConnection;
	}

	/**
	 * @return the record configuration of the destination
	 *         ({@code jsonDataDestination}, ...); it may be null
	 */
	public DestinationDataConfiguration getDataConfiguration() {
		return this.dataConfiguration;
	}
}
