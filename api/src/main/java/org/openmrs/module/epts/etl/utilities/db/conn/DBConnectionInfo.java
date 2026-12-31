package org.openmrs.module.epts.etl.utilities.db.conn;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.SQLException;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;

import org.openmrs.module.epts.etl.conf.AbstractEtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.BaseConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.EtlLogger;
import org.openmrs.module.epts.etl.utilities.db.DBUtilities;
import org.openmrs.module.epts.etl.utilities.db.SQLUtilities;
import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseDialect;
import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseDialects;

public class DBConnectionInfo extends AbstractEtlDataConfiguration {

	private static final EtlLogger LOG = EtlLogger.getLogger(DBConnectionInfo.class);

	public static CommonUtilities utilities = CommonUtilities.getInstance();

	private String dataBaseUserName;

	private String dataBaseUserPassword;

	private String connectionURI;

	private String driveClassName;

	private String schema;

	private int maxActiveConnections;

	private int maxIdleConnections;

	private int minIdleConnections;

	private String databaseSchemaPath;

	private String dbHost;

	private Integer dbHostPort;

	private DBConnectionIsolationLevel isolationLevel;

	private DBConnectionService dbService;

	private EtlConfiguration relatedEtlConf;

	private Boolean defaultAutoCommit;

	private EtlSide connType;

	/**
	 * Whether the changes made through this connection must be written to the MySQL
	 * binary log. {@code null} keeps the server default; {@code false} skips the
	 * binary log for these sessions without disabling it on the server. See
	 * {@link DBConnectionService#setBinaryLogWriting(Boolean)}.
	 */
	private Boolean binaryLogWriting;

	private DatabaseDialect dialect;

	public DBConnectionInfo() {
	}

	public DBConnectionInfo(String dataBaseUserName, String dataBaseUserPassword, String connectionURI,
			String driveClassName) {
		this.dataBaseUserName = dataBaseUserName;
		this.dataBaseUserPassword = dataBaseUserPassword;
		this.connectionURI = connectionURI;
		this.driveClassName = driveClassName;
	}

	public DBConnectionInfo(String dataBaseUserName, String dataBaseUserPassword, String connectionURI, String schema,
			String driveClassName) {
		this(dataBaseUserName, dataBaseUserPassword, connectionURI, driveClassName);

		this.schema = schema;
	}

	public String getDataBaseUserName() {
		return this.dataBaseUserName;
	}

	public void setDataBaseUserName(String dataBaseUserName) {
		this.dataBaseUserName = dataBaseUserName;
	}

	public String getDataBaseUserPassword() {
		return this.dataBaseUserPassword;
	}

	public void setDataBaseUserPassword(String dataBaseUserPassword) {
		this.dataBaseUserPassword = dataBaseUserPassword;
	}

	public String getConnectionURI() {
		return this.connectionURI;
	}

	public void setConnectionURI(String connectionURI) {
		this.connectionURI = connectionURI;
		this.dialect = null;
	}

	public String getDriveClassName() {
		return this.driveClassName;
	}

	public void setDriveClassName(String driveClassName) {
		this.driveClassName = driveClassName;
	}

	public String getSchema() {
		return this.schema;
	}

	public void setSchema(String schema) {
		this.schema = schema;
	}

	public int getMaxActiveConnections() {
		return this.maxActiveConnections;
	}

	public void setMaxActiveConnections(int maxActiveConnections) {
		this.maxActiveConnections = maxActiveConnections;
	}

	public int getMaxIdleConnections() {
		return this.maxIdleConnections;
	}

	public void setMaxIdleConnections(int maxIdleConnections) {
		this.maxIdleConnections = maxIdleConnections;
	}

	public int getMinIdleConnections() {
		return this.minIdleConnections;
	}

	public void setMinIdleConnections(int minIdleConnections) {
		this.minIdleConnections = minIdleConnections;
	}

	public String getDatabaseSchemaPath() {
		return this.databaseSchemaPath;
	}

	public void setDatabaseSchemaPath(String databaseSchemaPath) {
		this.databaseSchemaPath = databaseSchemaPath;
	}

	public String getDbHost() {
		return this.dbHost;
	}

	public void setDbHost(String dbHost) {
		this.dbHost = dbHost;
	}

	public Integer getDbHostPort() {
		return this.dbHostPort;
	}

	public void setDbHostPort(Integer dbHostPort) {
		this.dbHostPort = dbHostPort;
	}

	public DBConnectionIsolationLevel getIsolationLevel() {
		return this.isolationLevel;
	}

