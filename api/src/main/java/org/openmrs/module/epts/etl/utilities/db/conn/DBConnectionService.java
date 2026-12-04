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
	private final Object LOCK = new Object();

	private static List<DBConnectionService> services = new CopyOnWriteArrayList<DBConnectionService>();

	private DBConnectionInfo dbConnInfo;

	private DataSource dataSource;

	private final List<OpenConnection> openConnections = new CopyOnWriteArrayList<>();

	/**
	 * Binary log writing policy applied to the sessions of this service.
	 * <ul>
	 * <li>{@code null}: the session value is not touched (server default);</li>
	 * <li>{@link Boolean#FALSE}: changes made through this service are not written to the binary
	 * log ({@code SET SESSION sql_log_bin = 0});</li>
	 * <li>{@link Boolean#TRUE}: changes are explicitly written to the binary log
	 * ({@code SET SESSION sql_log_bin = 1}).</li>
	 * </ul>
	 * The binary log itself stays enabled on the MySQL server; only the sessions opened by this
	 * service are affected.
	 */
	private volatile Boolean binaryLogWriting;

	/**
	 * Value of {@code sql_log_bin} already applied to each physical (pooled) connection. A
	 * connection is only present when a value other than the server default was applied, so pooled
	 * sessions are only touched again when the policy changes.
	 */
	private final Map<Connection, Boolean> appliedBinaryLogWriting = Collections
			.synchronizedMap(new WeakHashMap<Connection, Boolean>());

	private DBConnectionService(DBConnectionInfo dbConnInfo) {

		this.dbConnInfo = dbConnInfo;

		if (dbConnInfo.getBinaryLogWriting() != null) {
			setBinaryLogWriting(dbConnInfo.getBinaryLogWriting());
		}

		this.dataSource = new DataSource();

		this.dataSource.setDriverClassName(dbConnInfo.getDriveClassName());
		this.dataSource.setUrl(dbConnInfo.getConnectionURI());
		this.dataSource.setUsername(dbConnInfo.getDataBaseUserName());
		this.dataSource.setPassword(dbConnInfo.getDataBaseUserPassword());

		int maxActive = dbConnInfo.getMaxActiveConnections() > 0 ? dbConnInfo.getMaxActiveConnections() : 16;

		int maxIdle = dbConnInfo.getMaxIdleConnections() > 0 ? dbConnInfo.getMaxIdleConnections() : 8;

		int minIdle = dbConnInfo.getMinIdleConnections() > 0 ? dbConnInfo.getMinIdleConnections() : 2;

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

	@Override
	public void finalize() {
		try {
			this.dataSource.close();
		} catch (Exception e) {
			DBConnectionInfo.logError("Error closing the database connection pool", e);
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

	public DBConnectionInfo getDbConnInfo() {
		return dbConnInfo;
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
		if (obj == null) {
			return false;
		}

		if (!(obj instanceof DBConnectionService)) {
			return false;
		}

		DBConnectionService objAsService = (DBConnectionService) obj;

		return this.dbConnInfo.equals(objAsService.dbConnInfo);
	}

	private static DBConnectionService retrieveExistingService(DBConnectionInfo info) {
		for (DBConnectionService service : services) {
			if (service.dbConnInfo.equals(info))
				return service;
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

	/**
	 * Stops writing to the binary log the changes made by the sessions of this service, without
	 * disabling the binary log on the database server. Requires the MySQL privilege
	 * {@code SESSION_VARIABLES_ADMIN} (or {@code SYSTEM_VARIABLES_ADMIN}/{@code SUPER}).
	 * <p>
	 * The new policy is applied to each connection when it is obtained from the pool; connections
	 * already opened keep their current value until they are returned and obtained again.
	 */
	public void disableBinaryLogWriting() {
		setBinaryLogWriting(Boolean.FALSE);
	}

	/**
	 * Forces the sessions of this service to write their changes to the binary log.
	 *
	 * @see #disableBinaryLogWriting()
	 */
	public void enableBinaryLogWriting() {
		setBinaryLogWriting(Boolean.TRUE);
	}

	/**
	 * Stops controlling the binary log writing: sessions previously changed by this service are reset
	 * to the server default ({@code SET SESSION sql_log_bin = DEFAULT}) when obtained again.
	 */
	public void useServerDefaultBinaryLogWriting() {
		setBinaryLogWriting(null);
	}

	/**
	 * @param binaryLogWriting {@code true} to write, {@code false} to skip writing, {@code null} to
	 *            use the server default.
	 * @throws ForbiddenOperationException if a value is requested for a non MySQL connection
	 */
	public void setBinaryLogWriting(Boolean binaryLogWriting) {
		if (binaryLogWriting != null && !supportsBinaryLogWritingControl()) {
			throw new ForbiddenOperationException("Binary log writing control is only supported on MySQL connections. "
					+ "Connection: " + dbConnInfo.getConnectionURI());
		}

		Boolean previous = this.binaryLogWriting;

		this.binaryLogWriting = binaryLogWriting;

		if (!Objects.equals(previous, binaryLogWriting)) {
			DBConnectionInfo.logInfo("Binary log writing for '{}' changed from {} to {}", dbConnInfo.getConnectionURI(),
					describeBinaryLogWriting(previous), describeBinaryLogWriting(binaryLogWriting));
		}
	}

	/**
	 * @return the current policy: {@code true}, {@code false} or {@code null} (server default)
	 */
	public Boolean getBinaryLogWriting() {
		return binaryLogWriting;
	}

	/**
	 * @return {@code true} unless this service was explicitly configured to skip the binary log
	 */
	public boolean isBinaryLogWritingEnabled() {
		return !Boolean.FALSE.equals(binaryLogWriting);
	}

	public boolean supportsBinaryLogWritingControl() {
		String uri = dbConnInfo.getConnectionURI();

		return uri != null && uri.toUpperCase().contains("MYSQL");
	}

	private static String describeBinaryLogWriting(Boolean value) {
		return value == null ? "SERVER_DEFAULT" : (value ? "ENABLED" : "DISABLED");
	}

	/**
	 * Applies the current binary log policy to a connection obtained from the pool. The statement is
	 * only executed when the physical session does not have the expected value yet.
	 *
	 * @param connection the connection just obtained from the pool
	 * @throws SQLException if the session variable could not be changed (e.g. missing privileges)
	 */
	void applyBinaryLogWriting(Connection connection) throws SQLException {
		Boolean desired = this.binaryLogWriting;

		Connection physical = unwrapPhysicalConnection(connection);

		synchronized (appliedBinaryLogWriting) {
			boolean alreadyChanged = appliedBinaryLogWriting.containsKey(physical);

			if (!alreadyChanged && desired == null) {
				return;
			}

			if (alreadyChanged && Objects.equals(appliedBinaryLogWriting.get(physical), desired)) {
				return;
			}
		}

		String value = desired == null ? "DEFAULT" : (desired ? "1" : "0");

		try (Statement st = connection.createStatement()) {
			st.execute("SET SESSION sql_log_bin = " + value);
		}

		DBConnectionInfo.logTrace("sql_log_bin set to {} on a session of '{}'", value, dbConnInfo.getConnectionURI());

		if (desired == null) {
			appliedBinaryLogWriting.remove(physical);
		} else {
			appliedBinaryLogWriting.put(physical, desired);
		}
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

	private void prepareSession(Connection connection) throws DBException {
		try {
			applyBinaryLogWriting(connection);
		} catch (SQLException e) {
			DBConnectionInfo.logError("Could not apply binaryLogWriting={} on '{}'. Check that the user has the "
					+ "SESSION_VARIABLES_ADMIN (or SYSTEM_VARIABLES_ADMIN/SUPER) privilege and that no transaction "
					+ "is active", e, describeBinaryLogWriting(binaryLogWriting), dbConnInfo.getConnectionURI());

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
		OpenConnection conn = new OpenConnection(openConnection(), openedFrom, this);
		addOpenConnection(conn);

		return conn;
	}

	private void addOpenConnection(OpenConnection conn) {
		synchronized (LOCK) {
			this.openConnections.add(conn);
		}
	}

	void removeOpenConnection(OpenConnection conn) {
		synchronized (LOCK) {
			this.openConnections.remove(conn);
		}
	}

	private Connection openConnection() throws DBException {

		final int maxAttempts = 5;
		final long retryDelayMillis = 2_000L;

		SQLException lastException = null;

		for (int attempt = 1; attempt <= maxAttempts; attempt++) {

			DBConnectionInfo.logDebug(
					"Obtendo conexao. attempt={}/{}, active={}, idle={}, size={}, waitCount={}", attempt, maxAttempts,
					dataSource.getActive(), dataSource.getIdle(), dataSource.getSize(), dataSource.getWaitCount());

			try {
				Connection connection = dataSource.getConnection();

				prepareSession(connection);

				DBConnectionInfo.logTrace(
						"Conexão obtida. attempt={}, active={}, idle={}, size={}, waitCount={}", attempt,
						dataSource.getActive(), dataSource.getIdle(), dataSource.getSize(), dataSource.getWaitCount());

				return connection;

			} catch (SQLException e) {
				lastException = e;

				DBConnectionInfo.logError("Falha ao obter conexão. attempt={}/{}, active={}, idle={}, "
						+ "size={}, waitCount={}, sqlState={}, errorCode={}, message={}", e, attempt,
								maxAttempts, dataSource.getActive(), dataSource.getIdle(), dataSource.getSize(),
								dataSource.getWaitCount(), e.getSQLState(), e.getErrorCode(), e.getMessage());

				logExceptionChain(e);

				if (isUnknownDatabase(e)) {
					throw new DBException(e);
				}

				if (!isTransientConnectionFailure(e)) {
					throw new DBException(e);
				}

				if (attempt < maxAttempts) {
					sleepBeforeRetry(retryDelayMillis);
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

			/*
			 * SQLState classe 08 = connection exception.
			 */
			if (sqlState != null && sqlState.startsWith("08")) {
				return true;
			}

			Throwable cause = current.getCause();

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
			DBConnectionInfo.logError("SQLException[{}]: type={}, sqlState={}, errorCode={}, message={}",
					current, index, current.getClass().getName(), current.getSQLState(), current.getErrorCode(),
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
}
