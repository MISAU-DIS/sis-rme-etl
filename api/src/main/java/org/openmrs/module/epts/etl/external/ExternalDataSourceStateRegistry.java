package org.openmrs.module.epts.etl.external;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Date;

import org.openmrs.module.epts.etl.model.base.BaseDAO;
import org.openmrs.module.epts.etl.utilities.DateAndTimeUtilities;
import org.openmrs.module.epts.etl.utilities.db.DBUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;
import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseDialect;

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

	public String generateCreateTableSql(DatabaseDialect dialect) {
		return "CREATE TABLE " + this.generateTableName() + " (\n"
				+ dialect.defineColumn("target_table", dialect.getVarcharType(200), "NOT NULL", null) + ",\n"
				+ dialect.defineColumn("data_source_name", dialect.getVarcharType(255), "NOT NULL", null) + ",\n"
				+ dialect.defineColumn("definition_hash", dialect.getVarcharType(64), "NOT NULL", null) + ",\n"
				+ dialect.defineColumn("row_count", dialect.getBigIntType(), "NULL", null) + ",\n"
				+ dialect.defineColumn("process_id", dialect.getVarcharType(255), "NULL", null) + ",\n"
				+ dialect.defineColumn("refresh_started", dialect.getDateTimeType(), "NULL", null) + ",\n"
				+ dialect.defineColumn("refresh_finished", dialect.getDateTimeType(), "NOT NULL", null) + ",\n"
				+ "PRIMARY KEY (target_table)\n)";
	}

	public void ensureTableExists(OpenConnection conn) throws DBException {

		if (!DBUtilities.isTableExists(this.schema, TABLE_NAME, conn)) {
			BaseDAO.executeBatch(conn, this.generateCreateTableSql(conn.getDialect()));
		}
	}

	public State load(OpenConnection conn, String targetTable) throws DBException {
		String sql = "SELECT definition_hash, row_count, refresh_finished FROM " + this.generateTableName()
				+ " WHERE target_table = ?";
		Date now = DateAndTimeUtilities.getCurrentSystemDate(conn);

		try (PreparedStatement st = conn.prepareStatement(sql)) {
			st.setString(1, targetTable);

			try (ResultSet rs = st.executeQuery()) {
				Long ageSeconds;
				long rows;
				Long rowCount;

				if (!rs.next()) {
					return null;
				}

				ageSeconds = (now.getTime() - rs.getTimestamp("refresh_finished").getTime()) / 1000;

				rows = rs.getLong("row_count");
				rowCount = rs.wasNull() ? null : rows;

				return new State(rs.getString("definition_hash"), ageSeconds, rowCount);
			}
		} catch (SQLException e) {
			throw new DBException(e);
		}
	}

	public void save(OpenConnection conn, String targetTable, String dataSourceName, String definitionHash,
			long rowCount, String processId, Date refreshStarted) throws DBException {

		String sql = "INSERT INTO " + this.generateTableName()
				+ " (target_table, data_source_name, definition_hash, row_count, process_id, refresh_started, refresh_finished)"
				+ " VALUES (?, ?, ?, ?, ?, ?, ?)";
		Date now = DateAndTimeUtilities.getCurrentSystemDate(conn);

		this.deleteRecord(conn, targetTable);

		try (PreparedStatement st = conn.prepareStatement(sql)) {
			st.setString(1, targetTable);
			st.setString(2, dataSourceName);
			st.setString(3, definitionHash);
			st.setLong(4, rowCount);
			st.setString(5, processId);
			st.setTimestamp(6, new Timestamp(refreshStarted.getTime()));
			st.setTimestamp(7, new Timestamp(now.getTime()));

			st.executeUpdate();

			if (!conn.getAutoCommit()) {
				conn.commit();
			}
		} catch (SQLException e) {
			throw new DBException(e);
		}
	}

	public void delete(OpenConnection conn, String targetTable) throws DBException {
		this.deleteRecord(conn, targetTable);

		try {

			if (!conn.getAutoCommit()) {
				conn.commit();
			}
		} catch (SQLException e) {
			throw new DBException(e);
		}
	}

	private void deleteRecord(OpenConnection conn, String targetTable) throws DBException {

		try (PreparedStatement st = conn
				.prepareStatement("DELETE FROM " + this.generateTableName() + " WHERE target_table = ?")) {
			st.setString(1, targetTable);
			st.executeUpdate();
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
