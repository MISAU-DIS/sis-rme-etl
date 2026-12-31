package org.openmrs.module.epts.etl.utilities.db.dialect;

import java.sql.Connection;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.openmrs.module.epts.etl.conf.types.DbmsType;
import org.openmrs.module.epts.etl.utilities.DateAndTimeUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionIsolationLevel;

public class PostgreSqlDialect extends DatabaseDialect {

	@Override
	public DbmsType getType() {
		return DbmsType.POSTGRESQL;
	}

	@Override
	public String getDisplayName() {
		return "PostgreSQL";
	}

	@Override
	public String getCurrentDatabaseQuery() {
		return "SELECT current_database()";
	}

	@Override
	public String getCurrentTimestampQuery() {
		return "SELECT CURRENT_TIMESTAMP";
	}

	@Override
	public boolean isDdlTransactional() {
		return true;
	}

	@Override
	public int getMaxParameters() {
		return 65535;
	}

	@Override
	public String getAutoIncrementColumnType() {
		return "BIGSERIAL NOT NULL";
	}

	@Override
	public String getTextType() {
		return "TEXT";
	}

	@Override
	public String getBinaryType() {
		return "BYTEA";
	}

	@Override
	public String getDateTimeType() {
		return "TIMESTAMP";
	}

	@Override
	public boolean acceptsUri(String connectionUri) {
		return connectionUri.toUpperCase().contains("POSTGRES");
	}

	@Override
	public String determineDefaultSchema(String connectionUri, String userName) {
		int parameters = connectionUri.indexOf('?');
		String schema = parameters < 0 ? null
				: DatabaseDialect.getUriParameter(connectionUri.substring(parameters + 1), "&", "currentSchema");

		return schema == null || schema.isEmpty() ? "public" : schema.split(",")[0];
	}

	/**
	 * The texts are sent without type, so they can be written on any column (uuid,
	 * json, enum, ...)
	 */
	@Override
	public Map<String, String> getConnectionProperties() {
		Map<String, String> properties = new HashMap<>();

		properties.put("stringtype", "unspecified");

		// As in MySQL, a statement does not wait forever for a lock
		properties.put("options", "-c lock_timeout=50s");

		return properties;
	}

	@Override
	public boolean supportsIsolationLevel(DBConnectionIsolationLevel level) {
		return level != DBConnectionIsolationLevel.TRANSACTION_NONE;
	}

	@Override
	public boolean abortsTransactionOnError() {
		return true;
	}

	@Override
	public String paginate(String select, int startAt, int qtyRecords) {
		return select + " LIMIT " + qtyRecords + " OFFSET " + (startAt - 1);
	}

	@Override
	public String formatDateLiteral(Date date) {
		return "TIMESTAMP '" + DateAndTimeUtilities.formatToYYYYMMDD_HHMISS(date) + "'";
	}

	@Override
	public String formatBooleanLiteral(boolean value) {
		return value ? "TRUE" : "FALSE";
	}

	@Override
	public InsertStrategy getInsertStrategy(boolean generatedIdsRequired) {
		return InsertStrategy.MULTIPLE_ROWS;
	}

	@Override
	public String adaptInsertWithExplicitIds(String insertFirstPart) {
		return insertFirstPart + " OVERRIDING SYSTEM VALUE";
	}

	@Override
	public void restartIdentity(String schema, String tableName, String column, long value, Connection conn)
			throws SQLException {
		super.execute(conn,
				"SELECT setval(" + this.findSequence(schema, tableName, column) + ", " + value + ", false)");
	}

	@Override
	public void synchronizeIdentity(String schema, String tableName, String column, Connection conn)
			throws SQLException {
		String quotedColumn = super.quote(column);
		String sequence = this.findSequence(schema, tableName, column);
		String query = "SELECT setval(seq, max_id) FROM (SELECT " + sequence + "::regclass AS seq, (SELECT max("
				+ quotedColumn + ") FROM " + super.translate(DatabaseDialect.quoteForEtl(schema, tableName))
				+ ") AS max_id) info WHERE seq IS NOT NULL AND max_id > COALESCE(pg_sequence_last_value(seq), 0)";

		super.execute(conn, query);
	}

	@Override
	public boolean isIdentityColumn(String schema, String tableName, String column, ResultSetMetaData metadata,
			int position, Connection conn) throws SQLException {
		return metadata.isAutoIncrement(position);
	}

	/**
	 * Requires a superuser, or a user with permission to change
	 * session_replication_role
	 */
	@Override
	public boolean setForeignKeyChecks(boolean enabled, Connection conn) throws SQLException {
		super.execute(conn, "SET session_replication_role = " + (enabled ? "origin" : "replica"));

		return true;
	}

	@Override
	public String disableForeignKeys(String schema, String tableName, Connection conn) throws SQLException {
		this.setForeignKeyChecks(false, conn);

		return "SET session_replication_role = origin";
	}

