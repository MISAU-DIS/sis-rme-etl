package org.openmrs.module.epts.etl.conf;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import org.openmrs.module.epts.etl.conf.interfaces.BaseConfiguration;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;

/**
 * Keeps the record of the startup scripts executed on a database inside that same database, on the
 * table {@value #TABLE_NAME}. Because the record lives with the data, a new or recreated database
 * has no record and receives the startup scripts again, while a database that already received them
 * is not touched twice, whatever ETL root directory is used.
 */
public class StartupScriptExecutionRegistry {

	public static final String TABLE_NAME = "etl_executed_startup_script";

	/**
	 * What must be done with a startup script.
	 */
	public enum Decision {
		/** The script is listed in ignorableStartupScripts */
		SKIP_IGNORED,
		/** The database already records the execution of the script */
		SKIP_ALREADY_EXECUTED,
		/**
		 * The database has no record but a legacy file marker exists: the script was executed by a
		 * previous version of the ETL on the database in use, so only the record is written.
		 */
		REGISTER_LEGACY_EXECUTION,
		/** The script must be executed and then recorded */
		EXECUTE;
	}

	private final DBConnectionInfo connInfo;

	private final EtlSide etlSide;

	private final BaseConfiguration openedFrom;

	public StartupScriptExecutionRegistry(DBConnectionInfo connInfo, EtlSide etlSide, BaseConfiguration openedFrom) {
		this.connInfo = connInfo;
		this.etlSide = etlSide;
		this.openedFrom = openedFrom;
	}

	public static Decision decide(boolean ignorable, boolean recordedOnDatabase, boolean legacyMarkerExists) {
		if (ignorable) {
			return Decision.SKIP_IGNORED;
		}

		if (recordedOnDatabase) {
			return Decision.SKIP_ALREADY_EXECUTED;
		}

		if (legacyMarkerExists) {
			return Decision.REGISTER_LEGACY_EXECUTION;
		}

		return Decision.EXECUTE;
	}

	public static String generateTableName(String schema) {
		return "`" + schema + "`." + TABLE_NAME;
	}

	public static String generateCreateTableSql(String schema) {
		return "CREATE TABLE IF NOT EXISTS " + generateTableName(schema) + " (\n"
				+ "  id INT NOT NULL AUTO_INCREMENT,\n"
				+ "  etl_side VARCHAR(10) NOT NULL,\n"
				+ "  script_name VARCHAR(255) NOT NULL,\n"
				+ "  script_checksum VARCHAR(64) NULL,\n"
				+ "  process_id VARCHAR(255) NULL,\n"
				+ "  registered_from_legacy_marker TINYINT(1) NOT NULL DEFAULT 0,\n"
				+ "  date_executed DATETIME NOT NULL,\n"
				+ "  PRIMARY KEY (id),\n"
				+ "  UNIQUE KEY etl_executed_startup_script_unq (etl_side, script_name)\n"
				+ ")";
	}

	private String schema() {
		return this.connInfo.determineSchema();
	}

	public boolean isExecuted(File script) throws DBException {
		OpenConnection conn = this.connInfo.openConnection(this.openedFrom);

		try {
			ensureTableExists(conn);

			String sql = "SELECT 1 FROM " + generateTableName(schema()) + " WHERE etl_side = ? AND script_name = ?";

			try (PreparedStatement st = conn.prepareStatement(sql)) {
				st.setString(1, this.etlSide.name());
				st.setString(2, script.getName());

				try (ResultSet rs = st.executeQuery()) {
					boolean executed = rs.next();

					conn.markAsSuccessifullyTerminated();

					return executed;
				}
			}
		}
		catch (SQLException e) {
			throw e instanceof DBException ? (DBException) e : new DBException(e);
		}
		finally {
			conn.finalizeConnection(this.openedFrom);
		}
	}

	public void markAsExecuted(File script, String processId, boolean fromLegacyMarker) throws DBException {
		OpenConnection conn = this.connInfo.openConnection(this.openedFrom);

		try {
			ensureTableExists(conn);

			String sql = "INSERT INTO " + generateTableName(schema())
					+ " (etl_side, script_name, script_checksum, process_id, registered_from_legacy_marker, date_executed)"
					+ " VALUES (?, ?, ?, ?, ?, NOW())"
					+ " ON DUPLICATE KEY UPDATE script_checksum = VALUES(script_checksum), process_id = VALUES(process_id),"
					+ " registered_from_legacy_marker = VALUES(registered_from_legacy_marker), date_executed = NOW()";

			try (PreparedStatement st = conn.prepareStatement(sql)) {
				st.setString(1, this.etlSide.name());
				st.setString(2, script.getName());
				st.setString(3, checksum(script));
				st.setString(4, processId);
				st.setInt(5, fromLegacyMarker ? 1 : 0);

				st.executeUpdate();
			}

			if (!conn.getAutoCommit()) {
				conn.commit();
			}

			conn.markAsSuccessifullyTerminated();
		}
		catch (SQLException e) {
			throw e instanceof DBException ? (DBException) e : new DBException(e);
		}
		finally {
			conn.finalizeConnection(this.openedFrom);
		}
	}

	private void ensureTableExists(OpenConnection conn) throws SQLException {
		try (Statement st = conn.createStatement()) {
			st.execute(generateCreateTableSql(schema()));
		}
	}

	static String checksum(File script) {
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			byte[] hash = digest.digest(Files.readAllBytes(script.toPath()));

			StringBuilder sb = new StringBuilder();

			for (byte b : hash) {
				sb.append(String.format("%02x", b));
			}

			return sb.toString();
		}
		catch (IOException | NoSuchAlgorithmException e) {
			return null;
		}
	}
}
