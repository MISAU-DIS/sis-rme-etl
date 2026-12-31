package org.openmrs.module.epts.etl.conf;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Date;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;

import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseDialect;
import org.openmrs.module.epts.etl.utilities.db.dialect.SqlIdentifiers;
import org.openmrs.module.epts.etl.utilities.DateAndTimeUtilities;
import org.openmrs.module.epts.etl.model.base.BaseDAO;
import org.openmrs.module.epts.etl.conf.interfaces.BaseConfiguration;
import org.openmrs.module.epts.etl.conf.types.StartupScriptRunPolicy;
import org.openmrs.module.epts.etl.utilities.db.DBUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;

/**
 * Keeps the record of the startup scripts executed on a database inside that
 * same database, on the table {@value #TABLE_NAME}, keyed by the declared path
 * of the script. A new or recreated database has no record and receives the
 * scripts again; a database that already received a script is not touched twice
 * (unless the run policy says so).
 * <p>
 * The records of previous ETL versions (table {@value #LEGACY_TABLE_NAME},
 * keyed by side and file name) are matched by the file name only and are read
 * only to avoid executing again a script already executed on the database: the
 * execution is then recorded on the new table without executing the script.
 */
public class StartupScriptExecutionRegistry {

	public static final String TABLE_NAME = "etl_startup_script_execution";

	public static final String LEGACY_TABLE_NAME = "etl_executed_startup_script";

	public static final String STATUS_SUCCESS = "SUCCESS";

	public static final String STATUS_FAILED = "FAILED";

	public static final int MAX_ERROR_LENGTH = 4000;

	private final DBConnectionInfo connInfo;

	private final BaseConfiguration openedFrom;

	public StartupScriptExecutionRegistry(DBConnectionInfo connInfo, BaseConfiguration openedFrom) {
		this.connInfo = connInfo;
		this.openedFrom = openedFrom;
	}

	private String schema() {
		return this.connInfo.determineSchema();
	}

	private OpenConnection open() throws DBException {
		OpenConnection conn = this.connInfo.openConnection(this.openedFrom);

		try {

			if (!DBUtilities.isTableExists(this.schema(), TABLE_NAME, conn)) {
				BaseDAO.executeBatch(conn, generateCreateTableSql(this.schema(), conn.getDialect()));
			}
		} catch (DBException | RuntimeException e) {
			conn.finalizeConnection(this.openedFrom);

			throw e;
		}

		return conn;
	}

	public ExecutionRecord find(String scriptPath) throws DBException {
		OpenConnection conn = this.open();

		try {
			String sql = "SELECT status, script_checksum FROM " + generateTableName(this.schema())
					+ " WHERE script_path = ?";

			try (PreparedStatement st = conn.prepareStatement(sql)) {
				st.setString(1, scriptPath);

				try (ResultSet rs = st.executeQuery()) {
					ExecutionRecord record = rs.next() ? new ExecutionRecord(rs.getString(1), rs.getString(2)) : null;

					conn.markAsSuccessifullyTerminated();

					return record;
				}
			}
		} catch (SQLException e) {
			throw e instanceof DBException ? (DBException) e : new DBException(e);
		} finally {
			conn.finalizeConnection(this.openedFrom);
		}
	}

	/**
	 * @return true if the table of the previous ETL versions records the execution
	 *         of the script
	 */
	public boolean isLegacyExecuted(String scriptPath) throws DBException {
		OpenConnection conn = this.connInfo.openConnection(this.openedFrom);

		try {
			String name;
			String sql;

			if (!DBUtilities.isTableExists(this.schema(), LEGACY_TABLE_NAME, conn)) {
				conn.markAsSuccessifullyTerminated();

				return false;
			}

			name = new File(scriptPath).getName();

			sql = "SELECT 1 FROM " + SqlIdentifiers.qualify(this.schema(), LEGACY_TABLE_NAME)
					+ " WHERE script_name = ?";

			try (PreparedStatement st = conn.prepareStatement(sql)) {
				st.setString(1, name);

				try (ResultSet rs = st.executeQuery()) {
					boolean executed = rs.next();

					conn.markAsSuccessifullyTerminated();

					return executed;
				}
			}
		} catch (SQLException e) {
			throw e instanceof DBException ? (DBException) e : new DBException(e);
		} finally {
			conn.finalizeConnection(this.openedFrom);
		}
	}

