package org.openmrs.module.epts.etl.utilities.db.conn;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import org.openmrs.module.epts.etl.conf.AbstractEtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.BaseConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.types.EtlDBConnectionType;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.EtlLogger;
import org.openmrs.module.epts.etl.utilities.db.DBUtilities;
import org.openmrs.module.epts.etl.utilities.db.SQLUtilities;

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

	private EtlDBConnectionType connType;

	/**
	 * Whether the changes made through this connection must be written to the MySQL
	 * binary log. {@code null} keeps the server default; {@code false} skips the
	 * binary log for these sessions without disabling it on the server. See
	 * {@link DBConnectionService#setBinaryLogWriting(Boolean)}.
	 */
	private Boolean binaryLogWriting;

	public DBConnectionInfo() {
		this.isolationLevel = DBConnectionIsolationLevel.TRANSACTION_REPEATABLE_READ;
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

	public EtlDBConnectionType getConnType() {
		return this.connType;
	}

	public void setConnType(EtlDBConnectionType connType) {
		this.connType = connType;
	}

	public Boolean getBinaryLogWriting() {
		return this.binaryLogWriting;
	}

	public void setBinaryLogWriting(Boolean binaryLogWriting) {
		this.binaryLogWriting = binaryLogWriting;
	}

	public boolean isSrcConn() {
		return this.getConnType() != null && this.getConnType().isSrc();
	}

	public boolean isDstConn() {
		return this.getConnType() != null && this.getConnType().isDst();
	}

	public boolean isMainConn() {
		return this.getConnType() != null && this.getConnType().isMain();
	}

	public boolean isAutoCommit() {
		return isTrue(this.getDefaultAutoCommit());
	}

	public boolean isMySQLConnection() {
		return this.connectionURI.toUpperCase().contains("MYSQL");
	}

	@Override
	public EtlDataConfiguration getParentConf() {
		return this.relatedEtlConf;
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

		if (this.dbHostPort == null || !utilities.stringHasValue(this.dbHost)) {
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

		return this.connectionURI.equals(dbConn.connectionURI);
	}

	public DBConnectionInfo clone(String connURI) {
		DBConnectionInfo db = new DBConnectionInfo(this.dataBaseUserName, this.dataBaseUserPassword, connURI,
				this.driveClassName);

		db.setBinaryLogWriting(this.binaryLogWriting);

		return db;
	}

	public String determineSchema() {

		if (utilities.stringHasValue(this.schema)) {
			return this.schema;
		}

		if (this.isMySQLConnection()) {
			String[] urlParts = this.getConnectionURI().split("/");

			return urlParts[urlParts.length - 1].split("\\?")[0];
		}

		throw new ForbiddenOperationException("Unrecognized dbms");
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

		if (jdbcUrl == null || !jdbcUrl.startsWith("jdbc:mysql://")) {
			throw new IllegalArgumentException("Invalid MySQL JDBC URL: " + jdbcUrl);
		}

		withoutPrefix = jdbcUrl.substring("jdbc:mysql://".length());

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

		String databaseName = this.determineSchema();
		String databaseSchemaFullPath = etlConf.generateDatabaseSchemaFullPath(this);

		logWarn("Database '{}' does not exist but its schema file is available", databaseName);

		logDebug("Creating database '{}' from its schema file", databaseName);

		try {
			DBUtilities.createDb(this, this.determineSchema());

			DBUtilities.runScriptOnDbServer(this, databaseSchemaFullPath);
		} catch (Exception e) {
			logError("An error occurred restoring dump: {}", e, databaseSchemaFullPath);

			try {
				DBUtilities.dropDB(this, this.determineSchema());
			} catch (Exception e1) {
				logError("Error dropping database '{}' after a failed dump restoration", e1, databaseName);
			}

			throw new EtlExceptionImpl(e);
		}
	}

	@Override
	public void tryToReplacePlaceholders(EtlDatabaseObject schemaInfoSrc) {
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
