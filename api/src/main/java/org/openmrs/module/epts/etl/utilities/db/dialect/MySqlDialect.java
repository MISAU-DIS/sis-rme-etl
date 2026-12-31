package org.openmrs.module.epts.etl.utilities.db.dialect;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Collections;
import java.util.Date;
import java.util.List;

import org.openmrs.module.epts.etl.conf.types.DbmsType;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.utilities.DateAndTimeUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionIsolationLevel;

/**
 * MySQL and MariaDB
 */
public class MySqlDialect extends DatabaseDialect {

	@Override
	public DbmsType getType() {
		return DbmsType.MYSQL;
	}

	@Override
	public String getDisplayName() {
		return "MySQL";
	}

	@Override
	public DBConnectionIsolationLevel getDefaultIsolationLevel() {
		return DBConnectionIsolationLevel.TRANSACTION_REPEATABLE_READ;
	}

	@Override
	public String getCurrentDatabaseQuery() {
		return "SELECT DATABASE()";
	}

	@Override
	public String getCurrentTimestampQuery() {
		return "SELECT now()";
	}

	@Override
	protected String getOpenQuote() {
		return "`";
	}

	@Override
	protected String getCloseQuote() {
		return "`";
	}

	@Override
	public int getMaxParameters() {
		return 65535;
	}

	@Override
	public boolean isGeneratedKeyUpdatable() {
		return true;
	}

	@Override
	public String getAutoIncrementColumnType() {
		return "bigint NOT NULL AUTO_INCREMENT";
	}

	@Override
	protected String getPreciseDateTimeType() {
		return "DATETIME(6)";
	}

	@Override
	protected String getLongTextType() {
		return "LONGTEXT";
	}

	@Override
	protected String getLongBinaryType() {
		return "LONGBLOB";
	}

	@Override
	public String getTextType() {
		return "text";
	}

	@Override
	public String getBinaryType() {
		return "MEDIUMBLOB";
	}

	@Override
	public String getDateTimeType() {
		return "datetime";
	}

	@Override
	public String getTimestampType() {
		return "TIMESTAMP";
	}

	@Override
	public boolean acceptsUri(String connectionUri) {
		String uri = connectionUri.toUpperCase();

		return uri.contains("MYSQL") || uri.contains("MARIADB");
	}

	@Override
	public String determineDefaultSchema(String connectionUri, String userName) {
		return this.getDatabaseName(connectionUri);
	}

	/**
	 * In MySQL a query can use tables of any database of the server
	 */
	@Override
	public boolean isSameServer(String connectionUri, String otherConnectionUri) {
		return MySqlDialect.getHostAndPort(connectionUri).equals(MySqlDialect.getHostAndPort(otherConnectionUri));
	}

	/**
	 * The generated SQL is already valid
	 */
	@Override
	public String translate(String sql) {
		return sql;
	}

	@Override
	public String getMetadataCatalog(String schema, Connection conn) throws SQLException {
		return schema;
	}

	@Override
	public String paginate(String select, int startAt, int qtyRecords) {
		String query = select;

		if (select.contains("DISTINCT")) {
			query = " SELECT * " + " FROM (" + select + ") MYSUBQUERY ";
		}

		return query + " LIMIT " + (startAt - 1) + "," + qtyRecords;
	}

	@Override
	public String formatDateLiteral(Date date) {
		return "'" + DateAndTimeUtilities.formatToYYYYMMDD_HHMISS(date) + "'";
	}

	@Override
	public InsertStrategy getInsertStrategy(boolean generatedIdsRequired) {
		return InsertStrategy.MULTIPLE_ROWS;
	}

	@Override
	public PreparedStatement prepareInsert(String sql, String keyColumn, Connection conn) throws SQLException {
		return conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
	}

	@Override
	public Object adaptValue(Object value, Field column) {
		return value;
	}

	@Override
	public Object adaptParameter(Object value) {
		return value;
	}

	@Override
	public void restartIdentity(String schema, String tableName, String column, long value, Connection conn)
			throws SQLException {
		super.execute(conn,
				"ALTER TABLE " + DatabaseDialect.quoteForEtl(schema, tableName) + " AUTO_INCREMENT = " + value);
	}

	@Override
	public boolean isIdentityColumn(String schema, String tableName, String column, ResultSetMetaData metadata,
			int position, Connection conn) throws SQLException {
		return metadata.isAutoIncrement(position);
	}

	@Override
	public boolean setForeignKeyChecks(boolean enabled, Connection conn) throws SQLException {
		super.execute(conn, "SET FOREIGN_KEY_CHECKS=" + (enabled ? 1 : 0));

		return true;
	}

	@Override
	public String getCanonicalType(ResultSetMetaData metadata, int position) throws SQLException {
		return metadata.getColumnTypeName(position);
	}

