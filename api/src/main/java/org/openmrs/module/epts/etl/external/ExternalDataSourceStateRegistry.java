package org.openmrs.module.epts.etl.external;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;

/**
 * Keeps, on the database where the external data sources are materialized, the
 * record of the last refresh of each local table (table {@value #TABLE_NAME}).
 */
public class ExternalDataSourceStateRegistry {

	public static final String TABLE_NAME = "etl_external_ds_state";
	private final String schema;

	public ExternalDataSourceStateRegistry(String schema) {
		this.schema = schema;
	}

	public String generateTableName() {
		return ExternalDataSourceSqlNames.quoteQualified(this.schema, TABLE_NAME);
	}

	public String generateCreateTableSql() {
		return "CREATE TABLE IF NOT EXISTS " + this.generateTableName() + " (\n"
				+ "  target_table VARCHAR(200) NOT NULL,\n" + "  data_source_name VARCHAR(255) NOT NULL,\n"
				+ "  definition_hash VARCHAR(64) NOT NULL,\n" + "  row_count BIGINT NULL,\n"
				+ "  process_id VARCHAR(255) NULL,\n" + "  refresh_started DATETIME NULL,\n"
				+ "  refresh_finished DATETIME NOT NULL,\n" + "  PRIMARY KEY (target_table)\n" + ")";
	}

	public void ensureTableExists(OpenConnection conn) throws DBException {

		try (Statement st = conn.createStatement()) {
			st.execute(this.generateCreateTableSql());
		} catch (SQLException e) {
			throw new DBException(e);
		}
	}

	public State load(OpenConnection conn, String targetTable) throws DBException {
		String sql = "SELECT definition_hash, row_count, TIMESTAMPDIFF(SECOND, refresh_finished, NOW()) AS age_seconds"
				+ " FROM " + this.generateTableName() + " WHERE target_table = ?";

		try (PreparedStatement st = conn.prepareStatement(sql)) {
			st.setString(1, targetTable);

			try (ResultSet rs = st.executeQuery()) {
				long age;
				Long ageSeconds;
				long rows;
				Long rowCount;

				if (!rs.next()) {
					return null;
				}

				age = rs.getLong("age_seconds");
				ageSeconds = rs.wasNull() ? null : age;

				rows = rs.getLong("row_count");
				rowCount = rs.wasNull() ? null : rows;

				return new State(rs.getString("definition_hash"), ageSeconds, rowCount);
			}
		} catch (SQLException e) {
			throw new DBException(e);
		}
	}

	public void save(OpenConnection conn, String targetTable, String dataSourceName, String definitionHash,
			long rowCount, String processId, java.util.Date refreshStarted) throws DBException {

		String sql = "INSERT INTO " + this.generateTableName()
				+ " (target_table, data_source_name, definition_hash, row_count, process_id, refresh_started, refresh_finished)"
				+ " VALUES (?, ?, ?, ?, ?, ?, NOW())"
				+ " ON DUPLICATE KEY UPDATE data_source_name = VALUES(data_source_name), definition_hash = VALUES(definition_hash),"
				+ " row_count = VALUES(row_count), process_id = VALUES(process_id), refresh_started = VALUES(refresh_started),"
				+ " refresh_finished = NOW()";

		try (PreparedStatement st = conn.prepareStatement(sql)) {
			st.setString(1, targetTable);
			st.setString(2, dataSourceName);
			st.setString(3, definitionHash);
			st.setLong(4, rowCount);
			st.setString(5, processId);
			st.setTimestamp(6, new java.sql.Timestamp(refreshStarted.getTime()));

			st.executeUpdate();

			if (!conn.getAutoCommit()) {
				conn.commit();
			}
		} catch (SQLException e) {
			throw new DBException(e);
		}
	}

	public void delete(OpenConnection conn, String targetTable) throws DBException {

		try (PreparedStatement st = conn
				.prepareStatement("DELETE FROM " + this.generateTableName() + " WHERE target_table = ?")) {
			st.setString(1, targetTable);
			st.executeUpdate();

			if (!conn.getAutoCommit()) {
				conn.commit();
			}
		} catch (SQLException e) {
			throw new DBException(e);
		}
	}

	/**
	 * The record of the last refresh of a local table
	 */
	public static class State {

		private final String definitionHash;

		private final Long ageSeconds;

		private final Long rowCount;

		public State(String definitionHash, Long ageSeconds, Long rowCount) {
			this.definitionHash = definitionHash;
			this.ageSeconds = ageSeconds;
			this.rowCount = rowCount;
		}

		public String getDefinitionHash() {
			return this.definitionHash;
		}

		public Long getAgeSeconds() {
			return this.ageSeconds;
		}

		public Long getRowCount() {
			return this.rowCount;
		}
	}
}
