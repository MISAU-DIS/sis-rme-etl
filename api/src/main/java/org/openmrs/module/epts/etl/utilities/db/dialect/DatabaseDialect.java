package org.openmrs.module.epts.etl.utilities.db.dialect;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.openmrs.module.epts.etl.conf.types.DbmsType;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.utilities.AttDefinedElements;
import org.openmrs.module.epts.etl.utilities.DateAndTimeUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionIsolationLevel;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

/**
 * Everything the ETL needs to know about one database engine. The rest of the
 * application never writes SQL for a specific engine: it asks the dialect of
 * the connection, obtained with {@link DatabaseDialects#of(Connection)}.
 * <p>
 * The ETL writes identifiers which need quoting between backticks. Each dialect
 * translates them to the quotes of its engine in {@link #translate(String)}.
 */
public abstract class DatabaseDialect {

	/*
	 * Identifiers
	 */

	/*
	 * Queries
	 */

	/*
	 * Writing
	 */

	/*
	 * Data types
	 */

	/*
	 * Definition of schemas and tables
	 */

	/*
	 * Databases
	 */

	/*
	 * Errors
	 */

	/*
	 * Common helpers
	 */

	/**
	 * The names longer than this are shortened by {@link SqlIdentifiers}, so they
	 * are valid in all the supported engines
	 */
	public static final int MAX_IDENTIFIER_LENGTH = 63;

	private static final int MAX_VARCHAR_LENGTH = 4000;

	private static final int KEY_LENGTH = 255;

	private static final int MAX_DECIMAL_PRECISION = 38;

	private static final int DEFAULT_DECIMAL_SCALE = 10;

	private static final int TIME_LENGTH = 30;

	public abstract DbmsType getType();

	/**
	 * @return the name of the engine as shown to the user
	 */
	public abstract String getDisplayName();

	/**
	 * @return the name of the optional module with the driver of this engine
	 */
	public String getDriverModule() {
		return "etl-driver-" + this.getType().name().toLowerCase();
	}

	public DBConnectionIsolationLevel getDefaultIsolationLevel() {
		return DBConnectionIsolationLevel.TRANSACTION_READ_COMMITTED;
	}

	/**
	 * @return the driver properties the ETL depends on. A property defined on the
	 *         connection address takes precedence
	 */
	public Map<String, String> getConnectionProperties() {
		return Collections.emptyMap();
	}

	public String getValidationQuery() {
		return "/* ping */ SELECT 1";
	}

	public abstract String getCurrentTimestampQuery();

	/**
	 * @return the query which returns the database in use. On Oracle, where a
	 *         connection has one schema for each user, it returns the schema.
	 */
	public abstract String getCurrentDatabaseQuery();

	/**
	 * @return true if the DDL statements are part of the current transaction and
	 *         must be committed
	 */
	public boolean isDdlTransactional() {
		return false;
	}

	public boolean isMysql() {
		return this.getType().isMysql();
	}

	protected String getOpenQuote() {
		return "\"";
	}

	protected String getCloseQuote() {
		return "\"";
	}

	/**
	 * @return the maximum quantity of parameters in one statement
	 */
	public abstract int getMaxParameters();

	/**
	 * @return the maximum quantity of records in one insert
	 */
	public int getMaxRowsPerInsert() {
		return Integer.MAX_VALUE;
	}

	/**
	 * @return true if an update can include the generated columns
	 */
	public boolean isGeneratedKeyUpdatable() {
		return false;
	}

	protected int getBinaryNullType() {
		return Types.VARBINARY;
	}

	public abstract String getAutoIncrementColumnType();

	public abstract String getTextType();

	public abstract String getBinaryType();

	public String getBigIntType() {
		return "BIGINT";
	}

	public abstract String getDateTimeType();

	public String getTimestampType() {
		return this.getDateTimeType();
	}

	/**
	 * @return the type for dates with fractions of a second
	 */
	protected String getPreciseDateTimeType() {
		return this.getDateTimeType();
	}

	protected String getLongTextType() {
		return this.getTextType();
	}

	protected String getLongBinaryType() {
		return this.getBinaryType();
	}

	/**
	 * @param connectionUri a JDBC address in any case
	 * @return true if the address belongs to this engine
	 */
	public abstract boolean acceptsUri(String connectionUri);

	/**
	 * @return the schema used when the connector does not define one
	 */
	public abstract String determineDefaultSchema(String connectionUri, String userName);

	/**
	 * @return true if tables of both addresses can be used in the same query
	 */
	public boolean isSameServer(String connectionUri, String otherConnectionUri) {
		return DatabaseDialect.removeUriParameters(connectionUri)
				.equalsIgnoreCase(DatabaseDialect.removeUriParameters(otherConnectionUri));
	}