	public void setIsolationLevel(DBConnectionIsolationLevel isolationLevel) {
		this.isolationLevel = isolationLevel;
	}

	public EtlConfiguration getRelatedEtlConf() {
		return this.relatedEtlConf;
	}

	public void setRelatedEtlConf(EtlConfiguration relatedEtlConf) {
		this.relatedEtlConf = relatedEtlConf;
	}

	public Boolean getDefaultAutoCommit() {
		return this.defaultAutoCommit;
	}

	public void setDefaultAutoCommit(Boolean defaultAutoCommit) {
		this.defaultAutoCommit = defaultAutoCommit;
	}

	public EtlSide getConnType() {
		return this.connType;
	}

	public void setConnType(EtlSide connType) {
		this.connType = connType;
	}

	public Boolean getBinaryLogWriting() {
		return this.binaryLogWriting;
	}

	public void setBinaryLogWriting(Boolean binaryLogWriting) {
		this.binaryLogWriting = binaryLogWriting;
	}

	/**
	 * @return the rules of the database engine of this connection
	 */
	@JsonIgnore
	public DatabaseDialect getDialect() {

		if (this.dialect == null) {
			this.dialect = DatabaseDialects.ofUri(this.getConnectionURI());
		}

		return this.dialect;
	}

	public boolean isSrcConn() {
		return this.getConnType() != null && this.getConnType().isSrc();
	}

	public boolean isDstConn() {
		return this.getConnType() != null && this.getConnType().isDst();
	}

	public boolean isAutoCommit() {
		return isTrue(this.getDefaultAutoCommit());
	}

	public boolean isMySQLConnection() {
		return this.getDialect().isMysql();
	}

	@Override
	public EtlDataConfiguration getParentConf() {
		return this.relatedEtlConf;
	}

	/**
	 * @return the configured isolation level or the most suitable one for the
	 *         database engine
	 */
	public DBConnectionIsolationLevel determineIsolationLevel() {

		if (this.getIsolationLevel() == null) {
			return this.getDialect().getDefaultIsolationLevel();
		}

		if (!this.getDialect().supportsIsolationLevel(this.getIsolationLevel())) {
			throw new EtlConfException("The isolation level " + this.getIsolationLevel() + " is not supported by "
					+ this.getDialect() + ". Remove it from the connector or use TRANSACTION_READ_COMMITTED");
		}

		return this.getIsolationLevel();
	}

	/**
	 * @return the properties for the driver, without those defined on the address
	 */
	public Properties determineConnectionProperties() {
		Properties properties = new Properties();
		String uri = this.getConnectionURI().toLowerCase();

		for (Map.Entry<String, String> property : this.getDialect().getConnectionProperties().entrySet()) {

			if (!uri.contains(property.getKey().toLowerCase() + "=")) {
				properties.setProperty(property.getKey(), property.getValue());
			}
		}

		return properties;
	}

	/**
	 * Opens a connection which does not belong to the pool. The commands executed
	 * on it are committed immediately.
	 */
	public Connection openDirectConnection() throws SQLException {
		return this.openDirectConnection(this.getConnectionURI());
	}

	/**
	 * Opens a connection to the server, without selecting the database of this
	 * connector, which may not exist
	 */
	public Connection openServerConnection() throws SQLException {
		return this.openDirectConnection(this.getDialect().getServerUri(this.getConnectionURI()));
	}

	private Connection openDirectConnection(String uri) throws SQLException {
		Properties properties = this.determineConnectionProperties();
		Connection connection;

		properties.setProperty("user", this.getDataBaseUserName());
		properties.setProperty("password", this.getDataBaseUserPassword());

		connection = this.loadDriver().connect(uri, properties);

		if (connection == null) {
			throw new SQLException(
					"The driver " + this.getDriveClassName() + " does not accept the address '" + uri + "'");
		}

		return connection;
	}

	/**
	 * Loads the driver of the database
	 */
	Driver loadDriver() {
		String driver = this.getDriveClassName();

		try {
			return (Driver) Class.forName(driver).getDeclaredConstructor().newInstance();
		} catch (ClassNotFoundException e) {
			throw new EtlConfException("The driver '" + driver + "' of " + this.getDialect()
					+ " is not available. Add its module (" + this.getDialect().getDriverModule()
					+ ") to the application or check the property driveClassName of the connector");
		} catch (ReflectiveOperationException | ClassCastException e) {
			throw new EtlConfException("The class '" + driver + "' is not a valid JDBC driver: " + e);
		}
	}