	@Override
	public String getIntegerType(int precision) {
		return "INTEGER(" + precision + ")";
	}

	@Override
	public String defineUniqueKey(String name, String columns) {
		return "UNIQUE KEY " + SqlIdentifiers.shorten(name) + "(" + columns + ")";
	}

	@Override
	public String defineIndex(String fullTableName, String indexName, String columns) {
		return "ALTER TABLE " + fullTableName + " ADD INDEX " + SqlIdentifiers.shorten(indexName) + "(" + columns + ")";
	}

	@Override
	public void createSchema(String schema, Connection conn) throws SQLException {
		super.execute(conn, "CREATE DATABASE IF NOT EXISTS `" + schema + "`");
	}

	@Override
	public boolean isSchemaExists(String schema, Connection conn) throws SQLException {
		return super.exists(conn, "SELECT 1 FROM INFORMATION_SCHEMA.SCHEMATA WHERE SCHEMA_NAME = ?", schema);
	}

	@Override
	public boolean isTableExists(String schema, String tableName, Connection conn) throws SQLException {
		return super.exists(conn, "SELECT 1 FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = ? AND TABLE_NAME = ?",
				schema, tableName);
	}

	@Override
	public boolean isIndexExists(String schema, String tableName, String indexName, Connection conn)
			throws SQLException {
		String query = "SELECT 1 FROM INFORMATION_SCHEMA.STATISTICS WHERE INDEX_NAME = ?"
				+ " AND (? IS NULL OR TABLE_SCHEMA = ?) AND (? IS NULL OR TABLE_NAME = ?)";

		return super.exists(conn, query, indexName, schema, schema, tableName, tableName);
	}

	@Override
	public boolean isTriggerExists(String schema, String tableName, String triggerName, Connection conn)
			throws SQLException {
		return super.exists(conn,
				"SELECT 1 FROM INFORMATION_SCHEMA.TRIGGERS WHERE EVENT_OBJECT_SCHEMA = ? AND TRIGGER_NAME = ?", schema,
				triggerName);
	}

	@Override
	public String getServerUri(String connectionUri) {
		int start = connectionUri.indexOf("//") + 2;
		int slash = connectionUri.indexOf('/', start);
		int parameters = connectionUri.indexOf('?');

		if (slash < 0) {
			return connectionUri;
		}

		return connectionUri.substring(0, slash + 1) + (parameters < 0 ? "" : connectionUri.substring(parameters));
	}

	@Override
	public String getDatabaseName(String connectionUri) {
		String[] parts = DatabaseDialect.removeUriParameters(connectionUri).split("/");

		return parts[parts.length - 1];
	}

	@Override
	public List<String> getCreateDatabaseCommands(String database) {
		return Collections.singletonList("CREATE DATABASE IF NOT EXISTS `" + database + "`");
	}

	@Override
	public List<String> getDropDatabaseCommands(String database) {
		return Collections.singletonList("DROP DATABASE IF EXISTS `" + database + "`");
	}

	@Override
	public boolean isDuplicateKey(int errorCode, String sqlState) {
		return errorCode == 1062;
	}

	@Override
	public boolean isForeignKeyViolation(int errorCode, String sqlState) {
		return errorCode == 1452;
	}

	@Override
	public boolean isCheckViolation(int errorCode, String sqlState) {
		return errorCode == 3819 || errorCode == 4025;
	}

	@Override
	public boolean isNotNullViolation(int errorCode, String sqlState) {
		return errorCode == 1048;
	}

	@Override
	public boolean isDeadlock(int errorCode, String sqlState) {
		return errorCode == 1213;
	}

	@Override
	public boolean isLockTimeout(int errorCode, String sqlState) {
		return errorCode == 1205;
	}

	@Override
	public boolean isObjectNotFound(int errorCode, String sqlState) {
		return errorCode == 1146;
	}

	@Override
	public boolean isObjectAlreadyExists(int errorCode, String sqlState) {
		return errorCode == 1050 || errorCode == 1061;
	}

	@Override
	public boolean isUnknownDatabase(int errorCode, String sqlState) {
		return errorCode == 1049;
	}

	@Override
	public boolean isAccessDenied(int errorCode, String sqlState) {
		return errorCode == 1044 || errorCode == 1142 || errorCode == 1227 || errorCode == 1290 || errorCode == 1836;
	}

	private static String getHostAndPort(String connectionUri) {
		String[] parts = connectionUri.split("//");
		String address;

		if (parts.length < 2) {
			return connectionUri;
		}

		address = parts[1].split("[/?]")[0].toLowerCase().replaceFirst("^localhost", "127.0.0.1");

		return address.contains(":") ? address : address + ":3306";
	}
}
