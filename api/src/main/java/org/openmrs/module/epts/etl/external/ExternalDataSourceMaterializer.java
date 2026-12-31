package org.openmrs.module.epts.etl.external;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.external.ExternalDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.external.ExternalDataSourceMaterialization;
import org.openmrs.module.epts.etl.conf.types.ExternalDataSourceStructure;
import org.openmrs.module.epts.etl.connector.ConnectorEndpoint;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.db.DBUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;

/**
 * Copies (materializes) the external data sources of an
 * {@link EtlConfiguration} to local tables. The data is loaded on a temporary
 * table which then atomically replaces the local table (RENAME TABLE), so the
 * local table is never seen half loaded.
 */
public class ExternalDataSourceMaterializer {

	private static final CommonUtilities utilities = CommonUtilities.getInstance();

	static final String TMP_SUFFIX = "_ext_tmp";

	static final String OLD_SUFFIX = "_ext_old";

	private final EtlConfiguration etlConf;

	public ExternalDataSourceMaterializer(EtlConfiguration etlConf) {
		this.etlConf = etlConf;
	}

	public void materializeAll(List<ExternalDataSourceConfiguration> dataSources) throws DBException {

		if (!utilities.listHasElement(dataSources)) {
			return;
		}

		validate(dataSources);

		for (ExternalDataSourceConfiguration ds : dataSources) {

			if (ds.mustBeIgnored()) {
				this.etlConf.warn("External data source '" + ds.getName() + "' is disabled. Skipping...");

				continue;
			}

			this.materialize(ds);
		}
	}

	DBConnectionInfo resolveJdbcConnector(String connectorId, String what) {
		ConnectorEndpoint endpoint;

		if (!utilities.stringHasValue(connectorId)) {

			if (this.etlConf.getDefaultSrcConnInfo() == null) {
				throw new EtlConfException(what + ": no connector defined and the ETL has no source connection");
			}

			return this.etlConf.getDefaultSrcConnInfo();
		}

		endpoint = this.etlConf.getInitializedConnectorRegistry().get(connectorId);

		if (endpoint.getType() != ConnectorType.JDBC) {
			throw new EtlConfException(what + ": the connector '" + connectorId + "' is " + endpoint.getType()
					+ ". Only JDBC is supported");
		}

		return endpoint.unwrap(DBConnectionInfo.class);
	}

	public void materialize(ExternalDataSourceConfiguration ds) throws DBException {
		ExternalDataSourceMaterialization m = ds.getMaterialization();

		DBConnectionInfo sourceConnInfo = this.resolveJdbcConnector(ds.getSourceConnector(),
				"externalDataSource '" + ds.getName() + "' resource");

		DBConnectionInfo targetConnInfo = this.resolveJdbcConnector(m.getConnector(),
				"externalDataSource '" + ds.getName() + "' materialization");

		DBConnectionInfo localKeysConnInfo = ds.hasLocalKeys()
				&& utilities.stringHasValue(ds.getLocalKeys().getConnector())
						? this.resolveJdbcConnector(ds.getLocalKeys().getConnector(),
								"externalDataSource '" + ds.getName() + "' localKeys")
						: targetConnInfo;

		String[] parts = ExternalDataSourceSqlNames.splitQualified(m.getTable());

		String schema = parts[0] != null ? parts[0] : targetConnInfo.determineSchema();
		String table = parts[1];

		String targetTable = (schema + "." + table).toLowerCase();

		String currentHash = ds.computeDefinitionHash();

		ExternalDataSourceStateRegistry stateRegistry = new ExternalDataSourceStateRegistry(
				targetConnInfo.determineSchema());

		OpenConnection targetConn = targetConnInfo.openConnection(this.etlConf);

		try {
			boolean tableExists;
			ExternalDataSourceStateRegistry.State state;
			ExternalDataSourceRefreshDecision decision;

			stateRegistry.ensureTableExists(targetConn);

			tableExists = DBUtilities.isTableExists(schema, table, targetConn);

			state = stateRegistry.load(targetConn, targetTable);

			decision = ExternalDataSourceRefreshDecision.decide(m.resolveRefreshStrategy(), m.getMaxAgeSeconds(),
					ExternalDataSourceRunRegistry.isMaterializedOnRun(targetConnInfo, targetTable), tableExists,
					state != null ? state.getDefinitionHash() : null, currentHash,
					state != null ? state.getAgeSeconds() : null);

			if (!decision.isRefresh()) {
				this.etlConf.warn("External data source '" + ds.getName() + "' (" + targetTable + "): " + decision
						+ ". Not refreshed");
			} else {
				Date started;
				long rows;

				this.etlConf.warn("Materializing external data source '" + ds.getName() + "' on " + targetTable + " ("
						+ decision + ")...");

				started = new Date();

				rows = this.load(ds, sourceConnInfo, localKeysConnInfo, targetConn, schema, table, tableExists);

				stateRegistry.save(targetConn, targetTable, ds.getName(), currentHash, rows,
						this.etlConf.generateProcessId(), started);

				this.etlConf.warn("External data source '" + ds.getName() + "' materialized on " + targetTable + ": "
						+ rows + " records in " + ((new Date().getTime() - started.getTime()) / 1000) + "s");
			}

			ExternalDataSourceRunRegistry.register(targetConnInfo, targetTable, schema, table, this.etlConf,
					m.mustDropOnFinish());

			targetConn.markAsSuccessifullyTerminated();
		} catch (DBException e) {
			throw e;
		} catch (SQLException e) {
			throw new DBException(e);
		} finally {
			targetConn.finalizeConnection(this.etlConf);
		}
	}

