package org.openmrs.module.epts.etl.utilities.db.dialect;

import java.sql.PreparedStatement;
import java.sql.Connection;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.openmrs.module.epts.etl.conf.types.DbmsType;
import org.openmrs.module.epts.etl.utilities.DateAndTimeUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionIsolationLevel;

public class SqlServerDialect extends DatabaseDialect {

	/**
	 * Code of the type datetimeoffset on the driver of SQL Server
	 */
	private static final int DATETIMEOFFSET = -155;

	@Override
	public DbmsType getType() {
		return DbmsType.SQLSERVER;
	}

	@Override
	public String getDisplayName() {
		return "SQL Server";
	}

	/**
	 * As in MySQL, a statement does not wait forever for a lock
	 */
	@Override
	public Map<String, String> getConnectionProperties() {
		return Collections.singletonMap("lockTimeout", "50000");
	}

	@Override
	public String getCurrentDatabaseQuery() {
		return "SELECT DB_NAME()";
	}

	@Override
	public String getCurrentTimestampQuery() {
		return "SELECT SYSDATETIME()";
	}

	@Override
	public boolean isDdlTransactional() {
		return true;
	}

	@Override
	protected String getOpenQuote() {
		return "[";
	}

	@Override
	protected String getCloseQuote() {
		return "]";
	}

	@Override
	public int getMaxParameters() {
		return 2090;
	}

	@Override
	public int getMaxRowsPerInsert() {
		return 1000;
	}

	@Override
	public String getAutoIncrementColumnType() {
		return "BIGINT IDENTITY(1,1) NOT NULL";
	}

	@Override
	public String getTextType() {
		return "NVARCHAR(MAX)";
	}

	@Override
	public String getBinaryType() {
		return "VARBINARY(MAX)";
	}

	@Override
	public String getDateTimeType() {
		return "DATETIME2";
	}

	@Override
	public boolean acceptsUri(String connectionUri) {
		String uri = connectionUri.toUpperCase();

		return uri.contains("SQLSERVER") || uri.contains("SQL SERVER");
	}

	@Override
	public String determineDefaultSchema(String connectionUri, String userName) {
		return "dbo";
	}

	@Override
	public boolean isSameServer(String connectionUri, String otherConnectionUri) {
		return SqlServerDialect.getAddress(connectionUri)
				.equalsIgnoreCase(SqlServerDialect.getAddress(otherConnectionUri))
				&& this.getDatabaseName(connectionUri).equalsIgnoreCase(this.getDatabaseName(otherConnectionUri));
	}

	@Override
	public boolean supportsIsolationLevel(DBConnectionIsolationLevel level) {
		return level != DBConnectionIsolationLevel.TRANSACTION_NONE;
	}

	@Override
	public boolean supportsSavepointRelease() {
		return false;
	}

	/**
	 * SQL Server only selects a range of an ordered query
	 */
	@Override
	public String paginate(String select, int startAt, int qtyRecords) {
		String range = " OFFSET " + (startAt - 1) + " ROWS FETCH NEXT " + qtyRecords + " ROWS ONLY";

		if (SqlQueryStructure.hasOrderBy(select)) {
			return select + range;
		}

		return "SELECT * FROM (" + select + ") MYSUBQUERY ORDER BY (SELECT NULL)" + range;
	}

	@Override
	public String formatDateLiteral(Date date) {
		return "CONVERT(datetime2, '" + DateAndTimeUtilities.formatToYYYYMMDD_HHMISS(date) + "', 120)";
	}

	@Override
	public String formatStringLiteral(String value) {
		return "N" + super.formatStringLiteral(value);
	}

	/**
	 * With more than one record, SQL Server does not guarantee the order of the
	 * generated ids
	 */
	@Override
	public InsertStrategy getInsertStrategy(boolean generatedIdsRequired) {
		return generatedIdsRequired ? InsertStrategy.ONE_BY_ONE : InsertStrategy.JDBC_BATCH;
	}

