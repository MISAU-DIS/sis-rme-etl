package org.openmrs.module.epts.etl.conf;

import java.nio.file.Path;
import java.sql.Connection;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openmrs.module.epts.etl.conf.datasource.CsvPrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.JsonPrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.JsonDataSource;
import org.openmrs.module.epts.etl.conf.datasource.JsonMainOutputDataSource;
import org.openmrs.module.epts.etl.conf.datasource.PrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.EtlSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.SourceResourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.TransformableDataSource;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataConfiguration;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.pojo.generic.EtlObjectConfiguration;
import org.openmrs.module.epts.etl.model.pojo.generic.GenericDatabaseObject;
import org.openmrs.module.epts.etl.model.pojo.test_file.AddressVO;
import org.openmrs.module.epts.etl.model.pojo.test_file.PatientVO;
import org.openmrs.module.epts.etl.utilities.ObjectMapperProvider;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;

class SourceConfigurationTest {

	@Test
	void shouldRejectFormerPrimarySourcePropertyNames() {
		assertThrows(UnrecognizedPropertyException.class,
				() -> this.read("{\"jdbcTable\":{\"tableName\":\"patient\"}}"));
		assertThrows(UnrecognizedPropertyException.class,
				() -> this.read("{\"json\":{\"fields\":[{\"name\":\"uuid\"}]}}"));
		assertThrows(UnrecognizedPropertyException.class,
				() -> this.read("{\"csv\":{\"fields\":[{\"name\":\"uuid\"}]}}"));
	}

	@Test
	void shouldInferJdbcTableAsTheUniquePrimarySource() throws Exception {
		EtlSourceConfiguration source = this
				.read("{" + "\"connector\":\"source-db\"," + "\"tableDataSource\":{\"tableName\":\"patient\"}" + "}");

		source.initialize(new EtlItemConfiguration());

		assertTrue(source
				.getPrimaryDataSource() instanceof org.openmrs.module.epts.etl.conf.datasource.JdbcTablePrimaryDataSourceConfiguration);
		assertSame(source, source.getPrimaryDataSource().getParentSource());
		assertEquals("source-db", source.getConnector());
		assertEquals("patient", source.getPrimaryDataSource().getResourceName());
		assertEquals("patient", source.getTableDataSource().getTableName());
	}

	@Test
	void shouldInferJsonAndCsvWithoutDependingOnConnectorType() throws Exception {
		EtlSourceConfiguration json = this.read("{" + "\"connector\":\"patient-api\","
				+ "\"resource\":{\"name\":\"patients.json\",\"recordPath\":\"/results\",\"layout\":\"ARRAY\"},"
				+ "\"jsonDataSource\":{\"name\":\"patients\"," + "\"fields\":[{\"name\":\"uuid\"}]}}");
		EtlSourceConfiguration csv = this
				.read("{" + "\"connector\":\"input-files\"," + "\"resource\":{\"name\":\"patients.csv\"},"
						+ "\"csvDataSource\":{\"name\":\"patients\",\"delimiter\":\";\",\"hasHeader\":true,"
						+ "\"fields\":[{\"name\":\"uuid\"}]}}");

		json.initialize(new EtlItemConfiguration());
		csv.initialize(new EtlItemConfiguration());

		assertTrue(json.getPrimaryDataSource() instanceof JsonPrimaryDataSourceConfiguration);
		assertTrue(json.getPrimaryDataSource() instanceof EtlObjectConfiguration);
		assertEquals("/results", json.getResource().getRecordPath());
		json.fullLoad();
		assertTrue(json.isFullLoaded());
		assertTrue(json.getPrimaryDataSource().isFullLoaded());
		assertEquals(GenericDatabaseObject.class, json.getPrimaryDataSource().getEtlRecordClass());
		assertSame(json.getPrimaryDataSource(), json.getPrimaryDataSource().getLoadHealper().getTableConf());
		assertTrue(csv.getPrimaryDataSource() instanceof CsvPrimaryDataSourceConfiguration);
		assertTrue(csv.getPrimaryDataSource() instanceof EtlObjectConfiguration);
		assertEquals(";", csv.getCsvDataSource().getDelimiter());
	}

	@Test
	void shouldConfigureAliasOnEveryPrimaryDataSourceVariant() throws Exception {
		EtlSourceConfiguration jdbc = this
				.read("{\"tableDataSource\":{\"tableName\":\"patient\"," + "\"alias\":\"jdbc_patient\"}}");
		EtlSourceConfiguration json = this.read("{\"resource\":{\"name\":\"patients.json\"},"
				+ "\"jsonDataSource\":{\"name\":\"patient\",\"alias\":\"json_patient\","
				+ "\"fields\":[{\"name\":\"uuid\"}]}}");
		EtlSourceConfiguration csv = this.read("{\"resource\":{\"name\":\"patients.csv\"},"
				+ "\"csvDataSource\":{\"name\":\"patient\",\"alias\":\"csv_patient\","
				+ "\"fields\":[{\"name\":\"uuid\"}]}}");

		jdbc.initialize(new EtlItemConfiguration());
		json.initialize(new EtlItemConfiguration());
		csv.initialize(new EtlItemConfiguration());

		assertEquals("jdbc_patient", jdbc.getPrimaryDataSource().getAlias());
		assertEquals("json_patient", json.getPrimaryDataSource().getAlias());
		assertEquals("csv_patient", csv.getPrimaryDataSource().getAlias());
	}

