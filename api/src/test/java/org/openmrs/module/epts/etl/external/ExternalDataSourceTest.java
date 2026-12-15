package org.openmrs.module.epts.etl.external;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.lang.reflect.Proxy;
import java.sql.ResultSetMetaData;
import java.sql.Types;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;
import org.openmrs.module.epts.etl.conf.external.ExternalDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.external.ExternalDataSourceLocalKeys;
import org.openmrs.module.epts.etl.conf.external.ExternalDataSourceMaterialization;
import org.openmrs.module.epts.etl.conf.types.ExternalDataSourceRefreshStrategy;
import org.openmrs.module.epts.etl.conf.types.ExternalDataSourceStructure;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;

import com.fasterxml.jackson.databind.ObjectMapper;

public class ExternalDataSourceTest {

	@Test
	public void validQueryDataSourceHasNoIssues() {
		ExternalDataSourceConfiguration ds = queryDs("dst_drug", "sesp_sisrme_drug");

		assertTrue(ds.validate().isEmpty());
		assertEquals(ExternalDataSourceStructure.FROM_RESULTSET, ds.resolveStructure());
		assertEquals(ExternalDataSourceRefreshStrategy.ON_PROCESS_START,
				ds.getMaterialization().resolveRefreshStrategy());
		assertEquals(ExternalDataSourceMaterialization.DEFAULT_BATCH_SIZE, ds.getMaterialization().resolveBatchSize());
	}

	@Test
	public void tableDataSourceDefaultsToCopySourceTable() {
		ExternalDataSourceConfiguration ds = queryDs("dst_drug", "sesp_sisrme_drug");

		ds.setQuery(null);
		ds.setTable("drug");
		ds.getMaterialization().setPrimaryKey(null);

		assertTrue(ds.validate().toString(), ds.validate().isEmpty());
		assertEquals(ExternalDataSourceStructure.COPY_SOURCE_TABLE, ds.resolveStructure());
		assertEquals("SELECT * FROM `drug`", ds.generateSelectQuery());
	}

	@Test
	public void invalidConfigurationsAreReported() {
		ExternalDataSourceConfiguration both = queryDs("a", "t");
		ExternalDataSourceConfiguration copyWithQuery;
		ExternalDataSourceConfiguration maxAge;
		ExternalDataSourceConfiguration badTable;
		ExternalDataSourceConfiguration injection;
		ExternalDataSourceConfiguration noConnector;

		both.setTable("drug");
		assertFalse(both.validate().isEmpty());

		copyWithQuery = queryDs("a", "t");
		copyWithQuery.getMaterialization().setStructure(ExternalDataSourceStructure.COPY_SOURCE_TABLE);
		assertEquals(2, copyWithQuery.validate().size());

		maxAge = queryDs("a", "t");
		maxAge.getMaterialization().setRefreshStrategy(ExternalDataSourceRefreshStrategy.MAX_AGE);
		assertEquals(1, maxAge.validate().size());
		maxAge.getMaterialization().setMaxAgeSeconds(3600);
		assertTrue(maxAge.validate().isEmpty());

		badTable = queryDs("a", "a.b.c");
		assertEquals(1, badTable.validate().size());

		injection = queryDs("a", "t; drop table x");
		assertEquals(1, injection.validate().size());

		noConnector = queryDs("a", "t");
		noConnector.setResource(null);
		assertEquals(1, noConnector.validate().size());
	}

	@Test
	public void duplicatedNamesAndTablesAreRejected() {

		try {
			ExternalDataSourceMaterializer.validate(Arrays.asList(queryDs("a", "t"), queryDs("A", "other")));
			fail();
		} catch (EtlConfException e) {
			assertTrue(e.getMessage().contains("duplicated"));
		}

		try {
			ExternalDataSourceMaterializer.validate(Arrays.asList(queryDs("a", "db.t"), queryDs("b", "`DB`.`T`")));
			fail();
		} catch (EtlConfException e) {
			assertTrue(e.getMessage().contains("used by another"));
		}

		ExternalDataSourceMaterializer.validate(Arrays.asList(queryDs("a", "t"), queryDs("b", "t2")));
	}