	private long load(ExternalDataSourceConfiguration ds, DBConnectionInfo sourceConnInfo,
			DBConnectionInfo localKeysConnInfo, OpenConnection targetConn, String schema, String table,
			boolean tableExists) throws SQLException {

		ExternalDataSourceMaterialization m = ds.getMaterialization();
		String tmpTable;
		String oldTable;
		String qualifiedTarget;
		String qualifiedOld;
		long rows;

		if (!sourceConnInfo.isMySQLConnection() || !targetConn.getDialect().isMysql()) {
			return this.loadPortable(ds, sourceConnInfo, localKeysConnInfo, targetConn, schema, table);
		}

		tmpTable = ExternalDataSourceSqlNames.auxiliaryTableName(table, TMP_SUFFIX);
		oldTable = ExternalDataSourceSqlNames.auxiliaryTableName(table, OLD_SUFFIX);

		qualifiedTarget = ExternalDataSourceSqlNames.quoteQualified(schema, table);
		String qualifiedTmp = ExternalDataSourceSqlNames.quoteQualified(schema, tmpTable);
		qualifiedOld = ExternalDataSourceSqlNames.quoteQualified(schema, oldTable);
		OpenConnection sourceConn;
		execute(targetConn, "DROP TABLE IF EXISTS " + qualifiedTmp);
		execute(targetConn, "DROP TABLE IF EXISTS " + qualifiedOld);

		sourceConn = sourceConnInfo.openConnection(this.etlConf);

		try {
			ExternalDataSourceStructure structure = ds.resolveStructure();

			if (structure.isCopySourceTable()) {
				execute(targetConn, ExternalDataSourceSqlNames
						.rewriteCreateTable(readCreateTable(sourceConn, ds.getTable()), qualifiedTmp));
			}

			if (ds.hasLocalKeys()) {
				boolean[] created = { false };

				rows = this.loadByLocalKeys(ds, localKeysConnInfo,
						batch -> this.runExternalBatch(ds, sourceConn, targetConn, qualifiedTmp, batch, created));
			} else {

				try (Statement st = sourceConn.createStatement(ResultSet.TYPE_FORWARD_ONLY,
						ResultSet.CONCUR_READ_ONLY)) {

					if (sourceConnInfo.isMySQLConnection()) {
						// Streams the result instead of loading it all in memory
						st.setFetchSize(Integer.MIN_VALUE);
					} else {
						st.setFetchSize(m.resolveBatchSize());
					}

					try (ResultSet rs = st.executeQuery(ds.generateSelectQuery())) {
						ResultSetMetaData md = rs.getMetaData();

						if (structure.isFromResultset()) {
							execute(targetConn, ExternalDataSourceSqlNames.generateCreateTable(qualifiedTmp,
									extractColumns(md), m.getPrimaryKey()));
						}

						rows = copyRows(rs, md, targetConn, qualifiedTmp, m.resolveBatchSize());
					}
				}
			}

			if (ds.hasLocalFilter()) {
				rows -= this.applyLocalFilter(ds, targetConn, qualifiedTmp);
			}

			if (ds.hasLocalKeys()) {
				// Repeated external rows (on different batches) are not inserted twice
				rows = countRows(targetConn, qualifiedTmp);
			}

			sourceConn.markAsSuccessifullyTerminated();
		} catch (SQLException | RuntimeException e) {
			this.dropQuietly(targetConn, qualifiedTmp);

			throw new EtlExceptionImpl("Error materializing the external data source '" + ds.getName() + "' on "
					+ qualifiedTarget + ": " + e.getMessage(), e);
		} finally {
			sourceConn.finalizeConnection(this.etlConf);
		}

		try {

			if (utilities.listHasElement(m.getIndexes())) {
				int i = 0;

				for (String index : m.getIndexes()) {
					List<String> cols = ExternalDataSourceSqlNames.parseIndexColumns(index);

					StringBuilder sql = new StringBuilder("ALTER TABLE " + qualifiedTmp + " ADD INDEX "
							+ ExternalDataSourceSqlNames.quote(ExternalDataSourceSqlNames.generateIndexName(table, ++i))
							+ " (");

					for (int c = 0; c < cols.size(); c++) {
						sql.append(c > 0 ? ", " : "").append(ExternalDataSourceSqlNames.quote(cols.get(c)));
					}

					execute(targetConn, sql.append(")").toString());
				}
			}

			if (tableExists) {
				execute(targetConn, "RENAME TABLE " + qualifiedTarget + " TO " + qualifiedOld + ", " + qualifiedTmp
						+ " TO " + qualifiedTarget);
				execute(targetConn, "DROP TABLE IF EXISTS " + qualifiedOld);
			} else {
				execute(targetConn, "RENAME TABLE " + qualifiedTmp + " TO " + qualifiedTarget);
			}
		} catch (SQLException | RuntimeException e) {
			this.dropQuietly(targetConn, qualifiedTmp);

			throw new EtlExceptionImpl("Error finishing the materialization of the external data source '"
					+ ds.getName() + "' on " + qualifiedTarget + ": " + e.getMessage(), e);
		}

		return rows;
	}

