/**
 * 
 */
package org.openmrs.module.epts.etl.utilities.db.conn;

import java.io.Closeable;
import java.sql.Array;
import java.sql.Blob;
import java.sql.CallableStatement;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.NClob;
import java.sql.PreparedStatement;
import java.sql.SQLClientInfoException;
import java.sql.SQLException;
import java.sql.SQLWarning;
import java.sql.SQLXML;
import java.sql.Savepoint;
import java.sql.Statement;
import java.sql.Struct;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.Executor;

import org.openmrs.module.epts.etl.conf.interfaces.BaseConfiguration;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.db.DBUtilities;

/**
 * @author jpboane
 */
public class OpenConnection implements Connection, Closeable {

	public static CommonUtilities utilities = CommonUtilities.getInstance();

	static int qtyOpenedConnections;

	static int qtyClosedConnections;

	private Connection connection;

	private boolean operationTerminatedSuccessifully;

	private String id;

	private Date openDate;

	private Date closeDate;

	private DBConnectionService connService;

	private BaseConfiguration openedFrom;

	/**
	 * Last auto-commit mode explicitly requested through {@link #setAutoCommit(boolean)}. When
	 * {@code null}, the pool default ({@link DBConnectionInfo#isAutoCommit()}) applies.
	 */
	private Boolean requestedAutoCommit;

	protected OpenConnection(Connection conn, BaseConfiguration openedFrom, DBConnectionService service) {
		this.connection = conn;
		this.operationTerminatedSuccessifully = false;
		this.id = "CONN_" + hashCode();
		this.openDate = new Date();
		this.connService = service;
		this.openedFrom = openedFrom;

		qtyOpenedConnections++;
	}

	public DBConnectionInfo getDbConnInfo() {
		return connService.getDbConnInfo();
	}

	public Date getOpenDate() {
		return openDate;
	}

	public Date getCloseDate() {
		return closeDate;
	}

	public DBConnectionService getConnService() {
		return connService;
	}

	public void markAsSuccessifullyTerminated() {
		this.operationTerminatedSuccessifully = true;
	}

	public static void markAllAsSuccessifullyTerminected(OpenConnection... conns) {
		markAllAsSuccessifullyTerminected(Arrays.asList(conns));
	}

	public static void finalizeAllConnections(BaseConfiguration finalizer, OpenConnection... conns) {
		finalizeAllConnections(Arrays.asList(conns), finalizer);
	}

	public static void markAllAsSuccessifullyTerminected(List<OpenConnection> conns) {
		if (!CommonUtilities.getInstance().listHasElement(conns))
			return;

		for (OpenConnection conn : conns) {

			if (conn != null) {
				conn.markAsSuccessifullyTerminated();
			}
		}
	}

	public static void finalizeAllConnections(List<OpenConnection> conns, BaseConfiguration finalizer) {
		if (!CommonUtilities.getInstance().listHasElement(conns))
			return;

		RuntimeException failure = null;

		for (OpenConnection conn : conns) {

			if (conn != null) {

				try {

					// A failed commit must not authorize commits on the remaining resources.
					if (failure != null) {
						conn.setOperationTerminatedSuccessifully(false);
					}
					conn.finalizeConnection(finalizer);
				} catch (Exception e) {

					if (failure == null) {
						failure = e instanceof RuntimeException ? (RuntimeException) e : new RuntimeException(e);
					} else {
						failure.addSuppressed(e);
					}
				}
			}
		}

		if (failure != null) {
			throw failure;
		}
	}

	/**
	 * @return o valor do atributo {@link #id}
	 */
	public String getId() {
		return id;
	}

	/**
	 * @return o valor do atributo {@link #connection}
	 */
	public Connection getConnection_() {
		return connection;
	}

	/**
	 * Modifica o valor do atributo {@link #connection} para o valor fornecido pelo
	 * par�metro <code>connection</code>
	 * 
	 * @param connection novo valor para o atributo {@link #connection}
	 */
	public void setConnection(Connection connection) {
		this.connection = connection;
	}

	/**
	 * @return o valor do atributo {@link #operationTerminatedSuccessifully}
	 */
	public boolean isOperationTerminatedSuccessifully() {
		return operationTerminatedSuccessifully;
	}

