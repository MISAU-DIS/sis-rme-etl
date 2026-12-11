package org.openmrs.module.epts.etl.utilities.db;

import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.Stack;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.FastEtlTransformingTarget;
import org.openmrs.module.epts.etl.conf.datasource.PreparedQueryInfo;
import org.openmrs.module.epts.etl.conf.datasource.SqlConditionElement;
import org.openmrs.module.epts.etl.conf.datasource.SqlFunctionInfo;
import org.openmrs.module.epts.etl.conf.interfaces.SqlFunctionType;
import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.conf.types.DbmsType;
import org.openmrs.module.epts.etl.controller.conf.tablemapping.FieldsMapping;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordWriter;
import org.openmrs.module.epts.etl.connector.jdbc.JdbcConnectorRuntimeAdapters;
import org.openmrs.module.epts.etl.etl.processor.transformer.EtlFieldTransformer;
import org.openmrs.module.epts.etl.etl.processor.transformer.FastSqlFieldTransformer;
import org.openmrs.module.epts.etl.etl.processor.transformer.FieldTransformerType;
import org.openmrs.module.epts.etl.etl.processor.transformer.FieldTransformingInfo;
import org.openmrs.module.epts.etl.exceptions.FieldAvaliableInMultipleDataSources;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.exceptions.InvalidDataSourceOnFieldDefifitionException;
import org.openmrs.module.epts.etl.exceptions.MissingMetadataException;
import org.openmrs.module.epts.etl.exceptions.NoFieldWithFieldsMapping;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.base.BaseDAO;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.DateAndTimeUtilities;
import org.openmrs.module.epts.etl.utilities.FuncoesGenericas;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

/**
 * Esta classe possui funções utilitárias para operações na base de dados
 * 
 * @author Artur Henriques
 */

public class SQLUtilities {

	private static final Set<String> SQL_KEYWORDS = Set.of("and", "or", "not", "in", "is", "null", "like", "between",
			"exists", "select", "from", "where", "join", "left", "right", "inner", "outer", "full", "cross", "on", "as",
			"case", "when", "then", "else", "end", "distinct", "group", "by", "order", "having", "limit", "offset",
			"true", "false", "asc", "desc", "union", "all");

	private static final Pattern TOKEN_PATTERN = Pattern.compile("\\b[a-zA-Z_][a-zA-Z0-9_]*\\b");

	private static final Pattern TABLE_ALIAS_PATTERN = Pattern
			.compile("(?i)\\b(?:from|join)\\s+" + "([a-zA-Z_][a-zA-Z0-9_]*" + "(?:\\s*\\.\\s*[a-zA-Z_][a-zA-Z0-9_]*)*)"
					+ "(?:\\s+(?:as\\s+)?([a-zA-Z_][a-zA-Z0-9_]*))?");

	private static final Pattern QUERY_PARAMETER_PATTERN = Pattern.compile("@[a-zA-Z_][a-zA-Z0-9_]*");

	static CommonUtilities utilities = CommonUtilities.getInstance();

	/**
	 * Esta função devolve o próximo valor da sequencia passado por parâmetro
	 * 
	 * @param strSequencia A sequencia que se pretende retirar o próximo valor
	 * @param oDataSource  O datasource da base de dados pretendida
	 * @return int - O valor seguinte da sequência pretendida
	 */
	static public long getNextValueKey(String strSequencia, Connection conn) {
		long nKeyNova = 0;

		Statement st = null;
		ResultSet rs = null;

		List<String> logs = new ArrayList<String>();

		try {

			st = conn.createStatement();
			logs.add("Opened st");

			rs = st.executeQuery("SELECT " + strSequencia.trim() + ".nextval FROM dual");
			logs.add("Opened rs");

			while (rs.next()) {
				nKeyNova = rs.getLong(1);
			}

		} catch (SQLException e) {
			e.printStackTrace();
		} finally {
			ensureResourceAreClosed(logs, (PreparedStatement) st, rs);
		}

		return nKeyNova;
	}

	static public Date getCurrentSystemDate(Connection conn) {
		return DateAndTimeUtilities.getCurrentSystemDate(conn);
	}

	public static boolean isInUseID(String tabela, String campoID, long ID, Connection conn) throws DBException {
		ArrayList<String> logs = new ArrayList<String>();
		PreparedStatement st = null;
		ResultSet rs = null;
		String codigo = "";

		try {

			String sql = " SELECT count(" + campoID + ") " + " FROM        " + tabela + " WHERE       " + campoID
					+ " =? ";

			st = conn.prepareStatement(sql);
			logs.add("Opened st");

			st.setObject(1, "" + ID);

			st.execute();
			rs = st.getResultSet();
			logs.add("Opened rs");

			while (rs.next()) {
				codigo = rs.getString(1);
			}
		} catch (SQLException e) {
			e.printStackTrace();
		} finally {
			ensureResourceAreClosed(logs, st, rs);
		}

		if (!(codigo.equals("0") || codigo.isEmpty())) {
			return true;
		}
		return false;
	}

	public static boolean isInUseID(String tabela, String campoID, String ID, Connection conn) throws DBException {
		ArrayList<String> logs = new ArrayList<String>();
		PreparedStatement st = null;
		ResultSet rs = null;
		String codigo = "";

		String sql = " SELECT count(" + campoID + ") " + " FROM        " + tabela + " WHERE       " + campoID + " =? ";

		try {
			st = conn.prepareStatement(sql);
			logs.add("Opened st");

			st.setString(1, "" + ID);

			st.execute();
			rs = st.getResultSet();
			logs.add("Opened rs");

			while (rs.next()) {
				codigo = rs.getString(1);
			}
		} catch (SQLException e) {
			throw new DBException(e);
		} finally {
			ensureResourceAreClosed(logs, st, rs);
		}

		if (!codigo.equals("0")) {
			return true;
		}

		return false;
	}

	/**
	 * @param tabela
	 * @param campo
	 * @return Retorna o proximo numero da sequencia de ids da tabela em 'tabela' do
	 *         campo em 'campo' com o campo fixo 'campoFixo' e valor 'valorFixo'
	 */
	static public long getNextId(String tabela, String campoFixo, String valorFixo, String campoSequencial,
			Connection conn) throws DBException {
		ArrayList<String> logs = new ArrayList<String>();
		PreparedStatement st = null;
		ResultSet rs = null;
		long codigo = 0;

		try {

			String sql = " SELECT count( " + campoSequencial + " ) " + " FROM        " + tabela + " WHERE       "
					+ campoFixo + " =? ";

			st = conn.prepareStatement(sql);
			logs.add("Opened st");

			st.setObject(1, valorFixo);

			st.execute();
			rs = st.getResultSet();
			logs.add("Opened rs");

			while (rs.next()) {
				codigo = rs.getLong(1);
			}
		} catch (SQLException e) {
			throw new DBException(e);
		} finally {
			ensureResourceAreClosed(logs, st, rs);

			rs = null;
			st = null;
		}
		return codigo + 1;
	}

	static public long getNextId(String tabela, String campoSequencial, String condition, Connection conn)
			throws DBException {

		try {
			return getNextId(tabela, campoSequencial, condition, true, conn);
		} catch (Exception e) {
			return getNextId(tabela, campoSequencial, condition, false, conn);
		}
	}

	/**
	 * @param tabela
	 * @param campo
	 * @return Retorna o proximo numero da sequencia de ids da tabela em 'tabela' do
	 *         campo em 'campo' com o campo fixo 'campoFixo' e valor 'valorFixo'
	 */
	static public long getNextId(String tabela, String campoSequencial, String condition, boolean putSchemaOnTableName,
			Connection conn) throws DBException {
		ArrayList<String> logs = new ArrayList<String>();
		PreparedStatement st = null;
		ResultSet rs = null;
		long codigo = 0;

		try {
			String sql = " SELECT max(" + campoSequencial + ") " + " FROM "
					+ (putSchemaOnTableName ? SQLUtilities.tryToPutSchemaOnDatabaseObject(tabela, conn) : tabela)
					+ " WHERE " + condition;

			st = conn.prepareStatement(sql);
			logs.add("Opened st");

			st.execute();
			rs = st.getResultSet();
			logs.add("Opened rs");

			while (rs.next()) {

				try {
					codigo = rs.getLong(1);
				} catch (Exception e) {
					codigo = countQtdRecords(tabela, campoSequencial, condition, conn);
				}
			}
		} catch (SQLException e) {
			throw new DBException(e);
		} finally {
			ensureResourceAreClosed(logs, st, rs);

			rs = null;
			st = null;
		}
		return codigo + 1;
	}

	static public long countQtdRecords(String tabela, String campoSequencial, String condition, Connection conn)
			throws DBException {
		ArrayList<String> logs = new ArrayList<String>();
		PreparedStatement st = null;
		ResultSet rs = null;
		long codigo = 0;

		try {

			String sql = " SELECT count(" + campoSequencial + ") " + " FROM " + tabela + " WHERE " + condition;

			st = conn.prepareStatement(sql);
			logs.add("Opened st");

			st.execute();
			rs = st.getResultSet();
			logs.add("Opened rs");

			while (rs.next()) {
				codigo = rs.getLong(1);
			}
		} catch (SQLException e) {
			throw new DBException(e);
		} finally {
			ensureResourceAreClosed(logs, st, rs);

			rs = null;
			st = null;
		}
		return codigo;
	}

	/**
	 * Busca o valor máximo na tabela dada com a condição dada. Note que, se o campo
	 * em causa não for do tipo numérico, o método irá retornar a quantidade de
	 * registos que satisfaçam aquela condição.
	 * 
	 * @param tabela
	 * @param coluna
	 * @param condition
	 * @param conn
	 * @return
	 * @throws SQLException
	 */
	public static long getMaxID(String tabela, String coluna, String condition, Connection conn) throws DBException {
		ArrayList<String> logs = new ArrayList<String>();
		PreparedStatement st = null;
		ResultSet rs = null;

		String sql;
		long maxID = 0;

		condition = condition.toUpperCase();

		sql = " SELECT  MAX(" + coluna + ") AS maxID FROM  " + tabela;

		if (!condition.equals("")) {
			sql = sql + " WHERE " + condition;
		}

		try {
			st = conn.prepareStatement(sql);
			logs.add("Opened st");

			st.execute();
			rs = st.getResultSet();
			logs.add("Opened rs");

			if (rs.next()) {

				if (rs.getString("maxID") != null) {

					if (FuncoesGenericas.isNumeric(rs.getString("maxID"))) {
						maxID = Long.parseLong(rs.getString("maxID"));
					} else {
						getNextId(tabela, coluna, condition, conn);
					}

				}
			}
		} catch (SQLException e) {
			throw new DBException(e);
		} finally {
			ensureResourceAreClosed(logs, st, rs);

			rs = null;
			st = null;
		}

		return maxID;
	}

	public static boolean isInUseID(String tabela, String coluna, String condition, long findingID, Connection conn)
			throws DBException {
		ArrayList<String> logs = new ArrayList<String>();
		PreparedStatement st = null;
		ResultSet rs = null;
		boolean isInUse = false;
		String sql;
		String auxCondicao;

		// numero_processo = '2345678'
		//
		auxCondicao = coluna + " = " + findingID;

		sql = " SELECT  " + coluna + " FROM    " + tabela;

		if (!condition.equals("")) {
			auxCondicao = auxCondicao + " AND " + condition;
		}

		if (!auxCondicao.equals("")) {
			sql = sql + " WHERE " + auxCondicao;
		}

		try {
			st = conn.prepareStatement(sql);
			logs.add("Opened st");

			st.execute();
			rs = st.getResultSet();
			logs.add("Opened rs");

			isInUse = rs.next();
		} catch (SQLException e) {
			throw new DBException(e);
		} finally {
			ensureResourceAreClosed(logs, st, rs);
		}

		rs = null;
		st = null;

		return isInUse;
	}

	private static void ensureResourceAreClosed(List<String> logs, PreparedStatement st, ResultSet rs) {

		try {

			if (st != null) {
				st.close();
				logs.add("Closed st");
			}

			if (rs != null) {
				rs.close();
				logs.add("Closed rs");
			}
		} catch (Exception e) {
			throw new RuntimeException(e);
		} finally {
			// File.write("C:\\sqlHelperLogs.txt", logs);
		}
	}

