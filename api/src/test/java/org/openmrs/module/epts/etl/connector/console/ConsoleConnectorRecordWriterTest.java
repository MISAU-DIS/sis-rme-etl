package org.openmrs.module.epts.etl.connector.console;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.capability.ConnectorCapability;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordWriter;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorRecordWriterFactory;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorWriteMode;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorWriteRequest;
import org.openmrs.module.epts.etl.connector.conf.ConnectorConfigurationResolver;
import org.openmrs.module.epts.etl.connector.conf.ConnectorEndpointConfiguration;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.pojo.generic.GenericDatabaseObject;

class ConsoleConnectorRecordWriterTest {

	@Test
	void shouldBeCreatedForAConsoleConnectorWithoutUri() {
		ConnectorResource resource = this.resource("person");
		ConnectorRecordWriter<GenericDatabaseObject> writer = ConnectorRecordWriterFactory.create(resource, null);

		assertTrue(writer instanceof ConsoleConnectorRecordWriter);
		assertTrue(resource.getEndpoint().supports(ConnectorCapability.WRITE));
		assertTrue(!resource.getEndpoint().supports(ConnectorCapability.READ));
	}

	@Test
	void shouldPrintOneTablePerBatch() throws Exception {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		ConsoleConnectorRecordWriter<GenericDatabaseObject> writer;
		String[] lines;

		writer = new ConsoleConnectorRecordWriter<>(this.resource("person"),
				new PrintStream(bytes, true, StandardCharsets.UTF_8.name()));

		writer.write(new ConnectorWriteRequest<>(ConnectorWriteMode.INSERT,
				Arrays.asList(this.record(1, "Ana"), this.record(2, null))));

		lines = bytes.toString(StandardCharsets.UTF_8.name()).split("\\R");

		assertEquals("person", lines[1]);
		assertEquals("person_id\tname", lines[3]);
		assertEquals("1\tAna", lines[4]);
		assertEquals("2\tNULL", lines[5]);
		assertTrue(lines[0].matches("#+"));
		assertEquals(lines[0], lines[6]);
	}

	@Test
	void shouldPrintNothingForAnEmptyBatchAndRejectMutations() throws Exception {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		ConsoleConnectorRecordWriter<GenericDatabaseObject> writer = new ConsoleConnectorRecordWriter<>(
				this.resource("person"), new PrintStream(bytes, true, StandardCharsets.UTF_8.name()));

		writer.write(new ConnectorWriteRequest<>(ConnectorWriteMode.INSERT, Collections.emptyList()));

		assertEquals(0, bytes.size());
		assertThrows(UnsupportedOperationException.class,
				() -> writer.write(new ConnectorWriteRequest<>(ConnectorWriteMode.UPDATE, Collections.emptyList())));
	}

	private GenericDatabaseObject record(Object id, Object name) {
		GenericDatabaseObject record = new GenericDatabaseObject();
		Field idField = new Field();
		Field nameField = new Field();

		idField.setName("person_id");
		idField.setValue(id);
		nameField.setName("name");
		nameField.setValue(name);
		record.setFields(Arrays.asList(idField, nameField));
		return record;
	}

	private ConnectorResource resource(String name) {
		ConnectorEndpointConfiguration endpointConfiguration = new ConnectorEndpointConfiguration();
		ConnectorResourceConfiguration resourceConfiguration = new ConnectorResourceConfiguration();

		endpointConfiguration.setId("console");
		endpointConfiguration.setType(ConnectorType.CONSOLE);
		resourceConfiguration.setName(name);
		return ConnectorConfigurationResolver.resolveResource(resourceConfiguration, null, EtlSide.DST,
				ConnectorConfigurationResolver.resolveEndpoint(endpointConfiguration));
	}
}
