package org.openmrs.module.epts.etl.utilities.db.conn;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import org.apache.tomcat.jdbc.pool.DataSource;
import org.openmrs.module.epts.etl.conf.interfaces.BaseConfiguration;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.utilities.db.DBUtilities;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * @author jpboane
 */
public class DBConnectionService {
	private static List<DBConnectionService> services = new CopyOnWriteArrayList<DBConnectionService>();

	private final Object LOCK = new Object();

	private DBConnectionInfo dbConnInfo;

	private DataSource dataSource;

	private final List<OpenConnection> openConnections = new CopyOnWriteArrayList<>();

	/**
	 * Binary log writing policy applied to the sessions of this service.
	 * <ul>
	 * <li>{@code null}: the session value is not touched (server default);</li>
	 * <li>{@link Boolean#FALSE}: changes made through this service are not written
	 * to the binary log ({@code SET SESSION sql_log_bin = 0});</li>
	 * <li>{@link Boolean#TRUE}: changes are explicitly written to the binary log
	 * ({@code SET SESSION sql_log_bin = 1}).</li>
	 * </ul>
	 * The binary log itself stays enabled on the MySQL server; only the sessions
	 * opened by this service are affected.
	 */
	private volatile Boolean binaryLogWriting;

	/**
	 * Value of {@code sql_log_bin} already applied to each physical (pooled)
	 * connection. A connection is only present when a value other than the server
	 * default was applied, so pooled sessions are only touched again when the
	 * policy changes.
	 */
	private final Map<Connection, Boolean> appliedBinaryLogWriting = Collections
			.synchronizedMap(new WeakHashMap<Connection, Boolean>());

	private DBConnectionService(DBConnectionInfo dbConnInfo) {

		int maxActive;
		int maxIdle;
		int minIdle;

		this.dbConnInfo = dbConnInfo;

		if (dbConnInfo.getBinaryLogWriting() != null) {
			this.setBinaryLogWriting(dbConnInfo.getBinaryLogWriting());
		}

		this.dataSource = new DataSource();

		this.dataSource.setDriverClassName(dbConnInfo.getDriveClassName());
		this.dataSource.setUrl(dbConnInfo.getConnectionURI());
		this.dataSource.setUsername(dbConnInfo.getDataBaseUserName());
		this.dataSource.setPassword(dbConnInfo.getDataBaseUserPassword());

		maxActive = dbConnInfo.getMaxActiveConnections() > 0 ? dbConnInfo.getMaxActiveConnections() : 16;

		maxIdle = dbConnInfo.getMaxIdleConnections() > 0 ? dbConnInfo.getMaxIdleConnections() : 8;

		minIdle = dbConnInfo.getMinIdleConnections() > 0 ? dbConnInfo.getMinIdleConnections() : 2;

		this.dataSource.setInitialSize(minIdle);
		this.dataSource.setMinIdle(minIdle);
		this.dataSource.setMaxIdle(maxIdle);
		this.dataSource.setMaxActive(maxActive);
		this.dataSource.setMaxWait(30_000);

		this.dataSource.setDefaultAutoCommit(dbConnInfo.isAutoCommit());
		this.dataSource.setDefaultTransactionIsolation(dbConnInfo.getIsolationLevel().level);

		/*
		 * Validação.
		 */
		this.dataSource.setTestOnConnect(true);
		this.dataSource.setTestOnBorrow(true);
		this.dataSource.setTestWhileIdle(true);

		this.dataSource.setValidationQuery("/* ping */ SELECT 1");
		// this.dataSource.setValidationQueryTimeout(5);
		this.dataSource.setValidationInterval(30_000);
		this.dataSource.setLogValidationErrors(true);

		/*
		 * Limpeza periódica.
		 */
		this.dataSource.setTimeBetweenEvictionRunsMillis(60_000);
		this.dataSource.setMinEvictableIdleTimeMillis(5 * 60_000);

		/*
		 * Renovação obrigatória.
		 *
		 * Deve ser menor que wait_timeout e que os timeouts de firewall, proxy ou
		 * balanceador.
		 */
		this.dataSource.setMaxAge(20 * 60_000L);

		/*
		 * Diagnóstico de conexões não devolvidas.
		 */
		this.dataSource.setRemoveAbandoned(true);
		this.dataSource.setRemoveAbandonedTimeout(600);
		this.dataSource.setLogAbandoned(true);
		this.dataSource.setAbandonWhenPercentageFull(75);
	}

