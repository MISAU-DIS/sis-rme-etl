package org.openmrs.module.epts.etl.conf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.ObjectMapperProvider;

class DynamicSourceConfigurationTest {

	@TempDir
	Path directory;

	@Test
	void shouldReadDynamicSourceThroughFileConnector() throws Exception {
		EtlConfiguration configuration;
		List<EtlDatabaseObject> records;

		Files.writeString(this.directory.resolve("sites.csv"),
				"site_code,db_name\n" + "polana,openmrs_polana\n" + "mavalane,openmrs_mavalane\n",
				StandardCharsets.UTF_8);

		configuration = this.read(this.dynamicConfiguration("\"connector\":\"sites\","
				+ "\"resource\":{\"name\":\"sites.csv\"}," + "\"csvDataSource\":{\"name\":\"sites\",\"hasHeader\":true,"
				+ "\"fields\":[{\"name\":\"site_code\"},{\"name\":\"db_name\"}]}"));

		records = configuration.getDynamicSrcConf().loadRecords(configuration, "The dynamicSrcConf", configuration);

		assertEquals(2, records.size());
		assertEquals("polana", records.get(0).getFieldValue("site_code"));
		assertEquals("openmrs_mavalane", records.get(1).getFieldValue("db_name"));
		assertEquals("jdbc:mysql://localhost/openmrs_polana",
				EtlConfiguration.replaceDynamicPlaceholders("jdbc:mysql://localhost/@db_name", records.get(0)));
		assertEquals("select * from t where x = @unknown",
				EtlConfiguration.replaceDynamicPlaceholders("select * from t where x = @unknown", records.get(0)));
	}

	@Test
	void shouldRequireAnExplicitConnector() throws Exception {
		EtlConfiguration configuration;
		Exception error;

		configuration = this.read(this.dynamicConfiguration("\"tableDataSource\":{\"tableName\":\"src_database\"}"));

		error = assertThrows(Exception.class, () -> configuration.getDynamicSrcConf().loadRecords(configuration,
				"The dynamicSrcConf", configuration));

		assertTrue(error.getMessage().contains("must name the connector"), error.getMessage());
	}

	@Test
	void shouldRejectTheLegacyFormat() {
		Exception error;

		error = assertThrows(Exception.class,
				() -> this.read(this.dynamicConfiguration("\"tableName\":\"src_database\"")));

		assertTrue(error.getMessage().contains("no longer accepts 'tableName'"), error.getMessage());
	}

	@Test
	void shouldRejectTheRemovedMainConnInfo() {
		Exception error;

		error = assertThrows(Exception.class, () -> this.read("{\"mainConnInfo\":{\"connectionURI\":\"jdbc:x\"}}"));

		assertTrue(error.getMessage().contains("mainConnInfo"), error.getMessage());
	}

	private String dynamicConfiguration(String dynamicSource) {
		return "{\"connectors\":[{\"id\":\"state-db\",\"uri\":\"jdbc:mysql://localhost/@db_name\"},"
				+ "{\"id\":\"sites\",\"type\":\"FILE\",\"uri\":\"" + this.directory.toString().replace("\\", "\\\\")
				+ "\"}]," + "\"defaultSourceConnector\":\"state-db\"," + "\"dynamicSrcConf\":{" + dynamicSource + "},"
				+ "\"etlItemConfiguration\":[]}";
	}

	private EtlConfiguration read(String json) throws Exception {
		return new ObjectMapperProvider().getContext(EtlConfiguration.class).readValue(json, EtlConfiguration.class);
	}
}