	public boolean supportsIsolationLevel(DBConnectionIsolationLevel level) {
		return true;
	}

	/**
	 * @return true if any error invalidates the current transaction until it is
	 *         rolled back
	 */
	public boolean abortsTransactionOnError() {
		return false;
	}

	public boolean supportsSavepointRelease() {
		return true;
	}

	/**
	 * @param name the identifier as the ETL knows it
	 * @return the identifier as the engine stores it in its catalog
	 */
	public String toStoredName(String name) {
		return name;
	}

	/**
	 * @param storedName the identifier as the engine stores it in its catalog
	 * @return the identifier as the ETL knows it
	 */
	public String toEtlName(String storedName) {
		return storedName;
	}

	public String quote(String identifier) {
		String stored = this.toStoredName(identifier);
		String escaped = stored.replace(this.getCloseQuote(), this.getCloseQuote() + this.getCloseQuote());

		return this.getOpenQuote() + escaped + this.getCloseQuote();
	}

	/**
	 * Translates the SQL generated by the ETL to this engine: the identifiers
	 * between backticks get the quotes of the engine and the final semicolon is
	 * removed. The text inside literals, quoted identifiers and comments is never
	 * changed.
	 */
	public String translate(String sql) {
		return SqlTranslator.translate(sql, this);
	}

	protected boolean mustRemoveFinalSemicolon(String sql) {
		return true;
	}

	/**
	 * @return the catalog to use on {@link java.sql.DatabaseMetaData}
	 */
	public String getMetadataCatalog(String schema, Connection conn) throws SQLException {
		return conn.getCatalog();
	}

	/**
	 * @return the schema to use on {@link java.sql.DatabaseMetaData}
	 */
	public String getMetadataSchema(String schema) {
		return schema == null ? null : this.toStoredName(schema);
	}

	/**
	 * Selects the given range of a query, without any change on the query itself
	 *
	 * @param select     the query
	 * @param startAt    the position of the first record, starting from 1
	 * @param qtyRecords the quantity of records to select
	 */
	public abstract String paginate(String select, int startAt, int qtyRecords);

	public String limitToFirstRecord(String select) {
		return this.paginate(select, 1, 1);
	}

	/**
	 * @return true if a select distinct can return columns with long text or binary
	 *         content
	 */
	public boolean supportsDistinctOnLargeObjects() {
		return true;
	}

	public abstract String formatDateLiteral(Date date);

	public String formatBooleanLiteral(boolean value) {
		return value ? "1" : "0";
	}

	public String formatStringLiteral(String value) {
		return "'" + value.replace("'", "''") + "'";
	}

	public abstract InsertStrategy getInsertStrategy(boolean generatedIdsRequired);

	/**
	 * Creates a statement which returns the generated values of the given column
	 *
	 * @param keyColumn the generated column. Null if it is not known
	 */
	public PreparedStatement prepareInsert(String sql, String keyColumn, Connection conn) throws SQLException {

		if (keyColumn == null) {
			return conn.prepareStatement(sql, Statement.NO_GENERATED_KEYS);
		}

		return conn.prepareStatement(sql, new String[] { this.toStoredName(keyColumn) });
	}

	/**
	 * Allows the ETL to write its own values on a generated column. It is called
	 * before the insert, on the same connection.
	 */
	public void beforeInsertWithExplicitIds(String fullTableName, Connection conn) throws SQLException {
	}

	/**
	 * Reverts {@link #beforeInsertWithExplicitIds(String, Connection)}
	 */
	public void afterInsertWithExplicitIds(String fullTableName, Connection conn) throws SQLException {
	}

	/**
	 * Changes the part of the insert which precedes the values when the ETL writes
	 * its own values on a generated column
	 */
	public String adaptInsertWithExplicitIds(String insertFirstPart) {
		return insertFirstPart;
	}

	/**
	 * Prepares a value to be written on a column. The engines which do not convert
	 * the values by themselves receive the type of the column.
	 */
	public Object adaptValue(Object value, Field column) {
		String type = column.getDataType();

		if (type == null) {
			return value;
		}

		if (value == null) {
			return AttDefinedElements.isClob(type) ? new TypedNull(this.getBinaryNullType()) : null;
		}

		if (AttDefinedElements.isBooleanType(type)) {
			return this.adaptBoolean(value);
		}

		if (value instanceof Boolean && !AttDefinedElements.isString(type)) {
			return ((Boolean) value) ? 1 : 0;
		}

		if (AttDefinedElements.isDateType(type) && value instanceof String) {
			return DatabaseDialect.parseDate((String) value, column);
		}

		if (AttDefinedElements.isString(type) && value instanceof Date) {
			return DateAndTimeUtilities.formatToYYYYMMDD_HHMISS((Date) value);
		}

		if (AttDefinedElements.isString(type) && value instanceof Number) {
			return DatabaseDialect.toPlainText((Number) value);
		}

		return value;
	}