	@Test
	public void definitionHashIgnoresWhitespaceButNotContent() {
		ExternalDataSourceConfiguration a = queryDs("a", "t");
		ExternalDataSourceConfiguration b = queryDs("a", "t");
		ExternalDataSourceConfiguration c;
		ExternalDataSourceConfiguration d;

		b.setQuery("  select drug_id,   concept_id\n from drug ");

		assertEquals(a.computeDefinitionHash(), b.computeDefinitionHash());

		b.setQuery("select drug_id, concept_id from drug where retired = 0");
		assertNotEquals(a.computeDefinitionHash(), b.computeDefinitionHash());

		c = queryDs("a", "t");
		c.getMaterialization().setIndexes(Arrays.asList("concept_id", "name"));
		assertNotEquals(a.computeDefinitionHash(), c.computeDefinitionHash());

		d = queryDs("a", "t");
		d.getMaterialization().setBatchSize(10);
		d.getMaterialization().setRefreshStrategy(ExternalDataSourceRefreshStrategy.IF_MISSING);
		assertEquals(a.computeDefinitionHash(), d.computeDefinitionHash());
	}

	@Test
	public void deserializesFromJson() throws Exception {
		String json = "{\"name\":\"dst_drug\",\"disabled\":true,\"resource\":{\"connector\":\"migr-dst\"},"
				+ "\"query\":\"select * from drug\",\"materialization\":{\"table\":\"sesp_sisrme_drug\","
				+ "\"primaryKey\":[\"drug_id\"],\"indexes\":[\"concept_id\",\"name, retired\"],\"batchSize\":500,"
				+ "\"refreshStrategy\":\"MAX_AGE\",\"maxAgeSeconds\":600,\"refreshMode\":\"FULL\",\"dropOnFinish\":true}}";

		ExternalDataSourceConfiguration ds = new ObjectMapper().readValue(json, ExternalDataSourceConfiguration.class);

		assertEquals("migr-dst", ds.getSourceConnector());
		assertEquals(500, ds.getMaterialization().resolveBatchSize());
		assertTrue(ds.getMaterialization().mustDropOnFinish());
		assertTrue(ds.mustBeIgnored());
		assertEquals(Integer.valueOf(600), ds.getMaterialization().getMaxAgeSeconds());
		assertTrue(ds.validate().isEmpty());
	}

	@Test
	public void refreshDecision() {
		ExternalDataSourceRefreshStrategy start = ExternalDataSourceRefreshStrategy.ON_PROCESS_START;
		ExternalDataSourceRefreshStrategy ifMissing = ExternalDataSourceRefreshStrategy.IF_MISSING;
		ExternalDataSourceRefreshStrategy maxAge = ExternalDataSourceRefreshStrategy.MAX_AGE;

		assertEquals(ExternalDataSourceRefreshDecision.SKIP_ALREADY_REFRESHED_ON_RUN,
				ExternalDataSourceRefreshDecision.decide(start, null, true, true, "h", "h", 0L));
		assertEquals(ExternalDataSourceRefreshDecision.REFRESH_MISSING,
				ExternalDataSourceRefreshDecision.decide(start, null, true, false, "h", "h", 0L));
		assertEquals(ExternalDataSourceRefreshDecision.REFRESH_ON_PROCESS_START,
				ExternalDataSourceRefreshDecision.decide(start, null, false, true, "h", "h", 0L));
		assertEquals(ExternalDataSourceRefreshDecision.SKIP_UP_TO_DATE,
				ExternalDataSourceRefreshDecision.decide(ifMissing, null, false, true, "h", "h", 10L));
		assertEquals(ExternalDataSourceRefreshDecision.SKIP_UP_TO_DATE,
				ExternalDataSourceRefreshDecision.decide(ifMissing, null, false, true, null, "h", null));
		assertEquals(ExternalDataSourceRefreshDecision.REFRESH_DEFINITION_CHANGED,
				ExternalDataSourceRefreshDecision.decide(ifMissing, null, false, true, "old", "h", 10L));
		assertEquals(ExternalDataSourceRefreshDecision.REFRESH_NO_STATE,
				ExternalDataSourceRefreshDecision.decide(maxAge, 60, false, true, null, "h", null));
		assertEquals(ExternalDataSourceRefreshDecision.SKIP_UP_TO_DATE,
				ExternalDataSourceRefreshDecision.decide(maxAge, 60, false, true, "h", "h", 60L));
		assertEquals(ExternalDataSourceRefreshDecision.REFRESH_EXPIRED,
				ExternalDataSourceRefreshDecision.decide(maxAge, 60, false, true, "h", "h", 61L));
	}

