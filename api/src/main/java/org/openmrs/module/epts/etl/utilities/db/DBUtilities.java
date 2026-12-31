package org.openmrs.module.epts.etl.utilities.db;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import org.openmrs.module.epts.etl.conf.types.DbmsType;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.TypePrecision;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.EtlLogger;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;
import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseDialect;
import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseDialects;
import org.openmrs.module.epts.etl.utilities.db.dialect.SqlIdentifiers;

/**
 * @author JPBOANE
 * @version 1.0 27/12/2012
 */
public class DBUtilities {

	public static final String ORACLE_DATABASE = "ORACLE";

	public static final String MYSQL_DATABASE = "MYSQL";

	public static final String POSTGRESQL_DATABASE = "POSTGRESQL";

	public static final String SQLSERVER_DATABASE = "SQLSERVER";

	public static final String H2_DATABASE = "H2";

	public static final String UNKNOWN_DATABASE = "UNKOWN";

	public static final String SELECT_SQL_TYPE = "SELECT_SQL_TYPE";

	public static final String UPDATE_SQL_TYPE = "UPDATE_SQL_TYPE";

	public static final String DELETE_SQL_TYPE = "DELETE_SQL_TYPE";

	public static final String DROP_SQL_TYPE = "DROP_SQL_TYPE";

	public static final String CREATE_SQL_TYPE = "CREATE_SQL_TYPE";

	public static final String TRUNCAT_SQL_TYPE = "TRUNCAT_SQL_TYPE";

	public static final String RESOURCE_TYPE_TRIGGER = "TRIGGER";

	public static final String RESOURCE_TYPE_TABLE = "TABLE";

	public static final String RESOURCE_TYPE_VIEW = "VIEW";

	public static final String RESOURCE_TYPE_PROCEDURE = "PROCEDURE";

	public static final String RESOURCE_TYPE_INDEX = "INDEX";

	public static final String RESOURCE_TYPE_SCHEMA = "SCHEMA";

	private static final Pattern DEFINITION_COMMAND = Pattern.compile("(?i)^\\s*(create|alter|drop)\\s");

	private static final EtlLogger LOG = EtlLogger.getLogger(DBUtilities.class);

	static CommonUtilities utilities = CommonUtilities.getInstance();

	private static String determineDataBaseFromString(String msg) {
		String text = msg.toUpperCase();

		if (text.contains("MYSQL") || text.contains("MARIADB")) {
			return MYSQL_DATABASE;
		} else if (text.contains("POSTGRESQL")) {
			return POSTGRESQL_DATABASE;
		} else if (text.contains("SQLSERVER")) {
			return SQLSERVER_DATABASE;
		} else if (text.contains("ORA-") || text.contains("ORACLE.JDBC")) {
			return ORACLE_DATABASE;
		} else if (text.contains("ORG.H2.")) {
			return H2_DATABASE;
		}

		return null;
	}

	public static String determineDataBaseFromException(Throwable sqlExcetion) {
		String db = determineDataBaseFromString(sqlExcetion.getClass().getName());
		StackTraceElement[] trace;

		if (db != null) {
			return db;
		}

		if (sqlExcetion.getCause() != null) {
			db = determineDataBaseFromString(sqlExcetion.getCause().getClass().getName());

			if (db != null) {
				return db;
			}
		}

		if (sqlExcetion.getLocalizedMessage() != null) {
			db = determineDataBaseFromString(sqlExcetion.getLocalizedMessage().toString());

			if (db != null) {
				return db;
			}
		}

		trace = sqlExcetion.getStackTrace();

		for (int i = 0; i < trace.length; i++) {
			db = determineDataBaseFromString((trace[i].toString()));

			if (db != null) {
				return db;
			}
		}

		if (sqlExcetion.getCause() != null) {
			return determineDataBaseFromException(sqlExcetion.getCause());
		}

		return UNKNOWN_DATABASE;
	}

