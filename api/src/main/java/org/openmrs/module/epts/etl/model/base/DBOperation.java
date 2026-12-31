package org.openmrs.module.epts.etl.model.base;

import java.sql.Connection;
import java.util.List;

import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

public class DBOperation {

	private String sql;

	private Object[] params;

	private Connection conn;

	private int qtyTry;

	private int maxTry;

	private DBException exception;

	private List<Long> generatedIds;

	private final String keyColumn;

	public DBOperation(String sql, Object[] params, String keyColumn, Connection conn, int maxTry,
			DBException exception) {
		this.sql = sql;
		this.params = params;
		this.keyColumn = keyColumn;
		this.conn = conn;
		this.maxTry = maxTry;
		this.qtyTry = 0;
		this.exception = exception;
	}

	public String getSql() {
		return this.sql;
	}

	public void setSql(String sql) {
		this.sql = sql;
	}

	public Object[] getParams() {
		return this.params;
	}

	public void setParams(Object[] params) {
		this.params = params;
	}

	public Connection getConn() {
		return this.conn;
	}

	public void setConn(Connection conn) {
		this.conn = conn;
	}

	public int getQtyTry() {
		return this.qtyTry;
	}

	public void setQtyTry(int qtyTry) {
		this.qtyTry = qtyTry;
	}

	public int getMaxTry() {
		return this.maxTry;
	}

	public void setMaxTry(int maxTry) {
		this.maxTry = maxTry;
	}

	public List<Long> getGeneratedIds() {
		return this.generatedIds;
	}

	public void retryDueTemporaryDBError(String error) throws DBException {

		if (this.qtyTry < this.maxTry) {
			this.qtyTry++;

			this.logAsWarn(error);

			try {
				this.generatedIds = BaseDAO.executeQueryWithoutRetry(this.sql, this.params, this.keyColumn, this.conn);

				BaseDAO.LOG.warn("RECOVERED AFTER {}", error.toUpperCase());
			} catch (DBException e) {
				this.exception = e;

				if (e.isTemporaryDBErrr()) {

					try {
						Thread.sleep(500);
					} catch (InterruptedException e1) {
					}

					this.retryDueTemporaryDBError(error);
				} else {
					throw e;
				}
			}
		} else {
			throw this.exception;
		}
	}

	private void logAsWarn(String error) {
		String queryInfo = BaseDAO.generateMinimalQueryInfo(this.sql, this.params);

		BaseDAO.LOG.warn("{} DETECTED WHILE EXECUTING: {} \nRETRYING OPERATION [{}] OF [{}]", error, queryInfo,
				this.qtyTry, this.maxTry);
	}

	@SuppressWarnings("unused")
	private void logAsErr(String error) {
		String queryInfo = BaseDAO.generateMinimalQueryInfo(this.sql, this.params);

		BaseDAO.LOG.err(error + " DETECTED WHILE EXECUTING: " + queryInfo + " \nRETRYING OPERATION [" + this.qtyTry
				+ "] OF [" + this.maxTry + "]", this.exception);
	}
}