	@Test
	public void identifiersAndNames() {
		String[] parts;
		String longName = "a_very_long_table_name_with_more_than_sixty_characters_on_it_xx";
		String aux;

		assertTrue(ExternalDataSourceSqlNames.isValidIdentifier("`sis-rme_mgt`.ext_dst_person", true));
		assertFalse(ExternalDataSourceSqlNames.isValidIdentifier("db.table", false));
		assertFalse(ExternalDataSourceSqlNames.isValidIdentifier("tab`le", true));

		parts = ExternalDataSourceSqlNames.splitQualified("`db`.`t`");
		assertEquals("db", parts[0]);
		assertEquals("t", parts[1]);
		assertNull(ExternalDataSourceSqlNames.splitQualified("t")[0]);

		assertEquals("`db`.`t`", ExternalDataSourceSqlNames.quoteQualified("db.t"));
		assertEquals(Arrays.asList("name", "voided"), ExternalDataSourceSqlNames.parseIndexColumns(" name , `voided`"));

		aux = ExternalDataSourceSqlNames.auxiliaryTableName(longName, "_ext_tmp");
		assertTrue(aux.length() <= 64);
		assertTrue(aux.endsWith("_ext_tmp"));
		assertEquals("drug_ext_tmp", ExternalDataSourceSqlNames.auxiliaryTableName("drug", "_ext_tmp"));
	}

	@Test
	public void columnTypes() {
		assertEquals("VARCHAR(255)", ExternalDataSourceSqlNames.generateColumnType("VARCHAR", Types.VARCHAR, 255, 0));
		assertEquals("TEXT", ExternalDataSourceSqlNames.generateColumnType("VARCHAR", Types.VARCHAR, 65535, 0));
		assertEquals("LONGTEXT", ExternalDataSourceSqlNames.generateColumnType("TEXT", Types.LONGVARCHAR, 0, 0));
		assertEquals("INT UNSIGNED",
				ExternalDataSourceSqlNames.generateColumnType("INT UNSIGNED", Types.INTEGER, 10, 0));
		assertEquals("DECIMAL(10,2)", ExternalDataSourceSqlNames.generateColumnType("DECIMAL", Types.DECIMAL, 10, 2));
		assertEquals("DATETIME", ExternalDataSourceSqlNames.generateColumnType("DATETIME", Types.TIMESTAMP, 19, 0));
		assertEquals("DATETIME(3)", ExternalDataSourceSqlNames.generateColumnType("DATETIME", Types.TIMESTAMP, 23, 3));
		assertEquals("BIT(1)", ExternalDataSourceSqlNames.generateColumnType("BIT", Types.BIT, 1, 0));
		assertEquals("BIGINT", ExternalDataSourceSqlNames.generateColumnType("UNKNOWN", Types.BIGINT, 20, 0));
		assertEquals("VARCHAR(36)", ExternalDataSourceSqlNames.generateColumnType("NULL", Types.NULL, 36, 0));
	}

	@Test
	public void createTableFromColumns() {
		String ddl = ExternalDataSourceSqlNames.generateCreateTable("`db`.`t`",
				Arrays.asList(new ExternalDataSourceSqlNames.ColumnSpec("drug_id", "INT"),
						new ExternalDataSourceSqlNames.ColumnSpec("name", "VARCHAR(255)")),
				Collections.singletonList("drug_id"));
		String noPk;

		assertEquals("CREATE TABLE `db`.`t` (\n  `drug_id` INT NOT NULL,\n  `name` VARCHAR(255) NULL,\n"
				+ "  PRIMARY KEY (`drug_id`)\n)", ddl);

		noPk = ExternalDataSourceSqlNames.generateCreateTable("`t`",
				Collections.singletonList(new ExternalDataSourceSqlNames.ColumnSpec("a", "INT")), null);

		assertEquals("CREATE TABLE `t` (\n  `a` INT NULL\n)", noPk);
	}

