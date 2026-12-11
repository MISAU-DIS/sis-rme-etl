package org.openmrs.module.epts.etl.connector.jdbc;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.sql.Connection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.conf.GenericTableConfiguration;
import org.openmrs.module.epts.etl.conf.JdbcTableDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordWriter;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorRecordWriterFactory;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorRecordWritersAggregator;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorWriteMode;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorWriteRequest;
import org.openmrs.module.epts.etl.connector.conf.ConnectorConfigurationResolver;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;
import org.openmrs.module.epts.etl.model.pojo.generic.GenericDatabaseObject;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnectionTestFactory;

class JdbcConnectorRecordWriterTest {

	@Test
	void shouldBeAssociatedWithExactlyOneResource() {
		OpenConnection connection = this.connectionMarker();
		JdbcTableResource resource = this.resource(EtlSide.DST, "patient");
		ConnectorRecordWriter<GenericDatabaseObject> writer = new JdbcConnectorRecordWriter<>(resource,
				new JdbcTableDestinationConfiguration("patient"), connection);

		assertSame(connection, writer.unwrap(Connection.class));
		assertSame(resource, writer.getResource());
	}

	@Test
	void shouldRejectSourceResourceForDestinationWriter() {
		assertThrows(IllegalArgumentException.class, () -> ConnectorRecordWriterFactory
				.create(this.resource(EtlSide.SRC, "patient"), this.connectionMarker()));
	}

	@Test
	void shouldResolveWriterByResourceAndDestinationConfiguration() {
		OpenConnection connection = this.connectionMarker();
		EtlDestinationConfiguration destination = new EtlDestinationConfiguration();
		JdbcTableDestinationConfiguration table = new JdbcTableDestinationConfiguration("patient");
		JdbcTableResource resource;
		ConnectorRecordWriter<GenericDatabaseObject> writer;
		Map<ConnectorResource, ConnectorRecordWriter<? extends org.openmrs.module.epts.etl.model.EtlDatabaseObject>> writers;
		Map<EtlDestinationConfiguration, ConnectorResource> resources;
		ConnectorRecordWritersAggregator aggregate;

		destination.setTableDataDestination(table);
		resource = new JdbcTableResource(table, EtlSide.DST, new DBConnectionInfo());
		writer = new JdbcConnectorRecordWriter<>(resource, table, connection);
		writers = new IdentityHashMap<>();
		writers.put(resource, writer);
		resources = new IdentityHashMap<>();
		resources.put(destination, resource);

		aggregate = new ConnectorRecordWritersAggregator(writers, resources);

		assertSame(writer, aggregate.get(resource));
		assertSame(writer, aggregate.get(destination));
		assertSame(connection, aggregate.unwrap(resource, Connection.class));
	}

	@Test
	void shouldWriteWithConfiguredJdbcResourceWithoutUnwrappingTheTableFromIt() {
		JdbcTableDestinationConfiguration table = new JdbcTableDestinationConfiguration("patient");
		ConnectorResourceConfiguration configured = new ConnectorResourceConfiguration();
		ConnectorResource resource;

		configured.setName("patient");
		resource = ConnectorConfigurationResolver.resolveResource(configured, null, EtlSide.DST,
				new JdbcConnectorEndpoint(new DBConnectionInfo()));
		ConnectorRecordWriter<GenericDatabaseObject> writer = ConnectorRecordWriterFactory.create(resource, table,
				this.connectionMarker());

		assertDoesNotThrow(
				() -> writer.write(new ConnectorWriteRequest<>(ConnectorWriteMode.INSERT, Collections.emptyList())));
	}

	private JdbcTableResource resource(EtlSide direction, String name) {
		return new JdbcTableResource(new GenericTableConfiguration(name), direction, new DBConnectionInfo());
	}

	private OpenConnection connectionMarker() {
		return OpenConnectionTestFactory.create(new GenericTableConfiguration("connection_owner"));
	}
}