	public DBConnectionInfo getDbConnInfo() {
		return this.dbConnInfo;
	}

	/**
	 * @return the current policy: {@code true}, {@code false} or {@code null}
	 *         (server default)
	 */
	public Boolean getBinaryLogWriting() {
		return this.binaryLogWriting;
	}

	/**
	 * @param binaryLogWriting {@code true} to write, {@code false} to skip writing,
	 *                         {@code null} to use the server default.
	 * @throws ForbiddenOperationException if a value is requested for a non MySQL
	 *                                     connection
	 */
	public void setBinaryLogWriting(Boolean binaryLogWriting) {
		Boolean previous;

		if (binaryLogWriting != null && !this.supportsBinaryLogWritingControl()) {
			throw new ForbiddenOperationException("Binary log writing control is only supported on MySQL connections. "
					+ "Connection: " + this.dbConnInfo.getConnectionURI());
		}

		previous = this.binaryLogWriting;

		this.binaryLogWriting = binaryLogWriting;

		if (!Objects.equals(previous, binaryLogWriting)) {
			DBConnectionInfo.logInfo("Binary log writing for '{}' changed from {} to {}",
					this.dbConnInfo.getConnectionURI(), describeBinaryLogWriting(previous),
					describeBinaryLogWriting(binaryLogWriting));
		}
	}

	/**
	 * @return {@code true} unless this service was explicitly configured to skip
	 *         the binary log
	 */
	public boolean isBinaryLogWritingEnabled() {
		return !Boolean.FALSE.equals(this.binaryLogWriting);
	}

	@Override
	public void finalize() {

		try {
			this.dataSource.close();
		} catch (Exception e) {
			DBConnectionInfo.logError("Error closing the database connection pool", e);
		}
	}

	/**
	 * @param connURI the connection URI for new Service
	 * @return
	 */
	public DBConnectionService clone(String connURI) {
		return init(this.dbConnInfo.clone(connURI));
	}

	@Override
	public boolean equals(Object obj) {
		DBConnectionService objAsService;

		if (obj == null) {
			return false;
		}

		if (!(obj instanceof DBConnectionService)) {
			return false;
		}

		objAsService = (DBConnectionService) obj;

		return this.dbConnInfo.equals(objAsService.dbConnInfo);
	}

	/**
	 * Stops writing to the binary log the changes made by the sessions of this
	 * service, without disabling the binary log on the database server. Requires
	 * the MySQL privilege {@code SESSION_VARIABLES_ADMIN} (or
	 * {@code SYSTEM_VARIABLES_ADMIN}/{@code SUPER}).
	 * <p>
	 * The new policy is applied to each connection when it is obtained from the
	 * pool; connections already opened keep their current value until they are
	 * returned and obtained again.
	 */
	public void disableBinaryLogWriting() {
		this.setBinaryLogWriting(Boolean.FALSE);
	}

	/**
	 * Forces the sessions of this service to write their changes to the binary log.
	 *
	 * @see #disableBinaryLogWriting()
	 */
	public void enableBinaryLogWriting() {
		this.setBinaryLogWriting(Boolean.TRUE);
	}

	/**
	 * Stops controlling the binary log writing: sessions previously changed by this
	 * service are reset to the server default
	 * ({@code SET SESSION sql_log_bin = DEFAULT}) when obtained again.
	 */
	public void useServerDefaultBinaryLogWriting() {
		this.setBinaryLogWriting(null);
	}

	public boolean supportsBinaryLogWritingControl() {
		String uri = this.dbConnInfo.getConnectionURI();

		return uri != null && uri.toUpperCase().contains("MYSQL");
	}