	@Test
	public void rewriteCreateTableRemovesForeignKeys() {
		String show = "CREATE TABLE `drug` (\n" + "  `drug_id` int NOT NULL AUTO_INCREMENT,\n"
				+ "  `concept_id` int NOT NULL DEFAULT '0',\n" + "  PRIMARY KEY (`drug_id`),\n"
				+ "  KEY `primary_drug_concept` (`concept_id`),\n"
				+ "  CONSTRAINT `drug_changed_by` FOREIGN KEY (`changed_by`) REFERENCES `users` (`user_id`),\n"
				+ "  CONSTRAINT `primary_drug_concept` FOREIGN KEY (`concept_id`) REFERENCES `concept` (`concept_id`)\n"
				+ ") ENGINE=InnoDB AUTO_INCREMENT=172 DEFAULT CHARSET=utf8mb3";

		String ddl = ExternalDataSourceSqlNames.rewriteCreateTable(show, "`src`.`drug_ext_tmp`");

		assertEquals(
				"CREATE TABLE `src`.`drug_ext_tmp` (\n" + "  `drug_id` int NOT NULL AUTO_INCREMENT,\n"
						+ "  `concept_id` int NOT NULL DEFAULT '0',\n" + "  PRIMARY KEY (`drug_id`),\n"
						+ "  KEY `primary_drug_concept` (`concept_id`)\n" + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb3",
				ddl);
	}

	@Test
	public void duplicatedColumnsOnQueryAreRejected() throws Exception {
		ResultSetMetaData md = metadata(new String[] { "uuid", "UUID" });
		List<ExternalDataSourceSqlNames.ColumnSpec> cols;

		try {
			ExternalDataSourceMaterializer.extractColumns(md);
			fail();
		} catch (EtlExceptionImpl e) {
			assertTrue(e.getMessage().contains("duplicated"));
		}

		cols = ExternalDataSourceMaterializer.extractColumns(metadata(new String[] { "person_id", "uuid" }));

		assertEquals(2, cols.size());
		assertEquals("VARCHAR(38)", cols.get(1).getDefinition());
	}

	@Test
	public void localKeysValidation() {
		ExternalDataSourceConfiguration ds = queryDs("dst_person", "ext_dst_person");
		ExternalDataSourceLocalKeys keys;
		ExternalDataSourceConfiguration noParam;
		ExternalDataSourceConfiguration tableSource;
		ExternalDataSourceConfiguration noKeysQuery;
		ExternalDataSourceConfiguration emptyFilter;

		ds.setQuery("select person_id, uuid from person where uuid in (@uuid)");
		keys = new ExternalDataSourceLocalKeys();
		keys.setQuery("select distinct uuid from person");
		ds.setLocalKeys(keys);

		assertTrue(ds.validate().toString(), ds.validate().isEmpty());
		assertEquals(ExternalDataSourceLocalKeys.DEFAULT_BATCH_SIZE, keys.resolveBatchSize());

		noParam = queryDs("a", "t");
		noParam.setLocalKeys(keys);
		assertEquals(1, noParam.validate().size());

		tableSource = queryDs("a", "t");
		tableSource.setQuery(null);
		tableSource.setTable("person");
		tableSource.getMaterialization().setPrimaryKey(null);
		tableSource.setLocalKeys(keys);
		assertEquals(1, tableSource.validate().size());

		noKeysQuery = queryDs("a", "t");
		noKeysQuery.setQuery("select * from person where uuid in (@uuid)");
		noKeysQuery.setLocalKeys(new ExternalDataSourceLocalKeys());
		assertEquals(1, noKeysQuery.validate().size());

		emptyFilter = queryDs("a", "t");
		emptyFilter.setLocalFilter("  ");
		assertEquals(1, emptyFilter.validate().size());
	}

