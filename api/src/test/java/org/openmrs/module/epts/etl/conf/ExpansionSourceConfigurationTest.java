package org.openmrs.module.epts.etl.conf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openmrs.module.epts.etl.conf.datasource.EtlSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.ExpansionSourceConfiguration;
import org.openmrs.module.epts.etl.connector.ConnectorReadRequest;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader;
import org.openmrs.module.epts.etl.connector.capability.reader.ConnectorRecordReaderFactory;
import org.openmrs.module.epts.etl.etl.model.EtlDatabaseObjectSearchParams;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.ObjectMapperProvider;

class ExpansionSourceConfigurationTest {

	@TempDir
	Path directory;

	@Test
	void shouldExpandCsvSourceRecordsWithCsvExpansionUsingJoinFields() throws Exception {
		EtlItemConfiguration item;
		ExpansionSourceConfiguration expansion;
		List<EtlDatabaseObject> patients;
		List<EtlDatabaseObject> first;
		List<EtlDatabaseObject> second;
		List<EtlDatabaseObject> third;

		this.writeFiles();

		item = this.prepareItem("\"expansion\":{\"resource\":{\"name\":\"visits.csv\"},"
				+ "\"csvDataSource\":{\"name\":\"visit\",\"hasHeader\":true,"
				+ "\"fields\":[{\"name\":\"patient_code\"},{\"name\":\"visit_date\"}]},"
				+ "\"joinFields\":[{\"srcField\":\"patient_code\",\"dstField\":\"code\"}]}");

		expansion = item.getSource().getExpansion();
		patients = this.readPrimary(item);

		first = expansion.expand(patients.get(0), new ArrayList<>(), null);
		second = expansion.expand(patients.get(1), new ArrayList<>(), null);
		third = expansion.expand(patients.get(2), new ArrayList<>(), null);

		assertEquals(3, patients.size());
		assertEquals(2, first.size());
		assertEquals("2026-01-10", first.get(0).getFieldValue("visit_date"));
		assertEquals("2026-02-10", first.get(1).getFieldValue("visit_date"));
		assertEquals(1, second.size());
		assertEquals("2026-03-01", second.get(0).getFieldValue("visit_date"));
		assertEquals(0, third.size());
		assertEquals("sites", expansion.getConnector());
	}

	@Test
	void shouldReturnAllExpansionRecordsWhenThereIsNoJoinField() throws Exception {
		EtlItemConfiguration item;
		List<EtlDatabaseObject> patients;

		this.writeFiles();

		item = this.prepareItem("\"expansion\":{\"resource\":{\"name\":\"visits.csv\"},"
				+ "\"csvDataSource\":{\"name\":\"visit\",\"hasHeader\":true,"
				+ "\"fields\":[{\"name\":\"patient_code\"},{\"name\":\"visit_date\"}]}}");

		patients = this.readPrimary(item);

		assertEquals(3, item.getSource().getExpansion().expand(patients.get(2), new ArrayList<>(), null).size());
	}

	@Test
	void shouldApplyStaticValuesOnBothSides() throws Exception {
		EtlItemConfiguration item;
		ExpansionSourceConfiguration expansion;
		List<EtlDatabaseObject> patients;

		this.writeFiles();

		item = this.prepareItem("\"expansion\":{\"resource\":{\"name\":\"visits.csv\"},"
				+ "\"csvDataSource\":{\"name\":\"visit\",\"hasHeader\":true,"
				+ "\"fields\":[{\"name\":\"patient_code\"},{\"name\":\"visit_date\"}]},"
				+ "\"joinFields\":[{\"srcField\":\"patient_code\",\"dstField\":\"code\"},"
				+ "{\"srcField\":\"visit_date\",\"srcValue\":\"2026-02-10\"},"
				+ "{\"dstField\":\"name\",\"dstValue\":\"Ana\"}]}");

		expansion = item.getSource().getExpansion();
		patients = this.readPrimary(item);

		assertEquals(1, expansion.expand(patients.get(0), new ArrayList<>(), null).size());
		assertEquals("2026-02-10",
				expansion.expand(patients.get(0), new ArrayList<>(), null).get(0).getFieldValue("visit_date"));
		assertEquals(0, expansion.expand(patients.get(1), new ArrayList<>(), null).size());
	}