	public void init(EtlConfiguration relatedEtlConf) {

		if (super.isInitialized()) {
			return;
		}

		this.relatedEtlConf = relatedEtlConf;

		this.tryToLoadPlaceHolders(this.relatedEtlConf);

		if (!utilities.stringHasValue(this.schema)) {
			this.schema = this.determineSchema();
		}

		this.determineIsolationLevel();

		if (this.isMySQLConnection() && (this.dbHostPort == null || !utilities.stringHasValue(this.dbHost))) {
			this.tryToExtractHostInfoFromMysqlUri();
		}

		this.markAsInitialized();
	}

	public void finalize() {

		if (this.dbService != null) {
			this.dbService.finalize();
		}
	}

	private DBConnectionService getRelatedDBConnectionService() {

		if (this.dbService == null) {
			this.initRelatedDBConnectionService();
		}

		return this.dbService;
	}

	public OpenConnection openConnection(BaseConfiguration opendFrom) throws DBException {
		return this.getRelatedDBConnectionService().openConnection(opendFrom);
	}

	private synchronized void initRelatedDBConnectionService() {

		if (this.dbService == null) {
			this.dbService = DBConnectionService.init(this);
		}
	}

	@Override
	public boolean equals(Object obj) {
		DBConnectionInfo dbConn;

		if (!(obj instanceof DBConnectionInfo)) {
			return false;
		}

		dbConn = (DBConnectionInfo) obj;

		// On Oracle each user has its own tables, under the same address
		return this.connectionURI.equals(dbConn.connectionURI)
				&& Objects.equals(this.dataBaseUserName, dbConn.dataBaseUserName)
				&& Objects.equals(this.schema, dbConn.schema);
	}

	@Override
	public int hashCode() {
		return Objects.hashCode(this.connectionURI);
	}

	public DBConnectionInfo clone(String connURI) {
		DBConnectionInfo db = new DBConnectionInfo(this.dataBaseUserName, this.dataBaseUserPassword, connURI,
				this.driveClassName);

		db.setBinaryLogWriting(this.binaryLogWriting);
		db.setIsolationLevel(this.isolationLevel);

		return db;
	}

	public String determineSchema() {

		if (utilities.stringHasValue(this.schema)) {
			return this.schema;
		}

		return this.getDialect().determineDefaultSchema(this.getConnectionURI(), this.getDataBaseUserName());
	}

	public void copyFromOther(DBConnectionInfo toCopyFrom) {
		this.setDataBaseUserName(toCopyFrom.getDataBaseUserName());
		this.setDataBaseUserPassword(toCopyFrom.getDataBaseUserPassword());
		this.setConnectionURI(toCopyFrom.getConnectionURI());
		this.setDriveClassName(toCopyFrom.getDriveClassName());
		this.setSchema(toCopyFrom.getSchema());
		this.setMaxActiveConnections(toCopyFrom.getMaxActiveConnections());
		this.setMaxIdleConnections(toCopyFrom.getMaxIdleConnections());
		this.setMinIdleConnections(toCopyFrom.getMinIdleConnections());
		this.setDatabaseSchemaPath(toCopyFrom.getDatabaseSchemaPath());
		this.setBinaryLogWriting(toCopyFrom.getBinaryLogWriting());
		this.setIsolationLevel(toCopyFrom.getIsolationLevel());
	}

	public void tryToLoadPlaceHolders(EtlDatabaseObject schemaInfoSrc) {
		this.setDataBaseUserName(this.tryToLoadPlaceHolders(this.getDataBaseUserName(), schemaInfoSrc));
		this.setDataBaseUserPassword(this.tryToLoadPlaceHolders(this.getDataBaseUserPassword(), schemaInfoSrc));
		this.setConnectionURI(this.tryToLoadPlaceHolders(this.getConnectionURI(), schemaInfoSrc));
		this.setSchema(this.tryToLoadPlaceHolders(this.getSchema(), schemaInfoSrc));
	}

	public void tryToLoadPlaceHolders(EtlConfiguration schemaInfoSrc) {
		this.setDataBaseUserName(this.tryToLoadPlaceHolders(this.getDataBaseUserName(), schemaInfoSrc));
		this.setDataBaseUserPassword(this.tryToLoadPlaceHolders(this.getDataBaseUserPassword(), schemaInfoSrc));
		this.setConnectionURI(this.tryToLoadPlaceHolders(this.getConnectionURI(), schemaInfoSrc));
		this.setSchema(this.tryToLoadPlaceHolders(this.getSchema(), schemaInfoSrc));
	}

