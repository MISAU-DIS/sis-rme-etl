package org.openmrs.module.epts.etl.model.base;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Constructor;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.sql.Timestamp;
import java.sql.Types;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.apache.commons.fileupload.FileItem;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.EtlLogger;
import org.openmrs.module.epts.etl.utilities.db.DBUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseDialect;
import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseDialects;
import org.openmrs.module.epts.etl.utilities.db.dialect.TypedNull;

/**
 * Base DAO This class provides the base datasource & common functionaloty for
 * all DAO's in the application. All DAO's must extend this class to get access
 * to the datasource.
 * 
 * @author Juliano Ipolito
 */
public abstract class BaseDAO {

	public static final EtlLogger LOG = EtlLogger.getLogger(BaseDAO.class);

	public static final DateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd");

	public static final DateFormat timeFormat = new SimpleDateFormat("HH:mm:ss");

	public static final DateFormat dateTimeFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

	public static CommonUtilities utilities = CommonUtilities.getInstance();

	/**
	 * Perform an SQL Select, using prepared statement.
	 * 
	 * @param loaderHelper the helper for loading extra information
	 * @param dump         string to perform.
	 * @param params       Array of objects to fill question marks in the update
	 *                     string.
	 * @return generated object with retrieved data from DB
	 */

	public static <T extends VO> T find(VOLoaderHelper loaderHelper, Class<T> voClass, String sql, Object[] params,
			Connection conn) throws DBException {

		List<T> result;

		result = search(loaderHelper, voClass, sql, params, conn);

		if (utilities.listHasElement(result)) {
			return result.get(0);
		}

		return null;
	}

	/**
	 * Perform an database querying on the table related to the passed class.
	 * 
	 * @param condition the condition to use.
	 * @param params    Array of objects to fill question marks in the update
	 *                  string.
	 * @return generated object with retrieved data from DB
	 */

	public static <T extends VO> T find(Class<T> voClass, String condition, Connection conn) throws DBException {
		return find(null, voClass, condition, conn);
	}

	/**
	 * Perform an SQL Select, using prepared statement.
	 * 
	 * @param dump   string to perform.
	 * @param params Array of objects to fill question marks in the update string.
	 * @return generated object with retrieved data from DB
	 */

	public static <T extends VO> T find(Class<T> voClass, String sql, Object[] params, Connection conn)
			throws DBException {
		return find(null, voClass, sql, params, conn);
	}

	/**
	 * Perform an database querying on the table related to the passed class.
	 * 
	 * @param condition the condition to use.
	 * @param params    Array of objects to fill question marks in the update
	 *                  string.
	 * @return generated object with retrieved data from DB
	 */

	@SuppressWarnings("deprecation")
	public static <T extends VO> T find(VOLoaderHelper loaderHelper, Class<T> voClass, String condition,
			Connection conn) throws DBException {
		T obj;
		String sql = "";
		List<T> result;

		try {
			obj = voClass.newInstance();

			if (loaderHelper != null) {
				loaderHelper.beforeLoad(null, obj);
			}
		} catch (InstantiationException e) {
			throw new RuntimeException(e);
		} catch (IllegalAccessException e) {
			throw new RuntimeException(e);
		}

		sql += " select * ";
		sql += " from " + obj.generateTableName();
		sql += " where " + condition;

		result = search(loaderHelper, voClass, sql, null, conn);

		if (utilities.listHasElement(result)) {
			return result.get(0);
		}

		return null;
	}

	/**
	 * Perform an SQL Select, using prepared statement.
	 * 
	 * @param dump   to perform.
	 * @param params Array of objects to fill question marks in the update string.
	 * @return generated list os object using retrived data from DB.
	 */
	public static <T extends VO> List<T> search(Class<T> voClass, String sql, Object[] params, Connection conn)
			throws DBException {
		return search(null, voClass, sql, params, conn);
	}