	@Override
	public String getCanonicalType(ResultSetMetaData metadata, int position) throws SQLException {
		String type = metadata.getColumnTypeName(position);

		if (type != null) {

			switch (type.toLowerCase()) {
			case "text":
			case "json":
			case "jsonb":
			case "xml":
				return "TEXT";

			case "uuid":
				return "CHAR";

			case "bit":
			case "varbit":
				return "VARCHAR";

			case "money":
				return "VARCHAR";

			default:
				break;
			}
		}

		return super.getCanonicalType(metadata, position);
	}

	@Override
	public void createSchema(String schema, Connection conn) throws SQLException {
		super.execute(conn, "CREATE SCHEMA IF NOT EXISTS " + SqlIdentifiers.quoteIfNeeded(schema));
	}

	@Override
	public boolean isSchemaExists(String schema, Connection conn) throws SQLException {
		return super.exists(conn, "SELECT 1 FROM pg_namespace WHERE nspname = ?", schema);
	}

	/**
	 * Finds tables, partitioned tables, views and foreign tables
	 */
	@Override
	public boolean isTableExists(String schema, String tableName, Connection conn) throws SQLException {
		String query = "SELECT 1 FROM pg_class c INNER JOIN pg_namespace n ON n.oid = c.relnamespace"
				+ " WHERE c.relkind IN ('r', 'p', 'v', 'm', 'f') AND n.nspname = ? AND c.relname = ?";

		return super.exists(conn, query, schema, tableName);
	}

	@Override
	public boolean isIndexExists(String schema, String tableName, String indexName, Connection conn)
			throws SQLException {
		return super.exists(conn, "SELECT 1 FROM pg_indexes WHERE schemaname = ? AND tablename = ? AND indexname = ?",
				schema, tableName, indexName);
	}

	@Override
	public boolean isTriggerExists(String schema, String tableName, String triggerName, Connection conn)
			throws SQLException {
		String query = "SELECT 1 FROM pg_trigger t INNER JOIN pg_class c ON c.oid = t.tgrelid"
				+ " INNER JOIN pg_namespace n ON n.oid = c.relnamespace"
				+ " WHERE n.nspname = ? AND c.relname = ? AND t.tgname = ?";

		return super.exists(conn, query, schema, tableName, triggerName);
	}

	@Override
	public String getServerUri(String connectionUri) {
		int parameters = connectionUri.indexOf('?');
		String address = DatabaseDialect.removeUriParameters(connectionUri);

		return address.substring(0, address.lastIndexOf('/') + 1) + "postgres"
				+ (parameters < 0 ? "" : connectionUri.substring(parameters));
	}

	@Override
	public String getDatabaseName(String connectionUri) {
		String address = DatabaseDialect.removeUriParameters(connectionUri);

		return address.substring(address.lastIndexOf('/') + 1);
	}

	@Override
	public List<String> getCreateDatabaseCommands(String database) {
		return Collections.singletonList("CREATE DATABASE `" + database + "`");
	}

	@Override
	public List<String> getDropDatabaseCommands(String database) {
		return Collections.singletonList("DROP DATABASE IF EXISTS `" + database + "`");
	}

	@Override
	public boolean isDuplicateKey(int errorCode, String sqlState) {
		return "23505".equals(sqlState);
	}

	@Override
	public boolean isForeignKeyViolation(int errorCode, String sqlState) {
		return "23503".equals(sqlState);
	}

	@Override
	public boolean isCheckViolation(int errorCode, String sqlState) {
		return "23514".equals(sqlState);
	}

	@Override
	public boolean isNotNullViolation(int errorCode, String sqlState) {
		return "23502".equals(sqlState);
	}

	/**
	 * Includes the transactions canceled by the engine because of another one
	 */
	@Override
	public boolean isDeadlock(int errorCode, String sqlState) {
		return "40P01".equals(sqlState) || "40001".equals(sqlState);
	}

	@Override
	public boolean isLockTimeout(int errorCode, String sqlState) {
		return "55P03".equals(sqlState);
	}

	@Override
	public boolean isObjectNotFound(int errorCode, String sqlState) {
		return "42P01".equals(sqlState);
	}

	@Override
	public boolean isObjectAlreadyExists(int errorCode, String sqlState) {
		return "42P07".equals(sqlState) || "42P06".equals(sqlState) || "42710".equals(sqlState);
	}

	@Override
	public boolean isUnknownDatabase(int errorCode, String sqlState) {
		return "3D000".equals(sqlState);
	}

	@Override
	public boolean isAccessDenied(int errorCode, String sqlState) {
		return "42501".equals(sqlState) || "25006".equals(sqlState);
	}

	private String findSequence(String schema, String tableName, String column) {
		String table = super.quote(schema) + "." + super.quote(tableName);

		return "pg_get_serial_sequence(" + super.formatStringLiteral(table) + ", "
				+ super.formatStringLiteral(super.toStoredName(column)) + ")";
	}
}