	/**
	 * Loads the local table when the two databases are not both MySQL
	 */
	private long loadPortable(ExternalDataSourceConfiguration ds, DBConnectionInfo sourceConnInfo,
			DBConnectionInfo localKeysConnInfo, OpenConnection targetConn, String schema, String table)
			throws SQLException {

		ExternalDataSourceMaterialization m = ds.getMaterialization();
		String tmpTable = ExternalDataSourceSqlNames.auxiliaryTableName(table, TMP_SUFFIX);
		String oldTable = ExternalDataSourceSqlNames.auxiliaryTableName(table, OLD_SUFFIX);
		String qualifiedTmp = ExternalDataSourceSqlNames.quoteQualified(schema, tmpTable);
		OpenConnection sourceConn = sourceConnInfo.openConnection(this.etlConf);
		long rows;

		try {
			List<String> primaryKey = m.getPrimaryKey();
			List<String> indexes = new ArrayList<>();
			PortableTableCopier copier;

			PortableTableCopier.dropTable(targetConn, schema, tmpTable);
			PortableTableCopier.dropTable(targetConn, schema, oldTable);

			if (ds.resolveStructure().isCopySourceTable()) {
				String[] parts = ExternalDataSourceSqlNames.splitQualified(ds.getTable());
				String sourceSchema = parts[0] != null ? parts[0] : sourceConnInfo.determineSchema();

				primaryKey = PortableTableCopier.findPrimaryKey(sourceConn, sourceSchema, parts[1]);
				indexes.addAll(PortableTableCopier.findIndexes(sourceConn, sourceSchema, parts[1], primaryKey));
			}

			if (utilities.listHasElement(m.getIndexes())) {
				indexes.addAll(m.getIndexes());
			}

			copier = new PortableTableCopier(sourceConn.getDialect(), targetConn, qualifiedTmp, primaryKey);

			if (ds.hasLocalKeys()) {
				rows = this.loadByLocalKeys(ds, localKeysConnInfo,
						batch -> this.copyExternalBatch(ds, sourceConn, copier, batch));
			} else {

				try (PreparedStatement st = sourceConn.prepareStatement(ds.generateSelectQuery())) {
					st.setFetchSize(sourceConnInfo.isMySQLConnection() ? Integer.MIN_VALUE : m.resolveBatchSize());

					try (ResultSet rs = st.executeQuery()) {
						copier.createTable(rs.getMetaData());

						rows = copier.copyRows(rs, m.resolveBatchSize(), false);
					}
				}
			}

			if (ds.hasLocalFilter()) {
				long removed = copier.applyFilter(ds.getLocalFilter());

				rows -= removed;

				this.etlConf.warn("External data source '" + ds.getName() + "': " + removed
						+ " records removed by the localFilter");
			}

			copier.createIndexes(table, indexes);

			PortableTableCopier.replaceTable(targetConn, schema, table, tmpTable, oldTable);

			sourceConn.markAsSuccessifullyTerminated();

			return rows;
		} catch (SQLException | RuntimeException e) {
			this.dropPortableQuietly(targetConn, schema, tmpTable);

			throw new EtlExceptionImpl("Error materializing the external data source '" + ds.getName() + "' on "
					+ schema + "." + table + ": " + e.getMessage(), e);
		} finally {
			sourceConn.finalizeConnection(this.etlConf);
		}
	}