	/**
	 * Perform an SQL Select, using prepared statement.
	 * 
	 * @param voDataLoader the data loader for searched objects
	 * @param voClass      the class of searched records
	 * @param dump         to perform.
	 * @param params       Array of objects to fill question marks in the update
	 *                     string.
	 * @return generated list os object using retrived data from DB.
	 */
	public static <T extends VO> List<T> search(VOLoaderHelper voDataLoader, Class<T> voClass, String sql,
			Object[] params, Connection conn) throws DBException {
		ArrayList<T> result = new ArrayList<T>();
		ResultSet rs = null;

		PreparedStatement st = null;

		try {

			Constructor<T> factory;

			if (voClass == null) {
				throw new EtlConfException(
						"No voClass was provided to execute the searching..." + generateMinimalQueryInfo(sql, params));
			}

			factory = voClass.getConstructor();

			st = conn.prepareStatement(sql);

			loadParamsToStatment(st, params, conn);

			LOG.trace("Executing select: \n" + utilities.garantirXCaracteres(sql, 500));

			st.executeQuery();

			rs = st.getResultSet();

			if (voDataLoader != null) {
				voDataLoader.verifyColumns(rs, voClass);
			}

			while (rs.next()) {
				T instance = factory.newInstance();

				result.add(instance);

				if (voDataLoader != null) {
					voDataLoader.beforeLoad(rs, instance);
				}

				instance.load(rs);

				if (voDataLoader != null) {
					voDataLoader.afterLoad(rs, instance);
				}

			}
		} catch (SQLException e) {
			LOG.err("Error while perfoming query: {}: {}", generateCallStatementString(sql, params),
					e.getLocalizedMessage());

			throw new DBException(e);
		} catch (Exception e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		} finally {
			releaseDBResources(st, rs, conn);
		}

		return result;
	}

	private static void releaseDBResources(PreparedStatement st, ResultSet rs, Connection conn) {

		try {
			st.close();
			rs.close();
		} catch (NullPointerException e) {
			rs = null;
			st = null;
		} catch (Exception e) {
			rs = null;
			st = null;

			e.printStackTrace();
			throw new RuntimeException(e);
		}

		rs = null;
		st = null;
	}

	/**
	 * Helper function, for filling in executeUpdate(params)
	 * 
	 * @param in
	 * @return if(in == 0) retunr null; else Integer(in);
	 */
	public static Integer intOrNull(int in) {

		if (in == 0) {
			return null;
		}
		return Integer.valueOf(in);
	}

	/**
	 * Perform an SQL, using prepared statement.
	 * 
	 * @param dump       string to perform.
	 * @param params     array of objects to fill question marks in the update
	 *                   string.
	 * @param connection to use
	 */
	public static List<Long> executeQueryWithRetryOnError(String sql, Object[] params, Connection connection)
			throws DBException {
		return executeQueryWithRetryOnError(sql, params, null, connection);
	}

	/**
	 * @param keyColumn the column whose generated values are returned. Null if they
	 *                  are not needed
	 */
	public static List<Long> executeQueryWithRetryOnError(String sql, Object[] params, String keyColumn,
			Connection connection) throws DBException {

		try {
			return executeQueryWithoutRetry(sql, params, keyColumn, connection);
		} catch (DBException e) {

			DBOperation dbOp = tryToSolveIssues(e, sql, params, keyColumn, connection);

			if (dbOp == null) {
				throw e;
			} else {
				return dbOp.getGeneratedIds();
			}
		}
	}

	/**
	 * Executes the given commands. An index which already exists is not an error.
	 */
	public static void executeBatch(Connection conn, String... batches) throws DBException {

		try {
			DBUtilities.executeBatch(conn, batches);
		} catch (DBException e) {

			if (!e.isAlredyExistTableException()) {
				throw new DBException("Error executing batch", e);
			}
		}
	}

