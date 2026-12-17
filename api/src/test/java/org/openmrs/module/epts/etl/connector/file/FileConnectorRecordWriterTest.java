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

	@Test
	void shouldWriteOneInsertStatementPerRecordToASqlResource() throws Exception {
		ConnectorRecordWriter<GenericDatabaseObject> writer = ConnectorRecordWriterFactory
				.create(this.resource("dump/person.sql"), null);
		GenericDatabaseObject first = this.record(17, "O'Neil", Boolean.TRUE);
		GenericDatabaseObject second = this.record(18, null, Boolean.FALSE);

		writer.write(new ConnectorWriteRequest<>(ConnectorWriteMode.INSERT, Arrays.asList(first, second)));

		assertEquals(
				Arrays.asList("INSERT INTO person (person_id, name, voided) VALUES (17, 'O''Neil', 1);",
						"INSERT INTO person (person_id, name, voided) VALUES (18, NULL, 0);"),
				Files.readAllLines(this.directory.resolve("dump/person.sql")));
	}

	@Test
	void shouldUseTheTableNamePropertyAndTheSqlFormatPropertyOfTheResource() throws Exception {
		ConnectorResourceConfiguration configuration = new ConnectorResourceConfiguration();
		java.util.Map<String, Object> properties = new java.util.HashMap<>();
		ConnectorRecordWriter<GenericDatabaseObject> writer;

		properties.put("format", "sql");
		properties.put("tableName", "openmrs.person");
		configuration.setName("export.txt");
		configuration.setProperties(properties);
		writer = ConnectorRecordWriterFactory.create(this.resource(configuration), null);

		writer.write(new ConnectorWriteRequest<>(ConnectorWriteMode.INSERT,
				Collections.singletonList(this.record(1, "Ana", null))));

		assertEquals(
				Collections
						.singletonList("INSERT INTO openmrs.person (person_id, name, voided) VALUES (1, 'Ana', NULL);"),
				Files.readAllLines(this.directory.resolve("export.txt")));
	}

	@Test
	void shouldWriteCsvRowsWithASingleHeaderToACsvResource() throws Exception {
		ConnectorRecordWriter<GenericDatabaseObject> writer = ConnectorRecordWriterFactory
				.create(this.resource("out/person.csv"), null);

		writer.write(new ConnectorWriteRequest<>(ConnectorWriteMode.INSERT,
				Collections.singletonList(this.record(17, "O'Neil, Ana", Boolean.TRUE))));
		writer.write(new ConnectorWriteRequest<>(ConnectorWriteMode.INSERT,
				Collections.singletonList(this.record(18, null, Boolean.FALSE))));

		assertEquals(Arrays.asList("person_id,name,voided", "17,\"O'Neil, Ana\",true", "18,,false"),
				Files.readAllLines(this.directory.resolve("out/person.csv")));
	}

	@Test
	void shouldQuoteCsvValuesHoldingSpecialCharacters() {
		assertEquals("plain", FileConnectorRecordWriter.csvValue("plain", ",", '"', '\\'));
		assertEquals("\"a,b\"", FileConnectorRecordWriter.csvValue("a,b", ",", '"', '\\'));
		assertEquals("\"say \"\"hi\"\"\"", FileConnectorRecordWriter.csvValue("say \"hi\"", ",", '"', '\\'));
		assertEquals("2026-12-11", FileConnectorRecordWriter.csvValue(java.sql.Date.valueOf("2026-12-11"), ",", '"', null));
		assertEquals("a;b", FileConnectorRecordWriter.csvValue("a;b", ",", '"', null));
	}

	@Test
	void shouldFormatDatesAndBinaryValuesAsSqlLiterals() {
		assertEquals("'2026-12-11'", FileConnectorRecordWriter.sqlLiteral(java.sql.Date.valueOf("2026-12-11")));
		assertEquals("'2026-12-11 10:15:30'",
				FileConnectorRecordWriter.sqlLiteral(java.sql.Timestamp.valueOf("2026-12-11 10:15:30")));
		assertEquals("X'0AFF'", FileConnectorRecordWriter.sqlLiteral(new byte[] { 10, -1 }));
		assertEquals("'a\\\\b'", FileConnectorRecordWriter.sqlLiteral("a\\b"));
	}

	private GenericDatabaseObject record(Object id, Object name, Object voided) {
		GenericDatabaseObject record = new GenericDatabaseObject();

		record.setFields(
				Arrays.asList(this.field("person_id", id), this.field("name", name), this.field("voided", voided)));
		return record;
	}

	private Field field(String name, Object value) {
		Field field = new Field();

		field.setName(name);
		field.setValue(value);
		return field;
	}

	private ConnectorResource resource(ConnectorResourceConfiguration resourceConfiguration) {
		ConnectorEndpointConfiguration endpointConfiguration = new ConnectorEndpointConfiguration();

		endpointConfiguration.setType(ConnectorType.FILE);
		endpointConfiguration.setUri(this.directory.toString());
		return ConnectorConfigurationResolver.resolveResource(resourceConfiguration, null, EtlSide.DST,
				ConnectorConfigurationResolver.resolveEndpoint(endpointConfiguration));
	}

	private ConnectorResource resource(String name) {
		ConnectorEndpointConfiguration endpointConfiguration = new ConnectorEndpointConfiguration();
		ConnectorResourceConfiguration resourceConfiguration;

		endpointConfiguration.setType(ConnectorType.FILE);
		endpointConfiguration.setUri(this.directory.toString());
		resourceConfiguration = new ConnectorResourceConfiguration();
		resourceConfiguration.setName(name);
		return ConnectorConfigurationResolver.resolveResource(resourceConfiguration, null, EtlSide.DST,
				ConnectorConfigurationResolver.resolveEndpoint(endpointConfiguration));
	}
}