	@Test
	void shouldRejectMissingOrAmbiguousPrimarySource() throws Exception {
		EtlSourceConfiguration missing = this.read("{\"connector\":\"source\"}");
		EtlSourceConfiguration ambiguous = this.read("{" + "\"connector\":\"source\","
				+ "\"jsonDataSource\":{\"name\":\"records.json\"}," + "\"csvDataSource\":{\"name\":\"records.csv\"}}");

		EtlConfException missingError = assertThrows(EtlConfException.class,
				() -> missing.initialize(new EtlItemConfiguration()));
		EtlConfException ambiguousError = assertThrows(EtlConfException.class,
				() -> ambiguous.initialize(new EtlItemConfiguration()));

		assertTrue(missingError.getMessage().contains("exactly one"));
		assertTrue(ambiguousError.getMessage().contains("[jsonDataSource, csvDataSource]"));
	}

	@Test
	void shouldRequireFieldsOwnedByJsonAndCsv() throws Exception {
		EtlSourceConfiguration json = this.read("{" + "\"connector\":\"api\",\"resource\":{\"name\":\"patients.json\"},"
				+ "\"jsonDataSource\":{\"name\":\"patients\"}}");
		EtlSourceConfiguration csv = this.read("{" + "\"connector\":\"files\",\"resource\":{\"name\":\"patients.csv\"},"
				+ "\"csvDataSource\":{\"name\":\"patients\"}}");

		EtlConfException jsonError = assertThrows(EtlConfException.class,
				() -> json.initialize(new EtlItemConfiguration()));
		EtlConfException csvError = assertThrows(EtlConfException.class,
				() -> csv.initialize(new EtlItemConfiguration()));

		assertTrue(jsonError.getMessage().contains("source.jsonDataSource.fields"));
		assertTrue(csvError.getMessage().contains("source.csvDataSource.fields"));
	}

	@Test
	void shouldAcceptSourceResourceAndRejectNestedPrimaryResource() throws Exception {
		EtlSourceConfiguration configured = this
				.read("{" + "\"resource\":{\"connector\":\"source-db\",\"name\":\"patient\"},"
						+ "\"tableDataSource\":{\"tableName\":\"patient\"}}");
		EtlConfException error;

		configured.initialize(new EtlItemConfiguration());
		assertEquals("patient", configured.getResource().getName());

		EtlSourceConfiguration source = this
				.read("{" + "\"connector\":\"source-db\"," + "\"tableDataSource\":{\"tableName\":\"patient\","
						+ "\"resource\":{\"connector\":\"other-db\",\"name\":\"patient\"}}}");

		error = assertThrows(EtlConfException.class, () -> source.initialize(new EtlItemConfiguration()));

		assertTrue(error.getMessage().contains("source.tableDataSource.resource is not allowed"));
	}

	@Test
	void shouldKeepAdditionalSourceFamiliesDirectlyOnSource() throws Exception {
		EtlSourceConfiguration source = this
				.read("{" + "\"connector\":\"source-db\"," + "\"tableDataSource\":{\"tableName\":\"patient\"},"
						+ "\"extraTableDataSource\":[{\"tableName\":\"person\"}],"
						+ "\"extraQueryDataSource\":[{\"name\":\"visits\",\"query\":\"select 1\"}],"
						+ "\"extraObjectDataSource\":[{\"name\":\"calculatedValues\"}],"
						+ "\"extraJsonDataSource\":[{\"name\":\"demographics\",\"payload\":\"{}\"}]}");

		source.initialize(new EtlItemConfiguration());

		assertEquals("person", source.getExtraTableDataSource().get(0).getTableName());
		assertEquals("visits", source.getExtraQueryDataSource().get(0).getName());
		assertEquals("calculatedValues", source.getExtraObjectDataSource().get(0).getName());
		assertEquals("demographics", source.getExtraJsonDataSource().get(0).getName());
	}