	/**
	 * Sends a value to a statement
	 */
	public void setParameter(PreparedStatement statement, int position, Object value) throws SQLException {
		statement.setObject(position, this.adaptParameter(value));
	}

	/**
	 * Prepares a value to be sent to the driver
	 */
	public Object adaptParameter(Object value) {

		if (value instanceof Double) {
			Double number = (Double) value;

			// The exact text of the number is kept, as some engines round a double before
			// writing it on a decimal column
			if (!number.isNaN() && !number.isInfinite() && Math.abs(number) < 1e15
					&& (number == 0 || Math.abs(number) > 1e-15)) {
				return BigDecimal.valueOf(number);
			}
		}

		return value;
	}

	protected Object adaptBoolean(Object value) {
		Boolean converted = DatabaseDialect.toBoolean(value);

		return converted == null ? value : converted;
	}

	/**
	 * Defines the first value generated by the column of an empty table
	 */
	public abstract void restartIdentity(String schema, String tableName, String column, long value, Connection conn)
			throws SQLException;

	/**
	 * Makes sure the next generated value is greater than all the existing ones,
	 * after the ETL has written its own values
	 */
	public void synchronizeIdentity(String schema, String tableName, String column, Connection conn)
			throws SQLException {
	}

	public abstract boolean isIdentityColumn(String schema, String tableName, String column, ResultSetMetaData metadata,
			int position, Connection conn) throws SQLException;

	/**
	 * Enables or disables the verification of foreign keys on the current session
	 *
	 * @return false if the engine does not allow it
	 */
	public boolean setForeignKeyChecks(boolean enabled, Connection conn) throws SQLException {
		return false;
	}

	/**
	 * Disables the foreign keys of a table
	 *
	 * @return the command which enables them again. Null if there is nothing to
	 *         enable
	 */
	public String disableForeignKeys(String schema, String tableName, Connection conn) throws SQLException {
		throw new SQLException("The engine does not allow it");
	}

	/**
	 * Converts the type of a column to the vocabulary of the ETL, which is the same
	 * for all the engines: BIT, TINYINT, SMALLINT, INT, BIGINT, DECIMAL, FLOAT,
	 * DOUBLE, CHAR, VARCHAR, TEXT, DATE, TIME, DATETIME and BLOB.
	 */
	public String getCanonicalType(ResultSetMetaData metadata, int position) throws SQLException {

		switch (metadata.getColumnType(position)) {
		case Types.BIT:
		case Types.BOOLEAN:
			return "BIT";

		case Types.TINYINT:
		case Types.SMALLINT:
			return "SMALLINT";

		case Types.INTEGER:
			return "INT";

		case Types.BIGINT:
			return "BIGINT";

		case Types.NUMERIC:
		case Types.DECIMAL:
			return "DECIMAL";

		case Types.REAL:
			return "FLOAT";

		case Types.FLOAT:
		case Types.DOUBLE:
			return "DOUBLE";

		case Types.CHAR:
		case Types.NCHAR:
			return "CHAR";

		case Types.VARCHAR:
		case Types.NVARCHAR:
			return metadata.getPrecision(position) > 8000 ? "TEXT" : "VARCHAR";

		case Types.LONGVARCHAR:
		case Types.LONGNVARCHAR:
		case Types.CLOB:
		case Types.NCLOB:
		case Types.SQLXML:
			return "TEXT";

		case Types.DATE:
			return "DATE";

		case Types.TIME:
		case Types.TIME_WITH_TIMEZONE:
			return "TIME";

		case Types.TIMESTAMP:
		case Types.TIMESTAMP_WITH_TIMEZONE:
			return "DATETIME";

		case Types.BINARY:
		case Types.VARBINARY:
		case Types.LONGVARBINARY:
		case Types.BLOB:
			return "BLOB";

		default:
			return "VARCHAR";
		}
	}

	public String getVarcharType(int length) {
		return "VARCHAR(" + length + ")";
	}

	public String getIntegerType(int precision) {
		return "INTEGER";
	}

	public String getDecimalType(int precision, int scale) {
		return "DECIMAL(" + precision + ", " + scale + ")";
	}

	public String getNumericType(int precision) {
		return "NUMERIC(" + precision + ")";
	}