	@Test
	void shouldRejectAnIncompleteJoinField() throws Exception {
		Exception error;

		this.writeFiles();

		error = assertThrows(Exception.class,
				() -> this.prepareItem("\"expansion\":{\"resource\":{\"name\":\"visits.csv\"},"
						+ "\"csvDataSource\":{\"name\":\"visit\",\"hasHeader\":true,"
						+ "\"fields\":[{\"name\":\"patient_code\"}]},"
						+ "\"joinFields\":[{\"srcField\":\"patient_code\"}]}"));

		assertTrue(error.getMessage().contains("invalid join field"), error.getMessage());
	}

	@Test
	void shouldRejectExtraDataSourcesInsideTheExpansion() throws Exception {
		Exception error;

		this.writeFiles();

		error = assertThrows(Exception.class,
				() -> this.prepareItem("\"expansion\":{\"resource\":{\"name\":\"visits.csv\"},"
						+ "\"csvDataSource\":{\"name\":\"visit\",\"hasHeader\":true,"
						+ "\"fields\":[{\"name\":\"patient_code\"}]},"
						+ "\"extraQueryDataSource\":[{\"name\":\"q\",\"query\":\"select 1\"}]}"));

		assertTrue(error.getMessage().contains("does not support extra data sources"), error.getMessage());
	}

	@Test
	void shouldNoLongerAcceptExpansionInsideTableDataSource() {
		Exception error;

		error = assertThrows(Exception.class, () -> this.read(this.configuration(
				"\"tableDataSource\":{\"tableName\":\"person\",\"expansionQueryDataSource\":{\"query\":\"select 1\"}}")));

		assertTrue(error.getMessage().contains("expansionQueryDataSource"), error.getMessage());
	}

	private void writeFiles() throws Exception {
		Files.writeString(this.directory.resolve("patients.csv"), "code,name\nP1,Ana\nP2,Rui\nP3,Eva\n",
				StandardCharsets.UTF_8);
		Files.writeString(this.directory.resolve("visits.csv"),
				"patient_code,visit_date\nP1,2026-01-10\nP2,2026-03-01\nP1,2026-02-10\n", StandardCharsets.UTF_8);
	}

	private EtlItemConfiguration prepareItem(String expansion) throws Exception {
		EtlConfiguration configuration;
		EtlItemConfiguration item;
		EtlSourceConfiguration source;

		configuration = this.read(this.configuration("\"connector\":\"sites\",\"resource\":{\"name\":\"patients.csv\"},"
				+ "\"csvDataSource\":{\"name\":\"patient\",\"hasHeader\":true,"
				+ "\"fields\":[{\"name\":\"code\"},{\"name\":\"name\"}]}," + expansion));

		configuration.getDataModel().init(configuration);

		item = configuration.getEtlItemConfiguration().get(0);
		item.setRelatedEtlConfig(configuration);
		item.setConfigCode("patient");

		item.prepareAsDynamicSourceReader();

		source = item.getSource();
		source.fullLoad();

		return item;
	}

	private List<EtlDatabaseObject> readPrimary(EtlItemConfiguration item) throws Exception {
		ConnectorResource resource;
		ConnectorRecordReader<EtlDatabaseObject> reader;

		resource = item.getSource().getResolvedResource();
		reader = ConnectorRecordReaderFactory.create(resource,
				new EtlDatabaseObjectSearchParams(item.getSource().getPrimaryDataSource(), null), null);

		return reader.read(new ConnectorReadRequest<>(null, null, null, false));
	}

	private String configuration(String source) {
		return "{\"connectors\":[{\"id\":\"state-db\",\"uri\":\"jdbc:mysql://localhost/state\"},"
				+ "{\"id\":\"sites\",\"type\":\"FILE\",\"uri\":\"" + this.directory.toString().replace("\\", "\\\\")
				+ "\"}]," + "\"defaultSourceConnector\":\"state-db\","
				+ "\"etlItemConfiguration\":[{\"source\":{" + source + "}}]}";
	}

	private EtlConfiguration read(String json) throws Exception {
		return new ObjectMapperProvider().getContext(EtlConfiguration.class).readValue(json, EtlConfiguration.class);
	}
}