	/**
	 * Modifica o valor do atributo {@link #operationTerminatedSuccessifully} para o
	 * valor fornecido pelo par�metro <code>operationTerminatedSuccessifully</code>
	 * 
	 * @param operationTerminatedSuccessifully novo valor para o atributo
	 *                                         {@link #operationTerminatedSuccessifully}
	 */
	public void setOperationTerminatedSuccessifully(boolean operationTerminatedSuccessifully) {
		this.operationTerminatedSuccessifully = operationTerminatedSuccessifully;
	}

	/**
	 * Finaliza a conexao associada a este objecto
	 */
	public void finalizeConnection(BaseConfiguration finalizedFrom) {

		if (finalizedFrom != openedFrom) {
			throw new ForbiddenOperationException("Only the opening object can finalize the connection!!");
		}

		if (connection == null)
			return;

		RuntimeException failure = null;

		try {

			if (connection.isClosed()) {

				if (pendingWorkWasLost()) {
					throw new SQLException("Connection " + this.id + " was closed outside the ETL before its "
							+ "transaction was committed. The work done on it may not have been persisted");
				}

				return;
			}

			if (!connection.getAutoCommit()) {

				if (this.operationTerminatedSuccessifully) {
					commit();
				} else {
					rollback();
				}
			}

		} catch (SQLException e) {
			failure = new RuntimeException(e);
		} finally {

			try {
				this.close();
			} catch (RuntimeException e) {

				if (failure == null) {
					failure = e;
				} else {
					failure.addSuppressed(e);
				}
			} finally {
				connService.removeOpenConnection(this);
				connection = null;
			}
			qtyClosedConnections++;
		}

		if (failure != null) {
			throw failure;
		}
	}

	/**
	 * A connection closed before finalization only loses work when it was not closed by the ETL itself
	 * (see {@link #close()}), the operation was marked as successful (so a commit was expected) and the
	 * connection was not in auto-commit mode. This happens, for example, when the driver loses the
	 * connection or the pool removes it as abandoned.
	 */
	private boolean pendingWorkWasLost() {
		return this.closeDate == null && this.operationTerminatedSuccessifully && !wasInAutoCommitMode();
	}

	private boolean wasInAutoCommitMode() {
		if (this.requestedAutoCommit != null) {
			return this.requestedAutoCommit;
		}

		return connService != null && connService.getDbConnInfo() != null && connService.getDbConnInfo().isAutoCommit();
	}

	private void tryToReopen() throws SQLException {

		if (!this.isFinalized()) {

			if (isClosed()) {
				this.connection = connService.openConnection(this.openedFrom);
			}
		}
	}

	/**
	 * @return
	 */
	public boolean isFinalized() {
		return connection == null;
	}

	@Override
	public <T> T unwrap(Class<T> iface) throws SQLException {
		tryToReopen();

		return connection.unwrap(iface);
	}

	@Override
	public boolean isWrapperFor(Class<?> iface) throws SQLException {
		tryToReopen();

		return connection.isWrapperFor(iface);
	}

	@Override
	public Statement createStatement() throws SQLException {
		tryToReopen();

		return connection.createStatement();
	}

	@Override
	public PreparedStatement prepareStatement(String sql) throws SQLException {
		tryToReopen();

		return connection.prepareStatement(sql);
	}

	@Override
	public CallableStatement prepareCall(String sql) throws SQLException {
		tryToReopen();

		return connection.prepareCall(sql);
	}

	@Override
	public String nativeSQL(String sql) throws SQLException {
		tryToReopen();

		return connection.nativeSQL(sql);
	}

	@Override
	public void setAutoCommit(boolean autoCommit) throws SQLException {
		tryToReopen();

		connection.setAutoCommit(autoCommit);

		this.requestedAutoCommit = autoCommit;
	}

	@Override
	public boolean getAutoCommit() throws SQLException {
		tryToReopen();

		return connection.getAutoCommit();
	}

	@Override
	public void commit() throws SQLException {
		DBConnectionInfo.logDebug("Committing connection {}", this);

		if (connection == null || connection.isClosed()) {
			throw new SQLException("Cannot commit a closed connection");
		}
		connection.commit();

		DBConnectionInfo.logTrace("Connection committed {}", this);
	}