	public static List<Long> executeQueryWithoutRetry(String sql, Object[] params, String keyColumn,
			Connection connection) throws DBException {
		DatabaseDialect dialect = DatabaseDialects.of(connection);
		Savepoint savepoint = null;

		try {

			// Without the savepoint, an error resolved by the ETL would still invalidate
			// the transaction
			if (dialect.abortsTransactionOnError()) {
				savepoint = dialect.createSavepoint(connection);
			}

			try (PreparedStatement st = dialect.prepareInsert(sql, keyColumn, connection)) {
				List<Long> generatedKeys;

				LOG.trace("Executing query: \n" + utilities.garantirXCaracteres(sql, 500));

				loadParamsToStatment(st, params, connection);

				st.execute();

				LOG.trace("Done execution of query");

				generatedKeys = keyColumn == null ? new ArrayList<>() : readGeneratedKeys(st);

				dialect.releaseSavepoint(savepoint, connection);

				return generatedKeys;
			}
		} catch (SQLException e) {

			if (savepoint != null) {
				rollback(connection, savepoint);
			}

			throw e instanceof DBException ? (DBException) e : new DBException(e);
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}

	/**
	 * @return the values generated by the last insert of the given statement
	 */
	public static List<Long> readGeneratedKeys(PreparedStatement st) throws SQLException {
		List<Long> generatedKeys = new ArrayList<>();

		try (ResultSet rs = st.getGeneratedKeys()) {

			while (rs != null && rs.next()) {
				long key = rs.getLong(1);

				if (!rs.wasNull()) {
					generatedKeys.add(key);
				}
			}
		}

		return generatedKeys;
	}

	public static void loadParamsToStatment(PreparedStatement st, Object[] params, Connection conn)
			throws SQLException, IOException {
		DatabaseDialect dialect;

		if (params == null) {
			return;
		}

		dialect = DatabaseDialects.of(conn);

		for (int i = 0; i < params.length; i++) {

			if (params[i] instanceof InputStream) {
				st.setBinaryStream(i + 1, (InputStream) params[i], ((InputStream) params[i]).available());
			} else if (params[i] instanceof FileItem) {
				st.setBinaryStream(i + 1, ((FileItem) params[i]).getInputStream(),
						((FileItem) params[i]).getInputStream().available());
			} else if (params[i] instanceof Timestamp) {
				st.setTimestamp(i + 1, (Timestamp) params[i]);
			} else if (params[i] instanceof Date) {
				st.setTimestamp(i + 1, new Timestamp(((Date) params[i]).getTime()));
			} else if (params[i] instanceof Character) {
				dialect.setParameter(st, i + 1, params[i].toString());
			} else if (params[i] instanceof TypedNull) {
				st.setNull(i + 1, ((TypedNull) params[i]).getSqlType());
			} else {
				dialect.setParameter(st, i + 1, params[i]);
			}
		}
	}

	private static DBOperation tryToSolveIssues(DBException e, String sql, Object[] params, String keyColumn,
			Connection conn) throws DBException {

		try {

			// A deadlock may roll back the complete transaction. Retrying only this
			// statement would continue without the writes that preceded it.
			if (!conn.getAutoCommit() && e.isTemporaryDBErrr()) {
				return null;
			}
		} catch (SQLException sqlException) {
			throw new DBException(sqlException);
		}

		if (e.isDeadLock()) {
			DBOperation dbOp = new DBOperation(sql, params, keyColumn, conn, 25, e);

			dbOp.retryDueTemporaryDBError("DEADLOCK");

			return dbOp;
		} else if (e.isLockWaitTimeExceded()) {
			DBOperation dbOp = new DBOperation(sql, params, keyColumn, conn, 25, e);

			dbOp.retryDueTemporaryDBError("LOCK WAIT TIME EXCEED");

			return dbOp;
		}

		return null;
	}

	public static String generateMinimalQueryInfo(String sql, Object[] params) {

		String normalized;
		String operation = "UNKNOWN";
		String table = "?";
		Matcher insertMatcher;
		Matcher updateMatcher;
		Matcher deleteMatcher;
		StringBuilder info;
		String shortenedSql;

		if (sql == null) {
			return "<null query>";
		}

		normalized = sql.replaceAll("\\s+", " ").trim();

		insertMatcher = Pattern.compile("(?i)^insert\\s+into\\s+([a-zA-Z0-9_\\.]+)").matcher(normalized);

		updateMatcher = Pattern.compile("(?i)^update\\s+([a-zA-Z0-9_\\.]+)").matcher(normalized);

		deleteMatcher = Pattern.compile("(?i)^delete\\s+from\\s+([a-zA-Z0-9_\\.]+)").matcher(normalized);

		if (insertMatcher.find()) {
			operation = "INSERT INTO";
			table = insertMatcher.group(1);
		} else if (updateMatcher.find()) {
			operation = "UPDATE";
			table = updateMatcher.group(1);
		} else if (deleteMatcher.find()) {
			operation = "DELETE FROM";
			table = deleteMatcher.group(1);
		}

		info = new StringBuilder();

		info.append(operation).append(" ").append(table);

		shortenedSql = normalized;

		if (shortenedSql.length() > 200) {
			shortenedSql = shortenedSql.substring(0, 200) + "...";
		}

		info.append(" | SQL=[").append(shortenedSql).append("]");

		if (params != null && params.length > 0) {

			int maxParams;

			info.append(" | params=[");

			maxParams = Math.min(params.length, 5);

			for (int i = 0; i < maxParams; i++) {

				Object p;

				if (i > 0) {
					info.append(",");
				}

				p = params[i];

				if (p == null) {
					info.append("null");
				} else {
					String value = String.valueOf(p);

					if (value.length() > 50) {
						value = value.substring(0, 50) + "...";
					}

					info.append(value);
				}
			}

			if (params.length > maxParams) {
				info.append(",...");
			}

			info.append("]");
		}

		return info.toString();
	}

	public static void commitConnection(Connection conn) {

		try {

			if (conn == null) {
				return;
			}

			if (conn.isClosed()) {
				return;
			}

			conn.commit();
		} catch (SQLException e) {
			e.printStackTrace();
		}
	}

	public static void commitAndCloseConnection(Connection conn) {

		try {

			if (conn == null) {
				return;
			}

			if (conn.isClosed()) {
				return;
			}

			conn.commit();
			conn.close();
		} catch (SQLException e) {
			e.printStackTrace();
		}
	}

	public static void rollBackAndCloseConnection(Connection conn) {

		try {

			if (conn == null) {
				return;
			}

			if (conn.isClosed()) {
				return;
			}

			conn.rollback();
			conn.close();
		} catch (SQLException e) {
			e.printStackTrace();
		}
	}

	public static void closeConnection(Connection conn) {

		try {

			if (conn == null) {
				return;
			}

			if (conn.isClosed()) {
				return;
			}

			conn.close();
		} catch (SQLException e) {
			e.printStackTrace();
		}
	}

	public static void commit(Connection conn) {

		try {

			if (conn != null) {
				conn.commit();
			}
		} catch (SQLException e) {
			e.printStackTrace();
		}
	}

	public static void rollback(Connection conn) {
		rollback(conn, null);
	}

	public static void rollback(Connection conn, Savepoint savepoint) {

		try {

			if (conn.isClosed()) {
				return;
			}

			if (savepoint != null) {
				conn.rollback(savepoint);
			} else {
				conn.rollback();
			}

		} catch (SQLException e) {
			e.printStackTrace();
		}
	}

	/**
	 * Insere na BD o registo em vo. NOTE: > O método irá tentar gerar o selfId se
	 * este for igual a zero. > O id da reparticao é obrigatório caso o selfId não
	 * tenha sido definido. Se este nao for especificado, uma excepcao sera lancada.
	 * 
	 * @param vo
	 * @param dump
	 * @param params
	 * @param conn
	 * @throws DBException
	 */
	public static void insert(BaseVO vo, String sql, Object[] params, Connection conn) throws DBException {
		// logger.trace("INSERTING RECORD ON ["+vo.generateTableName() + "]");

		executeQueryWithRetryOnError(sql, params, conn);
	}

	private static void setParamsOnCallableStatement(CallableStatement call, int startFrom, Object... params)
			throws SQLException, IOException {

		if (params != null && params.length > 0) {

			for (int i = 0; i < params.length; i++) {

				if (params[i] instanceof InputStream) {
					call.setBinaryStream(i + startFrom, (InputStream) params[i], ((InputStream) params[i]).available());
				} else if (params[i] instanceof FileItem) {
					call.setBinaryStream(i + startFrom, ((FileItem) params[i]).getInputStream(),
							((FileItem) params[i]).getInputStream().available());
				} else if (params[i] instanceof Date) {
					call.setTimestamp(i + startFrom, new Timestamp(((Date) params[i]).getTime()));
				} else {
					call.setObject(i + startFrom, params[i]);
				}
			}
		}
	}

	private static String generateCallStatementString(String function, Object... params) {
		String strCall = function + "(";

		if (params != null && params.length > 0) {

			strCall += "?";

			for (int i = 1; i < params.length; i++) {
				strCall += ",?";
			}
		}

		strCall += ")";

		return strCall;
	}

	public static Object executeBDFunction(Connection conn, String functionName, Object... params)
			throws SQLException, IOException {
		CallableStatement call = conn
				.prepareCall("{? = call " + generateCallStatementString(functionName, params) + "}");
		Object result;

		call.registerOutParameter(1, Types.DOUBLE);

		setParamsOnCallableStatement(call, 2, params);

		call.execute();

		result = call.getObject(1);

		call.close();

		return result;
	}

	public static Object executeNonNumericBDFunction(Connection conn, String functionName, Object... params)
			throws SQLException, IOException {
		CallableStatement call = conn
				.prepareCall("{? = call " + generateCallStatementString(functionName, params) + "}");
		Object result;

		call.registerOutParameter(1, Types.VARCHAR);

		setParamsOnCallableStatement(call, 2, params);

		call.execute();

		result = call.getObject(1);

		call.close();

		return result;
	}

	public static void executeBDProcedure(Connection conn, String procedureName, Object... params)
			throws SQLException, IOException {
		CallableStatement call = conn.prepareCall("{call " + generateCallStatementString(procedureName, params) + "}");

		setParamsOnCallableStatement(call, 1, params);

		call.execute();

		call.close();
	}

	public static Object executeBDProcedureWithReturnValue(Connection conn, String procedureName, Object... params)
			throws SQLException, IOException {
		Double valor = null;
		CallableStatement call;
		Object result;

		params = utilities.addToParams(params.length, params, valor);

		call = conn.prepareCall("{call " + generateCallStatementString(procedureName, params) + "}");

		setParamsOnCallableStatement(call, 1, params);

		call.registerOutParameter(params.length, Types.DOUBLE);

		call.execute();

		result = call.getObject(params.length);

		call.close();

		return result;
	}

	public static <T extends BaseVO> T createInstance(Class<T> classe) {
		return BaseVO.createInstance(classe);
	}

}
