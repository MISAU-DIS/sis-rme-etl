package org.openmrs.module.epts.etl.connector.capability.writer;

import java.sql.Connection;
import java.util.Collections;

import org.openmrs.module.epts.etl.conf.AbstractTableConfiguration;
import org.openmrs.module.epts.etl.conf.destination.DestinationDataConfiguration;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.ConnectorEndpoint;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.capability.ConnectorCapability;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordWriter;
import org.openmrs.module.epts.etl.connector.spi.ConnectorProviders;
import org.openmrs.module.epts.etl.connector.spi.ConnectorWriterContext;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;

/** Selects the destination execution adapter for resolved resources. */
public final class ConnectorRecordWriterFactory {

	private ConnectorRecordWriterFactory() {
	}

	public static <T extends EtlDatabaseObject> ConnectorRecordWriter<T> create(ConnectorResource resource,
			Connection destinationConnection) {
		return create(resource, null, destinationConnection);
	}

	public static <T extends EtlDatabaseObject> ConnectorRecordWriter<T> create(ConnectorResource resource,
			AbstractTableConfiguration tableConfiguration, Connection destinationConnection) {
		return create(resource, tableConfiguration, destinationConnection, null);
	}

	/**
	 * @param dataConfiguration the record configuration of the destination
	 *                          ({@code csvDataDestination}, ...); it may be null
	 */
	public static <T extends EtlDatabaseObject> ConnectorRecordWriter<T> create(ConnectorResource resource,
			AbstractTableConfiguration tableConfiguration, Connection destinationConnection,
			DestinationDataConfiguration dataConfiguration) {
		ConnectorEndpoint endpoint;

		if (resource == null) {
			throw new IllegalArgumentException("A resolved destination resource is required");
		}

		if (resource.getDirection() != EtlSide.DST) {
			throw new IllegalArgumentException("Record writer requires a DESTINATION resource");
		}

		endpoint = resource.getEndpoint();
		endpoint.requireCapabilities(Collections.singleton(ConnectorCapability.WRITE));

		return ConnectorProviders.require(endpoint.getType()).createWriter(
				new ConnectorWriterContext(resource, tableConfiguration, destinationConnection, dataConfiguration));
	}
}