	public static boolean isPostgresDB(Connection conn) throws DBException {
		return DatabaseDialects.of(conn).getType().isPostgres();
	}

	public static boolean isOracleDB(Connection conn) throws DBException {
		return DatabaseDialects.of(conn).getType().isOracle();
	}

	public static boolean isSqlServerDB(Connection conn) throws DBException {
		return DatabaseDialects.of(conn).getType().issSqlServer();
	}

	public static boolean isMySQLDB(Connection conn) throws DBException {
		return DatabaseDialects.of(conn).isMysql();
	}

	public static boolean isSameDatabaseServer(DBConnectionInfo connInfo, DBConnectionInfo otherConnInfo)
			throws ForbiddenOperationException, EtlConfException {

		if (!connInfo.isInitialized() || !otherConnInfo.isInitialized()) {
			throw new EtlConfException("This operation is not allowed when one of dbConnInfo is not initialized.");
		}

		return isSameDatabaseServer(connInfo.getConnectionURI(), otherConnInfo.getConnectionURI());
	}

	public static boolean isSameDatabaseServer(Connection srcConn, Connection dstConn) throws DBException {

		try {
			return isSameDatabaseServer(srcConn.getMetaData().getURL(), dstConn.getMetaData().getURL());
		} catch (SQLException e) {
			throw new DBException(e);
		}
	}

	/**
	 * @return true if tables of both databases can be used in the same query
	 */
	public static boolean isSameDatabaseServer(String srcUrl, String dstUrl) {
		DatabaseDialect srcDialect = DatabaseDialects.ofUri(srcUrl);

		return srcDialect == DatabaseDialects.ofUri(dstUrl) && srcDialect.isSameServer(srcUrl, dstUrl);
	}

	public static String determineSchemaName(Connection conn) throws DBException {

		try {

			if (conn instanceof OpenConnection) {
				return conn.getSchema();
			}

			return DatabaseDialects.of(conn).determineDefaultSchema(conn.getMetaData().getURL(),
					conn.getMetaData().getUserName());
		} catch (SQLException e) {
			throw new DBException(e);
		}
	}

	/**
	 * Disables the verification of the foreign keys on the given connection. If the
	 * engine does not allow it, the keys remain active.
	 */
	public static void disableForegnKeyChecks(Connection conn) throws DBException {
		changeForeignKeyChecks(false, conn);
	}

	public static void enableForegnKeyChecks(Connection conn) throws DBException {
		changeForeignKeyChecks(true, conn);
	}

	private static void changeForeignKeyChecks(boolean enabled, Connection conn) throws DBException {
		DatabaseDialect dialect = DatabaseDialects.of(conn);

		try {

			if (!dialect.setForeignKeyChecks(enabled, conn)) {
				LOG.warn("{} does not allow to disable the foreign keys on a connection. They remain active and the "
						+ "records without parent will be rejected by the database", dialect);
			}
		} catch (SQLException e) {
			throw new DBException("Could not " + (enabled ? "enable" : "disable") + " the foreign keys on " + dialect
					+ ": " + e.getMessage(), e);
		}
	}

	public static boolean isTableColumnAllowNull(String tableName, String schema, String columnName, Connection conn)
			throws DBException {
		return getTableField(tableName, schema, columnName, conn).isAllowNull();
	}

	public static String determineColunType(String schema, String tableName, String columnName, Connection conn)
			throws DBException {
		return getTableField(tableName, schema, columnName, conn).getDataType();
	}

	private static Field getTableField(String tableName, String schema, String columnName, Connection conn)
			throws DBException {

		for (Field field : getTableFields(tableName, schema, conn)) {

			if (field.getName().equalsIgnoreCase(columnName)) {
				return field;
			}
		}

		throw new ForbiddenOperationException(
				"There is no such column '" + columnName + "' on table '" + tableName + "'");
	}

