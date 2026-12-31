package org.openmrs.module.epts.etl.external;

import java.io.IOException;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.base.BaseDAO;
import org.openmrs.module.epts.etl.utilities.db.ColumnValues;
import org.openmrs.module.epts.etl.utilities.db.DBUtilities;
import org.openmrs.module.epts.etl.utilities.db.dialect.SqlIdentifiers;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;
import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseDialect;

/**
 * Copies the rows of a query to a table when the source and the target are not
 * both MySQL. The columns use types which exist on all the engines.
 */
class PortableTableCopier {

	private final DatabaseDialect sourceDialect;

	private final OpenConnection targetConn;

	private final DatabaseDialect targetDialect;

	private final String targetTable;

	private final List<String> primaryKey;

	private List<Field> columns;

	/**
	 * The keys already copied. Different batches of local keys can bring the same
	 * row
	 */
	private final Set<List<Object>> copiedKeys = new HashSet<>();

	PortableTableCopier(DatabaseDialect sourceDialect, OpenConnection targetConn, String targetTable,
			List<String> primaryKey) {
		this.sourceDialect = sourceDialect;
		this.targetConn = targetConn;
		this.targetDialect = targetConn.getDialect();
		this.targetTable = targetTable;
		this.primaryKey = new ArrayList<>();

		if (primaryKey != null) {

			for (String column : primaryKey) {
				this.primaryKey.add(ExternalDataSourceSqlNames.splitQualified(column)[1]);
			}
		}
	}

	/**
	 * Creates the table with the columns of the query. Does nothing if it was
	 * already created by this object.
	 */
	void createTable(ResultSetMetaData metadata) throws SQLException {
		List<String> definitions = new ArrayList<>();

		if (this.columns != null) {
			return;
		}

		this.columns = this.describeColumns(metadata);

		for (int i = 0; i < this.columns.size(); i++) {
			Field column = this.columns.get(i);
			boolean key = this.isKey(column.getName());

			definitions.add(this.targetDialect.defineColumn(
					column.getName(), this.targetDialect.getColumnType(column.getDataType(),
							metadata.getPrecision(i + 1), metadata.getScale(i + 1), key),
					key ? "NOT NULL" : "NULL", null));
		}

		if (!this.primaryKey.isEmpty()) {
			List<String> quoted = new ArrayList<>();

			for (String column : this.primaryKey) {
				quoted.add(ExternalDataSourceSqlNames.quote(column));
			}

			definitions.add("PRIMARY KEY (" + String.join(", ", quoted) + ")");
		}

		BaseDAO.executeBatch(this.targetConn,
				"CREATE TABLE " + this.targetTable + " (\n" + String.join(",\n", definitions) + "\n)");
	}

	private List<Field> describeColumns(ResultSetMetaData metadata) throws SQLException {
		Set<String> names = new HashSet<>();
		List<Field> described = new ArrayList<>();

		for (int i = 1; i <= metadata.getColumnCount(); i++) {
			String name = this.sourceDialect.toEtlName(metadata.getColumnLabel(i));

			if (name == null || name.isEmpty()) {
				throw new EtlExceptionImpl("The column " + i
						+ " of the external data source query has no name. Use an alias to give it one");
			}

			if (!names.add(name.toLowerCase())) {
				throw new EtlExceptionImpl("The column '" + name + "' is duplicated on the external data source query."
						+ " Use aliases to give distinct names to the columns");
			}

			described.add(Field.fastCreateWithType(name, this.sourceDialect.getCanonicalType(metadata, i)));
		}

		return described;
	}

	private boolean isKey(String column) {

		for (String key : this.primaryKey) {

			if (key.equalsIgnoreCase(column)) {
				return true;
			}
		}

		return false;
	}

	/**
	 * @return the number of rows copied
	 */
	long copyRows(ResultSet source, int batchSize, boolean ignoreRepeatedKeys) throws SQLException {
		List<String> names = new ArrayList<>();
		List<String> markers = new ArrayList<>();
		List<Integer> keyPositions = new ArrayList<>();
		long rows = 0;
		int inBatch = 0;

		for (int i = 0; i < this.columns.size(); i++) {
			String name = this.columns.get(i).getName();

			names.add(ExternalDataSourceSqlNames.quote(name));
			markers.add("?");

			if (ignoreRepeatedKeys && this.isKey(name)) {
				keyPositions.add(i);
			}
		}

		try (PreparedStatement insert = this.targetConn.prepareStatement("INSERT INTO " + this.targetTable + " ("
				+ String.join(", ", names) + ") VALUES (" + String.join(", ", markers) + ")")) {

			while (source.next()) {
				Object[] values = this.readRow(source);

				if (!keyPositions.isEmpty() && !this.copiedKeys.add(this.extractKey(values, keyPositions))) {
					continue;
				}

				this.loadParameters(insert, values);
				insert.addBatch();

				inBatch++;
				rows++;

				if (inBatch >= batchSize) {
					this.save(insert);

					inBatch = 0;
				}
			}

			if (inBatch > 0) {
				this.save(insert);
			}
		}

		return rows;
	}

	private void loadParameters(PreparedStatement insert, Object[] values) throws SQLException {

		try {
			BaseDAO.loadParamsToStatment(insert, values, this.targetConn);
		} catch (IOException e) {
			throw new SQLException(e);
		}
	}

	private void save(PreparedStatement insert) throws SQLException {
		insert.executeBatch();

		if (!this.targetConn.getAutoCommit()) {
			this.targetConn.commit();
		}
	}