	/**
	 * Applies the current binary log policy to a connection obtained from the pool.
	 * The statement is only executed when the physical session does not have the
	 * expected value yet.
	 *
	 * @param connection the connection just obtained from the pool
	 * @throws SQLException if the session variable could not be changed (e.g.
	 *                      missing privileges)
	 */
	void applyBinaryLogWriting(Connection connection) throws SQLException {
		Boolean desired = this.binaryLogWriting;

		Connection physical = unwrapPhysicalConnection(connection);
		String value;

		synchronized (this.appliedBinaryLogWriting) {
			boolean alreadyChanged = this.appliedBinaryLogWriting.containsKey(physical);

			if (!alreadyChanged && desired == null) {
				return;
			}

			if (alreadyChanged && Objects.equals(this.appliedBinaryLogWriting.get(physical), desired)) {
				return;
			}
		}

		value = desired == null ? "DEFAULT" : (desired ? "1" : "0");

		try (Statement st = connection.createStatement()) {
			st.execute("SET SESSION sql_log_bin = " + value);
		}

		DBConnectionInfo.logTrace("sql_log_bin set to {} on a session of '{}'", value,
				this.dbConnInfo.getConnectionURI());

		if (desired == null) {
			this.appliedBinaryLogWriting.remove(physical);
		} else {
			this.appliedBinaryLogWriting.put(physical, desired);
		}
	}

	private void prepareSession(Connection connection) throws DBException {

		try {
			this.applyBinaryLogWriting(connection);
		} catch (SQLException e) {
			DBConnectionInfo.logError("Could not apply binaryLogWriting={} on '{}'. Check that the user has the "
					+ "SESSION_VARIABLES_ADMIN (or SYSTEM_VARIABLES_ADMIN/SUPER) privilege and that no transaction "
					+ "is active", e, describeBinaryLogWriting(this.binaryLogWriting),
					this.dbConnInfo.getConnectionURI());

			try {
				connection.close();
			} catch (SQLException closeException) {
				DBConnectionInfo.logError("Error returning the connection to the pool", closeException);
			}

			throw new DBException(e);
		}
	}

	@JsonIgnore
	public OpenConnection openConnection(BaseConfiguration openedFrom) throws DBException {
		OpenConnection conn = new OpenConnection(this.openConnection(), openedFrom, this);

		this.addOpenConnection(conn);

		return conn;
	}

	private void addOpenConnection(OpenConnection conn) {

		synchronized (this.LOCK) {
			this.openConnections.add(conn);
		}
	}

	void removeOpenConnection(OpenConnection conn) {

		synchronized (this.LOCK) {
			this.openConnections.remove(conn);
		}
	}

	private Connection openConnection() throws DBException {

		final int maxAttempts = 5;
		final long retryDelayMillis = 2_000L;

		SQLException lastException = null;

		for (int attempt = 1; attempt <= maxAttempts; attempt++) {

			DBConnectionInfo.logDebug("Obtendo conexao. attempt={}/{}, active={}, idle={}, size={}, waitCount={}",
					attempt, maxAttempts, this.dataSource.getActive(), this.dataSource.getIdle(),
					this.dataSource.getSize(), this.dataSource.getWaitCount());

			try {
				Connection connection = this.dataSource.getConnection();

				this.prepareSession(connection);

				DBConnectionInfo.logTrace("Conexão obtida. attempt={}, active={}, idle={}, size={}, waitCount={}",
						attempt, this.dataSource.getActive(), this.dataSource.getIdle(), this.dataSource.getSize(),
						this.dataSource.getWaitCount());

				return connection;

			} catch (SQLException e) {
				lastException = e;

				DBConnectionInfo.logError(
						"Falha ao obter conexão. attempt={}/{}, active={}, idle={}, "
								+ "size={}, waitCount={}, sqlState={}, errorCode={}, message={}",
						e, attempt, maxAttempts, this.dataSource.getActive(), this.dataSource.getIdle(),
						this.dataSource.getSize(), this.dataSource.getWaitCount(), e.getSQLState(), e.getErrorCode(),
						e.getMessage());

				this.logExceptionChain(e);

				if (this.isUnknownDatabase(e)) {
					throw new DBException(e);
				}

				if (!this.isTransientConnectionFailure(e)) {
					throw new DBException(e);
				}

				if (attempt < maxAttempts) {
					this.sleepBeforeRetry(retryDelayMillis);
				}
			}
		}

		throw new DBException(lastException);
	}