	@Test
	public void localKeysAndFilterChangeTheDefinitionHash() {
		ExternalDataSourceConfiguration a = queryDs("a", "t");
		ExternalDataSourceConfiguration b = queryDs("a", "t");
		ExternalDataSourceConfiguration c;
		ExternalDataSourceLocalKeys keys;
		String h1;

		b.setLocalFilter("exists (select 1 from person p where p.uuid = ext.uuid)");
		assertNotEquals(a.computeDefinitionHash(), b.computeDefinitionHash());

		c = queryDs("a", "t");
		keys = new ExternalDataSourceLocalKeys();
		keys.setQuery("select uuid from person");
		c.setLocalKeys(keys);
		h1 = c.computeDefinitionHash();
		keys.setBatchSize(10);
		assertEquals(h1, c.computeDefinitionHash());
		keys.setQuery("select uuid from person where voided = 0");
		assertNotEquals(h1, c.computeDefinitionHash());
	}

	@Test
	public void queryParamsAreExpandedToTheBatchValues() {
		String query = "select * from person where uuid in (@uuid) and person_id in (@Person_Id) and x = @@version and email = 'a@b.com' and u2 in (@uuid)";
		Map<String, List<Object>> values;

		assertEquals(Arrays.asList("uuid", "person_id", "uuid"), ExternalDataSourceQueryParams.extractParams(query));

		values = new HashMap<>();
		values.put("uuid", Arrays.asList("u1", "u2"));
		values.put("person_id", Collections.emptyList());

		assertEquals(
				"select * from person where uuid in (?, ?) and person_id in (?) and x = @@version"
						+ " and email = 'a@b.com' and u2 in (?, ?)",
				ExternalDataSourceQueryParams.expand(query, values));

		assertEquals(Arrays.asList("u1", "u2", null, "u1", "u2"),
				ExternalDataSourceQueryParams.generateBindings(query, values));
	}

	@Test
	public void localFilterDelete() {
		assertEquals(
				"DELETE ext FROM `db`.`t_ext_tmp` ext WHERE NOT COALESCE((exists (select 1 from person p where p.uuid = ext.uuid)), 0)",
				ExternalDataSourceMaterializer.generateLocalFilterDelete("`db`.`t_ext_tmp`",
						"exists (select 1 from person p where p.uuid = ext.uuid)"));
	}

	@Test
	public void deserializesLocalKeysAndFilter() throws Exception {
		String json = "{\"name\":\"p\",\"resource\":{\"connector\":\"migr-dst\"},"
				+ "\"localKeys\":{\"query\":\"select uuid from person\",\"batchSize\":500,\"connector\":\"migr-src\"},"
				+ "\"localFilter\":\"ext.uuid is not null\","
				+ "\"query\":\"select uuid from person where uuid in (@uuid)\",\"materialization\":{\"table\":\"t\"}}";

		ExternalDataSourceConfiguration ds = new ObjectMapper().readValue(json, ExternalDataSourceConfiguration.class);

		assertEquals(500, ds.getLocalKeys().resolveBatchSize());
		assertEquals("migr-src", ds.getLocalKeys().getConnector());
		assertTrue(ds.hasLocalFilter());
		assertTrue(ds.validate().isEmpty());
	}

	private static ExternalDataSourceConfiguration queryDs(String name, String table) {
		ExternalDataSourceConfiguration ds = new ExternalDataSourceConfiguration();
		ConnectorResourceConfiguration resource;
		ExternalDataSourceMaterialization m;

		ds.setName(name);
		resource = new ConnectorResourceConfiguration();
		resource.setConnector("migr-dst");
		ds.setResource(resource);
		ds.setQuery("select drug_id, concept_id from drug");
		m = new ExternalDataSourceMaterialization();
		m.setTable(table);
		m.setPrimaryKey(Collections.singletonList("drug_id"));
		m.setIndexes(Collections.singletonList("concept_id"));
		ds.setMaterialization(m);
		return ds;
	}

	private static ResultSetMetaData metadata(String[] labels) {
		return (ResultSetMetaData) Proxy.newProxyInstance(ExternalDataSourceTest.class.getClassLoader(),
				new Class<?>[] { ResultSetMetaData.class }, (proxy, method, args) -> {

					switch (method.getName()) {
					case "getColumnCount":
						return labels.length;

					case "getColumnLabel":
					case "getColumnName":
						return labels[(Integer) args[0] - 1];

					case "getColumnTypeName":
						return "VARCHAR";

					case "getColumnType":
						return Types.VARCHAR;

					case "getPrecision":
						return 38;

					case "getScale":
						return 0;

					default:
						throw new UnsupportedOperationException(method.getName());
					}
				});
	}
}