	public void record(String scriptPath, String scriptList, String checksum, String processId, String status,
			String errorMessage, boolean fromLegacyRecord) throws DBException {

		OpenConnection conn = this.open();

		try {
			String sql = "INSERT INTO " + generateTableName(this.schema())
					+ " (script_path, script_list, script_checksum, status, error_message, process_id, registered_from_legacy_record, date_executed)"
					+ " VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
			Date now = DateAndTimeUtilities.getCurrentSystemDate(conn);

			try (PreparedStatement st = conn
					.prepareStatement("DELETE FROM " + generateTableName(this.schema()) + " WHERE script_path = ?")) {
				st.setString(1, scriptPath);
				st.executeUpdate();
			}

			try (PreparedStatement st = conn.prepareStatement(sql)) {
				st.setString(1, scriptPath);
				st.setString(2, scriptList);
				st.setString(3, checksum);
				st.setString(4, status);
				st.setString(5, truncate(errorMessage));
				st.setString(6, processId);
				st.setInt(7, fromLegacyRecord ? 1 : 0);
				st.setTimestamp(8, new Timestamp(now.getTime()));

				st.executeUpdate();
			}

			if (!conn.getAutoCommit()) {
				conn.commit();
			}

			conn.markAsSuccessifullyTerminated();
		} catch (SQLException e) {
			throw e instanceof DBException ? (DBException) e : new DBException(e);
		} finally {
			conn.finalizeConnection(this.openedFrom);
		}
	}

	public static Decision decide(StartupScriptRunPolicy policy, ExecutionRecord record, boolean legacyExecuted,
			String currentChecksum) {

		if (policy == StartupScriptRunPolicy.ALWAYS) {
			return Decision.EXECUTE_ALWAYS;
		}

		if (record != null) {

			if (!record.isSuccess()) {
				return Decision.EXECUTE_PREVIOUS_FAILED;
			}

			if (policy == StartupScriptRunPolicy.ON_CHANGE && currentChecksum != null
					&& !currentChecksum.equals(record.getChecksum())) {
				return Decision.EXECUTE_CHANGED;
			}

			return Decision.SKIP_ALREADY_EXECUTED;
		}

		if (legacyExecuted) {
			return Decision.REGISTER_LEGACY_EXECUTION;
		}

		return Decision.EXECUTE_FIRST_TIME;
	}

	public static String generateTableName(String schema) {
		return SqlIdentifiers.qualify(schema, TABLE_NAME);
	}

	public static String generateCreateTableSql(String schema, DatabaseDialect dialect) {
		return "CREATE TABLE " + generateTableName(schema) + " (\n"
				+ dialect.defineColumn("id", dialect.getAutoIncrementColumnType(), null, null) + ",\n"
				+ dialect.defineColumn("script_path", dialect.getVarcharType(500), "NOT NULL", null) + ",\n"
				+ dialect.defineColumn("script_list", dialect.getVarcharType(255), "NULL", null) + ",\n"
				+ dialect.defineColumn("script_checksum", dialect.getVarcharType(64), "NULL", null) + ",\n"
				+ dialect.defineColumn("status", dialect.getVarcharType(20), "NOT NULL", null) + ",\n"
				+ dialect.defineColumn("error_message", dialect.getTextType(), "NULL", null) + ",\n"
				+ dialect.defineColumn("process_id", dialect.getVarcharType(255), "NULL", null) + ",\n"
				+ dialect.defineColumn("registered_from_legacy_record", dialect.getIntegerType(1), "NOT NULL", "0")
				+ ",\n" + dialect.defineColumn("date_executed", dialect.getDateTimeType(), "NOT NULL", null) + ",\n"
				+ "PRIMARY KEY (id),\n" + dialect.defineUniqueKey("etl_startup_script_execution_unq", "script_path")
				+ "\n)";
	}

	static String truncate(String msg) {

		if (msg == null || msg.length() <= MAX_ERROR_LENGTH) {
			return msg;
		}

		return msg.substring(0, MAX_ERROR_LENGTH);
	}

	public static String checksum(File script) {

		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			byte[] hash = digest.digest(Files.readAllBytes(script.toPath()));

			StringBuilder sb = new StringBuilder();

			for (byte b : hash) {
				sb.append(String.format("%02x", b));
			}

			return sb.toString();
		} catch (IOException | NoSuchAlgorithmException e) {
			return null;
		}
	}

	/**
	 * What must be done with a startup script.
	 */
	public enum Decision {
		// @formatter:off
		SKIP_ALREADY_EXECUTED(false),
		/** Recorded only on the table of a previous ETL version: only the record is written */
		REGISTER_LEGACY_EXECUTION(false),
		EXECUTE_FIRST_TIME(true),
		EXECUTE_PREVIOUS_FAILED(true),
		EXECUTE_CHANGED(true),
		EXECUTE_ALWAYS(true);
		// @formatter:on

		private final boolean execute;

		Decision(boolean execute) {
			this.execute = execute;
		}

		public boolean isExecute() {
			return this.execute;
		}
	}

	/**
	 * The record of the last execution of a script
	 */
	public static class ExecutionRecord {

		private final String status;

		private final String checksum;

		public ExecutionRecord(String status, String checksum) {
			this.status = status;
			this.checksum = checksum;
		}

		public String getStatus() {
			return this.status;
		}

		public String getChecksum() {
			return this.checksum;
		}

		public boolean isSuccess() {
			return STATUS_SUCCESS.equals(this.status);
		}
	}
}