	public static boolean checkIfTableUseAutoIcrement(String schema, String tableName, Connection conn)
			throws DBException {

		for (Field field : getTableFields(tableName, schema, conn)) {

			if (field.isAutoIncrement()) {
				return true;
			}
		}

		return false;
	}

	public static boolean isIndexExistsOnTable(String tableSchema, String tableName, String indexName, Connection conn)
			throws DBException {
		return isResourceExist(tableSchema, tableName, RESOURCE_TYPE_INDEX, indexName, conn);
	}

	public static boolean isSchemaExists(String resourceSchema, Connection conn) throws DBException {
		return isResourceExist(null, null, RESOURCE_TYPE_SCHEMA, resourceSchema, conn);
	}

	public static boolean isResourceExist(String resourceSchema, String resourceTable, String resourceType,
			String resourceName, Connection conn) throws DBException {
		DatabaseDialect dialect = DatabaseDialects.of(conn);

		try {

			if (resourceType.equals(RESOURCE_TYPE_TABLE)) {
				String[] tabDef = resourceName.split("\\.");

				/*
				 * If the table definition already come with schema
				 */
				if (tabDef.length > 1) {
					resourceSchema = tabDef[0];
					resourceName = tabDef[1];
				}

				return dialect.isTableExists(resourceSchema, resourceName, conn);
			}

			if (resourceType.equalsIgnoreCase(RESOURCE_TYPE_SCHEMA)) {
				return dialect.isSchemaExists(resourceName, conn);
			}

			if (resourceType.equalsIgnoreCase(RESOURCE_TYPE_INDEX)) {
				return dialect.isIndexExists(resourceSchema, resourceTable, resourceName, conn);
			}

			if (resourceType.equalsIgnoreCase(RESOURCE_TYPE_TRIGGER)) {
				return dialect.isTriggerExists(resourceSchema, resourceTable, resourceName, conn);
			}
		} catch (SQLException e) {
			throw new DBException(e);
		}

		throw new ForbiddenOperationException("Resource not supported");
	}

	public static boolean isTableExists(String schema, String tableName, Connection conn) throws DBException {
		return isResourceExist(schema, null, RESOURCE_TYPE_TABLE, tableName, conn);
	}

	public static boolean isColumnExistOnTable(String tableName, String columnName, Connection conn)
			throws DBException {

		for (Field field : getTableFields(tableName, determineSchemaName(conn), conn)) {

			if (field.getName().equalsIgnoreCase(columnName)) {
				return true;
			}
		}

		return false;
	}

	public static String determineDataBaseFromConnection(Connection conn) throws DBException {
		return DatabaseDialects.of(conn).getType().name();
	}

	public static String determineDataBaseFromConnectionUri(String connectionUri) {
		return DatabaseDialects.ofUri(connectionUri).getType().name();
	}

	/**
	 * Executes the given commands. The definitions of tables are committed, also on
	 * the engines where they belong to the current transaction.
	 */
	public static void executeBatch(Connection conn, String... batches) throws DBException {
		DatabaseDialect dialect = DatabaseDialects.of(conn);
		List<String> commands = new ArrayList<>();
		boolean hasDefinitions = false;
		Savepoint savepoint = null;

		try (Statement st = conn.createStatement()) {

			for (String batch : batches) {

				if (batch != null && !batch.trim().isEmpty()) {
					commands.add(dialect.translate(batch));

					hasDefinitions |= DEFINITION_COMMAND.matcher(batch).find();
				}
			}

			if (dialect.abortsTransactionOnError()) {
				savepoint = dialect.createSavepoint(conn);
			}

			try {
				executeCommands(st, commands, dialect);
			} catch (SQLException e) {

				if (savepoint != null) {
					conn.rollback(savepoint);
				}

				throw e;
			}

			if (hasDefinitions && dialect.isDdlTransactional() && !conn.getAutoCommit()) {
				conn.commit();
			} else {
				dialect.releaseSavepoint(savepoint, conn);
			}
		} catch (SQLException e) {
			throw new DBException(e);
		}
	}

