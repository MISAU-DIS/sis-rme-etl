package org.openmrs.module.epts.etl.external;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openmrs.module.epts.etl.utilities.db.DBUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;

/**
 * Uses a database on a file, as the stage area does when the source database
 * cannot have it
 */
class PortableTableCopierTest {

	private static final List<String> KEY = Arrays.asList("id");

	@TempDir
	Path folder;

	private DBConnectionInfo connInfo;

	private OpenConnection conn;

	@BeforeEach
	void createSource() throws Exception {
		this.connInfo = DBConnectionInfo.forFile(this.folder.resolve("stage").toString());
		this.conn = this.connInfo.openConnection(null);

		try (Statement statement = this.conn.createStatement()) {
			statement.execute("CREATE SCHEMA etl");
			statement.execute("CREATE TABLE etl.src (id BIGINT PRIMARY KEY, name VARCHAR(50), amount DECIMAL(20,6),"
					+ " born TIMESTAMP(6), active BOOLEAN)");
			statement.execute("INSERT INTO etl.src VALUES (4294967296, 'Ação', 12345678901234.123456,"
					+ " TIMESTAMP '2020-01-02 10:20:30.123456', TRUE), (2, NULL, NULL, NULL, FALSE)");
			statement.execute("CREATE INDEX src_name ON etl.src (name)");
		}

		this.conn.commit();
	}

	@AfterEach
	void close() throws Exception {

		try (Statement statement = this.conn.createStatement()) {
			statement.execute("SHUTDOWN");
		}
	}

	@Test
	void shouldCopyTheValuesWithoutChanges() throws Exception {
		assertEquals(2, this.copy("SELECT * FROM etl.src", false));

		try (Statement statement = this.conn.createStatement();
				ResultSet result = statement.executeQuery("SELECT * FROM etl.dst ORDER BY id DESC")) {
			assertTrue(result.next());
			assertEquals(4294967296L, result.getLong("id"));
			assertEquals("Ação", result.getString("name"));
			assertEquals("12345678901234.123456", result.getBigDecimal("amount").toPlainString());
			assertEquals("2020-01-02 10:20:30.123456", result.getTimestamp("born").toString());
			assertEquals(1, result.getInt("active"));
			assertTrue(result.next());
			assertNull(result.getString("name"));
		}
	}

	@Test
	void shouldIgnoreTheRepeatedKeysAndApplyTheFilter() throws Exception {
		PortableTableCopier copier = this.newCopier();

		assertEquals(2, this.copy(copier, "SELECT * FROM etl.src UNION ALL SELECT * FROM etl.src", true));
		assertEquals(1, copier.applyFilter("ext.name IS NOT NULL"));
	}

	@Test
	void shouldFindTheKeyAndTheIndexesOfTheSource() throws Exception {
		assertEquals(KEY, PortableTableCopier.findPrimaryKey(this.conn, "etl", "src"));
		assertEquals(Arrays.asList("name"), PortableTableCopier.findIndexes(this.conn, "etl", "src", KEY));
	}

	@Test
	void shouldReplaceTheTableByItsNewCopy() throws Exception {
		this.copy("SELECT * FROM etl.src WHERE id = 2", false);

		PortableTableCopier.replaceTable(this.conn, "etl", "src", "dst", "src_old");

		assertFalse(DBUtilities.isTableExists("etl", "dst", this.conn));
		assertFalse(DBUtilities.isTableExists("etl", "src_old", this.conn));

		try (Statement statement = this.conn.createStatement();
				ResultSet result = statement.executeQuery("SELECT COUNT(*) FROM etl.src")) {
			result.next();

			assertEquals(1, result.getInt(1));
		}
	}

	private long copy(String query, boolean ignoreRepeatedKeys) throws Exception {
		return this.copy(this.newCopier(), query, ignoreRepeatedKeys);
	}

	private long copy(PortableTableCopier copier, String query, boolean ignoreRepeatedKeys) throws Exception {

		try (Statement statement = this.conn.createStatement(); ResultSet result = statement.executeQuery(query)) {
			copier.createTable(result.getMetaData());

			return copier.copyRows(result, 1, ignoreRepeatedKeys);
		}
	}

	private PortableTableCopier newCopier() {
		return new PortableTableCopier(this.conn.getDialect(), this.conn, "etl.dst", KEY);
	}
}