	private Object[] readRow(ResultSet source) throws SQLException {
		ResultSetMetaData metadata = source.getMetaData();
		Object[] values = new Object[this.columns.size()];

		for (int i = 0; i < values.length; i++) {
			Field column = this.columns.get(i);

			if ("TIME".equalsIgnoreCase(column.getDataType())) {
				values[i] = source.getString(i + 1);
			} else {
				values[i] = this.targetDialect.adaptValue(
						ColumnValues.read(source, metadata.getColumnLabel(i + 1), column.getDataType()),
						this.describeTarget(column));
			}
		}

		return values;
	}

	/**
	 * The booleans are kept as 0 or 1
	 */
	private Field describeTarget(Field column) {
		return "BIT".equalsIgnoreCase(column.getDataType()) ? Field.fastCreateWithType(column.getName(), "INT")
				: column;
	}

	private List<Object> extractKey(Object[] values, List<Integer> positions) {
		List<Object> key = new ArrayList<>();

		for (Integer position : positions) {
			key.add(values[position]);
		}

		return key;
	}

	/**
	 * Removes the rows for which the condition is not true. The rows are known as
	 * "ext" on the condition.
	 */
	long applyFilter(String condition) throws SQLException {
		String sql = this.targetDialect.getType().issSqlServer() ? "DELETE ext FROM " + this.targetTable + " ext"
				: "DELETE FROM " + this.targetTable + " ext";

		try (PreparedStatement statement = this.targetConn
				.prepareStatement(sql + " WHERE CASE WHEN (" + condition + ") THEN 1 ELSE 0 END = 0")) {
			long removed = statement.executeUpdate();

			if (!this.targetConn.getAutoCommit()) {
				this.targetConn.commit();
			}

			return removed;
		}
	}

	void createIndexes(String table, List<String> indexes) throws SQLException {
		// The table being replaced still has its own indexes, so the names are always
		// new
		String suffix = Long.toString(System.currentTimeMillis(), Character.MAX_RADIX);

		for (int i = 0; i < indexes.size(); i++) {
			List<String> quoted = new ArrayList<>();

			for (String column : ExternalDataSourceSqlNames.parseIndexColumns(indexes.get(i))) {
				quoted.add(ExternalDataSourceSqlNames.quote(column));
			}

			BaseDAO.executeBatch(this.targetConn, this.targetDialect.defineIndex(this.targetTable,
					SqlIdentifiers.shorten(table, "_x" + i + suffix), String.join(", ", quoted)));
		}
	}

	/**
	 * Replaces the table by its new copy
	 */
	static void replaceTable(OpenConnection conn, String schema, String table, String newTable, String oldTable)
			throws SQLException {

		DatabaseDialect dialect = conn.getDialect();

		if (DBUtilities.isTableExists(schema, table, conn)) {
			dialect.renameTable(schema, table, oldTable, conn);
		}

		dialect.renameTable(schema, newTable, table, conn);

		if (!conn.getAutoCommit()) {
			conn.commit();
		}

		PortableTableCopier.dropTable(conn, schema, oldTable);
	}

	static void dropTable(OpenConnection conn, String schema, String table) throws SQLException {

		if (DBUtilities.isTableExists(schema, table, conn)) {
			BaseDAO.executeBatch(conn, "DROP TABLE " + ExternalDataSourceSqlNames.quoteQualified(schema, table));

			if (!conn.getAutoCommit()) {
				conn.commit();
			}
		}
	}

	/**
	 * @return the columns of the primary key of a table
	 */
	static List<String> findPrimaryKey(OpenConnection conn, String schema, String table) throws SQLException {
		DatabaseDialect dialect = conn.getDialect();
		Map<Short, String> columns = new TreeMap<>();

		try (ResultSet result = conn.getMetaData().getPrimaryKeys(dialect.getMetadataCatalog(schema, conn),
				dialect.getMetadataSchema(schema), dialect.toStoredName(table))) {

			while (result.next()) {
				columns.put(result.getShort("KEY_SEQ"), dialect.toEtlName(result.getString("COLUMN_NAME")));
			}
		}

		return new ArrayList<>(columns.values());
	}

	/**
	 * @return the indexes of a table, each one with its columns separated by comma.
	 *         The index of the primary key is not included.
	 */
	static List<String> findIndexes(OpenConnection conn, String schema, String table, List<String> primaryKey)
			throws SQLException {
		DatabaseDialect dialect = conn.getDialect();
		Map<String, List<String>> indexes = new LinkedHashMap<>();
		List<String> found = new ArrayList<>();

		try (ResultSet result = conn.getMetaData().getIndexInfo(dialect.getMetadataCatalog(schema, conn),
				dialect.getMetadataSchema(schema), dialect.toStoredName(table), false, true)) {

			while (result.next()) {
				String column = result.getString("COLUMN_NAME");

				if (result.getShort("TYPE") != DatabaseMetaData.tableIndexStatistic && column != null) {
					indexes.computeIfAbsent(result.getString("INDEX_NAME"), name -> new ArrayList<>())
							.add(dialect.toEtlName(column));
				}
			}
		}

		for (List<String> columns : indexes.values()) {
			String index = String.join(",", columns);
			boolean validNames = columns.stream()
					.allMatch(column -> ExternalDataSourceSqlNames.isValidIdentifier(column, false));

			// An index on an expression has no column to copy
			if (validNames && !columns.equals(primaryKey) && !found.contains(index)) {
				found.add(index);
			}
		}

		return found;
	}
}