	/**
	 * The drivers of the other engines do not always report the original error of a
	 * command executed on a batch
	 */
	private static void executeCommands(Statement st, List<String> commands, DatabaseDialect dialect)
			throws SQLException {

		for (String command : commands) {

			if (dialect.isMysql()) {
				st.addBatch(command);
			} else {
				st.execute(command);
			}
		}

		if (dialect.isMysql()) {
			st.executeBatch();
		}
	}

	/**
	 * Defines the first id generated by an empty table
	 */
	public static void setAutoIncrementValue(String schema, String tableName, String column, long initialValue,
			Connection conn) throws DBException {

		if (initialValue <= 0) {
			throw new ForbiddenOperationException("The initial value of the generated ids must be greater than zero");
		}

		try {
			DatabaseDialects.of(conn).restartIdentity(schema, tableName, column, initialValue, conn);
		} catch (SQLException e) {
			throw new DBException(e);
		}
	}

	public static boolean isTableEmpty(String fullTableName, Connection conn) throws DBException {
		String sql = "SELECT 1 FROM " + fullTableName;

		try (PreparedStatement statement = conn.prepareStatement(sql)) {
			statement.setMaxRows(1);

			try (ResultSet resultSet = statement.executeQuery()) {
				return !resultSet.next();
			}
		} catch (SQLException e) {
			throw new DBException(e);
		}
	}

	public static void createDb(DBConnectionInfo connInfo, String dbName) throws EtlExceptionImpl {
		executeCommandsOnDbServer(connInfo, connInfo.getDialect().getCreateDatabaseCommands(dbName));
	}

	public static void dropDB(DBConnectionInfo connInfo, String dbName) throws EtlExceptionImpl {
		executeCommandsOnDbServer(connInfo, connInfo.getDialect().getDropDatabaseCommands(dbName));
	}

	private static void executeCommandsOnDbServer(DBConnectionInfo connInfo, List<String> commands)
			throws EtlExceptionImpl {
		DatabaseDialect dialect = connInfo.getDialect();

		try (Connection conn = connInfo.openServerConnection(); Statement st = conn.createStatement()) {

			for (String command : commands) {
				st.execute(dialect.translate(command));
			}
		} catch (SQLException e) {
			throw new EtlExceptionImpl(new DBException(e));
		}
	}

	/**
	 * Executes a script on the database of the given connection. MySQL uses its own
	 * command line program when it is installed. All the other engines, and MySQL
	 * without that program, execute the script through JDBC.
	 */
	public static void runScriptOnDbServer(DBConnectionInfo connInfo, String databaseSchemaFullPath)
			throws EtlExceptionImpl {
		File script = new File(databaseSchemaFullPath);

		LOG.warn("Start execution of script on database: {}", databaseSchemaFullPath);

		if (connInfo.isMySQLConnection() && runScriptWithMySqlClient(connInfo, script)) {
			return;
		}

		try (Connection conn = connInfo.openDirectConnection()) {
			new SqlScriptRunner(conn, connInfo.getDialect()).run(script);
		} catch (SQLException e) {
			throw new EtlExceptionImpl(new DBException(e));
		} catch (IOException e) {
			throw new EtlExceptionImpl(e);
		}
	}