	private String tryToLoadPlaceHolders(String str, EtlConfiguration schemaInfoSrc) {
		return SQLUtilities.tryToReplaceParamsInQuery(str, schemaInfoSrc);
	}

	private String tryToLoadPlaceHolders(String str, EtlDatabaseObject schemaInfoSrc) {
		return SQLUtilities.tryToReplaceParamsInQuery(str, schemaInfoSrc);
	}

	public boolean hasDatabaseSchemaPath() {
		return utilities.stringHasValue(this.getDatabaseSchemaPath());
	}

	public void tryToExtractHostInfoFromMysqlUri() {
		String jdbcUrl = this.getConnectionURI();
		String withoutPrefix;
		int slashIndex;
		String hostPortPart;
		String host;
		int port = 3306;

		if (jdbcUrl == null || !jdbcUrl.matches("jdbc:(mysql|mariadb)://.*")) {
			throw new IllegalArgumentException("Invalid MySQL JDBC URL: " + jdbcUrl);
		}

		withoutPrefix = jdbcUrl.substring(jdbcUrl.indexOf("//") + 2);

		slashIndex = withoutPrefix.indexOf("/");
		hostPortPart = (slashIndex != -1) ? withoutPrefix.substring(0, slashIndex) : withoutPrefix;

		if (hostPortPart.contains(",")) {
			hostPortPart = hostPortPart.split(",")[0];
		}

		if (hostPortPart.contains(":")) {
			String[] parts = hostPortPart.split(":");

			host = parts[0];
			port = Integer.parseInt(parts[1]);
		} else {
			host = hostPortPart;
		}

		this.setDbHost("localhost".equalsIgnoreCase(host) ? "127.0.0.1" : host);
		this.setDbHostPort(port);
	}

	public void restoreDump(EtlConfiguration etlConf) throws EtlExceptionImpl, DBException {

		String databaseName = this.getDialect().getDatabaseName(this.getConnectionURI());
		String databaseSchemaFullPath = etlConf.generateDatabaseSchemaFullPath(this);

		logWarn("Database '{}' does not exist but its schema file is available", databaseName);

		logDebug("Creating database '{}' from its schema file", databaseName);

		try {
			DBUtilities.createDb(this, databaseName);

			DBUtilities.runScriptOnDbServer(this, databaseSchemaFullPath);
		} catch (Exception e) {
			logError("An error occurred restoring dump: {}", e, databaseSchemaFullPath);

			try {
				DBUtilities.dropDB(this, databaseName);
			} catch (Exception e1) {
				logError("Error dropping database '{}' after a failed dump restoration", e1, databaseName);
			}

			throw new EtlExceptionImpl(e);
		}
	}

	@Override
	public void tryToReplacePlaceholders(EtlDatabaseObject schemaInfoSrc) {
	}

	/**
	 * @param file the path of the database file, without extension
	 * @return the connection to a database kept on a file, created on the first use
	 */
	public static DBConnectionInfo forFile(String file) {
		return new DBConnectionInfo("etl", "", "jdbc:h2:file:" + file
				+ ";DATABASE_TO_LOWER=TRUE;NON_KEYWORDS=VALUE;WRITE_DELAY=0;TRACE_LEVEL_FILE=0;LOCK_TIMEOUT=60000;DB_CLOSE_DELAY=60",
				"org.h2.Driver");
	}

	public static DBConnectionInfo loadFromFile(File file) throws IOException {
		DBConnectionInfo conf = utilities.loadObjectFormJSON(DBConnectionInfo.class,
				new String(Files.readAllBytes(file.toPath())));

		return conf;
	}

	public static DBConnectionInfo loadFromJson(String json) {
		return utilities.loadObjectFormJSON(DBConnectionInfo.class, json);
	}

	static void logDebug(String msg, Object... arguments) {
		LOG.debug(msg, arguments);
	}

	static void logTrace(String msg, Object... arguments) {
		LOG.trace(msg, arguments);
	}

	static void logInfo(String msg, Object... arguments) {
		LOG.info(msg, arguments);
	}

	static void logWarn(String msg, Object... arguments) {
		LOG.warn(msg, arguments);
	}

	static void logError(String msg, Throwable throwable, Object... arguments) {
		Object[] argumentsWithThrowable = new Object[arguments.length + 1];

		System.arraycopy(arguments, 0, argumentsWithThrowable, 0, arguments.length);
		argumentsWithThrowable[arguments.length] = throwable;
		LOG.err(msg, argumentsWithThrowable);
	}

}
