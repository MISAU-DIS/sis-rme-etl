package org.openmrs.module.epts.etl.external;

import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.openmrs.module.epts.etl.conf.interfaces.BaseConfiguration;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;

/**
 * Keeps the external data sources already materialized on the current run of
 * the process, so a local table shared by several configurations of a chain
 * (childConfigFilePath) is loaded only once per run. When the run ends
 * ({@link #endRun(RunEndListener)}) the tables marked with dropOnFinish are
 * dropped and the registry is cleared, so the next run (on the same JVM)
 * refreshes them again.
 */
public final class ExternalDataSourceRunRegistry {

	private static final Map<String, Entry> MATERIALIZED_ON_RUN = new ConcurrentHashMap<>();

	private ExternalDataSourceRunRegistry() {
	}

	static String generateKey(DBConnectionInfo connInfo, String targetTable) {
		return connInfo.getConnectionURI() + "|" + targetTable;
	}

	static boolean isMaterializedOnRun(DBConnectionInfo connInfo, String targetTable) {
		return MATERIALIZED_ON_RUN.containsKey(generateKey(connInfo, targetTable));
	}

	static void register(DBConnectionInfo connInfo, String targetTable, String schema, String table,
			BaseConfiguration openedFrom, boolean dropOnFinish) {
		String key = generateKey(connInfo, targetTable);

		Entry existing = MATERIALIZED_ON_RUN.putIfAbsent(key,
				new Entry(targetTable, schema, table, connInfo, openedFrom, dropOnFinish));

		if (existing != null && dropOnFinish) {
			existing.dropOnFinish = true;
		}
	}

	/**
	 * Ends the current run: drops the local tables marked with dropOnFinish and
	 * clears the registry.
	 */
	public static void endRun(RunEndListener listener) {
		List<Entry> entries = new ArrayList<>(MATERIALIZED_ON_RUN.values());

		MATERIALIZED_ON_RUN.clear();

		for (Entry entry : entries) {
			OpenConnection conn = null;

			if (!entry.dropOnFinish) {
				continue;
			}

			try {
				conn = entry.connInfo.openConnection(entry.openedFrom);

				try (Statement st = conn.createStatement()) {
					st.execute("DROP TABLE IF EXISTS "
							+ ExternalDataSourceSqlNames.quoteQualified(entry.schema, entry.table));
				}

				new ExternalDataSourceStateRegistry(entry.connInfo.determineSchema()).delete(conn, entry.targetTable);

				conn.markAsSuccessifullyTerminated();

				if (listener != null) {
					listener.info("External data source table " + entry.targetTable + " dropped (dropOnFinish)");
				}
			} catch (SQLException | RuntimeException e) {

				if (listener != null) {
					listener.error("Error dropping the external data source table " + entry.targetTable, e);
				}
			} finally {

				if (conn != null) {
					conn.finalizeConnection(entry.openedFrom);
				}
			}
		}
	}

	/**
	 * Only for tests
	 */
	static void clear() {
		MATERIALIZED_ON_RUN.clear();
	}

	/**
	 * Receives the messages of
	 * {@link ExternalDataSourceRunRegistry#endRun(RunEndListener)}
	 */
	public interface RunEndListener {

		void info(String msg);

		void error(String msg, Exception e);
	}

	static class Entry {

		final String targetTable;

		final String schema;

		final String table;

		final DBConnectionInfo connInfo;

		final BaseConfiguration openedFrom;

		volatile boolean dropOnFinish;

		Entry(String targetTable, String schema, String table, DBConnectionInfo connInfo, BaseConfiguration openedFrom,
				boolean dropOnFinish) {
			this.targetTable = targetTable;
			this.schema = schema;
			this.table = table;
			this.connInfo = connInfo;
			this.openedFrom = openedFrom;
			this.dropOnFinish = dropOnFinish;
		}
	}
}