	/**
	 * @return false if the program of MySQL is not installed
	 */
	private static boolean runScriptWithMySqlClient(DBConnectionInfo connInfo, File script) throws EtlExceptionImpl {
		Process process;
		StringBuilder errorOutput;
		int exitCode;

		connInfo.tryToExtractHostInfoFromMysqlUri();

		try {
			ProcessBuilder pb = new ProcessBuilder("mysql", "-u", connInfo.getDataBaseUserName(),
					"-p" + connInfo.getDataBaseUserPassword(), "-h", connInfo.getDbHost(), "-P",
					String.valueOf(connInfo.getDbHostPort()), connInfo.determineSchema());

			pb.redirectInput(script);

			process = pb.start();
		} catch (IOException e) {
			LOG.warn("The program 'mysql' could not be started ({}). The script will be executed through JDBC",
					e.getMessage());

			return false;
		}

		try {
			errorOutput = captureErrorOutput(process);

			exitCode = process.waitFor();

			if (exitCode != 0) {
				throw new RuntimeException(
						"Script execution failed (exitCode=" + exitCode + ")\n" + "ERROR:\n" + errorOutput);
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();

			LOG.warn("Execution of script {} was interrupted!!!", script);
		} catch (IOException e) {
			throw new EtlExceptionImpl(e);
		}

		return true;
	}

	static StringBuilder captureErrorOutput(Process process) throws IOException {
		BufferedReader errorReader = new BufferedReader(new InputStreamReader(process.getErrorStream()));

		StringBuilder errorOutput = new StringBuilder();
		String line;

		while ((line = errorReader.readLine()) != null) {
			errorOutput.append(line).append("\n");
		}

		return errorOutput;
	}

	public static List<Field> getTableFields(String tableName, String schema, Connection conn) throws DBException {
		List<Field> fields = new ArrayList<Field>();
		DatabaseDialect dialect = DatabaseDialects.of(conn);
		String table = SQLUtilities.extractTableNameFromFullTableName(tableName);
		String query;

		if (utilities.stringHasValue(SQLUtilities.determineSchemaFromFullTableName(tableName))) {
			schema = SQLUtilities.determineSchemaFromFullTableName(tableName);
		}

		query = dialect.translate("SELECT * FROM " + SqlIdentifiers.qualify(schema, table) + " WHERE 1 != 1");

		try (PreparedStatement st = conn.prepareStatement(query); ResultSet rs = st.executeQuery()) {
			ResultSetMetaData rsMetaData = rs.getMetaData();

			for (int i = 1; i <= rsMetaData.getColumnCount(); i++) {
				Field field = new Field(dialect.toEtlName(rsMetaData.getColumnName(i)));

				field.setDataType(dialect.getCanonicalType(rsMetaData, i));

				field.setAllowNull(rsMetaData.isNullable(i) == ResultSetMetaData.columnNullable);

				field.setPrecision(TypePrecision.init(rsMetaData.getPrecision(i), rsMetaData.getScale(i)));

				field.setAutoIncrement(dialect.isIdentityColumn(schema, table, field.getName(), rsMetaData, i, conn));

				fields.add(field);
			}
		} catch (SQLException e) {
			throw new DBException(e);
		}

		return fields;
	}

	public static String generateTableAutoIncrementField(String fieldName, Connection conn) throws DBException {
		return fieldName + " " + DatabaseDialects.of(conn).getAutoIncrementColumnType();
	}

	public static String generateTablePrimaryKeyDefinition(String fieldName, String pkName, Connection conn)
			throws DBException {
		return " CONSTRAINT " + SqlIdentifiers.quoteIfNeeded(SqlIdentifiers.shorten(pkName)) + " PRIMARY KEY("
				+ fieldName + ")";
	}

	public static String generateTableVarcharField(String fieldName, int precision, String constraint, Connection conn)
			throws DBException {
		return generateTableVarcharField(fieldName, precision, constraint, null, conn);
	}

	public static String generateTableVarcharField(String fieldName, int precision, String constraint,
			String defaultValue, Connection conn) throws DBException {
		DatabaseDialect dialect = DatabaseDialects.of(conn);

		return dialect.defineColumn(fieldName, dialect.getVarcharType(precision), constraint, defaultValue);
	}

	public static String generateTableTextField(String fieldName, String constraint, Connection conn)
			throws DBException {
		DatabaseDialect dialect = DatabaseDialects.of(conn);

		return dialect.defineColumn(fieldName, dialect.getTextType(), constraint, null);
	}

	public static String generateTableClobField(String fieldName, String constraint, Connection conn)
			throws DBException {
		DatabaseDialect dialect = DatabaseDialects.of(conn);

		return dialect.defineColumn(fieldName, dialect.getBinaryType(), constraint, null);
	}

	public static String generateTableIntegerField(String fieldName, int precision, String constraint, Connection conn)
			throws DBException {
		DatabaseDialect dialect = DatabaseDialects.of(conn);

		return dialect.defineColumn(fieldName, dialect.getIntegerType(precision), constraint, null);
	}

	public static String generateTableDecimalField(String fieldName, int precision, int scale, String constraint,
			Connection conn) throws DBException {
		DatabaseDialect dialect = DatabaseDialects.of(conn);

		return dialect.defineColumn(fieldName, dialect.getDecimalType(precision, scale), constraint, null);
	}

	public static String generateTableNumericField(String fieldName, int precision, String constraint,
			Number defaultValue, Connection conn) throws DBException {
		DatabaseDialect dialect = DatabaseDialects.of(conn);

		return dialect.defineColumn(fieldName, dialect.getNumericType(precision), constraint,
				String.valueOf(defaultValue));
	}

	public static String generateTableBigIntField(String fieldName, String constraint, Connection conn)
			throws DBException {
		DatabaseDialect dialect = DatabaseDialects.of(conn);

		return dialect.defineColumn(fieldName, dialect.getBigIntType(), constraint, null);
	}

	public static String generateTableDateTimeField(String fieldName, String constraint, Connection conn)
			throws DBException {
		DatabaseDialect dialect = DatabaseDialects.of(conn);

		return dialect.defineColumn(fieldName, dialect.getDateTimeType(), constraint, null);
	}

	public static String generateTableDateTimeFieldWithDefaultValue(String fieldName, Connection conn)
			throws DBException {
		DatabaseDialect dialect = DatabaseDialects.of(conn);

		return dialect.defineColumn(fieldName, dialect.getDateTimeType(), null, "CURRENT_TIMESTAMP");
	}

	public static String generateTableTimeStampField(String fieldName, Connection conn) throws DBException {
		DatabaseDialect dialect = DatabaseDialects.of(conn);

		return dialect.defineColumn(fieldName, dialect.getTimestampType(), null, "CURRENT_TIMESTAMP");
	}

	public static String generateTableDateField(String fieldName, String constraint, Connection conn)
			throws DBException {
		return DatabaseDialects.of(conn).defineColumn(fieldName, "DATE", constraint, null);
	}

	public static String generateTableUniqueKeyDefinition(String uniqueKeyName, String uniqueKeyFields, Connection conn)
			throws DBException {
		return DatabaseDialects.of(conn).defineUniqueKey(uniqueKeyName, uniqueKeyFields);
	}

	public static String generateIndexDefinition(String tableName, String indexName, String indexFields,
			Connection conn) throws DBException {
		return DatabaseDialects.of(conn).defineIndex(tableName, indexName, indexFields);
	}

	public static String generateTableForeignKeyDefinition(String keyName, String field, String parentTableName,
			String parentField, Connection conn) throws DBException {
		return "CONSTRAINT " + SqlIdentifiers.quoteIfNeeded(SqlIdentifiers.shorten(keyName)) + " FOREIGN KEY (" + field
				+ ") REFERENCES " + parentTableName + " (" + parentField + ")";
	}

	public static String generateTableCheckConstraintDefinition(String keyName, String checkCondition, Connection conn)
			throws DBException {
		return "CONSTRAINT " + SqlIdentifiers.quoteIfNeeded(SqlIdentifiers.shorten(keyName)) + " CHECK ("
				+ checkCondition + ")";
	}

	public static DbmsType determineDbmsType(Connection conn) throws DBException {
		return DbmsType.determineFromConnection(conn);
	}
}