	/**
	 * Determines the type of a column which keeps a copy of another one, which can
	 * be of another engine
	 *
	 * @param canonicalType the type, on the vocabulary of the ETL
	 * @param key           whether the column belongs to a key
	 */
	public String getColumnType(String canonicalType, int precision, int scale, boolean key) {

		switch (canonicalType.toUpperCase()) {
		case "BIT":
		case "TINYINT":
		case "SMALLINT":
		case "MEDIUMINT":
		case "INT":
			return this.getIntegerType(MAX_DECIMAL_PRECISION);

		case "BIGINT":
			return this.getBigIntType();

		case "DECIMAL":
		case "NUMERIC":
		case "NUMBER":
			if (precision <= 0 || precision > MAX_DECIMAL_PRECISION || scale < 0 || scale > precision) {
				return this.getDecimalType(MAX_DECIMAL_PRECISION, DEFAULT_DECIMAL_SCALE);
			}

			return this.getDecimalType(precision, scale);

		case "FLOAT":
		case "REAL":
		case "DOUBLE":
			return "DOUBLE PRECISION";

		case "DATE":
		case "DATETIME":
		case "TIMESTAMP":
			return this.getPreciseDateTimeType();

		case "TIME":
			return this.getVarcharType(TIME_LENGTH);

		case "BLOB":
		case "MEDIUMBLOB":
		case "LONGBLOB":
		case "VARBINARY":
			return this.getLongBinaryType();

		case "TEXT":
		case "MEDIUMTEXT":
		case "LONGTEXT":
			return key ? this.getVarcharType(KEY_LENGTH) : this.getLongTextType();

		default:
			if (precision > 0 && precision <= MAX_VARCHAR_LENGTH) {
				return this.getVarcharType(precision);
			}

			return key ? this.getVarcharType(KEY_LENGTH) : this.getLongTextType();
		}
	}

	/**
	 * Defines a column. The default value comes before the constraint because it is
	 * the only order accepted by all the engines.
	 */
	public String defineColumn(String name, String type, String constraint, String defaultValue) {
		StringBuilder definition = new StringBuilder(SqlIdentifiers.quoteIfNeeded(name)).append(" ").append(type);

		if (defaultValue != null) {
			definition.append(" DEFAULT ").append(defaultValue);
		}

		if (constraint != null && !constraint.trim().isEmpty()) {
			definition.append(" ").append(constraint);
		}

		return definition.toString();
	}

	public String defineUniqueKey(String name, String columns) {
		return "CONSTRAINT " + SqlIdentifiers.quoteIfNeeded(SqlIdentifiers.shorten(name)) + " UNIQUE (" + columns + ")";
	}

	public String defineIndex(String fullTableName, String indexName, String columns) {
		return "CREATE INDEX " + SqlIdentifiers.quoteIfNeeded(SqlIdentifiers.shorten(indexName)) + " ON "
				+ fullTableName + " (" + columns + ")";
	}

	/**
	 * @param newName the new name, without the schema
	 */
	public void renameTable(String schema, String tableName, String newName, Connection conn) throws SQLException {
		this.execute(conn, "ALTER TABLE " + DatabaseDialect.quoteForEtl(schema, tableName) + " RENAME TO "
				+ SqlIdentifiers.quoteIfNeeded(newName));
	}

	public abstract void createSchema(String schema, Connection conn) throws SQLException;

	public abstract boolean isSchemaExists(String schema, Connection conn) throws SQLException;

	public abstract boolean isTableExists(String schema, String tableName, Connection conn) throws SQLException;

	public abstract boolean isIndexExists(String schema, String tableName, String indexName, Connection conn)
			throws SQLException;

	public abstract boolean isTriggerExists(String schema, String tableName, String triggerName, Connection conn)
			throws SQLException;

	/**
	 * @return the address of the same server without the given database, used to
	 *         create it
	 */
	public String getServerUri(String connectionUri) {
		throw this.unsupported("the creation of databases");
	}

	/**
	 * @return the name of the database on the address
	 */
	public String getDatabaseName(String connectionUri) {
		throw this.unsupported("the creation of databases");
	}

	public List<String> getCreateDatabaseCommands(String database) {
		throw this.unsupported("the creation of databases");
	}

	public List<String> getDropDatabaseCommands(String database) {
		throw this.unsupported("the removal of databases");
	}

	public abstract boolean isDuplicateKey(int errorCode, String sqlState);

	/**
	 * @return true if the referenced record does not exist or if the record is
	 *         still referenced by another one
	 */
	public abstract boolean isForeignKeyViolation(int errorCode, String sqlState);