	public void commitCurrentWork() throws DBException {

		try {
			this.commit();
		} catch (SQLException e) {
			throw new DBException(e);
		}
	}

	@Override
	public void rollback() throws SQLException {
		DBConnectionInfo.logDebug("Rolling back connection {}", this);

		if (!isClosed())
			connection.rollback();

		DBConnectionInfo.logTrace("Connection rolled back {}", this);
	}

	@Override
	public void close() {

		try {

			DBConnectionInfo.logDebug("Closing connection {}", this);

			if (!isClosed()) {
				connection.close();

				this.closeDate = new Date();
				DBConnectionInfo.logTrace("Connection closed {}", this);
			}

		} catch (SQLException e) {
			DBConnectionInfo.logError("Error closing connection {}", e, this);
			throw new RuntimeException(e);
		}
	}

	@Override
	public boolean isClosed() throws SQLException {
		return connection != null && connection.isClosed();
	}

	@Override
	public DatabaseMetaData getMetaData() throws SQLException {
		tryToReopen();

		return connection.getMetaData();
	}

	@Override
	public void setReadOnly(boolean readOnly) throws SQLException {
		if (!isClosed())
			connection.setReadOnly(readOnly);
	}

	@Override
	public boolean isReadOnly() throws SQLException {
		return connection.isReadOnly();
	}

	@Override
	public void setCatalog(String catalog) throws SQLException {
		tryToReopen();

		connection.setCatalog(catalog);
	}

	@Override
	public String getCatalog() throws SQLException {
		tryToReopen();

		return connection.getCatalog();
	}

	@Override
	public void setTransactionIsolation(int level) throws SQLException {
		tryToReopen();

		connection.setTransactionIsolation(level);
	}

	@Override
	public int getTransactionIsolation() throws SQLException {
		tryToReopen();

		return connection.getTransactionIsolation();
	}

	@Override
	public SQLWarning getWarnings() throws SQLException {
		tryToReopen();

		return connection.getWarnings();
	}

	@Override
	public void clearWarnings() throws SQLException {
		tryToReopen();

		connection.clearWarnings();
	}

	@Override
	public Statement createStatement(int resultSetType, int resultSetConcurrency) throws SQLException {
		tryToReopen();

		return connection.createStatement(resultSetType, resultSetConcurrency);
	}

	@Override
	public PreparedStatement prepareStatement(String sql, int resultSetType, int resultSetConcurrency)
			throws SQLException {
		tryToReopen();

		return connection.prepareStatement(sql, resultSetType, resultSetConcurrency);
	}

	@Override
	public CallableStatement prepareCall(String sql, int resultSetType, int resultSetConcurrency) throws SQLException {
		tryToReopen();

		return connection.prepareCall(sql, resultSetType, resultSetConcurrency);
	}

	@Override
	public Map<String, Class<?>> getTypeMap() throws SQLException {
		tryToReopen();

		return connection.getTypeMap();
	}

	@Override
	public void setTypeMap(Map<String, Class<?>> map) throws SQLException {
		tryToReopen();

		connection.setTypeMap(map);
	}

	@Override
	public void setHoldability(int holdability) throws SQLException {
		tryToReopen();

		connection.setHoldability(holdability);
	}

	@Override
	public int getHoldability() throws SQLException {
		tryToReopen();

		return connection.getHoldability();
	}

	@Override
	public Savepoint setSavepoint() throws SQLException {
		tryToReopen();

		return connection.setSavepoint();
	}

	@Override
	public Savepoint setSavepoint(String name) throws SQLException {
		tryToReopen();

		return connection.setSavepoint(name);
	}

	@Override
	public void rollback(Savepoint savepoint) throws SQLException {
		tryToReopen();

		connection.rollback(savepoint);
	}

	@Override
	public void releaseSavepoint(Savepoint savepoint) throws SQLException {
		tryToReopen();

		connection.releaseSavepoint(savepoint);
	}

	@Override
	public Statement createStatement(int resultSetType, int resultSetConcurrency, int resultSetHoldability)
			throws SQLException {
		tryToReopen();

		return connection.createStatement(resultSetType, resultSetConcurrency, resultSetHoldability);
	}