	@Override
	public void beforeInsertWithExplicitIds(String fullTableName, Connection conn) throws SQLException {
		this.setIdentityInsert(fullTableName, "ON", conn);
	}

	@Override
	public void afterInsertWithExplicitIds(String fullTableName, Connection conn) throws SQLException {
		this.setIdentityInsert(fullTableName, "OFF", conn);
	}

	private void setIdentityInsert(String fullTableName, String status, Connection conn) throws SQLException {
		String table = super.translate(fullTableName);

		super.execute(conn, "IF OBJECTPROPERTY(OBJECT_ID(" + this.formatStringLiteral(table)
				+ "), 'TableHasIdentity') = 1 SET IDENTITY_INSERT " + table + " " + status);
	}

	@Override
	public void restartIdentity(String schema, String tableName, String column, long value, Connection conn)
			throws SQLException {
		String table = super.translate(DatabaseDialect.quoteForEtl(schema, tableName));
		boolean used = super.exists(conn,
				"SELECT 1 FROM sys.identity_columns WHERE object_id = OBJECT_ID(?)" + " AND last_value IS NOT NULL",
				table);

		// A table which never had records starts with the given value. The others start
		// with the next one.
		super.execute(conn, "DBCC CHECKIDENT (" + this.formatStringLiteral(table) + ", RESEED, "
				+ (used ? value - 1 : value) + ") WITH NO_INFOMSGS");
	}

	@Override
	public boolean isIdentityColumn(String schema, String tableName, String column, ResultSetMetaData metadata,
			int position, Connection conn) throws SQLException {
		return metadata.isAutoIncrement(position);
	}

	@Override
	public String disableForeignKeys(String schema, String tableName, Connection conn) throws SQLException {
		String table = DatabaseDialect.quoteForEtl(schema, tableName);
		String constraints = super.concatNames(conn,
				"SELECT name FROM sys.foreign_keys WHERE parent_object_id = OBJECT_ID(?) AND is_disabled = 0",
				super.translate(table));

		if (constraints.isEmpty()) {
			return null;
		}

		super.execute(conn, "ALTER TABLE " + table + " NOCHECK CONSTRAINT " + constraints);

		return "ALTER TABLE " + table + " WITH CHECK CHECK CONSTRAINT " + constraints;
	}

	@Override
	public String getCanonicalType(ResultSetMetaData metadata, int position) throws SQLException {
		String type = metadata.getColumnTypeName(position);

		if (metadata.getColumnType(position) == DATETIMEOFFSET) {
			return "DATETIME";
		}

		if ("uniqueidentifier".equalsIgnoreCase(type)) {
			return "CHAR";
		}

		return super.getCanonicalType(metadata, position);
	}

	@Override
	public String getVarcharType(int length) {
		return length > 4000 ? this.getTextType() : "NVARCHAR(" + length + ")";
	}

	@Override
	public void renameTable(String schema, String tableName, String newName, Connection conn) throws SQLException {

		try (PreparedStatement statement = conn.prepareStatement("EXEC sp_rename ?, ?")) {
			statement.setString(1, super.quote(schema) + "." + super.quote(tableName));
			statement.setString(2, newName);
			statement.execute();
		}
	}

	@Override
	public void createSchema(String schema, Connection conn) throws SQLException {
		super.execute(conn, "CREATE SCHEMA " + SqlIdentifiers.quoteIfNeeded(schema));
	}

	@Override
	public boolean isSchemaExists(String schema, Connection conn) throws SQLException {
		return super.exists(conn, "SELECT 1 FROM sys.schemas WHERE name = ?", schema);
	}

	/**
	 * A unique constraint of SQL Server only accepts one record without value
	 */
	@Override
	public String defineUniqueKey(String name, String columns) {
		StringBuilder filter = new StringBuilder();

		for (String column : columns.split(",")) {
			filter.append(filter.length() == 0 ? "" : " AND ").append(column.trim()).append(" IS NOT NULL");
		}

		return "INDEX " + SqlIdentifiers.quoteIfNeeded(SqlIdentifiers.shorten(name)) + " UNIQUE (" + columns
				+ ") WHERE " + filter;
	}