	private boolean isUnknownDatabase(SQLException e) {
		return DBUtilities.MYSQL_DATABASE.equals(DBUtilities.determineDataBaseFromException(e))
				&& DBException.checkIfExceptionContainsMessage(e, "Unknown database");
	}

	private boolean isTransientConnectionFailure(SQLException e) {

		SQLException current = e;

		while (current != null) {
			String sqlState = current.getSQLState();
			Throwable cause;

			/*
			 * SQLState classe 08 = connection exception.
			 */
			if (sqlState != null && sqlState.startsWith("08")) {
				return true;
			}

			cause = current.getCause();

			while (cause != null) {

				if (cause instanceof java.net.SocketException || cause instanceof java.net.ConnectException
						|| cause instanceof java.net.SocketTimeoutException) {
					return true;
				}

				cause = cause.getCause();
			}

			current = current.getNextException();
		}

		return false;
	}

	private void logExceptionChain(SQLException exception) {

		SQLException current = exception;
		int index = 1;

		while (current != null) {
			DBConnectionInfo.logError("SQLException[{}]: type={}, sqlState={}, errorCode={}, message={}", current,
					index, current.getClass().getName(), current.getSQLState(), current.getErrorCode(),
					current.getMessage());

			current = current.getNextException();
			index++;
		}
	}

	private void sleepBeforeRetry(long millis) throws EtlConfException {

		try {
			Thread.sleep(millis);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new EtlConfException(e);
		}
	}

	public static synchronized DBConnectionService init(String driveClassName, String connectionURI,
			String dataBaseUserName, String dataBaseUserPassword) {
		DBConnectionInfo connInfo = new DBConnectionInfo();

		connInfo.setDriveClassName(driveClassName);
		connInfo.setConnectionURI(connectionURI);
		connInfo.setDataBaseUserName(dataBaseUserName);
		connInfo.setDataBaseUserPassword(dataBaseUserPassword);

		return init(connInfo);
	}

	private static DBConnectionService retrieveExistingService(DBConnectionInfo info) {

		for (DBConnectionService service : services) {

			if (service.dbConnInfo.equals(info)) {
				return service;
			}
		}

		return null;
	}

	public synchronized static DBConnectionService init(DBConnectionInfo dbConnInfo) {
		DBConnectionService service = retrieveExistingService(dbConnInfo);

		if (service == null) {
			service = new DBConnectionService(dbConnInfo);

			services.add(service);
		} else if (dbConnInfo.getBinaryLogWriting() != null
				&& !Objects.equals(dbConnInfo.getBinaryLogWriting(), service.getBinaryLogWriting())) {

			DBConnectionInfo.logWarn(
					"A connection service for '{}' already exists with binaryLogWriting={}. The requested value {} "
							+ "is ignored because the service is shared by all configurations using this URI",
					dbConnInfo.getConnectionURI(), service.getBinaryLogWriting(), dbConnInfo.getBinaryLogWriting());
		}

		return service;
	}

	private static String describeBinaryLogWriting(Boolean value) {
		return value == null ? "SERVER_DEFAULT" : (value ? "ENABLED" : "DISABLED");
	}

	private static Connection unwrapPhysicalConnection(Connection connection) {

		try {

			if (connection.isWrapperFor(Connection.class)) {
				Connection physical = connection.unwrap(Connection.class);

				if (physical != null) {
					return physical;
				}
			}
		} catch (SQLException | RuntimeException e) {
			DBConnectionInfo.logTrace("Could not unwrap the physical connection: {}", e.getMessage());
		}

		return connection;
	}
}
