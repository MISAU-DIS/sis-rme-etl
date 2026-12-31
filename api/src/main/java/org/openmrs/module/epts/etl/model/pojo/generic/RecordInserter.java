package org.openmrs.module.epts.etl.model.pojo.generic;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.base.BaseDAO;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseDialect;
import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseDialects;
import org.openmrs.module.epts.etl.utilities.db.dialect.InsertStrategy;

/**
 * Writes the records of a table in the way which suits the engine of the
 * connection. Either all the records are written or none of them: after an
 * error the transaction can still be used and has no record of the failed
 * insert.
 */
class RecordInserter {

	private final TableConfiguration tabConf;

	private final Connection conn;

	private final DatabaseDialect dialect;

	private final boolean explicitIds;

	/**
	 * The first part of the insert, until the list of columns
	 */
	private final String insertFirstPart;

	/**
	 * The columns of the insert. Null if they cannot be related with the values
	 */
	private List<Field> columns;

	RecordInserter(String insertFirstPart, TableConfiguration tabConf, Connection conn) throws DBException {
		this.tabConf = tabConf;
		this.conn = conn;
		this.dialect = DatabaseDialects.of(conn);
		this.explicitIds = tabConf.includePrimaryKeyOnInsert();
		this.insertFirstPart = insertFirstPart;
		this.columns = this.determineColumns();
	}

	/**
	 * @return the generated ids, in the order of the records. Empty if the records
	 *         have their own ids
	 */
	List<Long> insert(List<EtlDatabaseObject> records) throws DBException {
		List<Object[]> values = this.collectValues(records);
		InsertStrategy strategy = this.dialect.getInsertStrategy(!this.explicitIds);
		int parametersPerRecord = values.get(0).length;
		int recordsPerStatement = 1;
		boolean severalStatements;

		if (strategy.isMultipleRows()) {
			recordsPerStatement = Math.max(1, Math.min(this.dialect.getMaxRowsPerInsert(),
					this.dialect.getMaxParameters() / Math.max(1, parametersPerRecord)));
		}

		severalStatements = values.size() > recordsPerStatement;

		try {
			return this.insertAsOne(strategy, values, recordsPerStatement, severalStatements);
		} catch (SQLException e) {
			throw e instanceof DBException ? (DBException) e : new DBException(e);
		} catch (IOException e) {
			throw new EtlExceptionImpl(e);
		}
	}

	private List<Long> insertAsOne(InsertStrategy strategy, List<Object[]> values, int recordsPerStatement,
			boolean severalStatements) throws SQLException, IOException {
		boolean ownTransaction = severalStatements && this.conn.getAutoCommit();
		Savepoint savepoint = null;
		List<Long> ids;

		if (ownTransaction) {
			this.conn.setAutoCommit(false);
		} else if (severalStatements || this.dialect.abortsTransactionOnError()) {
			savepoint = this.dialect.createSavepoint(this.conn);
		}

		try {
			ids = this.insertWithIds(strategy, values, recordsPerStatement);

			if (ownTransaction) {
				this.conn.commit();
			} else {
				this.dialect.releaseSavepoint(savepoint, this.conn);
			}

			return ids;
		} catch (SQLException | IOException | RuntimeException e) {
			this.undo(ownTransaction, savepoint, e);

			throw e;
		} finally {

			if (ownTransaction) {
				this.conn.setAutoCommit(true);
			}
		}
	}

	private void undo(boolean ownTransaction, Savepoint savepoint, Exception cause) {

		try {

			if (ownTransaction) {
				this.conn.rollback();
			} else if (savepoint != null) {
				this.conn.rollback(savepoint);
			}
		} catch (SQLException e) {
			// After a deadlock the engine may have already undone the whole transaction
			cause.addSuppressed(e);
		}
	}

	private List<Long> insertWithIds(InsertStrategy strategy, List<Object[]> values, int recordsPerStatement)
			throws SQLException, IOException {
		String table = this.tabConf.generateSqlTableName();
		List<Long> ids;

		if (!this.writesOnIdentityColumn()) {
			return this.execute(strategy, this.insertFirstPart, values, recordsPerStatement);
		}

		this.dialect.beforeInsertWithExplicitIds(table, this.conn);

		try {
			ids = this.execute(strategy, this.dialect.adaptInsertWithExplicitIds(this.insertFirstPart), values,
					recordsPerStatement);
		} catch (SQLException | IOException | RuntimeException e) {

			try {
				this.dialect.afterInsertWithExplicitIds(table, this.conn);
			} catch (SQLException e1) {
				e.addSuppressed(e1);
			}

			throw e;
		}

		this.dialect.afterInsertWithExplicitIds(table, this.conn);

		return ids;
	}