	@Override
	public boolean isTableExists(String schema, String tableName, Connection conn) throws SQLException {
		return super.exists(conn, "SELECT 1 FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ?",
				schema, tableName);
	}

	@Override
	public boolean isIndexExists(String schema, String tableName, String indexName, Connection conn)
			throws SQLException {
		return super.exists(conn, "SELECT 1 FROM sys.indexes WHERE object_id = OBJECT_ID(?) AND name = ?",
				super.quote(schema) + "." + super.quote(tableName), indexName);
	}

	@Override
	public boolean isTriggerExists(String schema, String tableName, String triggerName, Connection conn)
			throws SQLException {
		return super.exists(conn, "SELECT 1 FROM sys.triggers WHERE parent_id = OBJECT_ID(?) AND name = ?",
				super.quote(schema) + "." + super.quote(tableName), triggerName);
	}

	@Override
	public String getServerUri(String connectionUri) {
		String uri = connectionUri.replaceAll("(?i);\\s*(databaseName|database)\\s*=[^;]*", "");

		return uri + (uri.endsWith(";") ? "" : ";") + "databaseName=master";
	}

	@Override
	public String getDatabaseName(String connectionUri) {
		String database = DatabaseDialect.getUriParameter(connectionUri, ";", "databaseName");

		if (database == null) {
			database = DatabaseDialect.getUriParameter(connectionUri, ";", "database");
		}

		return database == null ? "master" : database;
	}

	@Override
	public List<String> getCreateDatabaseCommands(String database) {
		return Collections.singletonList("CREATE DATABASE `" + database + "`");
	}

	@Override
	public List<String> getDropDatabaseCommands(String database) {
		String name = super.formatStringLiteral(database);

		return Arrays.asList(
				"IF DB_ID(" + name + ") IS NOT NULL ALTER DATABASE `" + database
						+ "` SET SINGLE_USER WITH ROLLBACK IMMEDIATE",
				"IF DB_ID(" + name + ") IS NOT NULL DROP DATABASE `" + database + "`");
	}

	@Override
	public boolean isDuplicateKey(int errorCode, String sqlState) {
		return errorCode == 2627 || errorCode == 2601;
	}

	/**
	 * SQL Server uses the same code for foreign keys and check constraints
	 */
	@Override
	public boolean isForeignKeyViolation(int errorCode, String sqlState) {
		return errorCode == 547;
	}

	@Override
	public boolean isCheckViolation(int errorCode, String sqlState) {
		return errorCode == 547;
	}

	@Override
	public boolean isNotNullViolation(int errorCode, String sqlState) {
		return errorCode == 515;
	}

	/**
	 * Includes the transactions canceled by the engine because of another one
	 */
	@Override
	public boolean isDeadlock(int errorCode, String sqlState) {
		return errorCode == 1205 || errorCode == 3960;
	}

	@Override
	public boolean isLockTimeout(int errorCode, String sqlState) {
		return errorCode == 1222;
	}

	@Override
	public boolean isObjectNotFound(int errorCode, String sqlState) {
		return errorCode == 208;
	}

	@Override
	public boolean isObjectAlreadyExists(int errorCode, String sqlState) {
		return errorCode == 2714 || errorCode == 1913;
	}

	@Override
	public boolean isUnknownDatabase(int errorCode, String sqlState) {
		return errorCode == 4060;
	}

	@Override
	public boolean isAccessDenied(int errorCode, String sqlState) {
		return errorCode == 229 || errorCode == 262 || errorCode == 2760 || errorCode == 3906 || errorCode == 15247;
	}

	private static String getAddress(String connectionUri) {
		return connectionUri.split(";")[0];
	}
}