	/**
	 * @param tabela
	 * @param campo
	 * @return Retorna o proximo numero da sequencia de ids da tabela em 'tabela' do
	 *         campo em 'campo'
	 */
	static public long getNextCod(String tabela, String campo, Connection conn) throws DBException {
		ArrayList<String> logs = new ArrayList<String>();
		PreparedStatement st = null;
		ResultSet rs = null;
		long codigo = 0;

		try {

			st = conn.prepareStatement("SELECT MAX(" + campo + ") FROM " + tabela);
			logs.add("Opened st");
			st.execute();
			rs = st.getResultSet();
			logs.add("Opened rs");

			while (rs.next()) {
				codigo = rs.getLong(1);
			}
		} catch (SQLException e) {
			throw new DBException(e);
		} finally {
			ensureResourceAreClosed(logs, st, rs);
		}
		return codigo + 1;
	}

	/**
	 * Gera as colunas[table fields] presentes numa instrucao dump insert
	 * 
	 * @param insertInstrunction
	 * @return um array de Strings contendo as colunas [table fields] da instrucao
	 *         SQL recebida pelo parametro
	 * @author JPBOANE 17/12/2012
	 */
	public static String[] parseTableFieldsOnInserInstrunction(String insertInstrunction) {
		String[] columns;

		insertInstrunction = removeOccurence(insertInstrunction, (char) 34, ' ');

		columns = insertInstrunction.split("\\(")[1].split("\\)")[0].split(",");

		return FuncoesGenericas.trimAll(columns);
	}

	/**
	 * Transforma uma 'prepared statment' numa instrução SQL pronta para ser
	 * executada num Statment
	 * 
	 * @param insertInstrunction
	 * @return
	 * @throws TipoDeDadosNaoSuportadoException
	 */
	public static String transformPreparedStatmentToFullSQLStatment(String preparedStatment, Object[] params,
			Connection conn) throws ForbiddenOperationException {
		String fullSQL = "";
		int currParam = 0;
		String dateFormat;

		if (!CommonUtilities.getInstance().stringHasValue(preparedStatment)) {
			return "";
		}

		try {
			dateFormat = DBUtilities.isOracleDB(conn) ? DateAndTimeUtilities.ORACLE_DATE_TIME_FORMAT
					: DateAndTimeUtilities.DATE_TIME_FORMAT;
		} catch (DBException e) {
			throw new RuntimeException(e);
		}

		for (int i = 0; i < preparedStatment.length(); i++) {

			if (preparedStatment.charAt(i) == '?') {
				fullSQL = fullSQL + convertParamToStringValueForSQLParam(params[currParam++], dateFormat);
			} else {
				fullSQL = fullSQL + preparedStatment.charAt(i);
			}
		}

		fullSQL = FuncoesGenericas.removeDuplicatedEmptySpace(fullSQL);

		return fullSQL;
	}

	/**
	 * Transforma um objecto numa string preparada para uma instrução SQL
	 * 
	 * @param param
	 * @return
	 * @throws TipoDeDadosNaoSuportadoException
	 */
	private static String convertParamToStringValueForSQLParam(Object param, String dateFormat)
			throws ForbiddenOperationException {

		if (param == null) {
			return null;
		}

		if (param instanceof Integer) {
			return "" + ((Integer) param).intValue();
		}

		if (param instanceof Long) {
			return "" + ((Long) param).longValue();
		}

		if (param instanceof Double) {
			return "" + ((Double) param).doubleValue();
		}

		if (param instanceof Character) {
			return "'" + ((Character) param).charValue() + "'";
		}

		if (param instanceof Boolean) {
			return "" + (((Boolean) param).booleanValue() ? 1 : 0);
		}

		if (param instanceof Date) {
			return "TO_DATE('" + DateAndTimeUtilities.formatToDDMMYYYY_HHMISS((Date) param) + "' , '" + dateFormat
					+ "')";
		}

		if (param instanceof String) {
			return "'" + removeForbiddenSymbols((String) param) + "'";
		}

		throw new ForbiddenOperationException("Tipo de dados não suportado [" + param.getClass() + "]");
	}

	private static String removeForbiddenSymbols(String msg) {
		return msg.replaceAll("'", "");
	}

	@SuppressWarnings("unused")
	private static Connection tempOpenConnection() {
		String OracleClasse = "oracle.jdbc.driver.OracleDriver";
		String OracleURL = "jdbc:oracle:thin:@gov.minag.lims:1521:lims";
		String OracleUser = "lims";
		String OraclePass = "exi2k12";

		return null;// BaseDAO.openConnection(OracleClasse, OracleURL, OracleUser, OraclePass);
	}

	@SuppressWarnings("unused")
	private static Connection tempOpenPostgresConnection() {
		String OracleClasse = "org.postgresql.Driver";
		String OracleURL = "jdbc:postgresql://127.0.0.1:5432/sigbarpi";
		String OracleUser = "postgres";
		String OraclePass = "exi2k12";

		return null; // BaseDAO.openConnection(OracleClasse, OracleURL, OracleUser, OraclePass);
	}

	private static String removeOccurence(String string, char oldChar, char newChar) {
		string.replace(oldChar, newChar);

		return string;
	}

	/**
	 * Dado um SQL do tipo SELECT, cria um novo select (select faseado) que permite
	 * seleccionar apenas registos a partir de um ponto ate outro
	 * 
	 * @param originalSelect
	 * @param start
	 * @param qtdRecordSuported
	 * @param currParams
	 * @throws RuntimeException se o select original (originalSelect) não tiver a
	 *                          coluna ROWNUM
	 * @return
	 * @throws DBException
	 */
	public static String createPhasedSelectOracle(String originalSelect, int start, int qtdRecordSuported,
			Connection conn) throws DBException {
		String sqlPlusRowNum = " SELECT TAB_TEMP.*, ROWNUM ROW_NUM ";
		String phasedSQL = " SELECT * ";

		originalSelect = originalSelect.toUpperCase();

		if (originalSelect.contains("ROW_NUM")) {
			throw new IllegalArgumentException("Rever a dump. Remova a coluna ROW_NUM");
		}

		sqlPlusRowNum += " FROM (";
		sqlPlusRowNum += originalSelect;
		sqlPlusRowNum += ") TAB_TEMP ";

		phasedSQL += " FROM (";
		phasedSQL += sqlPlusRowNum;
		phasedSQL += ")";
		phasedSQL += " WHERE ROW_NUM BETWEEN " + start + " AND " + (start + qtdRecordSuported - 1);

		return phasedSQL;
	}

	/**
	 * Dado um SQL do tipo SELECT, cria um novo select (select faseado) que permite
	 * seleccionar apenas registos a partir de um ponto ate outro
	 * 
	 * @param originalSelect
	 * @param start
	 * @param qtdRecordSuported
	 * @throws RuntimeException se o select original (originalSelect) não tiver a
	 *                          coluna ROWNUM
	 * @return
	 * @throws DBException
	 */
	public static String createPhasedSelectPostgres(String originalSelect, int start, int qtdRecordSuported,
			Connection conn) throws DBException {

		try {
			String fasedCondition = "";

			originalSelect = originalSelect.toUpperCase();

			originalSelect = originalSelect.replace("ROW_NUM", "9");
			originalSelect = originalSelect.replace("ROWNUM", "");

			if (DBUtilities.determineDataBaseFromConnection(conn).equals(DBUtilities.ORACLE_DATABASE)) {
				fasedCondition = " WHERE ROWNUM >= " + start + " AND ROWNUM <= " + (start + qtdRecordSuported - 1);
			} else if (DBUtilities.determineDataBaseFromConnection(conn).equals(DBUtilities.POSTGRESQL_DATABASE)) {
				fasedCondition = " OFFSET " + (start - 1) + " LIMIT  " + qtdRecordSuported;
			}

			originalSelect = " SELECT * " + " FROM (" + originalSelect + ") MYSUBQUERY " + fasedCondition;

			return originalSelect;
		} catch (SQLException e) {
			throw new DBException(e);
		}
	}

	/**
	 * Dado um SQL do tipo SELECT, cria um novo select (select faseado) que permite
	 * seleccionar apenas registos a partir de um ponto ate outro
	 * 
	 * @param originalSelect
	 * @param start
	 * @param qtdRecordSuported
	 * @throws RuntimeException se o select original (originalSelect) não tiver a
	 *                          coluna ROWNUM
	 * @return
	 * @throws DBException
	 */
	public static String createPhasedSelectMySQL(String originalSelect, int start, int qtdRecordSuported,
			Connection conn) throws DBException {
		boolean isDistinct = originalSelect.contains("DISTINCT");

		String fasedCondition = "";

		fasedCondition = " LIMIT " + (start - 1) + "," + qtdRecordSuported;

		if (isDistinct) {
			originalSelect = " SELECT * " + " FROM (" + originalSelect + ") MYSUBQUERY ";
		}

		originalSelect += fasedCondition;

		return originalSelect;
	}

	/**
	 * /** Dado um SQL do tipo SELECT, cria um novo select (select faseado) que
	 * permite seleccionar apenas registos a partir de um ponto ate outro
	 * 
	 * @param originalSelect
	 * @param start
	 * @param qtdRecordSuported
	 * @throws RuntimeException se o select original (originalSelect) não tiver a
	 *                          coluna ROWNUM
	 * @return
	 * @throws DBException
	 */
	public static String createPhasedSelect(String originalSelect, int start, int qtdRecordSuported, Connection conn)
			throws DBException {

		try {

			if (DBUtilities.determineDataBaseFromConnection(conn).equals(DBUtilities.ORACLE_DATABASE)) {
				return createPhasedSelectOracle(originalSelect, start, qtdRecordSuported, conn);
			} else if (DBUtilities.determineDataBaseFromConnection(conn).equals(DBUtilities.POSTGRESQL_DATABASE)) {
				return createPhasedSelectPostgres(originalSelect, start, qtdRecordSuported, conn);
			} else if (DBUtilities.determineDataBaseFromConnection(conn).equals(DBUtilities.MYSQL_DATABASE)) {
				return createPhasedSelectMySQL(originalSelect, start, qtdRecordSuported, conn);
			}

			throw new ForbiddenOperationException("SGBD nao suportado!");
		} catch (SQLException e) {
			throw new DBException(e);
		}
	}

	/**
	 * Transforma em String
	 * 
	 * @param tableName
	 * @return
	 * @throws SQLException
	 */
	public static String toStringTableColumns(String tableName, Connection conn) throws SQLException {
		String colunas = "";

		PreparedStatement st = conn.prepareStatement("SELECT * FROM " + tableName + " WHERE 1 != 1");

		ResultSet rs = st.executeQuery();
		ResultSetMetaData rsMetaData = rs.getMetaData();

		for (int i = 1; i <= rsMetaData.getColumnCount(); i++) {
			colunas = CommonUtilities.getInstance().addAtributeToValidationString(colunas, rsMetaData.getColumnName(i),
					",");
		}

		return colunas;
	}

	public static String qualifyUnqualifiedSqlFields(String sql, String tableName) {

		Set<String> aliases;
		StringBuilder result;
		boolean inSingleQuote = false;
		boolean inDoubleQuote = false;
		int segmentStart = 0;

		if (sql == null || sql.isBlank()) {
			return sql;
		}

		aliases = extractTableAliases(sql);

		result = new StringBuilder();

		for (int i = 0; i < sql.length(); i++) {

			char current = sql.charAt(i);

			if (current == '\'' && !inDoubleQuote && !isEscaped(sql, i)) {

				if (!inSingleQuote) {
					result.append(processSegment(sql.substring(segmentStart, i), tableName, aliases));

					segmentStart = i;
				}

				inSingleQuote = !inSingleQuote;

				if (!inSingleQuote) {
					result.append(sql, segmentStart, i + 1);
					segmentStart = i + 1;
				}

			} else if (current == '"' && !inSingleQuote && !isEscaped(sql, i)) {

				if (!inDoubleQuote) {
					result.append(processSegment(sql.substring(segmentStart, i), tableName, aliases));

					segmentStart = i;
				}

				inDoubleQuote = !inDoubleQuote;

				if (!inDoubleQuote) {
					result.append(sql, segmentStart, i + 1);
					segmentStart = i + 1;
				}
			}
		}

		if (segmentStart < sql.length()) {

			String remaining = sql.substring(segmentStart);

			if (inSingleQuote || inDoubleQuote) {
				result.append(remaining);
			} else {
				result.append(processSegment(remaining, tableName, aliases));
			}
		}

		return result.toString();
	}