	@Test
	void shouldAllowConnectorNeutralAdditionalSourcesWithJsonPrimary() throws Exception {
		EtlSourceConfiguration source = new EtlSourceConfiguration();
		SourceResourceConfiguration resource;
		JsonPrimaryDataSourceConfiguration primary;
		TrackingTransformableDataSource transformable;
		TrackingJsonDataSource json;
		JsonMainOutputDataSource output;

		source.setConnector("patient-api");
		resource = new SourceResourceConfiguration();
		resource.setName("patients.json");
		source.setResource(resource);
		primary = new JsonPrimaryDataSourceConfiguration();
		primary.setName("/patients");
		primary.setFields(Collections.singletonList(Field.fastCreateWithType("uuid", "java.lang.String")));
		source.setJsonDataSource(primary);

		transformable = new TrackingTransformableDataSource();
		json = new TrackingJsonDataSource();
		output = new TrackingJsonOutputDataSource();
		json.setOutputDataSource(output);
		source.setExtraObjectDataSource(Collections.singletonList(transformable));
		source.setExtraJsonDataSource(Collections.singletonList(json));

		source.initialize(new EtlItemConfiguration());
		source.fullLoad();

		assertSame(primary, transformable.getRelatedPrimaryDataSource());
		assertSame(primary, json.getRelatedPrimaryDataSource());
		assertSame(primary, output.getRelatedPrimaryDataSource());
		assertTrue(transformable.loaded);
		assertTrue(json.loaded);
	}

	@Test
	void shouldInitializeExtraJsonRecordDataSources() throws Exception {
		EtlSourceConfiguration source = this.read(
				"{" + "\"connector\":\"input-files\"," + "\"resource\":{\"name\":\"persons.json\",\"layout\":\"ARRAY\","
						+ "\"recordPath\":\"/person_data\"}," + "\"jsonDataSource\":{\"name\":\"person\","
						+ "\"fields\":[{\"name\":\"id\",\"dataType\":\"java.lang.Integer\"}]},"
						+ "\"extraJsonRecordDataSource\":[{\"name\":\"address\",\"path\":\"/address\","
						+ "\"cardinality\":\"ONE\",\"fields\":[{\"name\":\"uuid\"}]}]}");

		source.initialize(new EtlItemConfiguration());
		source.fullLoad();

		assertEquals(1, source.getExtraJsonRecordDataSource().size());
		assertSame(source.getPrimaryDataSource(),
				source.getExtraJsonRecordDataSource().get(0).getRelatedPrimaryDataSource());
		assertTrue(source.getExtraJsonRecordDataSource().get(0).isFullLoaded());
		assertTrue(source.getAvailableAdditionalDataSources().contains(source.getExtraJsonRecordDataSource().get(0)));
	}

	@Test
	void shouldResolvePrecompiledClassesForFileRecordSources(@TempDir Path temporaryDirectory) throws Exception {
		EtlConfiguration etl = new EtlConfiguration();
		EtlItemConfiguration item;
		EtlSourceConfiguration source;

		etl.setEtlRootDirectory(temporaryDirectory.toString());
		etl.getDataModel().setDatabaseObjectInstantiationMode(DatabaseObjectInstantiationMode.PRECOMPILED_POJO);
		etl.getDataModel().setSrcPojoPackageName("test_file");
		etl.getDataModel().init(etl);

		item = new EtlItemConfiguration();
		item.setRelatedEtlConf(etl);
		source = this.read("{" + "\"connector\":\"input-files\"," + "\"resource\":{\"name\":\"persons.json\"},"
				+ "\"jsonDataSource\":{\"name\":\"patient\",\"fields\":[{\"name\":\"id\"}]},"
				+ "\"extraJsonRecordDataSource\":[{\"name\":\"address\",\"path\":\"/address\","
				+ "\"fields\":[{\"name\":\"id\"}]}]}");

		source.initialize(item);
		source.fullLoad();

		assertSame(PatientVO.class, source.getPrimaryDataSource().getEtlRecordClass());
		assertSame(AddressVO.class, source.getExtraJsonRecordDataSource().get(0).getEtlRecordClass());
	}

	private EtlSourceConfiguration read(String json) throws Exception {
		return new ObjectMapperProvider().getContext(EtlSourceConfiguration.class).readValue(json,
				EtlSourceConfiguration.class);
	}

	private static class TrackingTransformableDataSource extends TransformableDataSource {
		private boolean loaded;

		@Override
		public void init(EtlDataConfiguration parent, EtlDatabaseObject schema, Connection src, Connection dst) {
			super.setRelatedPrimaryDataSource((PrimaryDataSourceConfiguration) parent);
		}

		@Override
		public synchronized void fullLoad(Connection connection) {
			this.loaded = true;
		}
	}

	private static class TrackingJsonDataSource extends JsonDataSource {
		private boolean loaded;

		@Override
		public void init(EtlDataConfiguration parent, EtlDatabaseObject schema, Connection src, Connection dst)
				throws DBException {
			super.setRelatedPrimaryDataSource((PrimaryDataSourceConfiguration) parent);
			super.getOutputDataSource().init(parent, schema, src, dst);
		}

		@Override
		public void fullLoad(Connection connection) {
			this.loaded = true;
		}
	}

	private static class TrackingJsonOutputDataSource extends JsonMainOutputDataSource {
		@Override
		public void init(EtlDataConfiguration parent, EtlDatabaseObject schema, Connection src, Connection dst) {
			super.setParentConf(parent);
		}
	}
}