	private List<Long> execute(InsertStrategy strategy, String firstPart, List<Object[]> values,
			int recordsPerStatement) throws SQLException, IOException {

		if (strategy.isJdbcBatch()) {
			return this.executeJdbcBatch(firstPart, values);
		}

		return this.executeStatements(firstPart, values, recordsPerStatement);
	}

	private List<Long> executeJdbcBatch(String firstPart, List<Object[]> values) throws SQLException, IOException {
		String sql = this.generateInsert(firstPart, 1, values.get(0).length);

		try (PreparedStatement statement = this.dialect.prepareInsert(sql, null, this.conn)) {

			for (Object[] recordValues : values) {
				BaseDAO.loadParamsToStatment(statement, recordValues, this.conn);

				statement.addBatch();
			}

			statement.executeBatch();
		}

		return Collections.emptyList();
	}

	private List<Long> executeStatements(String firstPart, List<Object[]> values, int recordsPerStatement)
			throws SQLException, IOException {
		String keyColumn = this.determineKeyColumn();
		List<Long> ids = new ArrayList<>();
		PreparedStatement statement = null;
		int preparedRecords = 0;

		try {

			for (int start = 0; start < values.size(); start += recordsPerStatement) {
				List<Object[]> group = values.subList(start, Math.min(values.size(), start + recordsPerStatement));

				if (group.size() != preparedRecords) {

					if (statement != null) {
						statement.close();
					}

					statement = this.dialect.prepareInsert(
							this.generateInsert(firstPart, group.size(), values.get(0).length), keyColumn, this.conn);
					preparedRecords = group.size();
				}

				BaseDAO.loadParamsToStatment(statement, RecordInserter.join(group), this.conn);

				statement.execute();

				if (keyColumn != null) {
					ids.addAll(BaseDAO.readGeneratedKeys(statement));
				}
			}
		} finally {

			if (statement != null) {
				statement.close();
			}
		}

		return ids;
	}

	private String generateInsert(String firstPart, int qtyRecords, int qtyValues) {
		String recordValues = "(" + String.join(", ", Collections.nCopies(qtyValues, "?")) + ")";

		return firstPart + " VALUES " + String.join(", ", Collections.nCopies(qtyRecords, recordValues));
	}

	private List<Object[]> collectValues(List<EtlDatabaseObject> records) {
		List<Object[]> values = new ArrayList<>(records.size());

		for (EtlDatabaseObject record : records) {
			Object[] recordValues = this.explicitIds ? record.getInsertParamsWithObjectId()
					: record.getInsertParamsWithoutObjectId();

			if (this.columns != null && this.columns.size() == recordValues.length) {

				for (int i = 0; i < recordValues.length; i++) {
					recordValues[i] = this.dialect.adaptValue(recordValues[i], this.columns.get(i));
				}
			}

			values.add(recordValues);
		}

		return values;
	}

	private List<Field> determineColumns() {
		List<Field> insertColumns = new ArrayList<>();

		if (this.tabConf.getFields() == null) {
			return null;
		}

		for (Field field : this.tabConf.getFields()) {

			if (this.explicitIds || field.getAttDefinedElements() == null
					|| !field.getAttDefinedElements().isPartOfObjectId()) {
				insertColumns.add(field);
			}
		}

		return insertColumns;
	}

	private String determineKeyColumn() {

		if (this.explicitIds || this.tabConf.getPrimaryKey() == null || !this.tabConf.useSimplePk()) {
			return null;
		}

		return this.tabConf.getPrimaryKey().retrieveSimpleKeyColumnName();
	}

	/**
	 * @return true if the ids of the records are written on a column which
	 *         generates its own values
	 */
	private boolean writesOnIdentityColumn() {

		if (!this.explicitIds || this.columns == null) {
			return false;
		}

		for (Field column : this.columns) {

			if (column.isAutoIncrement()) {
				return true;
			}
		}

		return false;
	}

	private static Object[] join(List<Object[]> group) {
		List<Object> parameters = new ArrayList<>();

		for (Object[] recordValues : group) {
			Collections.addAll(parameters, recordValues);
		}

		return parameters.toArray();
	}
}