	private static Set<String> extractTableAliases(String sql) {

		Set<String> aliases = new HashSet<>();

		Matcher matcher = TABLE_ALIAS_PATTERN.matcher(sql);

		while (matcher.find()) {

			String alias = matcher.group(2);
			String normalizedAlias;

			if (alias == null) {
				continue;
			}

			normalizedAlias = alias.toLowerCase();

			/*
			 * Impede que palavras como WHERE, ON e JOIN sejam interpretadas como aliases
			 * quando a tabela não possui alias.
			 */
			if (!SQL_KEYWORDS.contains(normalizedAlias)) {
				aliases.add(normalizedAlias);
			}
		}

		return aliases;
	}

	private static char previousNonWhitespaceCharacter(String value, int index) {

		for (int i = index - 1; i >= 0; i--) {

			char current = value.charAt(i);

			if (!Character.isWhitespace(current)) {
				return current;
			}
		}

		return '\0';
	}

	private static char nextNonWhitespaceCharacter(String value, int index) {

		for (int i = index; i < value.length(); i++) {

			char current = value.charAt(i);

			if (!Character.isWhitespace(current)) {
				return current;
			}
		}

		return '\0';
	}

	private static boolean isEscaped(String value, int index) {

		int backslashCount = 0;

		for (int i = index - 1; i >= 0 && value.charAt(i) == '\\'; i--) {

			backslashCount++;
		}

		return backslashCount % 2 != 0;
	}

	private static String processSegment(String segment, String tableName, Set<String> aliases) {

		Matcher matcher = TOKEN_PATTERN.matcher(segment);
		StringBuffer result = new StringBuffer();

		boolean readingTableReference = false;
		boolean expectingTableAlias = false;
		boolean expectingExpressionAlias = false;

		while (matcher.find()) {

			String token = matcher.group();
			String replacement = token;

			String lowerToken = token.toLowerCase();

			int start = matcher.start();
			int end = matcher.end();

			boolean hasDotBefore = start > 0 && segment.charAt(start - 1) == '.';

			boolean hasDotAfter = end < segment.length() && segment.charAt(end) == '.';

			boolean isKeyword = SQL_KEYWORDS.contains(lowerToken);

			boolean isFunction = nextNonWhitespaceCharacter(segment, end) == '(';

			char previousCharacter = previousNonWhitespaceCharacter(segment, start);

			boolean isParameter = previousCharacter == '@' || previousCharacter == ':';

			boolean isKnownAlias = aliases.contains(lowerToken);

			if ("from".equals(lowerToken) || "join".equals(lowerToken)) {

				readingTableReference = true;
				expectingTableAlias = false;

			} else if (readingTableReference) {

				/*
				 * Não qualifica nenhuma parte de:
				 *
				 * schema.table database.schema.table
				 */
				if (!hasDotAfter) {
					readingTableReference = false;
					expectingTableAlias = true;
				}

			} else if (expectingTableAlias && "as".equals(lowerToken)) {

				// O próximo token poderá ser o alias.

			} else if (expectingTableAlias) {

				expectingTableAlias = false;

				if (!isKnownAlias && !isKeyword && !hasDotBefore && !hasDotAfter && !isFunction && !isParameter) {

					replacement = tableName + "." + token;
				}

			} else if ("as".equals(lowerToken)) {

				/*
				 * Fora de FROM/JOIN, AS introduz um alias de expressão/coluna. O token seguinte
				 * é uma declaração de alias, não uma referência a campo.
				 */
				expectingExpressionAlias = true;

			} else if (expectingExpressionAlias) {

				expectingExpressionAlias = false;

			} else if (!hasDotBefore && !hasDotAfter && !isKeyword && !isFunction && !isParameter && !isKnownAlias) {

				replacement = tableName + "." + token;
			}

			matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
		}

		matcher.appendTail(result);

		return result.toString();
	}

	public static List<SqlConditionElement> extractSqlConditionElements(String sql) {

		List<SqlConditionElement> result = new ArrayList<>();
		Pattern normalPattern;
		Pattern isNullPattern;
		Pattern isNotNullPattern;
		List<String> whereClauses;

		if (sql == null || sql.isBlank()) {
			return result;
		}

		normalPattern = Pattern.compile("([a-zA-Z_][a-zA-Z0-9_\\.]*)\\s*(=|!=|<>|<=|>=|<|>)\\s*(.+)",
				Pattern.CASE_INSENSITIVE);

		isNullPattern = Pattern.compile("([a-zA-Z_][a-zA-Z0-9_\\.]*)\\s+is\\s+null", Pattern.CASE_INSENSITIVE);

		isNotNullPattern = Pattern.compile("([a-zA-Z_][a-zA-Z0-9_\\.]*)\\s+is\\s+not\\s+null",
				Pattern.CASE_INSENSITIVE);

		// 1. Extrair WHEREs
		whereClauses = extractWhereClauses(sql);

		for (String where : whereClauses) {

			// 2. Split correto
			List<String> parts = splitConditions(where);

			for (String part : parts) {

				String trimmed = part.trim();

				Matcher mNotNull = isNotNullPattern.matcher(trimmed);
				Matcher mNull;
				Matcher m;

				if (mNotNull.find()) {
					result.add(new SqlConditionElement(mNotNull.group(1), "IS NOT NULL", null));
					continue;
				}

				mNull = isNullPattern.matcher(trimmed);

				if (mNull.find()) {
					result.add(new SqlConditionElement(mNull.group(1), "IS NULL", null));
					continue;
				}

				m = normalPattern.matcher(trimmed);

				if (m.find()) {
					result.add(new SqlConditionElement(m.group(1), m.group(2), cleanValue(m.group(3))));
				}
			}
		}

		return result;
	}

	private static String cleanValue(String value) {

		String v;

		if (value == null) {
			return null;
		}

		v = value.trim();

		// remove parênteses exteriores
		if (v.startsWith("(") && v.endsWith(")")) {
			v = v.substring(1, v.length() - 1).trim();
		}

		return v;
	}

	private static List<String> extractWhereClauses(String sql) {

		List<String> result = new ArrayList<>();

		Pattern pattern = Pattern.compile("(?i)\\bwhere\\b");

		Matcher matcher = pattern.matcher(sql);

		while (matcher.find()) {

			int start = matcher.end();

			int end = findEndOfWhereClause(sql, start);

			String whereContent = sql.substring(start, end).trim();

			result.add(whereContent);
		}

		return result;
	}

	private static int findEndOfWhereClause(String sql, int start) {

		int parentheses = 0;
		boolean inSingleQuote = false;
		boolean inDoubleQuote = false;

		for (int i = start; i < sql.length(); i++) {

			char c = sql.charAt(i);

			if (c == '\'' && !inDoubleQuote) {
				inSingleQuote = !inSingleQuote;
			} else if (c == '"' && !inSingleQuote) {
				inDoubleQuote = !inDoubleQuote;
			}

			if (inSingleQuote || inDoubleQuote) {
				continue;
			}

			if (c == '(') {
				parentheses++;
			} else if (c == ')') {

				if (parentheses == 0) {
					return i;
				}
				parentheses--;
			}

			// parar em keywords comuns (fora de subqueries)
			if (parentheses == 0) {

				if (startsWithKeyword(sql, i, "group by") || startsWithKeyword(sql, i, "order by")
						|| startsWithKeyword(sql, i, "limit")) {
					return i;
				}
			}
		}

		return sql.length();
	}

	private static List<String> splitConditions(String condition) {

		List<String> parts = new ArrayList<>();
		StringBuilder current = new StringBuilder();

		int parentheses = 0;
		boolean inSingleQuote = false;
		boolean inDoubleQuote = false;

		String lower = condition.toLowerCase();

		for (int i = 0; i < condition.length(); i++) {

			char c = condition.charAt(i);

			if (c == '\'' && !inDoubleQuote) {
				inSingleQuote = !inSingleQuote;
			} else if (c == '"' && !inSingleQuote) {
				inDoubleQuote = !inDoubleQuote;
			}

			if (!inSingleQuote && !inDoubleQuote) {

				if (c == '(') {
					parentheses++;
				} else if (c == ')') {
					parentheses--;
				}

				if (parentheses == 0) {

					if (lower.startsWith(" and ", i)) {
						parts.add(current.toString().trim());
						current.setLength(0);
						i += 4;
						continue;
					}

					if (lower.startsWith(" or ", i)) {
						parts.add(current.toString().trim());
						current.setLength(0);
						i += 3;
						continue;
					}
				}
			}

			current.append(c);
		}

		if (current.length() > 0) {
			parts.add(current.toString().trim());
		}

		return parts;
	}

	private static boolean startsWithKeyword(String sql, int index, String keyword) {
		return sql.regionMatches(true, index, keyword, 0, keyword.length());
	}

	public static boolean checkIfFieldDefinitionIncludeQualifier(String fieldName) {
		String[] fieldParts = fieldName.toString().split("\\.");

		return fieldParts.length > 1;

	}

	public static boolean isValidSqlCondition(String str) {

		String s;
		String normalized;

		if (str == null || str.isBlank()) {
			return false;
		}

		s = str.trim();

		if (!areParenthesesBalanced(s) || !areQuotesBalanced(s)) {
			return false;
		}

		normalized = s.replaceAll("\\s+", " ").trim().toLowerCase();

		if (normalized.startsWith("and ") || normalized.startsWith("or ")) {
			return false;
		}

		if (normalized.endsWith(" and") || normalized.endsWith(" or")) {
			return false;
		}

		// aceita EXISTS (...)
		if (normalized.matches("^exists\\s*\\(.+\\)$")) {
			return true;
		}

		// aceita FIELD IS NULL / IS NOT NULL
		if (normalized.matches("^[a-zA-Z_][a-zA-Z0-9_.]*\\s+is\\s+(not\\s+)?null$")) {
			return true;
		}

		// aceita FIELD IN (...)
		if (normalized.matches("^[a-zA-Z_][a-zA-Z0-9_.]*\\s+in\\s*\\(.+\\)$")) {
			return true;
		}

		// aceita comparação simples ou com subquery/expressão à direita
		if (normalized.matches("^[a-zA-Z_][a-zA-Z0-9_.]*\\s*(=|!=|<>|>=|<=|>|<|like|between)\\s+.+$")) {
			return true;
		}

		// aceita múltiplas condições ligadas por AND/OR sem tentar parsear o conteúdo
		// interno
		if (containsTopLevelLogicalOperator(s)) {
			return true;
		}

		return false;
	}

	private static boolean areParenthesesBalanced(String s) {
		int count = 0;
		boolean inSingleQuote = false;
		boolean inDoubleQuote = false;

		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);

