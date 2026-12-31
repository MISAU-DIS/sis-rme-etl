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
import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseDialect;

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
	 * Last auto-commit mode explicitly requested through
	 * {@link #setAutoCommit(boolean)}. When {@code null}, the pool default
	 * ({@link DBConnectionInfo#isAutoCommit()}) applies.
	 */
	private Boolean requestedAutoCommit;

	/**
	 * Connection to the database of the stage area, when it is not the database of
	 * this connection. It is committed, rolled back and closed with this one.
	 */
	private OpenConnection stageConnection;

	protected OpenConnection(Connection conn, BaseConfiguration openedFrom, DBConnectionService service) {
		this.connection = conn;
		this.operationTerminatedSuccessifully = false;
		this.id = "CONN_" + this.hashCode();
		this.openDate = new Date();
		this.connService = service;
		this.openedFrom = openedFrom;

		qtyOpenedConnections++;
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
		return this.operationTerminatedSuccessifully;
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
	 * @return o valor do atributo {@link #id}
	 */
	public String getId() {
		return this.id;
	}

	public Date getOpenDate() {
		return this.openDate;
	}

	public Date getCloseDate() {
		return this.closeDate;
	}

	public DBConnectionService getConnService() {
		return this.connService;
	}

	/**
	 * @return the configuration that opened this connection and may finalize it
	 */
	public BaseConfiguration getOpenedFrom() {
		return this.openedFrom;
	}

	public DBConnectionInfo getDbConnInfo() {
		return this.connService.getDbConnInfo();
	}

	public DatabaseDialect getDialect() {
		return this.getDbConnInfo().getDialect();
	}

	/**
	 * @return o valor do atributo {@link #connection}
	 */
	public Connection getConnection_() {
		return this.connection;
	}

	/**
	 * @return
	 */
	public boolean isFinalized() {
		return this.connection == null;
	}

	@Override
	public boolean isClosed() throws SQLException {
		return this.connection != null && this.connection.isClosed();
	}

	@Override
	public boolean isReadOnly() throws SQLException {
		return this.connection.isReadOnly();
	}

	@Override
	public void setReadOnly(boolean readOnly) throws SQLException {

		if (!this.isClosed()) {
			this.connection.setReadOnly(readOnly);
		}
	}

	/**
	 * @param stageConnInfo the database of the stage area
	 * @return this connection if it already uses that database; otherwise the
	 *         connection which follows the transactions of this one
	 */
	public synchronized OpenConnection getStageConnection(DBConnectionInfo stageConnInfo) throws DBException {

		if (this.getDbConnInfo() == stageConnInfo || this.getDbConnInfo().equals(stageConnInfo)) {
			return this;
		}

		try {

			if (this.connection == null) {
				throw new SQLException("The stage area cannot be used by a finalized connection");
			}

			if (this.stageConnection == null || this.stageConnection.isFinalized()) {
				boolean autoCommit = this.getAutoCommit();

				this.stageConnection = stageConnInfo.openConnection(this.openedFrom);

				if (this.stageConnection.getAutoCommit() != autoCommit) {
					this.stageConnection.setAutoCommit(autoCommit);
				}
			}
		} catch (DBException e) {
			throw e;
		} catch (SQLException e) {
			throw new DBException(e);
		}

		return this.stageConnection;
	}

	public void markAsSuccessifullyTerminated() {
		this.operationTerminatedSuccessifully = true;
	}

	/**
	 * Finaliza a conexao associada a este objecto
	 */
	public void finalizeConnection(BaseConfiguration finalizedFrom) {

		RuntimeException failure = null;

		if (finalizedFrom != this.openedFrom) {
			throw new ForbiddenOperationException("Only the opening object can finalize the connection!!");
		}

		if (this.connection == null) {
			return;
		}

		try {

			if (this.connection.isClosed()) {

				if (this.pendingWorkWasLost()) {
					throw new SQLException("Connection " + this.id + " was closed outside the ETL before its "
							+ "transaction was committed. The work done on it may not have been persisted");
				}

				return;
			}

			if (!this.connection.getAutoCommit()) {

				if (this.operationTerminatedSuccessifully) {
					this.commit();
				} else {
					this.rollback();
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
				this.connService.removeOpenConnection(this);
				this.connection = null;
			}
			qtyClosedConnections++;
		}

		if (failure != null) {
			throw failure;
		}
	}

	/**
	 * A connection closed before finalization only loses work when it was not
	 * closed by the ETL itself (see {@link #close()}), the operation was marked as
	 * successful (so a commit was expected) and the connection was not in
	 * auto-commit mode. This happens, for example, when the driver loses the
	 * connection or the pool removes it as abandoned.
	 */
	private boolean pendingWorkWasLost() {
		return this.closeDate == null && this.operationTerminatedSuccessifully && !this.wasInAutoCommitMode();
	}

	private boolean wasInAutoCommitMode() {

		if (this.requestedAutoCommit != null) {
			return this.requestedAutoCommit;
		}

		return this.connService != null && this.connService.getDbConnInfo() != null
				&& this.connService.getDbConnInfo().isAutoCommit();
	}

	private void tryToReopen() throws SQLException {

		if (!this.isFinalized()) {

			if (this.isClosed()) {
				this.connection = this.connService.openConnection(this.openedFrom);
			}
		}
	}

	@Override
	public <T> T unwrap(Class<T> iface) throws SQLException {
		this.tryToReopen();

		return this.connection.unwrap(iface);
	}

	@Override
	public boolean isWrapperFor(Class<?> iface) throws SQLException {
		this.tryToReopen();

		return this.connection.isWrapperFor(iface);
	}

	@Override
	public Statement createStatement() throws SQLException {
		this.tryToReopen();

		return this.connection.createStatement();
	}

	@Override
	public PreparedStatement prepareStatement(String sql) throws SQLException {
		this.tryToReopen();

		return this.connection.prepareStatement(this.getDialect().translate(sql));
	}

	@Override
	public CallableStatement prepareCall(String sql) throws SQLException {
		this.tryToReopen();

		return this.connection.prepareCall(this.getDialect().translate(sql));
	}

	@Override
	public String nativeSQL(String sql) throws SQLException {
		this.tryToReopen();

		return this.connection.nativeSQL(sql);
	}

	@Override
	public void setAutoCommit(boolean autoCommit) throws SQLException {
		this.tryToReopen();

		this.connection.setAutoCommit(autoCommit);

		if (this.stageConnection != null) {
			this.stageConnection.setAutoCommit(autoCommit);
		}

		this.requestedAutoCommit = autoCommit;
	}

	@Override
	public boolean getAutoCommit() throws SQLException {
		this.tryToReopen();

		return this.connection.getAutoCommit();
	}

	@Override
	public void commit() throws SQLException {
		DBConnectionInfo.logDebug("Committing connection {}", this);

		if (this.connection == null || this.connection.isClosed()) {
			throw new SQLException("Cannot commit a closed connection");
		}

		// The stage area is saved first: if the second commit fails, the work is
		// repeated instead of being lost
		if (this.stageConnection != null) {
			this.stageConnection.commit();
		}

		this.connection.commit();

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

		if (this.stageConnection != null) {
			this.stageConnection.rollback();
		}

		if (!this.isClosed()) {
			this.connection.rollback();
		}

		DBConnectionInfo.logTrace("Connection rolled back {}", this);
	}

	@Override
	public void close() {
		OpenConnection stage = this.stageConnection;

		if (stage != null) {
			this.stageConnection = null;

			// What had to be saved was already committed with this connection
			stage.setOperationTerminatedSuccessifully(false);
			stage.finalizeConnection(this.openedFrom);
		}

		try {

			DBConnectionInfo.logDebug("Closing connection {}", this);

			if (!this.isClosed()) {
				this.connection.close();

				this.closeDate = new Date();
				DBConnectionInfo.logTrace("Connection closed {}", this);
			}

		} catch (SQLException e) {
			DBConnectionInfo.logError("Error closing connection {}", e, this);
			throw new RuntimeException(e);
		}
	}

	@Override
	public DatabaseMetaData getMetaData() throws SQLException {
		this.tryToReopen();

		return this.connection.getMetaData();
	}

	@Override
	public void setCatalog(String catalog) throws SQLException {
		this.tryToReopen();

		this.connection.setCatalog(catalog);
	}

	@Override
	public String getCatalog() throws SQLException {
		this.tryToReopen();

		return this.connection.getCatalog();
	}

	@Override
	public void setTransactionIsolation(int level) throws SQLException {
		this.tryToReopen();

		this.connection.setTransactionIsolation(level);
	}

	@Override
	public int getTransactionIsolation() throws SQLException {
		this.tryToReopen();

		return this.connection.getTransactionIsolation();
	}

	@Override
	public SQLWarning getWarnings() throws SQLException {
		this.tryToReopen();

		return this.connection.getWarnings();
	}

	@Override
	public void clearWarnings() throws SQLException {
		this.tryToReopen();

		this.connection.clearWarnings();
	}

	@Override
	public Statement createStatement(int resultSetType, int resultSetConcurrency) throws SQLException {
		this.tryToReopen();

		return this.connection.createStatement(resultSetType, resultSetConcurrency);
	}

	@Override
	public PreparedStatement prepareStatement(String sql, int resultSetType, int resultSetConcurrency)
			throws SQLException {
		this.tryToReopen();

		return this.connection.prepareStatement(this.getDialect().translate(sql), resultSetType, resultSetConcurrency);
	}

	@Override
	public CallableStatement prepareCall(String sql, int resultSetType, int resultSetConcurrency) throws SQLException {
		this.tryToReopen();

		return this.connection.prepareCall(this.getDialect().translate(sql), resultSetType, resultSetConcurrency);
	}

	@Override
	public Map<String, Class<?>> getTypeMap() throws SQLException {
		this.tryToReopen();

		return this.connection.getTypeMap();
	}

	@Override
	public void setTypeMap(Map<String, Class<?>> map) throws SQLException {
		this.tryToReopen();

		this.connection.setTypeMap(map);
	}

	@Override
	public void setHoldability(int holdability) throws SQLException {
		this.tryToReopen();

		this.connection.setHoldability(holdability);
	}

	@Override
	public int getHoldability() throws SQLException {
		this.tryToReopen();

		return this.connection.getHoldability();
	}

	@Override
	public Savepoint setSavepoint() throws SQLException {
		this.tryToReopen();

		return this.connection.setSavepoint();
	}

	@Override
	public Savepoint setSavepoint(String name) throws SQLException {
		this.tryToReopen();

		return this.connection.setSavepoint(name);
	}

	@Override
	public void rollback(Savepoint savepoint) throws SQLException {
		this.tryToReopen();

		this.connection.rollback(savepoint);
	}

	@Override
	public void releaseSavepoint(Savepoint savepoint) throws SQLException {
		this.tryToReopen();

		this.connection.releaseSavepoint(savepoint);
	}

	@Override
	public Statement createStatement(int resultSetType, int resultSetConcurrency, int resultSetHoldability)
			throws SQLException {
		this.tryToReopen();

		return this.connection.createStatement(resultSetType, resultSetConcurrency, resultSetHoldability);
	}

	@Override
	public PreparedStatement prepareStatement(String sql, int resultSetType, int resultSetConcurrency,
			int resultSetHoldability) throws SQLException {
		this.tryToReopen();

		return this.connection.prepareStatement(this.getDialect().translate(sql), resultSetType, resultSetConcurrency,
				resultSetHoldability);
	}

	@Override
	public CallableStatement prepareCall(String sql, int resultSetType, int resultSetConcurrency,
			int resultSetHoldability) throws SQLException {
		this.tryToReopen();

		return this.connection.prepareCall(this.getDialect().translate(sql), resultSetType, resultSetConcurrency,
				resultSetHoldability);
	}

	@Override
	public PreparedStatement prepareStatement(String sql, int autoGeneratedKeys) throws SQLException {
		this.tryToReopen();

		return this.connection.prepareStatement(this.getDialect().translate(sql), autoGeneratedKeys);
	}

	@Override
	public PreparedStatement prepareStatement(String sql, int[] columnIndexes) throws SQLException {
		this.tryToReopen();

		return this.connection.prepareStatement(this.getDialect().translate(sql), columnIndexes);
	}

	@Override
	public PreparedStatement prepareStatement(String sql, String[] columnNames) throws SQLException {
		this.tryToReopen();

		return this.connection.prepareStatement(this.getDialect().translate(sql), columnNames);
	}

	@Override
	public Clob createClob() throws SQLException {
		this.tryToReopen();

		return this.connection.createClob();
	}

	@Override
	public Blob createBlob() throws SQLException {
		this.tryToReopen();

		return this.connection.createBlob();
	}

	@Override
	public NClob createNClob() throws SQLException {
		this.tryToReopen();

		return this.connection.createNClob();
	}

	@Override
	public SQLXML createSQLXML() throws SQLException {
		this.tryToReopen();

		return this.connection.createSQLXML();
	}

	@Override
	public boolean isValid(int timeout) throws SQLException {
		this.tryToReopen();

		return this.connection.isValid(timeout);
	}

	@Override
	public void setClientInfo(String name, String value) throws SQLClientInfoException {

		try {
			this.tryToReopen();
		} catch (SQLException e) {
			throw new RuntimeException(e);
		}

		this.connection.setClientInfo(name, value);
	}

	@Override
	public void setClientInfo(Properties properties) throws SQLClientInfoException {

		try {
			this.tryToReopen();
		} catch (SQLException e) {
			throw new RuntimeException(e);
		}

		this.connection.setClientInfo(properties);
	}

	@Override
	public String getClientInfo(String name) throws SQLException {
		this.tryToReopen();

		return this.connection.getClientInfo(name);
	}

	@Override
	public Properties getClientInfo() throws SQLException {
		this.tryToReopen();

		return this.connection.getClientInfo();
	}

	@Override
	public Array createArrayOf(String typeName, Object[] elements) throws SQLException {
		this.tryToReopen();

		return this.connection.createArrayOf(typeName, elements);
	}

	@Override
	public Struct createStruct(String typeName, Object[] attributes) throws SQLException {
		this.tryToReopen();

		return this.connection.createStruct(typeName, attributes);
	}

	@Override
	public void setSchema(String schema) throws SQLException {
		this.tryToReopen();

		this.connection.setSchema(schema);
	}

	@Override
	public String getSchema() throws SQLException {
		String schema = this.connService.getDbConnInfo().getSchema();

		if (utilities.stringHasValue(schema)) {
			return schema;
		}

		if (this.getDialect().isMysql()) {
			this.tryToReopen();

			return this.getCatalog();
		}

		return this.getDialect().determineDefaultSchema(this.getDbConnInfo().getConnectionURI(),
				this.getDbConnInfo().getDataBaseUserName());
	}

	@Override
	public void abort(Executor executor) throws SQLException {
		this.tryToReopen();

		this.connection.abort(executor);
	}

	@Override
	public void setNetworkTimeout(Executor executor, int milliseconds) throws SQLException {
		this.tryToReopen();

		this.connection.setNetworkTimeout(executor, milliseconds);
	}

	@Override
	public int getNetworkTimeout() throws SQLException {
		this.tryToReopen();

		return this.connection.getNetworkTimeout();
	}

	@Override
	public String toString() {
		return "id[" + this.id + "] url:[" + this.connService.getDbConnInfo().getConnectionURI() + "]";
	}

	@Override
	public boolean equals(Object obj) {

		if (!(obj instanceof OpenConnection)) {
			return false;
		}

		return this.id.equals(((OpenConnection) obj).id);
	}

	public static void markAllAsSuccessifullyTerminected(OpenConnection... conns) {
		markAllAsSuccessifullyTerminected(Arrays.asList(conns));
	}

	public static void finalizeAllConnections(BaseConfiguration finalizer, OpenConnection... conns) {
		finalizeAllConnections(Arrays.asList(conns), finalizer);
	}

	public static void markAllAsSuccessifullyTerminected(List<OpenConnection> conns) {

		if (!CommonUtilities.getInstance().listHasElement(conns)) {
			return;
		}

		for (OpenConnection conn : conns) {

			if (conn != null) {
				conn.markAsSuccessifullyTerminated();
			}
		}
	}

	public static void finalizeAllConnections(List<OpenConnection> conns, BaseConfiguration finalizer) {
		RuntimeException failure = null;

		if (!CommonUtilities.getInstance().listHasElement(conns)) {
			return;
		}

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
}