	@Override
	public PreparedStatement prepareStatement(String sql, int resultSetType, int resultSetConcurrency,
			int resultSetHoldability) throws SQLException {
		tryToReopen();

		return connection.prepareStatement(sql, resultSetType, resultSetConcurrency, resultSetHoldability);
	}

	@Override
	public CallableStatement prepareCall(String sql, int resultSetType, int resultSetConcurrency,
			int resultSetHoldability) throws SQLException {
		tryToReopen();

		return connection.prepareCall(sql, resultSetType, resultSetConcurrency, resultSetHoldability);
	}

	@Override
	public PreparedStatement prepareStatement(String sql, int autoGeneratedKeys) throws SQLException {
		tryToReopen();

		return connection.prepareStatement(sql, autoGeneratedKeys);
	}

	@Override
	public PreparedStatement prepareStatement(String sql, int[] columnIndexes) throws SQLException {
		tryToReopen();

		return connection.prepareStatement(sql, columnIndexes);
	}

	@Override
	public PreparedStatement prepareStatement(String sql, String[] columnNames) throws SQLException {
		tryToReopen();

		return connection.prepareStatement(sql, columnNames);
	}

	@Override
	public Clob createClob() throws SQLException {
		tryToReopen();

		return connection.createClob();
	}

	@Override
	public Blob createBlob() throws SQLException {
		tryToReopen();

		return connection.createBlob();
	}

	@Override
	public NClob createNClob() throws SQLException {
		tryToReopen();

		return connection.createNClob();
	}

	@Override
	public SQLXML createSQLXML() throws SQLException {
		tryToReopen();

		return connection.createSQLXML();
	}

	@Override
	public boolean isValid(int timeout) throws SQLException {
		tryToReopen();

		return connection.isValid(timeout);
	}

	@Override
	public void setClientInfo(String name, String value) throws SQLClientInfoException {

		try {
			tryToReopen();
		} catch (SQLException e) {
			throw new RuntimeException(e);
		}

		connection.setClientInfo(name, value);
	}

	@Override
	public void setClientInfo(Properties properties) throws SQLClientInfoException {

		try {
			tryToReopen();
		} catch (SQLException e) {
			throw new RuntimeException(e);
		}

		connection.setClientInfo(properties);
	}

	@Override
	public String getClientInfo(String name) throws SQLException {
		tryToReopen();

		return connection.getClientInfo(name);
	}

	@Override
	public Properties getClientInfo() throws SQLException {
		tryToReopen();

		return connection.getClientInfo();
	}

	@Override
	public Array createArrayOf(String typeName, Object[] elements) throws SQLException {
		tryToReopen();

		return connection.createArrayOf(typeName, elements);
	}

	@Override
	public Struct createStruct(String typeName, Object[] attributes) throws SQLException {
		tryToReopen();

		return connection.createStruct(typeName, attributes);
	}

	@Override
	public void setSchema(String schema) throws SQLException {
		tryToReopen();

		connection.setSchema(schema);
	}

	@Override
	public String getSchema() throws SQLException {
		String schema = connService.getDbConnInfo().getSchema();

		if (utilities.stringHasValue(schema)) {
			return schema;
		}

		tryToReopen();

		if (DBUtilities.isMySQLDB(this))
			return this.getCatalog();
		if (DBUtilities.isOracleDB(this))
			return this.getMetaData().getUserName();
		if (DBUtilities.isPostgresDB(this))
			return "public";

		return connection.getSchema();
	}

	@Override
	public void abort(Executor executor) throws SQLException {
		tryToReopen();

		connection.abort(executor);
	}

	@Override
	public void setNetworkTimeout(Executor executor, int milliseconds) throws SQLException {
		tryToReopen();

		connection.setNetworkTimeout(executor, milliseconds);
	}

	@Override
	public int getNetworkTimeout() throws SQLException {
		tryToReopen();

		return connection.getNetworkTimeout();
	}

	@Override
	public String toString() {
		return "id[" + id + "] url:[" + this.connService.getDbConnInfo().getConnectionURI() + "]";
	}

	@Override
	public boolean equals(Object obj) {
		if (!(obj instanceof OpenConnection))
			return false;

		return this.id.equals(((OpenConnection) obj).id);
	}
}