			if (c == '\'' && !inDoubleQuote) {
				inSingleQuote = !inSingleQuote;
			} else if (c == '"' && !inSingleQuote) {
				inDoubleQuote = !inDoubleQuote;
			} else if (!inSingleQuote && !inDoubleQuote) {

				if (c == '(') {
					count++;
				}

				if (c == ')') {
					count--;
				}

				if (count < 0) {
					return false;
				}
			}
		}

		return count == 0 && !inSingleQuote && !inDoubleQuote;
	}

	private static boolean areQuotesBalanced(String s) {
		boolean inSingleQuote = false;
		boolean inDoubleQuote = false;

		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);

			if (c == '\'' && !inDoubleQuote) {
				inSingleQuote = !inSingleQuote;
			} else if (c == '"' && !inSingleQuote) {
				inDoubleQuote = !inDoubleQuote;
			}
		}

		return !inSingleQuote && !inDoubleQuote;
	}

	private static boolean containsTopLevelLogicalOperator(String s) {
		int parentheses = 0;
		boolean inSingleQuote = false;
		boolean inDoubleQuote = false;

		String lower = s.toLowerCase();

		for (int i = 0; i < lower.length(); i++) {
			char c = lower.charAt(i);

			if (c == '\'' && !inDoubleQuote) {
				inSingleQuote = !inSingleQuote;
				continue;
			}

			if (c == '"' && !inSingleQuote) {
				inDoubleQuote = !inDoubleQuote;
				continue;
			}

			if (inSingleQuote || inDoubleQuote) {
				continue;
			}

			if (c == '(') {
				parentheses++;
			} else if (c == ')') {
				parentheses--;
			}

			if (parentheses == 0) {

				if (lower.startsWith(" and ", i) || lower.startsWith(" or ", i)) {
					return true;
				}
			}
		}

		return false;
	}

	public static boolean isValidSelectSqlQuery(String query, DbmsType dbType) {

		String normalized;
		boolean hasFrom;
		String whereClause;

		if (!utilities.stringHasValue(query)) {
			return false;
		}

		normalized = normalizeSql(query);

		// 🔹 1. SELECT ou WITH
		if (!startsWithSelectOrWith(normalized)) {
			return false;
		}

		// 🔹 2. Verificar FROM (mais robusto)
		hasFrom = containsKeyword(normalized, "from");

		if (!hasFrom) {
			// MySQL permite SELECT 1
			return dbType.isMysql() && normalized.matches("(?is)^select\\s+.+$");
		}

		// 🔹 3. Estrutura básica
		if (!hasSelectFromStructure(normalized)) {
			return false;
		}

		// 🔹 4. Validar WHERE (leve)
		whereClause = extractWhereClause(normalized);

		if (whereClause != null) {

			if (!isBalanced(whereClause)) {
				return false;
			}
		}

		return true;
	}

	private static String normalizeSql(String sql) {
		return sql.replaceAll("--.*?(\\r?\\n|$)", " ") // remove comentários --
				.replaceAll("/\\*.*?\\*/", " ") // remove comentários /*
				.replaceAll("\\s+", " ").trim().toLowerCase();
	}

	private static boolean startsWithSelectOrWith(String sql) {
		return sql.matches("^(\\(*\\s*)*(select|with)\\b.*");
	}

	private static boolean containsKeyword(String sql, String keyword) {
		return sql.matches("(?s).*\\b" + keyword + "\\b.*");
	}

	private static boolean hasSelectFromStructure(String sql) {
		return sql.matches("(?is)^\\s*select\\s+.+?\\s+from\\s+.+");
	}

	private static String extractWhereClause(String sql) {

		Matcher m = Pattern.compile("(?i)\\bwhere\\b").matcher(sql);
		int start;
		String afterWhere;

		if (!m.find()) {
			return null;
		}

		start = m.end();

		afterWhere = sql.substring(start).trim();

		return cutAfterKeywords(afterWhere);
	}

	private static String cutAfterKeywords(String clause) {

		String lower = clause.toLowerCase();

		String[] keywords = { "group by", "order by", "limit", "having", "union", "intersect", "except" };

		int parentheses = 0;
		boolean inSingleQuote = false;
		boolean inDoubleQuote = false;

		for (int i = 0; i < clause.length(); i++) {

			char c = clause.charAt(i);

			// controlar aspas
			if (c == '\'' && !inDoubleQuote) {
				inSingleQuote = !inSingleQuote;
				continue;
			} else if (c == '"' && !inSingleQuote) {
				inDoubleQuote = !inDoubleQuote;
				continue;
			}

			if (inSingleQuote || inDoubleQuote) {
				continue;
			}

			// controlar parênteses
			if (c == '(') {
				parentheses++;
				continue;
			} else if (c == ')') {
				parentheses--;
				continue;
			}

			// só cortar se estiver fora de parênteses
			if (parentheses == 0) {

				for (String kw : keywords) {

					if (lower.startsWith(kw, i)) {

						// garantir boundary (evitar cortar "limitador")
						boolean validStart = i == 0 || Character.isWhitespace(lower.charAt(i - 1));
						int endIdx = i + kw.length();
						boolean validEnd = endIdx >= lower.length() || Character.isWhitespace(lower.charAt(endIdx));

						if (validStart && validEnd) {
							return clause.substring(0, i).trim();
						}
					}
				}
			}
		}

		return clause.trim();
	}

	private static boolean isBalanced(String s) {

		int parentheses = 0;
		boolean inSingleQuote = false;
		boolean inDoubleQuote = false;

		for (int i = 0; i < s.length(); i++) {

			char c = s.charAt(i);

			if (c == '\'' && !inDoubleQuote) {
				inSingleQuote = !inSingleQuote;
			} else if (c == '"' && !inSingleQuote) {
				inDoubleQuote = !inDoubleQuote;
			}

			if (inSingleQuote || inDoubleQuote) {
				continue;
			}

			if (c == '(') {
				parentheses++;
			} else if (c == ')') {
				parentheses--;
			}

			if (parentheses < 0) {
				return false;
			}
		}

		return parentheses == 0 && !inSingleQuote && !inDoubleQuote;
	}

	public static List<SqlFunctionInfo> extractSqlFunctionsInSelect(String query) {

		List<SqlFunctionInfo> functions = new ArrayList<>();
		String selectClause;
		List<String> selectItems;

		if (query == null || query.isBlank()) {
			return functions;
		}

		selectClause = extractTopLevelSelectClause(query);

		if (selectClause == null || selectClause.isBlank()) {
			return functions;
		}

		selectItems = splitTopLevel(selectClause, ',');

		for (String item : selectItems) {

			SqlFunctionInfo info = extractFunctionInfoFromSelectItem(item);

			if (info != null && !info.getType().isUnknown()) {
				functions.add(info);
			}
		}

		return functions;
	}

	private static SqlFunctionInfo extractFunctionInfoFromSelectItem(String item) {

		String alias;
		String expression;
		String functionName;
		SqlFunctionType type;

		if (item == null || item.isBlank()) {
			return null;
		}

		alias = extractAlias(item);
		expression = removeAlias(item);

		functionName = extractTopLevelFunctionName(expression);

		if (functionName == null) {
			return null;
		}

		type = SqlFunctionType.determine(functionName + "(");

		return new SqlFunctionInfo(type, alias);
	}

	private static String extractTopLevelSelectClause(String query) {

		String normalized = query.trim();

		int selectIndex = indexOfTopLevelKeyword(normalized, "select", 0);
		int fromIndex;

		if (selectIndex < 0) {
			return null;
		}

		fromIndex = indexOfTopLevelKeyword(normalized, "from", selectIndex + 6);

		if (fromIndex < 0) {
			return null;
		}

		return normalized.substring(selectIndex + 6, fromIndex).trim();
	}

	private static int indexOfTopLevelKeyword(String text, String keyword, int startAt) {

		int level = 0;
		boolean inSingleQuote = false;
		boolean inDoubleQuote = false;

		for (int i = startAt; i <= text.length() - keyword.length(); i++) {

			char c = text.charAt(i);

			if (c == '\'' && !inDoubleQuote) {
				inSingleQuote = !inSingleQuote;
				continue;
			}

			if (c == '"' && !inSingleQuote) {
				inDoubleQuote = !inDoubleQuote;
				continue;
			}

			if (inSingleQuote || inDoubleQuote) {
				continue;
			}

			if (c == '(') {
				level++;
				continue;
			}

			if (c == ')') {
				level--;
				continue;
			}

			if (level == 0 && text.regionMatches(true, i, keyword, 0, keyword.length())
					&& isKeywordBoundary(text, i, keyword.length())) {
				return i;
			}
		}

		return -1;
	}

	private static boolean isKeywordBoundary(String text, int start, int length) {

		int before = start - 1;
		int after = start + length;

		boolean validBefore = before < 0
				|| !Character.isLetterOrDigit(text.charAt(before)) && text.charAt(before) != '_';

		boolean validAfter = after >= text.length()
				|| !Character.isLetterOrDigit(text.charAt(after)) && text.charAt(after) != '_';

		return validBefore && validAfter;
	}

	private static List<String> splitTopLevel(String text, char separator) {

		List<String> result = new ArrayList<>();

		int level = 0;
		boolean inSingleQuote = false;
		boolean inDoubleQuote = false;

		StringBuilder current = new StringBuilder();

		for (int i = 0; i < text.length(); i++) {

			char c = text.charAt(i);

			if (c == '\'' && !inDoubleQuote) {
				inSingleQuote = !inSingleQuote;
				current.append(c);
				continue;
			}

			if (c == '"' && !inSingleQuote) {
				inDoubleQuote = !inDoubleQuote;
				current.append(c);
				continue;
			}

			if (!inSingleQuote && !inDoubleQuote) {

				if (c == '(') {
					level++;
				} else if (c == ')') {
					level--;
				}

				if (c == separator && level == 0) {
					result.add(current.toString().trim());
					current.setLength(0);
					continue;
				}
			}

			current.append(c);
		}

		if (current.length() > 0) {
			result.add(current.toString().trim());
		}

		return result;
	}

	private static String extractTopLevelFunctionName(String expression) {

		Pattern pattern = Pattern.compile("\\b([a-zA-Z_][a-zA-Z0-9_]*)\\s*\\(");
		Matcher matcher = pattern.matcher(expression);

		while (matcher.find()) {
			return matcher.group(1);
		}

		return null;
	}

	private static String extractAlias(String item) {

		Pattern asPattern = Pattern.compile("(?i)\\s+as\\s+([a-zA-Z_][a-zA-Z0-9_]*)\\s*$");
		Matcher asMatcher = asPattern.matcher(item);
		List<String> parts;

		if (asMatcher.find()) {
			return asMatcher.group(1);
		}

		parts = splitByWhitespaceAtTopLevel(item);

		if (parts.size() >= 2) {
			String last = parts.get(parts.size() - 1);

			if (last.matches("[a-zA-Z_][a-zA-Z0-9_]*")) {
				return last;
			}
		}

		return null;
	}

	private static String removeAlias(String item) {

		return item.replaceAll("(?i)\\s+as\\s+[a-zA-Z_][a-zA-Z0-9_]*\\s*$", "")
				.replaceAll("\\s+[a-zA-Z_][a-zA-Z0-9_]*\\s*$", "").trim();
	}

	private static List<String> splitByWhitespaceAtTopLevel(String text) {

		List<String> result = new ArrayList<>();

		int level = 0;
		boolean inSingleQuote = false;
		boolean inDoubleQuote = false;

		StringBuilder current = new StringBuilder();

		for (int i = 0; i < text.length(); i++) {

			char c = text.charAt(i);

			if (c == '\'' && !inDoubleQuote) {
				inSingleQuote = !inSingleQuote;
			} else if (c == '"' && !inSingleQuote) {
				inDoubleQuote = !inDoubleQuote;
			}

			if (!inSingleQuote && !inDoubleQuote) {

				if (c == '(') {
					level++;
				} else if (c == ')') {
					level--;
				}

				if (Character.isWhitespace(c) && level == 0) {

					if (current.length() > 0) {
						result.add(current.toString());
						current.setLength(0);
					}
					continue;
				}
			}

			current.append(c);
		}

		if (current.length() > 0) {
			result.add(current.toString());
		}

		return result;
	}

	/**
	 * Extracts the table(s) or subquery part from the FROM clause of a SQL SELECT
	 * query.
	 *
	 * @param query the SQL query to be parsed
	 * @return the part after the FROM clause, or null if not found
	 */
	public static String extractFromClauseOnSqlSelectQuery(String query) {
		// Normalize the query to lowercase for case-insensitive matching
		String normalizedQuery = query.toLowerCase();

		// Regex to match the FROM clause up to the next SQL keyword or end of the query
		Pattern fromPattern = Pattern.compile(
				"from\\s+([^\\s,]+(?:\\s+[^\\s,]+)*?)\\s*(where|group by|having|order by|$)", Pattern.CASE_INSENSITIVE);
		Matcher fromMatcher = fromPattern.matcher(normalizedQuery);

		if (fromMatcher.find()) {
			// Extract the matched group excluding the FROM keyword
			return query.substring(fromMatcher.start(1), fromMatcher.end(1)).trim();
		}

		return null;
	}

	/**
	 * Extracts the content of the WHERE clause from a SQL SELECT query, excluding
	 * the WHERE keyword.
	 *
	 * @param query the SQL query to be parsed
	 * @return the content of the WHERE clause, or null if not found
	 */
	public static String extractWhereClauseInASelectQuery(String query) {
		// Normalize the query to lowercase for case-insensitive matching
		String normalizedQuery = query.toLowerCase();

		// Regex to match the WHERE clause up to the next SQL keyword or end of the
		// query
		Pattern wherePattern = Pattern.compile("where\\s+(.+?)(\\s*(group by|having|order by|$))",
				Pattern.CASE_INSENSITIVE);
		Matcher whereMatcher = wherePattern.matcher(normalizedQuery);

		if (whereMatcher.find()) {
			// Extract the matched group excluding the WHERE keyword
			return query.substring(whereMatcher.start(1), whereMatcher.end(1)).trim();
		}

		return null;
	}

	/**
	 * Extracts the alias of the first table in the FROM clause of a SQL SELECT
	 * query.
	 *
	 * @param query the SQL query to be parsed
	 * @return the alias of the first table, or null if not found
	 */
	public static String extractFirstTableAliasOnSqlQuery(String query) {

		String from;
		String[] parts;

		query = utilities.removeDuplicatedEmptySpace(query);

		from = query.toLowerCase().split("from ")[1];

		parts = from.split(" ");

		if (parts.length == 1) {
			return null;
		}

		if (parts.length >= 2) {

			if ((parts[1]).equals("as")) {
				return parts[2];
			}

			if (!isReserverdWord(parts[1])) {
				return parts[1];
			}
		}

		return null;
	}

	private static boolean isReserverdWord(String alias) {
		return utilities.isStringIn(alias.toLowerCase(), "inner", "left", "right", "full", "join", "where", "exists",
				"not", "select", "order", "group", "by");
	}

	public static List<String> tryToSplitQueryByUnions(String query) {
		List<String> splitQueries;
		StringBuilder currentQuery;
		int parenthesesLevel = 0;
		String lowerQuery;
		int i = 0;

		// Normalize the query by removing extra spaces
		query = query.trim().replaceAll("\\s+", " ");
		splitQueries = new ArrayList<>();
		currentQuery = new StringBuilder();
		lowerQuery = query.toLowerCase();

		while (i < query.length()) {
			char currentChar = query.charAt(i);

			currentQuery.append(currentChar);

			// Track parentheses to determine the context (main query vs subquery)
			if (currentChar == '(') {
				parenthesesLevel++;
			} else if (currentChar == ')') {
				parenthesesLevel--;
			}

			// Check for " UNION " (with spaces around) outside of subqueries
			if (parenthesesLevel == 0 && i + 6 < query.length() && lowerQuery.substring(i).startsWith(" union ")
					&& (i + 6 == query.length() || Character.isWhitespace(query.charAt(i + 6)))) {

				// Add the current query part to the list and reset the currentQuery
				splitQueries.add(currentQuery.toString().trim());
				currentQuery.setLength(0); // Reset the StringBuilder

				// Skip the " UNION " part in the main query
				i += 6;
				continue; // Continue without incrementing i to ensure the loop works correctly
			}

			i++;
		}

		// Add the remaining part of the query
		splitQueries.add(currentQuery.toString().trim());

		return splitQueries;
	}

	public static int getQtyQuestionMarksOnQuery(String query) {
		String[] parts = query.trim().split("\\?");

		if (query.endsWith("?")) {
			return parts.length;
		} else {
			return parts.length - 1;
		}
	}

	public static List<Field> determineFieldsFromQuery(String query, Object[] params, Connection conn)
			throws DBException {
		List<Field> fields = new ArrayList<Field>();

		PreparedStatement st;
		ResultSet rs;
		ResultSetMetaData rsMetaData;

		try {

			int qtyQuestionMarksOnQuery;
			int qtyAttrs;

			query = normalizeQuery(query);

			st = conn.prepareStatement(query);

			qtyQuestionMarksOnQuery = getQtyQuestionMarksOnQuery(query);

			if (qtyQuestionMarksOnQuery > 0) {

				if (params == null) {
					params = new Object[qtyQuestionMarksOnQuery];

					for (int i = 0; i < qtyQuestionMarksOnQuery; i++) {
						params[i] = null;
					}
				}

				BaseDAO.loadParamsToStatment(st, params, conn);
			}

			rs = st.executeQuery();
			rsMetaData = rs.getMetaData();

			qtyAttrs = rsMetaData.getColumnCount();

			for (int i = 1; i <= qtyAttrs; i++) {
				Field field = new Field(rsMetaData.getColumnLabel(i));

				field.setDataType(rsMetaData.getColumnTypeName(i));

				fields.add(field);
			}

		} catch (SQLException e) {
			throw new DBException(e);
		} catch (IOException e) {
			throw new RuntimeException(e);
		}

		return fields;
	}

	public static String removeWhereConditionOnQuery(String query) {
		return query.toLowerCase().split("where ")[0];
	}

	public static String normalizeQuery(String query) {

		String normalized = query.trim();
		String commentRegex = "(--.*?$)|(/\\*.*?\\*/)";

		normalized = utilities.removeDuplicatedEmptySpace(normalized);
		normalized = utilities.removeSpacesBeforeAndAfterPeriod(normalized);

		normalized = normalized.replaceAll("\\s+", " ");

		// Remove comments from the SQL string
		normalized = normalized.replaceAll(commentRegex, "");

		return normalized;
	}

	private static boolean containsSelectWildcard(String selectClause) {

		// remove conteúdo entre parênteses (funções, subqueries)
		String cleaned = selectClause.replaceAll("\\([^)]*\\)", "");

		// 🔹 SELECT *
		if (cleaned.matches("(?i)^\\s*\\*\\s*$")) {
			return true;
		}

		// 🔹 SELECT table.*
		if (cleaned.matches("(?i).*\\b\\w+\\.\\*\\b.*")) {
			return true;
		}

		return false;
	}

	public static List<Field> determineFieldsFromQuery(String query) {

		List<Field> fields = new ArrayList<>();
		String normalizedQuery;
		String selectClause;
		List<String> fieldsName;

		if (query == null || query.isBlank()) {
			return fields;
		}

		normalizedQuery = normalizeQuery(removeSqlComments(query));

		selectClause = extractSelectClause(normalizedQuery);

		if (selectClause == null || selectClause.isBlank()) {
			return fields;
		}

		if (containsSelectWildcard(selectClause)) {
			throw new IllegalArgumentException("Query contains a wildcard '*' in the SELECT clause");
		}

		fieldsName = splitSelectFields(selectClause);

		for (String s : fieldsName) {

			String fieldName;

			s = utilities.removeDuplicatedEmptySpace(s.trim());

			fieldName = determineFieldNameFromSelectItem(s);

			fields.add(new Field(fieldName.trim()));
		}

		return fields;
	}

	private static String determineFieldNameFromSelectItem(String selectItem) {

		if (selectItem.toLowerCase().contains(" as ")) {
			String[] parts = selectItem.split("(?i)\\s+as\\s+");

			return cleanFieldName(parts[parts.length - 1]);
		}

		String[] parts = selectItem.split("\\s+");

		if (parts.length > 1) {
			return cleanFieldName(parts[parts.length - 1]);
		}

		return cleanFieldName(selectItem);
	}

	private static String cleanFieldName(String fieldName) {

		fieldName = fieldName.trim();

		if (fieldName.contains(".")) {
			String[] parts = fieldName.split("\\.");

			fieldName = parts[parts.length - 1];
		}

		return fieldName.replace("`", "").replace("\"", "").trim();
	}

	private static String extractSelectClause(String query) {
		int selectIndex = indexOfTopLevelKeyword(query, "select", 0);
		int selectStart;
		int fromIndex;

		if (selectIndex < 0) {
			return null;
		}

		selectStart = selectIndex + "select".length();

		fromIndex = indexOfTopLevelKeyword(query, "from", selectStart);

		if (fromIndex >= 0) {
			return query.substring(selectStart, fromIndex).trim();
		}

		return query.substring(selectStart).trim();
	}

	private static String removeSqlComments(String query) {
		StringBuilder result = new StringBuilder(query.length());
		boolean inSingleQuote = false;
		boolean inDoubleQuote = false;
		boolean inBacktick = false;

		for (int i = 0; i < query.length(); i++) {
			char current = query.charAt(i);
			char next = i + 1 < query.length() ? query.charAt(i + 1) : '\0';

			if (inSingleQuote || inDoubleQuote || inBacktick) {
				result.append(current);

				if (current == '\\' && i + 1 < query.length()) {
					result.append(next);
					i++;
					continue;
				}

				if ((inSingleQuote && current == '\'') || (inDoubleQuote && current == '"')
						|| (inBacktick && current == '`')) {

					if (next == current) {
						result.append(next);
						i++;
					} else {
						inSingleQuote = inSingleQuote && current != '\'';
						inDoubleQuote = inDoubleQuote && current != '"';
						inBacktick = inBacktick && current != '`';
					}
				}

				continue;
			}

			if (current == '\'') {
				inSingleQuote = true;
				result.append(current);
				continue;
			}

			if (current == '"') {
				inDoubleQuote = true;
				result.append(current);
				continue;
			}

			if (current == '`') {
				inBacktick = true;
				result.append(current);
				continue;
			}

			if (current == '-' && next == '-'
					&& (i + 2 >= query.length() || Character.isWhitespace(query.charAt(i + 2)))) {
				i = skipLineComment(query, i + 2);
				result.append(' ');
				continue;
			}

			if (current == '#') {
				i = skipLineComment(query, i + 1);
				result.append(' ');
				continue;
			}

			if (current == '/' && next == '*') {
				i += 2;

				while (i + 1 < query.length() && !(query.charAt(i) == '*' && query.charAt(i + 1) == '/')) {
					i++;
				}

				i = Math.min(i + 1, query.length() - 1);
				result.append(' ');
				continue;
			}

			result.append(current);
		}

		return result.toString();
	}

	private static int skipLineComment(String query, int start) {
		int index = start;

		while (index < query.length() && query.charAt(index) != '\n' && query.charAt(index) != '\r') {
			index++;
		}

		return index < query.length() ? index : query.length() - 1;
	}

	private static List<String> splitSelectFields(String selectClause) {

		List<String> result = new ArrayList<>();

		StringBuilder current = new StringBuilder();

		int parentheses = 0;

		for (char c : selectClause.toCharArray()) {

			if (c == '(') {
				parentheses++;
			} else if (c == ')') {
				parentheses--;
			}

			if (c == ',' && parentheses == 0) {
				result.add(current.toString());
				current.setLength(0);
				continue;
			}

			current.append(c);
		}

		if (current.length() > 0) {
			result.add(current.toString());
		}

		return result;
	}

	public static String tryToPutSchemaOnDatabaseObject(String tableName, Connection conn) throws DBException {

		try {
			String[] tableNameComposition = tableName.split("\\.");

			if (tableNameComposition != null && tableNameComposition.length > 1) {
				return tableName;
			}

			return DBUtilities.determineSchemaName(conn) + "." + tableName;
		} catch (SQLException e) {
			throw new DBException(e);
		}
	}

	public static boolean checkIfTableIsPresentInSqlExpretion(String sqlExpression) {
		String[] tableNameComposition = sqlExpression.split("\\.");

		return tableNameComposition != null && tableNameComposition.length > 1;
	}

	public static String tryToPutSchemaOnInsertScript_(String sql, Connection conn) throws DBException {
		String tableName = (sql.toLowerCase().split("insert into")[1]).split("\\(")[0];

		String[] tableNameComposition = tableName.split("\\.");
		String fullTableName;

		if (tableNameComposition != null && tableNameComposition.length > 1) {
			return sql;
		}

		fullTableName = tryToPutSchemaOnDatabaseObject(utilities.removeAllEmptySpace(tableName), conn);

		return sql.toLowerCase().replaceFirst(tableName, " " + fullTableName);
	}

	public static String addInsertIgnoreOnInsertScript(String sql, Connection conn) throws DBException {

		if (!DBUtilities.isMySQLDB(conn)) {
			return sql;
		}

		return sql.toLowerCase().replaceFirst("insert", "insert ignore");
	}

	public static String tryToPutSchemaOnUpdateScript(String sql, Connection conn) throws DBException {
		String tableName = (sql.toLowerCase().split("update ")[1]).split(" ")[0];

		String[] tableNameComposition = tableName.split("\\.");
		String fullTableName;

		if (tableNameComposition != null && tableNameComposition.length > 1) {
			return sql;
		}

		fullTableName = tryToPutSchemaOnDatabaseObject(utilities.removeAllEmptySpace(tableName), conn);

		return sql.toLowerCase().replaceFirst(tableName, " " + fullTableName);
	}

	public static String determineSchemaFromFullTableName(String fullTableName) {

		String[] tabDef = fullTableName.split("\\.");

		/*
		 * If the table definition already come with schema
		 */
		if (tabDef.length > 1) {
			return tabDef[0];
		}

		return null;
	}

	/**
	 * Extracts the first table name from the FROM clause of an SQL SELECT query.
	 *
	 * @param query the SQL query to be parsed
	 * @return the first table name in the FROM clause, or null if not found
	 */
	public static String extractFirstTableFromSelectQuery(String query) {
		String normalizedQuery = query.toLowerCase();

		Pattern fromPattern = Pattern.compile("from\\s+([^\\s,]+)", Pattern.CASE_INSENSITIVE);
		Matcher fromMatcher = fromPattern.matcher(normalizedQuery);

		if (fromMatcher.find()) {
			return fromMatcher.group(1);
		}

		return null;
	}

	public static String extractTableNameFromFullTableName(String fullTableName) {

		String[] tabDef = fullTableName.split("\\.");

		/*
		 * If the table definition already come with schema
		 */
		if (tabDef.length > 1) {
			return tabDef[1];
		} else {
			return fullTableName;
		}
	}

	public static List<String> extractFieldsInClauses(String condition) {
		List<String> fields = new ArrayList<>();

		// Regex pattern to match field names in IN, BETWEEN, and comparison clauses
		String patternString = "(?i)\\b([\\w\\.]+)\\s*(=|IN|<|>|BETWEEN|LIKE)";
		Pattern pattern = Pattern.compile(patternString);
		Matcher matcher = pattern.matcher(condition);

		// Find all matches and add the field names to the list
		while (matcher.find()) {
			fields.add(matcher.group(1));
		}

		return fields;
	}

	public static List<String> extractFieldsInClauses(String condition, String tableName) {
		List<String> fields = new ArrayList<>();

		// Regex pattern to match field names in WHERE, IN, BETWEEN, and comparison
		// clauses
		String patternString = "(?i)\\b([\\w\\.]+)\\s*(=|IN|<|>|BETWEEN|LIKE)";
		Pattern pattern = Pattern.compile(patternString);
		Matcher matcher = pattern.matcher(condition);

		// Find all matches and add the field names to the list
		while (matcher.find()) {
			String field = matcher.group(1);

			if (!field.contains(".")) {
				field = tableName + "." + field;
			}
			fields.add(field);
		}

		return fields;
	}

	public static String replaceFieldsInCondition(String condition, List<String> fields) {
		String updatedCondition = condition;

		// Regex pattern to match field names in WHERE, IN, BETWEEN, and comparison
		// clauses
		String patternString = "(?i)\\b([\\w\\.]+)\\s*(=|IN|<|>|BETWEEN|LIKE)";
		Pattern pattern = Pattern.compile(patternString);
		Matcher matcher = pattern.matcher(condition);

		// Replace each matched field with its fully qualified name
		int fieldIndex = 0;
		StringBuffer result = new StringBuffer();

		while (matcher.find()) {
			// Construct the replacement with the field and a space before the token
			String replacement = fields.get(fieldIndex) + " " + matcher.group(2);

			matcher.appendReplacement(result, replacement);
			fieldIndex++;
		}
		matcher.appendTail(result);

		updatedCondition = result.toString();
		return updatedCondition;
	}

	/**
	 * Add a table name in fields that does not explicitly indicate the table name.
	 * The table name will be added if the current table contains the field e.g.
	 * given the clause "col1 = 123 and tab2.col2 > 1000"<br>
	 * the result will be "tableName.col1 = 123 and tab2.col2 > 1000"
	 * 
	 * @param clauseContent the clause content: e.g. "col1 = 123 and tab2.col2 >
	 *                      1000";
	 * @param tableName     the table name which will be added
	 * @param tableFields   all the fields of table
	 * @return the modified clause which include the table name.
	 */
	public static String tryToPutTableNameInFieldsInASqlClause(String clauseContent, String tableName,
			List<Field> tableFields) {

		List<String> fields;
		List<String> fieldsWithTabName;

		if (!utilities.listHasElement(tableFields)) {
			throw new ForbiddenOperationException("The tableFields is empty!");
		}

		fields = SQLUtilities.extractFieldsInClauses(clauseContent);
		fieldsWithTabName = new ArrayList<>();

		for (String field : fields) {

			if (SQLUtilities.checkIfTableIsPresentInSqlExpretion(field)) {
				fieldsWithTabName.add(field);
			} else {

				if (tableFields.contains(Field.fastCreateField(field))) {
					fieldsWithTabName.add(tableName + "." + field);
				}
			}
		}

		return SQLUtilities.replaceFieldsInCondition(clauseContent, fieldsWithTabName);
	}

	public static List<String> findSubqueries(String query) {
		List<String> subqueries = new ArrayList<>();
		Stack<Integer> parenthesisStack = new Stack<>();
		StringBuilder currentSubquery = new StringBuilder();

		query = query.replaceAll("\\s+", " "); // Normalize whitespace

		for (int i = 0; i < query.length(); i++) {
			char c = query.charAt(i);

			if (c == '(') {
				parenthesisStack.push(i);

				if (parenthesisStack.size() == 1) {
					currentSubquery = new StringBuilder();
				}
			}

			if (!parenthesisStack.isEmpty()) {
				currentSubquery.append(c);
			}

			if (c == ')') {

				if (parenthesisStack.size() == 1) {
					String subquery = currentSubquery.toString();

					// Validate subquery starts with "select"
					if (subquery.trim().toLowerCase().startsWith("(select")
							|| subquery.trim().toLowerCase().startsWith("( select")) {
						subqueries.add(subquery);
					}
				}
				parenthesisStack.pop();
			}
		}

		return subqueries;
	}

	public static boolean startsWithSqlOperation(String str) {

		String trimmed;

		if (!utilities.stringHasValue(str)) {
			return false;
		}

		trimmed = str.trim().toLowerCase();

		// 🔹 remover parênteses iniciais (caso venha subquery ou wrapper)
		while (trimmed.startsWith("(")) {
			trimmed = trimmed.substring(1).trim();
		}

		return trimmed.startsWith("select") || trimmed.startsWith("insert") || trimmed.startsWith("update")
				|| trimmed.startsWith("delete") || trimmed.startsWith("drop") || trimmed.startsWith("create")
				|| trimmed.startsWith("alter") || trimmed.startsWith("truncate") || trimmed.startsWith("with"); // CTE
	}

	public static boolean startsWithSelectSqlOperation(String str) {

		String trimmed;

		if (!utilities.stringHasValue(str)) {
			return false;
		}

		trimmed = str.trim().toLowerCase();

		while (trimmed.startsWith("(")) {
			trimmed = trimmed.substring(1).trim();
		}

		return trimmed.startsWith("select");
	}

	public static <T extends Object> T tryToReplaceParamsInQuery(T query, EtlDatabaseObject paramSrc) {
		return tryToReplaceParamsInQuery(query, null, paramSrc);
	}

	public static <T extends Object> T tryToReplaceParamsInQuery(T query, EtlConfiguration paramSrc) {
		return tryToReplaceParamsInQuery(query, paramSrc, null);
	}

	@SuppressWarnings("unchecked")
	public static <T extends Object> T tryToReplaceParamsInQuery(T query, EtlConfiguration etlConfParamSrc,
			EtlDatabaseObject etlObjectParamSrc) {

		String strQuery;
		String paramRegex = "@(\\w+)";
		Pattern pattern;
		Matcher matcher;
		StringBuffer result;

		if (!(query instanceof String)) {
			return query;
		}

		strQuery = query.toString();

		if (!utilities.stringHasValue(strQuery)) {
			return (T) strQuery;
		}

		pattern = Pattern.compile(paramRegex);
		matcher = pattern.matcher(strQuery);
		result = new StringBuffer();

		while (matcher.find()) {
			String paramName = matcher.group(1);

			try {

				Object paramValue = null;

				if (etlObjectParamSrc != null) {
					paramValue = etlObjectParamSrc.getFieldValue(paramName);
				} else if (etlConfParamSrc != null) {
					paramValue = etlConfParamSrc.getParamValue(paramName);
				} else {
					throw new ForbiddenOperationException("You need to specify the source of param");
				}

				if (paramValue != null && !paramValue.toString().isEmpty()) {
					matcher.appendReplacement(result, paramValue.toString());
				} else {
					matcher.appendReplacement(result, "@" + paramName);
				}
			} catch (ForbiddenOperationException e) {
			}

		}
		matcher.appendTail(result);

		return (T) result.toString();
	}

	public static boolean isValidQueryColumnDefinition(String columnDef) {

		String regex;

		if (columnDef == null || columnDef.isBlank()) {
			return false;
		}

		columnDef = columnDef.trim();

		regex = "^[a-zA-Z_][a-zA-Z0-9_]*" + "(\\.[a-zA-Z_][a-zA-Z0-9_]*)?$";

		return columnDef.matches(regex);
	}

	public static boolean isTransformerExpression(EtlConfiguration etlConfiguration, String value)
			throws FieldAvaliableInMultipleDataSources, DBException {
		String transformer = value.contains("(") ? value.split("\\(")[0] : "";
		FieldsMapping map;
		FieldTransformerType type = null;

		transformer = transformer.trim().strip();

		if (!utilities.stringHasValue(transformer)) {
			return false;
		}

		map = FieldsMapping.fastCreate(FastEtlTransformingTarget.fastCreate(etlConfiguration, null, null), "tmp");

		map.setTransformer(transformer);

		try {
			type = FieldTransformerType.resolveType(map);
		} catch (Exception e) {
		}

		return type != null;
	}

	private static ReplacingInfo replaceFirstLiteralTokenWithQuestionMark(String query, String token,
			int questionMarksCount) {

		Pattern pattern;
		Matcher matcher;
		String replacement;

		if (query == null || token == null || questionMarksCount <= 0) {
			return ReplacingInfo.fastCreate(query, false);
		}

		pattern = Pattern.compile("(?<![a-zA-Z0-9_\\.])" + Pattern.quote(token) + "(?![a-zA-Z0-9_\\.])");

		matcher = pattern.matcher(query);

		if (!matcher.find()) {
			return ReplacingInfo.fastCreate(query, false);
		}

		replacement = String.join(", ", Collections.nCopies(questionMarksCount, "?"));

		return ReplacingInfo.fastCreate(matcher.replaceFirst(Matcher.quoteReplacement(replacement)), true);
	}

	public static String replaceFirstParameterOccurrence(String query, String paramName, int qtyQuestionMarks) {

		String replacement;
		String token;
		int idx;

		if (qtyQuestionMarks <= 0) {
			throw new IllegalArgumentException("qtyQuestionMarks must be greater than zero");
		}

		replacement = String.join(",", Collections.nCopies(qtyQuestionMarks, "?"));

		token = "@(" + paramName + ")";

		idx = query.indexOf(token);

		if (idx >= 0) {
			return query.substring(0, idx) + replacement + query.substring(idx + token.length());
		}

		token = "@" + paramName;

		idx = query.indexOf(token);

		if (idx >= 0) {
			return query.substring(0, idx) + replacement + query.substring(idx + token.length());
		}

		return query;
	}

	public static String replaceParameterWithValue(String query, String paramName, Object value) {

		String replacement = value.toString();

		String token = "@(" + paramName + ")";

		int idx = query.indexOf(token);

		if (idx >= 0) {
			return query.substring(0, idx) + replacement + query.substring(idx + token.length());
		}

		token = "@" + paramName;

		idx = query.indexOf(token);

		if (idx >= 0) {
			return query.substring(0, idx) + replacement + query.substring(idx + token.length());
		}

		return query;
	}

	public static Set<String> retrieveTableAliases(String query) {

		Set<String> aliases = new LinkedHashSet<>();
		Pattern pattern;
		Matcher matcher;

		if (query == null || query.isBlank()) {
			return aliases;
		}

		pattern = Pattern.compile("(?i)(?:from|join)\\s+" + // FROM ou JOIN
				"[a-zA-Z_][a-zA-Z0-9_\\.]*\\s+" + // nome da tabela
				"(?:as\\s+)?" + // AS opcional
				"([a-zA-Z_][a-zA-Z0-9_]*)" // alias
		);

		matcher = pattern.matcher(query);

		while (matcher.find()) {
			aliases.add(matcher.group(1));
		}

		return aliases;
	}

	public static PreparedQueryInfo prepareQueryReplacingDataSourceElementsWithParams(String originalQuery,
			List<String> knownTableAliases, List<EtlDatabaseObject> avaliableSrcObjects,
			EtlConfiguration relatedEtlConf, ConnectorRecordReader<?> reader, ConnectorRecordWriter<?> writer)
			throws FieldAvaliableInMultipleDataSources, DBException {

		String preparedQuery = normalizeQuery(originalQuery);

		List<FieldTransformingInfo> resolvedValues = new ArrayList<>();

		List<ResolvedQueryElement> resolvedElements = resolveTransformableQueryElements(preparedQuery,
				knownTableAliases, avaliableSrcObjects, relatedEtlConf, reader, writer);

		while (true) {
			ResolvedQueryElement nextElement = findFirstResolvedElement(preparedQuery, resolvedElements);
			ReplacingInfo replacingInfo;

			if (nextElement == null) {
				break;
			}

			replacingInfo = replaceFirstLiteralTokenWithQuestionMark(preparedQuery, nextElement.getToken(),
					determineQtyElementsWithinTheParamValue(nextElement.getValueInfo().getTransformedValue()));

			if (!replacingInfo.isReplaced()) {
				break;
			}

			preparedQuery = replacingInfo.getFinalQuery();
			resolvedValues.add(nextElement.getValueInfo());
		}
		return new PreparedQueryInfo(preparedQuery, originalQuery, relatedEtlConf, resolvedValues);
	}

	private static ResolvedQueryElement findFirstResolvedElement(String query,
			List<ResolvedQueryElement> resolvedElements) {

		List<String> tokens = new ArrayList<>();
		String firstToken;

		for (ResolvedQueryElement element : resolvedElements) {
			tokens.add(element.getToken());
		}

		firstToken = findFirstLiteralToken(query, tokens);

		for (ResolvedQueryElement element : resolvedElements) {

			if (Objects.equals(firstToken, element.getToken())) {
				return element;
			}
		}

		return null;
	}

	static String findFirstLiteralToken(String query, List<String> tokens) {

		String firstToken = null;
		int firstTokenIndex = Integer.MAX_VALUE;

		for (String token : tokens) {
			int tokenIndex = findFirstLiteralTokenIndex(query, token);

			if (tokenIndex >= 0 && tokenIndex < firstTokenIndex) {
				firstToken = token;
				firstTokenIndex = tokenIndex;
			}
		}

		return firstToken;
	}

	static int findFirstLiteralTokenIndex(String query, String token) {

		Pattern pattern;
		Matcher matcher;

		if (query == null || token == null) {
			return -1;
		}

		pattern = Pattern.compile("(?<![a-zA-Z0-9_\\.])" + Pattern.quote(token) + "(?![a-zA-Z0-9_\\.])");
		matcher = pattern.matcher(query);

		return matcher.find() ? matcher.start() : -1;
	}

	public static int determineQtyElementsWithinTheParamValue(Object paramValue) {
		String[] valueParts;

		if (paramValue == null || !(paramValue instanceof String)) {
			return 1;
		}

		valueParts = paramValue.toString().split("\\,");

		for (String p : valueParts) {

			if (!utilities.isNumeric(p)) {
				return 1;
			}
		}

		return valueParts.length;
	}

	public static String ensureDataSourceElementsReplaced(String query, List<String> knownTableAliases,
			List<EtlDatabaseObject> avaliableSrcObjects, EtlConfiguration relatedEtlConf, Connection conn)
			throws FieldAvaliableInMultipleDataSources, DBException {

		List<ResolvedQueryElement> resolvedElements;

		query = normalizeQuery(query);

		query = EtlFieldTransformer.tryToReplaceParametersOnSrcValue(relatedEtlConf, avaliableSrcObjects, query)
				.toString();

		resolvedElements = resolveTransformableQueryElements(query, knownTableAliases, avaliableSrcObjects,
				relatedEtlConf, JdbcConnectorRuntimeAdapters.reader(conn), JdbcConnectorRuntimeAdapters.writer(conn));

		for (ResolvedQueryElement element : resolvedElements) {
			// String replacement = toSqlLiteral(element.getValue());

			String replacement = element.getValue() != null ? element.getValue().toString() : "null";

			query = replaceFirstLiteralTokenWithValue(query, element.getToken(), replacement);
		}

		return query;
	}

	private static String replaceFirstLiteralTokenWithValue(String query, String token, String value) {

		Pattern pattern = Pattern.compile("(?<![a-zA-Z0-9_\\.])" + Pattern.quote(token) + "(?![a-zA-Z0-9_\\.])");

		Matcher matcher = pattern.matcher(query);

		if (matcher.find()) {
			return matcher.replaceFirst(Matcher.quoteReplacement(value));
		}

		return query;
	}

	@SuppressWarnings("unused")
	private static String toSqlLiteral(Object value) {

		String str;

		if (value == null) {
			return "null";
		}

		if (value instanceof Number || value instanceof Boolean) {
			return value.toString();
		}

		str = value.toString();

		str = str.replace("'", "''");

		return "'" + str + "'";
	}

	private static List<ResolvedQueryElement> resolveTransformableQueryElements(String query,
			List<String> knownTableAliases, List<EtlDatabaseObject> avaliableSrcObjects,
			EtlConfiguration relatedEtlConf, ConnectorRecordReader<?> reader, ConnectorRecordWriter<?> writer)
			throws FieldAvaliableInMultipleDataSources, DBException {

		List<ResolvedQueryElement> resolvedElements = new ArrayList<>();

		Set<ResolvedElementKey> alreadyResolvedElements = new HashSet<>();

		String[] arithmeticOperators = { ">=", "=", "<=", "!=", ">", "<", " and ", " limit ", " from ", " inner ",
				" join ", " where ", " in ", " not ", " not in " };

		Set<String> avaliableTableAliases = retrieveTableAliases(query);
		FastEtlTransformingTarget transformingTarget;
		String[] srcObjectConditionElements;
		String previousAdjustedElement = null;
		int topLevelSearchFromIndex = 0;

		if (utilities.listHasElement(knownTableAliases)) {
			avaliableTableAliases.addAll(knownTableAliases);
		}

		transformingTarget = FastEtlTransformingTarget.fastCreate(relatedEtlConf, avaliableSrcObjects, null);

		/*
		 * Parameters are resolved independently because they are explicitly identified
		 * by '@'.
		 */
		for (String param : extractQueryParameters(query)) {

			try {
				resolveParameter(null, param, resolvedElements, alreadyResolvedElements, avaliableSrcObjects,
						relatedEtlConf, reader, writer);

			} catch (NoFieldWithFieldsMapping | MissingMetadataException e) {

				continue;
			}
		}

		srcObjectConditionElements = utilities.splitByAnyAtTopLevel(query, arithmeticOperators);

		for (String element : srcObjectConditionElements) {

			int elementIndex;
			String equalityPreviousElement;

			if (element == null || element.isBlank()) {
				continue;
			}

			element = element.strip().trim();
			elementIndex = query.indexOf(element, topLevelSearchFromIndex);
			equalityPreviousElement = isImmediatelyPrecededByEquality(query, element, topLevelSearchFromIndex)
					? previousAdjustedElement
					: null;

			if (elementIndex >= 0) {
				topLevelSearchFromIndex = elementIndex + element.length();
			}

			if (isParam(element)) {
				previousAdjustedElement = element;
				continue;
			}

			try {

				FieldsMapping map = null;
				List<String> candidateElements;
				String previousCandidateElement;
				int candidateSearchFromIndex = 0;

				/*
				 * Transformer occurring directly at this level.
				 */
				if (isTransformerExpression(relatedEtlConf, element)) {

					String adjustedElement = element;

					map = generateTransformerMapping(transformingTarget, equalityPreviousElement, adjustedElement);

					if (map != null && (map.hasDataSourceName() || !map.useDefaultTransformer())) {

						addResolvedElement(equalityPreviousElement, adjustedElement, map, resolvedElements,
								alreadyResolvedElements, avaliableSrcObjects, reader, writer);
					}

					previousAdjustedElement = adjustedElement;

					continue;
				}

				candidateElements = extractCandidateQueryElementsRecursively(relatedEtlConf, element,
						arithmeticOperators);

				previousCandidateElement = equalityPreviousElement;

				for (String candidate : candidateElements) {

					String candidateAdjustedElement;
					int candidateIndex;
					String candidatePreviousElement;

					if (candidate == null || candidate.isBlank()) {
						continue;
					}

					candidateAdjustedElement = candidate.strip().trim();
					candidateIndex = element.indexOf(candidateAdjustedElement, candidateSearchFromIndex);
					candidatePreviousElement = isImmediatelyPrecededByEquality(element, candidateAdjustedElement,
							candidateSearchFromIndex) ? previousCandidateElement : null;

					if (candidateIndex >= 0) {
						candidateSearchFromIndex = candidateIndex + candidateAdjustedElement.length();
					}

					/*
					 * Very important:
					 *
					 * The current candidate becomes the context for the next candidate even when
					 * the current one is NOT transformable.
					 *
					 * Example:
					 *
					 * pa.person_id = encounter_src_ds.patient_id
					 *
					 * pa.person_id may be ignored as a transformation source, but it must still be
					 * preserved as context for encounter_src_ds.patient_id.
					 */
					try {

						if (isParam(candidateAdjustedElement)) {

							resolveParameter(candidatePreviousElement, candidateAdjustedElement, resolvedElements,
									alreadyResolvedElements, avaliableSrcObjects, relatedEtlConf, reader, writer);

							continue;
						}

						map = null;

						if (isTransformerExpression(relatedEtlConf, candidateAdjustedElement)) {

							map = generateTransformerMapping(transformingTarget, candidatePreviousElement,
									candidateAdjustedElement);

						} else if (!isValidQueryColumnDefinition(candidateAdjustedElement)) {

							continue;
						}

						try {

							if (map == null && checkIfFieldDefinitionIncludeQualifier(candidateAdjustedElement)) {

								String[] parts = candidateAdjustedElement.split("\\.");

								/*
								 * A field belonging to a table/alias from the SQL query itself is not
								 * transformed, but it remains important as contextual information for the next
								 * element.
								 */
								if (utilities.contains(avaliableTableAliases, parts[0])) {
									continue;
								}

								map = generateMapping(transformingTarget, candidatePreviousElement,
										candidateAdjustedElement);

								if (!map.hasTransformer()) {

									continue;
								}

							}

						} catch (InvalidDataSourceOnFieldDefifitionException e) {

							if (utilities.contains(avaliableTableAliases, e.getDataSourceName())) {

								continue;
							}

							throw e;
						}

						if (map == null || (!map.hasDataSourceName() && map.useDefaultTransformer())) {

							continue;
						}

						addResolvedElement(candidatePreviousElement, candidateAdjustedElement, map, resolvedElements,
								alreadyResolvedElements, avaliableSrcObjects, reader, writer);

					} catch (NoFieldWithFieldsMapping | MissingMetadataException e) {

						continue;

					} finally {

						/*
						 * Do not move this assignment to the successful resolution branch.
						 *
						 * Even an element that is ignored for transformation can provide the context of
						 * the next element.
						 */
						previousCandidateElement = candidateAdjustedElement;
					}
				}

				if (utilities.listHasElement(candidateElements)) {

					for (int i = candidateElements.size() - 1; i >= 0; i--) {

						String lastCandidate = candidateElements.get(i);

						if (lastCandidate != null && !lastCandidate.isBlank()) {

							previousAdjustedElement = lastCandidate.strip().trim();

							break;
						}
					}
				}

			} catch (NoFieldWithFieldsMapping | MissingMetadataException e) {

				/*
				 * The current top-level element must still be available as context for the
				 * following element.
				 */
				previousAdjustedElement = element;
			}
		}

		return resolvedElements;
	}

	/*
	 * Returns true only when the candidate itself is on the right-hand side of an
	 * equality. The candidate list deliberately does not contain operators, so
	 * using the previously visited candidate unconditionally can accidentally
	 * associate expressions separated by AND, WHERE, or another operator.
	 */
	static boolean isImmediatelyPrecededByEquality(String expression, String candidate) {
		return isImmediatelyPrecededByEquality(expression, candidate, 0);
	}

	static boolean isImmediatelyPrecededByEquality(String expression, String candidate, int fromIndex) {

		int candidateIndex;
		int operatorIndex;

		if (expression == null || candidate == null || candidate.isBlank()) {
			return false;
		}

		candidateIndex = expression.indexOf(candidate, Math.max(0, fromIndex));

		if (candidateIndex < 0) {
			return false;
		}

		operatorIndex = candidateIndex - 1;

		while (operatorIndex >= 0 && Character.isWhitespace(expression.charAt(operatorIndex))) {
			operatorIndex--;
		}

		if (operatorIndex >= 0 && expression.charAt(operatorIndex) == '=') {

			char precedingChar = operatorIndex > 0 ? expression.charAt(operatorIndex - 1) : '\0';

			return precedingChar != '>' && precedingChar != '<' && precedingChar != '!';
		}

		return false;
	}

	private static void addResolvedElement(String previousElement, String element, FieldsMapping map,
			List<ResolvedQueryElement> resolvedElements, Set<ResolvedElementKey> alreadyResolvedElements,
			List<EtlDatabaseObject> avaliableSrcObjects, ConnectorRecordReader<?> reader,
			ConnectorRecordWriter<?> writer) throws FieldAvaliableInMultipleDataSources, DBException {

		ResolvedElementKey key = new ResolvedElementKey(normalizeQueryElement(previousElement),
				normalizeQueryElement(element));
		FieldTransformingInfo valueInfo;

		if (!alreadyResolvedElements.add(key)) {
			return;
		}

		valueInfo = transformMapping(map, avaliableSrcObjects, reader, writer);

		resolvedElements.add(new ResolvedQueryElement(new ResolvedElementKey(previousElement, element), valueInfo));
	}

	private static String normalizeQueryElement(String element) {

		if (element == null) {
			return null;
		}

		return element.strip().trim();
	}

	private static void resolveParameter(String previousElement, String param,
			List<ResolvedQueryElement> resolvedElements, Set<ResolvedElementKey> alreadyResolvedElements,
			List<EtlDatabaseObject> avaliableSrcObjects, EtlConfiguration relatedEtlConf,
			ConnectorRecordReader<?> reader, ConnectorRecordWriter<?> writer)
			throws FieldAvaliableInMultipleDataSources, DBException {

		ResolvedElementKey key;
		FieldsMapping map;

		if (param == null || param.isBlank()) {
			return;
		}

		param = param.strip().trim();

		key = new ResolvedElementKey(normalizeQueryElement(previousElement), param);

		if (alreadyResolvedElements.contains(key)) {
			return;
		}

		map = FieldsMapping.fastCreate(param, relatedEtlConf.getParamsAsDataSource(), null);

		if (!map.hasDataSourceName() && map.useDefaultTransformer()) {

			return;
		}

		addResolvedElement(previousElement, param, map, resolvedElements, alreadyResolvedElements, avaliableSrcObjects,
				reader, writer);
	}

	private static List<String> extractQueryParameters(String query) {

		Set<String> parameters;
		Matcher matcher;

		if (query == null || query.isBlank()) {
			return Collections.emptyList();
		}

		/*
		 * LinkedHashSet:
		 *
		 * 1. evita parâmetros duplicados; 2. mantém a ordem em que aparecem na query.
		 */
		parameters = new LinkedHashSet<>();

		matcher = QUERY_PARAMETER_PATTERN.matcher(query);

		while (matcher.find()) {
			parameters.add(matcher.group());
		}

		return new ArrayList<>(parameters);
	}

	private static FieldTransformingInfo transformMapping(FieldsMapping map,
			List<EtlDatabaseObject> avaliableSrcObjects, ConnectorRecordReader<?> reader,
			ConnectorRecordWriter<?> writer) throws FieldAvaliableInMultipleDataSources, DBException {

		EtlDatabaseObject obj = utilities.listHasElement(avaliableSrcObjects) ? avaliableSrcObjects.get(0) : null;

		return map.getTransformerInstance().transform(null, obj, obj, avaliableSrcObjects, map, reader, writer);
	}

	private static boolean isParam(String element) {
		return element != null && element.startsWith("@");
	}

	private static FieldsMapping generateTransformerMapping(FastEtlTransformingTarget transformingTarget,
			String prevAdjustedElement, String adjustedElement) throws DBException {
		FieldsMapping map;

		String dstField = tryToGenerateDstFieldForFieldsMapping(prevAdjustedElement);

		if (dstField != null) {
			map = FieldsMapping.fastCreate(transformingTarget, dstField);
		} else {
			map = FieldsMapping.fastCreate(transformingTarget, "tmp_field");
		}
		map.resetAndLoadTransformer(map.getTransformationTargetObject(), adjustedElement);

		map.tryToLoadTransformer(map.getTransformationTargetObject());

		if (map.getTransformerInstance() instanceof FastSqlFieldTransformer) {
			map.getTransformerInstance().setOnNullTransformedValue(ActionOnEtlIssue.SET_TO_NULL);
		}

		return map;
	}

	private static FieldsMapping generateMapping(FastEtlTransformingTarget transformingTarget,
			String prevAdjustedElement, String adjustedElement) throws DBException {

		FieldsMapping map;

		String dstField = tryToGenerateDstFieldForFieldsMapping(prevAdjustedElement);

		if (dstField != null) {
			map = FieldsMapping.fastCreate(transformingTarget, adjustedElement, dstField);
		} else {
			map = FieldsMapping.fastCreate(transformingTarget, adjustedElement);
		}

		return map;
	}

	private static String tryToGenerateDstFieldForFieldsMapping(String token) {

		if (isValidQueryColumnDefinition(token)) {
			String[] srcFieldParts = token.toString().split("\\.");

			return srcFieldParts[srcFieldParts.length - 1];
		}

		return null;
	}

	private static List<String> extractCandidateQueryElementsRecursively(EtlConfiguration etlConfiguration,
			String element, String[] splitTokens) throws FieldAvaliableInMultipleDataSources, DBException {

		List<String> result = new ArrayList<>();

		extractCandidateQueryElementsRecursively(etlConfiguration, element, splitTokens, result);

		return result;
	}

	private static void extractCandidateQueryElementsRecursively(EtlConfiguration etlConfiguration, String element,
			String[] splitTokens, List<String> result) throws FieldAvaliableInMultipleDataSources, DBException {

		String normalized;
		String[] topLevelParts;
		List<String> parenthesizedContents;

		if (element == null || element.isBlank()) {
			return;
		}

		normalized = element.strip().trim();

		/*
		 * Se todo o elemento estiver envolvido por parênteses externos, remove apenas
		 * esse par externo e volta a processar.
		 */
		if (isWrappedByOuterParentheses(normalized)) {

			String inner = normalized.substring(1, normalized.length() - 1).strip().trim();

			extractCandidateQueryElementsRecursively(etlConfiguration, inner, splitTokens, result);

			return;
		}

		/*
		 * Divide apenas pelos tokens que aparecem no nível atual, ignorando os que
		 * estão dentro de parênteses ou strings.
		 */
		topLevelParts = utilities.splitByAnyAtTopLevel(normalized, splitTokens);

		if (topLevelParts.length > 1) {

			for (String part : topLevelParts) {
				extractCandidateQueryElementsRecursively(etlConfiguration, part, splitTokens, result);
			}

			return;
		}

		/*
		 * Se o elemento já é uma definição simples de coluna ou uma expressão de
		 * transformer, adiciona diretamente.
		 */
		if (isValidQueryColumnDefinition(normalized) || isTransformerExpression(etlConfiguration, normalized)) {

			result.add(normalized);
			return;
		}

		/*
		 * Caso seja uma expressão complexa, função ou subquery, procura os conteúdos
		 * internos dos parênteses.
		 */
		parenthesizedContents = extractTopLevelParenthesizedContents(normalized);

		if (!parenthesizedContents.isEmpty()) {

			for (String inner : parenthesizedContents) {
				extractCandidateQueryElementsRecursively(etlConfiguration, inner, splitTokens, result);
			}

			return;
		}

		/*
		 * Não adiciona expressões complexas como candidatos.
		 *
		 * Exemplos ignorados: select distinct e.encounter_type=53
		 * date(encounter_datetime)
		 */
	}

	private static boolean isWrappedByOuterParentheses(String value) {

		int level = 0;
		boolean inSingleQuote = false;
		boolean inDoubleQuote = false;

		if (value == null) {
			return false;
		}

		value = value.strip().trim();

		if (value.length() < 2 || value.charAt(0) != '(' || value.charAt(value.length() - 1) != ')') {
			return false;
		}

		for (int i = 0; i < value.length(); i++) {

			char c = value.charAt(i);

			if (c == '\'' && !inDoubleQuote && !isEscaped(value, i)) {
				inSingleQuote = !inSingleQuote;
				continue;
			}

			if (c == '"' && !inSingleQuote && !isEscaped(value, i)) {
				inDoubleQuote = !inDoubleQuote;
				continue;
			}

			if (inSingleQuote || inDoubleQuote) {
				continue;
			}

			if (c == '(') {
				level++;
			} else if (c == ')') {
				level--;

				if (level < 0) {
					return false;
				}
			}

			/*
			 * Os parênteses externos fecharam antes do fim. Logo não envolvem todo o
			 * elemento.
			 */
			if (level == 0 && i < value.length() - 1) {
				return false;
			}
		}

		return level == 0;
	}

	private static List<String> extractTopLevelParenthesizedContents(String text) {

		List<String> result = new ArrayList<>();
		boolean inSingleQuote = false;
		boolean inDoubleQuote = false;
		int level = 0;
		int start = -1;

		if (text == null || text.isBlank()) {
			return result;
		}

		for (int i = 0; i < text.length(); i++) {

			char c = text.charAt(i);

			if (c == '\'' && !inDoubleQuote) {
				inSingleQuote = !inSingleQuote;
				continue;
			}

			if (c == '"' && !inSingleQuote) {
				inDoubleQuote = !inDoubleQuote;
				continue;
			}

			if (inSingleQuote || inDoubleQuote) {
				continue;
			}

			if (c == '(') {

				if (level == 0) {
					start = i + 1;
				}

				level++;
				continue;
			}

			if (c == ')') {
				level--;

				if (level < 0) {
					throw new IllegalArgumentException("Unbalanced parentheses in expression: " + text);
				}

				if (level == 0 && start >= 0) {
					String inner = text.substring(start, i).strip().trim();

					if (!inner.isEmpty()) {
						result.add(inner);
					}

					start = -1;
				}
			}
		}

		if (level != 0) {
			throw new IllegalArgumentException("Unbalanced parentheses in expression: " + text);
		}

		return result;
	}

	private static class ReplacingInfo {
		String finalQuery;
		boolean replaced;

		public String getFinalQuery() {
			return this.finalQuery;
		}

		public boolean isReplaced() {
			return this.replaced;
		}

		@Override
		public String toString() {
			return "Replaced: " + this.replaced + "\nFinalQuery: " + this.finalQuery;
		}

		public static ReplacingInfo fastCreate(String finalQuery, boolean replaced) {
			ReplacingInfo r = new ReplacingInfo();

			r.finalQuery = finalQuery;
			r.replaced = replaced;

			return r;
		}

	}

	private static class ResolvedElementKey {

		private final String previousElement;
		private final String element;

		public ResolvedElementKey(String previousElement, String element) {

			this.previousElement = previousElement;
			this.element = element;
		}

		String getElement() {
			return this.element;
		}

		@Override
		public boolean equals(Object obj) {

			ResolvedElementKey other;

			if (this == obj) {
				return true;
			}

			if (obj == null || this.getClass() != obj.getClass()) {
				return false;
			}

			other = (ResolvedElementKey) obj;

			return Objects.equals(this.previousElement, other.previousElement)
					&& Objects.equals(this.element, other.element);
		}

		@Override
		public int hashCode() {
			return Objects.hash(this.previousElement, this.element);
		}
	}

	private static class ResolvedQueryElement {

		private final ResolvedElementKey key;
		private final FieldTransformingInfo valueInfo;

		private ResolvedQueryElement(ResolvedElementKey key, FieldTransformingInfo valueInfo) {
			this.valueInfo = valueInfo;
			this.key = key;
		}

		public FieldTransformingInfo getValueInfo() {
			return this.valueInfo;
		}

		public String getToken() {
			return this.key.getElement();
		}

		public Object getValue() {
			return this.valueInfo != null ? this.valueInfo.getTransformedValue() : null;
		}
	}
}