	public abstract boolean isCheckViolation(int errorCode, String sqlState);

	public abstract boolean isNotNullViolation(int errorCode, String sqlState);

	public abstract boolean isDeadlock(int errorCode, String sqlState);

	public abstract boolean isLockTimeout(int errorCode, String sqlState);

	public abstract boolean isObjectNotFound(int errorCode, String sqlState);

	public abstract boolean isObjectAlreadyExists(int errorCode, String sqlState);

	public abstract boolean isUnknownDatabase(int errorCode, String sqlState);

	/**
	 * @return true if the user has no permission to execute the command or if the
	 *         database only allows reading
	 */
	public abstract boolean isAccessDenied(int errorCode, String sqlState);

	/**
	 * Creates a savepoint, unless each statement has its own transaction
	 */
	public Savepoint createSavepoint(Connection conn) throws SQLException {
		return conn.getAutoCommit() ? null : conn.setSavepoint();
	}

	public void releaseSavepoint(Savepoint savepoint, Connection conn) throws SQLException {

		if (savepoint != null && this.supportsSavepointRelease()) {
			conn.releaseSavepoint(savepoint);
		}
	}

	public ForbiddenOperationException unsupported(String feature) {
		return new ForbiddenOperationException(
				"The database engine " + this.getDisplayName() + " does not support " + feature);
	}

	/**
	 * @return the names returned by the query, separated by commas
	 */
	protected String concatNames(Connection conn, String query, Object... params) throws SQLException {
		List<String> names = new ArrayList<>();

		try (PreparedStatement statement = conn.prepareStatement(query)) {

			for (int i = 0; i < params.length; i++) {
				statement.setObject(i + 1, params[i]);
			}

			try (ResultSet result = statement.executeQuery()) {

				while (result.next()) {
					names.add(SqlIdentifiers.quoteIfNeeded(this.toEtlName(result.getString(1))));
				}
			}
		}

		return String.join(", ", names);
	}

	protected boolean exists(Connection conn, String query, Object... params) throws SQLException {

		try (PreparedStatement statement = conn.prepareStatement(query)) {

			for (int i = 0; i < params.length; i++) {
				statement.setObject(i + 1, params[i]);
			}

			try (ResultSet result = statement.executeQuery()) {
				return result.next();
			}
		}
	}

	protected void execute(Connection conn, String command) throws SQLException {

		try (Statement statement = conn.createStatement()) {
			statement.execute(this.translate(command));
		}
	}

	@Override
	public String toString() {
		return this.getDisplayName();
	}

	protected static String quoteForEtl(String schema, String tableName) {
		return SqlIdentifiers.qualify(schema, tableName);
	}

	protected static String removeUriParameters(String uri) {
		int position = uri.indexOf('?');

		return position < 0 ? uri : uri.substring(0, position);
	}

	protected static String getUriParameter(String uri, String separator, String parameter) {

		for (String part : uri.split(separator)) {
			int position = part.indexOf('=');

			if (position > 0 && part.substring(0, position).trim().equalsIgnoreCase(parameter)) {
				return part.substring(position + 1).trim();
			}
		}

		return null;
	}

	protected static Boolean toBoolean(Object value) {
		String text;

		if (value instanceof Boolean) {
			return (Boolean) value;
		}

		if (value instanceof Number) {
			return ((Number) value).doubleValue() != 0;
		}

		text = value.toString().trim().toLowerCase();

		switch (text) {
		case "1":
		case "true":
		case "t":
		case "yes":
		case "y":
			return Boolean.TRUE;

		case "0":
		case "false":
		case "f":
		case "no":
		case "n":
			return Boolean.FALSE;

		default:
			return null;
		}
	}

	/**
	 * Writes all the digits of a number, without exponent
	 */
	private static String toPlainText(Number value) {
		String text = value.toString();

		try {
			return text.indexOf('E') < 0 ? text : new BigDecimal(text).toPlainString();
		} catch (NumberFormatException e) {
			// NaN and similar values
			return text;
		}
	}

	private static Object parseDate(String value, Field column) {
		String text = value.trim().replace('T', ' ');

		try {

			if (text.isEmpty()) {
				return null;
			}

			if (text.length() == 10) {
				return Timestamp.valueOf(text + " 00:00:00");
			}

			if (text.length() == 16) {
				return Timestamp.valueOf(text + ":00");
			}

			return Timestamp.valueOf(text);
		} catch (IllegalArgumentException e) {
			// The engine decides if the text is valid and reports the error
			return value;
		}
	}

	static DBException wrap(SQLException e) {
		return e instanceof DBException ? (DBException) e : new DBException(e);
	}
}