	private void dropPortableQuietly(OpenConnection conn, String schema, String table) {

		try {

			if (!conn.getAutoCommit()) {
				conn.rollback();
			}

			PortableTableCopier.dropTable(conn, schema, table);
		} catch (SQLException e) {
			this.etlConf.warn("Could not drop the temporary table " + schema + "." + table + ": " + e.getMessage());
		}
	}

	private long copyExternalBatch(ExternalDataSourceConfiguration ds, OpenConnection sourceConn,
			PortableTableCopier copier, Map<String, Set<Object>> batch) throws SQLException {

		return this.runExternalQuery(ds, sourceConn, batch, rs -> {
			copier.createTable(rs.getMetaData());

			return copier.copyRows(rs, ds.getMaterialization().resolveBatchSize(), true);
		});
	}

	/**
	 * Reads the local keys in batches and, for each batch, executes the external
	 * query with the "@column" parameters replaced by the values of the batch.
	 */
	private long loadByLocalKeys(ExternalDataSourceConfiguration ds, DBConnectionInfo localKeysConnInfo,
			KeysBatchLoader loader) throws SQLException {

		List<String> params = new ArrayList<>(
				new LinkedHashSet<>(ExternalDataSourceQueryParams.extractParams(ds.getQuery())));

		int keysBatchSize = ds.getLocalKeys().resolveBatchSize();

		long rows = 0;

		long batches = 0;

		OpenConnection localConn = localKeysConnInfo.openConnection(this.etlConf);

		try (Statement st = localConn.createStatement(ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)) {

			if (localKeysConnInfo.isMySQLConnection()) {
				st.setFetchSize(Integer.MIN_VALUE);
			} else {
				st.setFetchSize(keysBatchSize);
			}

			try (ResultSet keys = st.executeQuery(ds.getLocalKeys().getQuery())) {
				ResultSetMetaData keysMd = keys.getMetaData();

				Map<String, Integer> columnIndex = new HashMap<>();
				Map<String, Set<Object>> batch;
				int inBatch = 0;

				for (int i = 1; i <= keysMd.getColumnCount(); i++) {
					String label = keysMd.getColumnLabel(i);

					columnIndex.put((utilities.stringHasValue(label) ? label : keysMd.getColumnName(i)).toLowerCase(),
							i);
				}

				for (String param : params) {

					if (!columnIndex.containsKey(param)) {
						throw new EtlConfException("externalDataSource '" + ds.getName() + "': the parameter @" + param
								+ " is not a column of the localKeys query " + columnIndex.keySet());
					}
				}

				batch = newBatch(params);

				while (keys.next()) {

					for (String param : params) {
						Object value = keys.getObject(columnIndex.get(param));

						if (value != null) {
							batch.get(param).add(value);
						}
					}

					inBatch++;

					if (inBatch >= keysBatchSize) {
						rows += loader.load(batch);
						batches++;

						batch = newBatch(params);
						inBatch = 0;
					}
				}

				// With no keys the query is still executed once (matching nothing) to create
				// the table
				if (inBatch > 0 || batches == 0) {
					rows += loader.load(batch);
					batches++;
				}
			}

			localConn.markAsSuccessifullyTerminated();
		} finally {
			localConn.finalizeConnection(this.etlConf);
		}

		this.etlConf.warn("External data source '" + ds.getName() + "': " + batches + " batches of local keys sent");

		return rows;
	}

