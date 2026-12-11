package org.openmrs.module.epts.etl.connector.file;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordWriter;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorRecordWriterFactory;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorWriteMode;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorWriteRequest;
import org.openmrs.module.epts.etl.connector.conf.ConnectorConfigurationResolver;
import org.openmrs.module.epts.etl.connector.conf.ConnectorEndpointConfiguration;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.pojo.generic.GenericDatabaseObject;

class FileConnectorRecordWriterTest {

	@TempDir
	Path directory;

	@Test
	void shouldCreateJsonLinesDestinationWithoutJdbcConnection() throws Exception {
		ConnectorResource resource = this.resource("patients.jsonl");
		ConnectorRecordWriter<GenericDatabaseObject> writer = ConnectorRecordWriterFactory.create(resource, null);
		Path output;

		writer.write(new ConnectorWriteRequest<>(ConnectorWriteMode.INSERT, Collections.emptyList()));

		output = this.directory.resolve("patients.jsonl");
		assertTrue(Files.exists(output));
		assertEquals(0L, Files.size(output));
		assertEquals(output.toAbsolutePath(), writer.unwrap(Path.class));
	}

	@Test
	void shouldWriteOneCompactJsonDocumentPerRecord() throws Exception {
		ConnectorRecordWriter<GenericDatabaseObject> writer = ConnectorRecordWriterFactory
				.create(this.resource("records.jsonl"), null);
		GenericDatabaseObject record = new GenericDatabaseObject();
		Field id = new Field();
		Field name;

		id.setName("patient_id");
		id.setValue(17);
		name = new Field();
		name.setName("name");
		name.setValue("Ana");
		record.setFields(Arrays.asList(id, name));

		writer.write(new ConnectorWriteRequest<>(ConnectorWriteMode.INSERT, Collections.singletonList(record)));

		assertEquals(Collections.singletonList("{\"patient_id\":17,\"name\":\"Ana\"}"),
				Files.readAllLines(this.directory.resolve("records.jsonl")));
	}

	@Test
	void shouldRejectUnsupportedMutationAndPathTraversal() {
		ConnectorRecordWriter<GenericDatabaseObject> writer = ConnectorRecordWriterFactory
				.create(this.resource("patients.jsonl"), null);

		assertThrows(UnsupportedOperationException.class,
				() -> writer.write(new ConnectorWriteRequest<>(ConnectorWriteMode.UPDATE, Collections.emptyList())));
		assertThrows(IllegalArgumentException.class,
				() -> ConnectorRecordWriterFactory.create(this.resource("../outside.jsonl"), null));
	}

	private ConnectorResource resource(String name) {
		ConnectorEndpointConfiguration endpointConfiguration = new ConnectorEndpointConfiguration();
		ConnectorResourceConfiguration resourceConfiguration;

		endpointConfiguration.setType(ConnectorType.FILE);
		endpointConfiguration.setUri(this.directory.toString());
		resourceConfiguration = new ConnectorResourceConfiguration();
		resourceConfiguration.setName(name);
		return ConnectorConfigurationResolver.resolveResource(resourceConfiguration, null, EtlSide.DST,
				ConnectorConfigurationResolver.resolveEndpoint(endpointConfiguration, null));
	}
}