	private long runExternalBatch(ExternalDataSourceConfiguration ds, OpenConnection sourceConn,
			OpenConnection targetConn, String qualifiedTmp, Map<String, Set<Object>> batch, boolean[] created)
			throws SQLException {

		return this.runExternalQuery(ds, sourceConn, batch, rs -> {
			ResultSetMetaData md = rs.getMetaData();
			List<String> pk = ds.getMaterialization().getPrimaryKey();

			if (!created[0]) {
				execute(targetConn,
						ExternalDataSourceSqlNames.generateCreateTable(qualifiedTmp, extractColumns(md), pk));

				created[0] = true;
			}

			return copyRows(rs, md, targetConn, qualifiedTmp, ds.getMaterialization().resolveBatchSize(),
					utilities.listHasElement(pk) ? pk.get(0) : null);
		});
	}

	private long runExternalQuery(ExternalDataSourceConfiguration ds, OpenConnection sourceConn,
			Map<String, Set<Object>> batch, ResultCopier copier) throws SQLException {

		Map<String, List<Object>> values = new HashMap<>();
		String sql;
		List<Object> bindings;

		for (Map.Entry<String, Set<Object>> e : batch.entrySet()) {
			values.put(e.getKey(), new ArrayList<>(e.getValue()));
		}

		sql = ExternalDataSourceQueryParams.expand(ds.getQuery(), values);

		bindings = ExternalDataSourceQueryParams.generateBindings(ds.getQuery(), values);

		try (PreparedStatement st = sourceConn.prepareStatement(sql)) {

			for (int i = 0; i < bindings.size(); i++) {
				st.setObject(i + 1, bindings.get(i));
			}

			try (ResultSet rs = st.executeQuery()) {
				return copier.copy(rs);
			}
		}
	}

	/**
	 * Removes from the copied rows those for which the localFilter is not true.
	 *
	 * @return the number of rows removed
	 */
	private long applyLocalFilter(ExternalDataSourceConfiguration ds, OpenConnection targetConn, String qualifiedTmp)
			throws SQLException {

		String sql = generateLocalFilterDelete(qualifiedTmp, ds.getLocalFilter());

		try (Statement st = targetConn.createStatement()) {
			long removed = st.executeUpdate(sql);

			commit(targetConn);

			this.etlConf.warn(
					"External data source '" + ds.getName() + "': " + removed + " records removed by the localFilter");

			return removed;
		}
	}

	private void dropQuietly(OpenConnection conn, String qualifiedTable) {

		try {
			execute(conn, "DROP TABLE IF EXISTS " + qualifiedTable);
		} catch (SQLException e) {
			this.etlConf.warn("Could not drop the temporary table " + qualifiedTable + ": " + e.getMessage());
		}
	}

	/**
	 * Validates a list of external data sources, including the uniqueness of names
	 * and local tables.
	 *
	 * @throws EtlConfException if any issue is found
	 */
	public static void validate(List<ExternalDataSourceConfiguration> dataSources) {
		List<String> issues = new ArrayList<>();

		Set<String> names = new HashSet<>();
		Set<String> tables = new HashSet<>();

		for (ExternalDataSourceConfiguration ds : dataSources) {

			if (ds == null) {
				issues.add("externalDataSources contains an empty entry");
				continue;
			}

			issues.addAll(ds.validate());

			if (ds.getName() != null && !names.add(ds.getName().toLowerCase())) {
				issues.add("externalDataSource '" + ds.getName() + "' is duplicated");
			}

			if (ds.getMaterialization() != null && ds.getMaterialization().getTable() != null
					&& !tables.add(normalizeTable(ds.getMaterialization()))) {
				issues.add("externalDataSource '" + ds.getName() + "': the local table '"
						+ ds.getMaterialization().getTable() + "' is used by another external data source");
			}
		}

		if (!issues.isEmpty()) {
			throw new EtlConfException("Invalid externalDataSources:\n - " + String.join("\n - ", issues));
		}
	}

	private static String normalizeTable(ExternalDataSourceMaterialization m) {
		String[] parts = ExternalDataSourceSqlNames.splitQualified(m.getTable());

		return (m.getConnector() == null ? "" : m.getConnector()) + "|"
				+ (parts[0] == null ? "" : parts[0].toLowerCase()) + "." + parts[1].toLowerCase();
	}

	private static Map<String, Set<Object>> newBatch(List<String> params) {
		Map<String, Set<Object>> batch = new HashMap<>();

		for (String param : params) {
			batch.put(param, new LinkedHashSet<>());
		}

		return batch;
	}

	private static long countRows(OpenConnection conn, String qualifiedTable) throws SQLException {

		try (Statement st = conn.createStatement();
				ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM " + qualifiedTable)) {
			return rs.next() ? rs.getLong(1) : 0;
		}
	}

	static String generateLocalFilterDelete(String qualifiedTmp, String localFilter) {
		return "DELETE ext FROM " + qualifiedTmp + " ext WHERE NOT COALESCE((" + localFilter + "), 0)";
	}

	private static String readCreateTable(OpenConnection conn, String table) throws SQLException {

		try (Statement st = conn.createStatement();
				ResultSet rs = st
						.executeQuery("SHOW CREATE TABLE " + ExternalDataSourceSqlNames.quoteQualified(table))) {

			if (!rs.next()) {
				throw new EtlExceptionImpl("The definition of the table " + table + " was not found");
			}

			return rs.getString(2);
		}
	}

	static List<ExternalDataSourceSqlNames.ColumnSpec> extractColumns(ResultSetMetaData md) throws SQLException {
		List<ExternalDataSourceSqlNames.ColumnSpec> columns = new ArrayList<>();

		Set<String> names = new HashSet<>();

		for (int i = 1; i <= md.getColumnCount(); i++) {
			String name = md.getColumnLabel(i);

			if (!utilities.stringHasValue(name)) {
				name = md.getColumnName(i);
			}

			if (!names.add(name.toLowerCase())) {
				throw new EtlExceptionImpl("The column '" + name + "' is duplicated on the external data source query."
						+ " Use aliases to give distinct names to the columns");
			}

			columns.add(new ExternalDataSourceSqlNames.ColumnSpec(name, ExternalDataSourceSqlNames.generateColumnType(
					md.getColumnTypeName(i), md.getColumnType(i), md.getPrecision(i), md.getScale(i))));
		}

		return columns;
	}

	private static long copyRows(ResultSet rs, ResultSetMetaData md, OpenConnection targetConn, String qualifiedTable,
			int batchSize) throws SQLException {
		return copyRows(rs, md, targetConn, qualifiedTable, batchSize, null);
	}

	/**
	 * @param duplicateKeyColumn when not null, rows whose primary key was already
	 *                           copied are ignored (ON DUPLICATE KEY UPDATE col =
	 *                           col). Used with localKeys, where different batches
	 *                           can bring the same external row.
	 */
	private static long copyRows(ResultSet rs, ResultSetMetaData md, OpenConnection targetConn, String qualifiedTable,
			int batchSize, String duplicateKeyColumn) throws SQLException {

		int columnCount = md.getColumnCount();

		StringBuilder cols = new StringBuilder();
		StringBuilder params = new StringBuilder();
		String sql;
		long rows = 0;
		int inBatch = 0;

		for (int i = 1; i <= columnCount; i++) {
			String name = md.getColumnLabel(i);

			if (!utilities.stringHasValue(name)) {
				name = md.getColumnName(i);
			}

			cols.append(i > 1 ? ", " : "").append(ExternalDataSourceSqlNames.quote(name));
			params.append(i > 1 ? ", " : "").append("?");
		}

		sql = "INSERT INTO " + qualifiedTable + " (" + cols + ") VALUES (" + params + ")";

		if (duplicateKeyColumn != null) {
			String col = ExternalDataSourceSqlNames.quote(duplicateKeyColumn);

			sql += " ON DUPLICATE KEY UPDATE " + col + " = " + col;
		}

		try (PreparedStatement insert = targetConn.prepareStatement(sql)) {

			while (rs.next()) {

				for (int i = 1; i <= columnCount; i++) {
					insert.setObject(i, rs.getObject(i));
				}

				insert.addBatch();

				inBatch++;
				rows++;

				if (inBatch >= batchSize) {
					insert.executeBatch();

					commit(targetConn);

					inBatch = 0;
				}
			}

			if (inBatch > 0) {
				insert.executeBatch();

				commit(targetConn);
			}
		}

		return rows;
	}

	private static void commit(OpenConnection conn) throws SQLException {

		if (!conn.getAutoCommit()) {
			conn.commit();
		}
	}

	private static void execute(OpenConnection conn, String sql) throws SQLException {

		try (Statement st = conn.createStatement()) {
			st.execute(sql);
		}
	}

	/**
	 * Copies the external rows of a batch of local keys
	 */
	private interface KeysBatchLoader {

		long load(Map<String, Set<Object>> batch) throws SQLException;
	}

	private interface ResultCopier {

		long copy(ResultSet rows) throws SQLException;
	}
}
