package org.openmrs.module.epts.etl.conf.datasource;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Stack;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.openmrs.module.epts.etl.conf.AbstractEtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.GenericTableConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlAdditionalDataSource;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataSource;
import org.openmrs.module.epts.etl.conf.interfaces.TableAliasesGenerator;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.types.DbmsType;
import org.openmrs.module.epts.etl.engine.Engine;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord;
import org.openmrs.module.epts.etl.etl.processor.EtlProcessor;
import org.openmrs.module.epts.etl.etl.processor.transformer.FieldTransformingInfo;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.FieldAvaliableInMultipleDataSources;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.exceptions.MissingParameterException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.pojo.generic.DatabaseObjectDAO;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.db.SQLUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;

/**
 * Represents an prepared query ready to be executed. It alwas has a ready query
 * and its parameters
 */
public class PreparedQuery extends AbstractEtlDataConfiguration {

	public static CommonUtilities utilities = CommonUtilities.getInstance();

	private String query;

	private List<EtlDataSource> avaliableDataSources;

	private EtlConfiguration etlConfig;

	private List<QueryParameter> queryParams;

	private List<QueryParameter> queryParamOccurrences;

	private String mainQuery;

	private List<String> subqueries;

	private SqlFunctionInfo countFunctionInfo;

	private EtlDataSource dataSource;

	private String originalQuery;

	private boolean sqlFunctionLoaded;

	private DbmsType dbmsType;

	private boolean original;

	private boolean ensuredDynamicElementsLoaded;

	PreparedQuery() {
	}

	PreparedQuery(EtlDataSource dataSource, List<EtlDataSource> avaliableDataSources, EtlConfiguration configuration,
			boolean ignoreMissingParameters, DbmsType dbmsType) {
		this.dbmsType = dbmsType;
		this.setDataSource(dataSource);

		this.trace("Starting Query preparation... " + dataSource.getName());

		this.original = true;

		this.setQuery(dataSource.getQuery());
		this.setEtlConfig(configuration);
		this.setAvaliableDataSources(avaliableDataSources);
		this.tryToLoadSQLFunctionInfo();

		this.setQuery(this.ensureDynamicElementsLoadedAsParameteres(this.getQuery()));
		this.setQuery(this.autoDefineDataSourceParameters(this.getQuery()));

		this.queryParamOccurrences = this.extractAllParamOccurrencesOnQuery(this.getQuery());
		this.queryParams = this.removeDuplicatedQueryParameters(this.queryParamOccurrences);

		this.trace("Query Parameters Loaded!");
	}

	PreparedQuery(EtlAdditionalDataSource queryDs, EtlConfiguration config, boolean ignoreMissingParameters,
			DbmsType dbmsType) {
		this(queryDs, null, config, ignoreMissingParameters, dbmsType);
	}

	public String getQuery() {
		return this.query;
	}

	public void setQuery(String query) {
		this.originalQuery = query;
		this.query = utilities.removeDuplicatedEmptySpace(this.getOriginalQuery());
		this.query = utilities.removeSpacesBeforeAndAfterPeriod(this.getQuery());

		this.query = this.getQuery().replaceAll("\\s+", " ");

		this.trace("Discovering subqueries on quey");

		this.setSubqueries(SQLUtilities.findSubqueries(this.getQuery()));

		if (this.hasSubQueries()) {
			this.trace("Found Subqueries \n" + this.getSubqueries());
		} else {
			this.trace("No subquery found");
		}

		this.setMainQuery(this.getQuery());

		if (this.hasSubQueries()) {
			this.trace("Masking found Subqueries");

			for (String sQuery : this.getSubqueries()) {
				this.setMainQuery(utilities.maskToken(this.getMainQuery(), sQuery, '#'));
			}
			this.trace("Masking done");
		}
	}

	public List<EtlDataSource> getAvaliableDataSources() {
		return this.avaliableDataSources;
	}

	public void setAvaliableDataSources(List<EtlDataSource> avaliableDataSources) {
		this.avaliableDataSources = avaliableDataSources;
	}

	private EtlConfiguration getEtlConfig() {
		return this.etlConfig;
	}

	public void setEtlConfig(EtlConfiguration etlConfig) {
		this.etlConfig = etlConfig;
	}

	private List<QueryParameter> getQueryParams() {
		return this.queryParams;
	}

	private String getMainQuery() {
		return this.mainQuery;
	}

	private void setMainQuery(String mainQuery) {
		this.mainQuery = mainQuery;
	}

	private List<String> getSubqueries() {
		return this.subqueries;
	}

	private void setSubqueries(List<String> subqueries) {
		this.subqueries = subqueries;
	}

	public SqlFunctionInfo getCountFunctionInfo() {
		return this.countFunctionInfo;
	}

	private void setCountFunctionInfo(SqlFunctionInfo countFunctionInfo) {
		this.countFunctionInfo = countFunctionInfo;
	}

	public EtlDataSource getDataSource() {
		return this.dataSource;
	}

	public void setDataSource(EtlDataSource dataSource) {
		this.dataSource = dataSource;
	}

	public String getOriginalQuery() {
		return this.originalQuery;
	}

	public void setOriginalQuery(String originalQuery) {
		this.originalQuery = originalQuery;
	}

	public boolean isSqlFunctionLoaded() {
		return this.sqlFunctionLoaded;
	}

	public void setSqlFunctionLoaded(boolean sqlFunctionLoaded) {
		this.sqlFunctionLoaded = sqlFunctionLoaded;
	}

	public boolean isOriginal() {
		return this.original;
	}

	public boolean isEnsuredDynamicElementsLoaded() {
		return this.ensuredDynamicElementsLoaded;
	}

	@Override
	public List<String> getDynamicElements() {
		return this.getDataSource().getDynamicElements();
	}

	public boolean isCountQuery() {
		return this.getCountFunctionInfo() != null;
	}

	@Override
	public EtlConfiguration getRelatedEtlConf() {
		return this.getDataSource().getRelatedEtlConf();
	}

	@Override
	public EtlDataConfiguration getParentConf() {
		return this.getDataSource();
	}

	public boolean hasAvaliableDataSources() {
		return utilities.listHasElement(this.avaliableDataSources);
	}

	private boolean hasSubQueries() {
		return utilities.listHasElement(this.getSubqueries());
	}

	public PreparedQueryInfo generatePreparedQuery(EtlConfiguration relatedEtlConfiguration, EtlProcessor processor,
			EtlDatabaseObject srcObject, EtlDatabaseObject dstObject, List<EtlDatabaseObject> avaliableSrcObjects,
			Connection conn) throws FieldAvaliableInMultipleDataSources, DBException {

		if (relatedEtlConfiguration == null) {
			throw new ForbiddenOperationException(
					"Empty relatedEtlConfiguration was provided for PreparedQuery(" + this.query + ")");
		}

		return this.generatePreparedQuery(relatedEtlConfiguration, processor, srcObject, dstObject, avaliableSrcObjects,
				this.query, conn);
	}

	public PreparedQueryInfo generatePreparedQuery(EtlConfiguration relatedEtlConfiguration, String query,
			Connection conn) throws FieldAvaliableInMultipleDataSources, DBException {

		if (relatedEtlConfiguration == null) {
			throw new ForbiddenOperationException(
					"Empty relatedEtlConfiguration was provided for PreparedQuery(" + query + ")");
		}

		return this.generatePreparedQuery(relatedEtlConfiguration, null, null, null, null, conn);
	}

	public PreparedQueryInfo generatePreparedQuery(EtlConfiguration relatedEtlConfiguration, EtlProcessor processor,
			EtlDatabaseObject srcObject, EtlDatabaseObject dstObject, List<EtlDatabaseObject> avaliableSrcObjects,
			String query, Connection conn) throws FieldAvaliableInMultipleDataSources, DBException {

		List<FieldTransformingInfo> params;
		String pQuery;

		if (relatedEtlConfiguration == null) {
			throw new ForbiddenOperationException(
					"Empty relatedEtlConfiguration was provided for PreparedQuery(" + query + ")");
		}

		params = new ArrayList<>();

		pQuery = query;

		if (this.hasQueryParams()) {
			Map<String, FieldTransformingInfo> paramValues = this.resolveQueryParameterValues(processor, srcObject,
					dstObject, avaliableSrcObjects, conn);

			pQuery = this.applyQueryParameterValues(pQuery, paramValues, params);
		}

		return new PreparedQueryInfo(pQuery, query, relatedEtlConfiguration, params);
	}

	private Map<String, FieldTransformingInfo> resolveQueryParameterValues(EtlProcessor processor,
			EtlDatabaseObject srcObject, EtlDatabaseObject dstObject, List<EtlDatabaseObject> avaliableSrcObjects,
			Connection conn) throws FieldAvaliableInMultipleDataSources, DBException {

		Map<String, FieldTransformingInfo> paramValues = new HashMap<>();

		for (QueryParameter param : this.getQueryParams()) {
			paramValues.put(param.getName(),
					param.transformParam(processor, srcObject, dstObject, avaliableSrcObjects, conn));
		}

		return paramValues;
	}

	private String applyQueryParameterValues(String query, Map<String, FieldTransformingInfo> paramValues,
			List<FieldTransformingInfo> params) {

		Map<String, QueryParameter> paramsByToken = this.buildQueryParameterTokenMap();
		Map<String, java.util.Deque<QueryParameter>> occurrencesByToken = this.buildQueryParameterOccurrences();
		Matcher matcher;
		StringBuffer preparedQuery;

		if (paramsByToken.isEmpty()) {
			return query;
		}

		matcher = this.createAnyParameterPattern(paramsByToken.keySet()).matcher(query);
		preparedQuery = new StringBuffer();

		while (matcher.find()) {
			// Each occurrence keeps its own context (e.g. select field vs table name)
			java.util.Deque<QueryParameter> occurrences = occurrencesByToken.get(matcher.group());
			QueryParameter param = occurrences != null && !occurrences.isEmpty() ? occurrences.poll()
					: paramsByToken.get(matcher.group());
			FieldTransformingInfo paramTransformInfo = paramValues.get(param.getName());
			String replacement;

			if (param.getContextType().compareClause() || param.getContextType().selectField()
					|| param.getContextType().inClause()) {

				params.add(paramTransformInfo);

				replacement = this.buildQuestionMarkReplacement(
						SQLUtilities.determineQtyElementsWithinTheParamValue(paramTransformInfo.getTransformedValue()));

			} else if (param.getContextType().dbResource()) {

				if (paramTransformInfo == null) {
					throw new ForbiddenOperationException("The parameter '" + param.getName()
							+ "' has no value and is needed to generate prepared query.");
				}

				replacement = paramTransformInfo.getTransformedValue() != null
						? paramTransformInfo.getTransformedValue().toString()
						: "null";
			} else {
				replacement = matcher.group();
			}

			matcher.appendReplacement(preparedQuery, Matcher.quoteReplacement(replacement));
		}

		matcher.appendTail(preparedQuery);

		return preparedQuery.toString();
	}

	@Override
	public boolean hasDynamicElements() {
		return this.getDataSource().hasDynamicElements();
	}

	private void tryToLoadSQLFunctionInfo() {

		if (!this.isSqlFunctionLoaded()) {

			List<SqlFunctionInfo> avaliableFunction = SQLUtilities.extractSqlFunctionsInSelect(this.getMainQuery());

			if (utilities.listHasExactlyOneElement(this.getDataSource().getFields())
					&& utilities.listHasExactlyOneElement(avaliableFunction)) {

				if (avaliableFunction.get(0).isCountFunction()) {
					String mainTableName;

					SQLUtilities.extractSqlFunctionsInSelect(this.getMainQuery());

					utilities.throwForbiddenMethodException();

					this.setCountFunctionInfo(avaliableFunction.get(0));

					mainTableName = SQLUtilities.extractFirstTableFromSelectQuery(this.getMainQuery());

					if (mainTableName.startsWith("@")) {
						// mainTableName =
						// retrieveParamValue(utilities.removeFirsChar(mainTableName)).toString();
					}

					this.getCountFunctionInfo().setMainTable(new GenericTableConfiguration(mainTableName));

					new MaintableAliasGenerator(this, mainTableName)
							.generateAliasForTable(this.getCountFunctionInfo().getMainTable());
				}
			}

			this.setSqlFunctionLoaded(true);
		}
	}

	boolean hasQueryParams() {
		return utilities.listHasElement(this.getQueryParams());
	}

	Object getParamValueFromEtlConfig(String param) throws ForbiddenOperationException {
		Object paramValue;

		if (this.getEtlConfig() == null) {
			throw new ForbiddenOperationException("The configuration object is not defined");
		}

		paramValue = this.getEtlConfig().getParamValue(param);

		if (paramValue == null) {
			throw new MissingParameterException(param);
		}

		return paramValue;
	}

	/**
	 * Extract every parameter occurrence, in query order, keeping the context of
	 * each one. This assume that the
	 * parameter will start with @
	 * 
	 * @param sqlQuery the query to extract from
	 * @return the list of extracted parameters name
	 */
	private List<QueryParameter> extractAllParamOccurrencesOnQuery(String sqlQuery) {

		List<QueryParameter> parameters;
		List<String> avaliableSubQueries;

		this.trace("Extracting query parameters:\n-----------------\n" + sqlQuery + "\n---------------------");

		parameters = new ArrayList<>();

		avaliableSubQueries = SQLUtilities.tryToSplitQueryByUnions(sqlQuery);

		for (String subQuery : avaliableSubQueries) {
			List<QueryParameter> parametersInSubQuery = this.extractQueryParametersInSubQuery(subQuery);

			if (utilities.listHasElement(parametersInSubQuery)) {
				parameters.addAll(parametersInSubQuery);
			}
		}

		return parameters;
	}

	private List<QueryParameter> removeDuplicatedQueryParameters(List<QueryParameter> parameters) {
		List<QueryParameter> uniqueParameters = new ArrayList<>();

		if (!utilities.listHasElement(parameters)) {
			return uniqueParameters;
		}

		for (QueryParameter parameter : parameters) {

			if (!this.containsQueryParameter(uniqueParameters, parameter.getName())) {
				uniqueParameters.add(parameter);
			}
		}

		return uniqueParameters;
	}

	private boolean containsQueryParameter(List<QueryParameter> parameters, String name) {

		if (!utilities.listHasElement(parameters)) {
			return false;
		}

		for (QueryParameter parameter : parameters) {

			if (parameter.getName().equals(name)) {
				return true;
			}
		}

		return false;
	}

	private String buildQuestionMarkReplacement(int qtyQuestionMarks) {

		if (qtyQuestionMarks <= 0) {
			throw new IllegalArgumentException("qtyQuestionMarks must be greater than zero");
		}

		return String.join(",", java.util.Collections.nCopies(qtyQuestionMarks, "?"));
	}

	private Map<String, QueryParameter> buildQueryParameterTokenMap() {
		Map<String, QueryParameter> paramsByToken = new HashMap<>();

		for (QueryParameter param : this.getQueryParams()) {

			for (String token : this.buildParameterTokens(param.getName())) {
				paramsByToken.put(token, param);
			}
		}

		return paramsByToken;
	}

	private Map<String, java.util.Deque<QueryParameter>> buildQueryParameterOccurrences() {
		Map<String, java.util.Deque<QueryParameter>> occurrences = new HashMap<>();

		List<QueryParameter> allParams = this.queryParamOccurrences != null ? this.queryParamOccurrences
				: this.getQueryParams();

		for (QueryParameter param : allParams) {

			for (String token : this.buildParameterTokens(param.getName())) {
				occurrences.computeIfAbsent(token, k -> new java.util.ArrayDeque<>()).add(param);
			}
		}

		return occurrences;
	}

	private List<String> buildParameterTokens(String paramName) {
		List<String> tokens = new ArrayList<>();

		tokens.add("@" + paramName);

		if (!paramName.startsWith("(") || !paramName.endsWith(")")) {
			tokens.add("@(" + paramName + ")");
		}

		return tokens;
	}

	private Pattern createAnyParameterPattern(Set<String> tokens) {
		List<String> orderedTokens = new ArrayList<>(tokens);
		StringBuilder regex;

		java.util.Collections.sort(orderedTokens, (a, b) -> Integer.compare(b.length(), a.length()));

		regex = new StringBuilder();

		for (String token : orderedTokens) {

			if (regex.length() > 0) {
				regex.append("|");
			}

			regex.append(Pattern.quote(token));
		}

		return Pattern.compile("(?:" + regex + ")(?![a-zA-Z0-9_\\.])");
	}

	private String ensureDynamicElementsLoadedAsParameteres(String query) {

		if (this.hasDynamicElements()) {

			for (String element : this.getDataSource().getDynamicElements()) {
				query = query.replaceAll(element, "@(" + element + ")");
			}
		}

		return query;
	}

	private String autoDefineDataSourceParameters(String query) {

		Map<String, Set<String>> dataSourceFields;
		Pattern pattern;
		Matcher matcher;
		StringBuffer sb;

		if (query == null || query.isBlank()) {
			return query;
		}

		if (!this.hasAvaliableDataSources()) {
			return query;
		}

		dataSourceFields = this.buildDataSourceFieldsMap();

		pattern = Pattern.compile("\\b([a-zA-Z_][a-zA-Z0-9_]*)\\.([a-zA-Z_][a-zA-Z0-9_]*)\\b");

		matcher = pattern.matcher(query);

		sb = new StringBuffer();

		while (matcher.find()) {

			String dataSourceName = matcher.group(1);
			String fieldName = matcher.group(2);
			String fullToken = matcher.group(0);

			if (this.hasDynamicElements() && this.isDynamicToken(fullToken)) {

			} else {
				Set<String> fields = dataSourceFields.get(dataSourceName);

				if (fields != null && fields.contains(fieldName)) {
					matcher.appendReplacement(sb, Matcher.quoteReplacement("@(" + fullToken + ")"));
				} else {
					matcher.appendReplacement(sb, Matcher.quoteReplacement(fullToken));
				}
			}
		}

		matcher.appendTail(sb);

		return sb.toString();
	}

	private boolean isDynamicToken(String fullToken) {

		if (this.hasDynamicElements()) {
			return this.getDynamicElements().contains(fullToken);
		}

		return false;
	}

	private Map<String, Set<String>> buildDataSourceFieldsMap() {

		Map<String, Set<String>> result = new HashMap<>();

		for (EtlDataSource ds : this.getAvaliableDataSources()) {

			Set<String> fieldNames;

			if (ds == null || ds.getAlias() == null || ds.getFields() == null) {
				continue;
			}

			fieldNames = new HashSet<>();

			for (Field field : ds.getFields()) {

				if (field == null || field.getName() == null) {
					continue;
				}

				fieldNames.add(field.getName());
			}

			result.put(ds.getAlias(), fieldNames);
		}

		return result;
	}

	private List<QueryParameter> extractQueryParametersInSubQuery(String subQuery) {

		List<QueryParameter> parameters = new ArrayList<>();

		Pattern pattern = Pattern.compile("@\\s*(\\w+)|@\\s*\\(");
		Matcher matcher = pattern.matcher(subQuery);

		int minAllowedParamStart = 0;

		while (matcher.find()) {

			int paramStart = matcher.start();
			String paramName;
			int paramEnd;
			QueryParameter params;
			String containgSubquery;

			if (paramStart < minAllowedParamStart) {
				continue;
			}

			// 🔥 CASO 1: parâmetro composto @(....)
			if (matcher.group().contains("(")) {

				int openParenIndex = subQuery.indexOf("(", matcher.start());

				String fullParam = this.extractCompositeParameter(subQuery, openParenIndex);

				paramName = fullParam; // mantém expressão inteira
				paramEnd = openParenIndex + fullParam.length();

				this.trace("Found COMPOSITE parameter: " + paramName);

			}
			// 🔥 CASO 2: parâmetro simples
			else {

				paramName = matcher.group(1);
				paramEnd = matcher.end();

				this.trace("Found parameter: " + paramName);
			}

			params = new QueryParameter(this, paramName);

			this.trace("Trying to extract subquery from starting position " + paramStart
					+ "\nOn Query\n--------------\n" + subQuery);

			containgSubquery = tryToExtractParameterContaingSubQuery(subQuery, paramStart, this.dbmsType);

			if (utilities.stringHasValue(containgSubquery)) {

				int paramStartInSubQuery;
				int subQueryStart;
				List<QueryParameter> subqueryParams;

				this.trace("Found subquery within the parameter " + params.getName());

				paramStartInSubQuery = this.determineFirstParameterPositionInQuery(containgSubquery);

				subQueryStart = paramStart - paramStartInSubQuery;

				minAllowedParamStart = subQueryStart + containgSubquery.length();

				subqueryParams = this.extractAllParamOccurrencesOnQuery(containgSubquery);

				if (utilities.listHasElement(subqueryParams)) {
					parameters.addAll(subqueryParams);
				}

			} else {

				this.trace("No subquery found within the parameter on the current query");

				minAllowedParamStart = paramStart;

				params.determineParameterContext(subQuery, paramStart, paramEnd, this.dbmsType);

				this.trace("Context for " + paramName + " is " + params.getContextType());

				parameters.add(params);
			}
		}

		return parameters;
	}

	private String extractCompositeParameter(String query, int startIndex) {

		int open = 0;
		int i = startIndex;

		for (; i < query.length(); i++) {
			char c = query.charAt(i);

			if (c == '(') {
				open++;
			} else if (c == ')') {
				open--;
			}

			if (open == 0) {
				return query.substring(startIndex, i + 1);
			}
		}

		throw new EtlExceptionImpl("Unclosed composite parameter starting at position " + startIndex);
	}

	private int determineFirstParameterPositionInQuery(String sqlQuery) {

		Pattern pattern = Pattern.compile("@\\s*(\\w+)|@\\s*\\(");
		Matcher matcher = pattern.matcher(sqlQuery);

		if (matcher.find()) {
			return matcher.start();
		}

		throw new ForbiddenOperationException("The query does not contain parameters");
	}

	public IntervalExtremeRecord detemineLimits(Engine<? extends EtlDatabaseObject> engine, Connection conn)
			throws DBException {

		if (!this.isCountQuery()) {
			throw new ForbiddenOperationException("The query does not use count function!");
		}

		return this.getCountFunctionInfo().detemineLimits(engine, conn);
	}

	@SuppressWarnings("unchecked")
	public List<EtlDatabaseObject> query(EtlConfiguration relatedEtlConfiguration, EtlProcessor processor,
			EtlDatabaseObject srcObject, EtlDatabaseObject dstObject, List<EtlDatabaseObject> srcObjects,
			Connection conn) throws DBException {

		PreparedQueryInfo pq;
		Object[] params;

		if (this.isCountQuery()) {
			IntervalExtremeRecord limits = this.detemineLimits(processor.getEngine(), conn);

			PreparedCountQuerySearchParams searchParams = new PreparedCountQuerySearchParams(this, limits);

			long count = searchParams.countAllRecords(limits.getMinRecordId(), limits.getMaxRecordId(), conn);

			EtlDatabaseObject obj = this.getDataSource().newInstance();

			obj.setRelatedConfiguration(this.getDataSource());

			obj.setFieldValue(this.getCountFunctionInfo().getAliasName(), count);

			return utilities.parseToList(obj);
		}

		pq = this.generatePreparedQuery(relatedEtlConfiguration, processor, srcObject, dstObject, srcObjects,
				this.getQuery(), conn);

		params = pq.extractParametersValueToArray();

		if (this.getDataSource().getEtlRecordClass() == null) {

			if (conn instanceof OpenConnection) {
				this.getDataSource().generateEtlRecordClass(this.dataSource.requireEtlSide());
			}
		}

		if (this.getDataSource().getEtlRecordClass() == null) {
			throw new EtlConfException("No syncRecordClass was defined for PreparedQuery [" + this + "]");
		}

		return (List<EtlDatabaseObject>) DatabaseObjectDAO.search(this.getDataSource().getLoadHealper(),
				this.getDataSource().getEtlRecordClass(), pq.getPreparedQuery(), params, conn);
	}

	@Override
	public String toString() {
		return this.mainQuery;
	}

	@Override
	public void tryToReplacePlaceholders(EtlDatabaseObject schemaInfoSrc) {
	}

	public static PreparedQuery prepare(EtlDataSource queryDs, List<EtlDataSource> avaliableDataSource,
			EtlConfiguration configuration, DbmsType dbmsType) {

		return new PreparedQuery(queryDs, avaliableDataSource, configuration, false, dbmsType);
	}

	public static PreparedQuery prepare(EtlDataSource queryDs, EtlConfiguration etlConfig,
			List<EtlDataSource> avaliableDataSource, boolean ignoreMissingParameters, DbmsType dbmsType)
			throws ForbiddenOperationException {

		return new PreparedQuery(queryDs, avaliableDataSource, etlConfig, ignoreMissingParameters, dbmsType);
	}

	private static String tryToExtractParameterContaingSubQuery(String sqlQuery, int paramStart, DbmsType dbmsType) {
		String subQuery = "";

		Stack<Integer> parenthesisStack = new Stack<>();

		boolean foundPossibleSubQueryStarting = false;
		boolean foundPossibleSubQueryFinishing = false;

		for (int i = paramStart; i > 0; i--) {
			char currChar = sqlQuery.charAt(i);

			if (currChar == '(') {
				// Found the possible starting sub query

				if (parenthesisStack.size() == 0) {
					foundPossibleSubQueryStarting = true;
					break;
				} else {
					parenthesisStack.pop();
					subQuery = ("" + currChar) + subQuery;
				}
			} else if (currChar == ')') {
				parenthesisStack.push(i);

				subQuery = ("" + currChar) + subQuery;
			} else {
				subQuery = ("" + currChar) + subQuery;
			}
		}

		if (foundPossibleSubQueryStarting) {

			for (int i = paramStart + 1; i < sqlQuery.length(); i++) {
				char currChar = sqlQuery.charAt(i);

				if (currChar == ')') {

					if (parenthesisStack.size() == 0) {
						foundPossibleSubQueryFinishing = true;
						break;
					} else {
						parenthesisStack.pop();
						subQuery = subQuery + ("" + currChar);
					}
				} else if (currChar == '(') {
					parenthesisStack.push(i);

					subQuery = subQuery + ("" + currChar);

				} else {
					subQuery = subQuery + currChar;
				}
			}

			if (foundPossibleSubQueryFinishing) {

				if (SQLUtilities.isValidSelectSqlQuery(subQuery, dbmsType)) {
					return subQuery;
				}
			}
		}

		return null;

	}

	public static String replaceSqlParametersWithQuestionMarks(String sqlQuery) {

		StringBuilder result;
		int i = 0;
		int length;

		if (sqlQuery == null || sqlQuery.isBlank()) {
			return sqlQuery;
		}

		result = new StringBuilder();

		length = sqlQuery.length();

		while (i < length) {

			char c = sqlQuery.charAt(i);

			// 🔹 detectar início de parâmetro
			if (c == '@') {

				// int start = i;

				i++; // skip '@'

				// 🔥 ignorar espaços
				while (i < length && Character.isWhitespace(sqlQuery.charAt(i))) {
					i++;
				}

				// 🔥 CASO 1: parâmetro composto @(....)
				if (i < length && sqlQuery.charAt(i) == '(') {

					int open = 0;

					do {
						char ch = sqlQuery.charAt(i);

						if (ch == '(') {
							open++;
						} else if (ch == ')') {
							open--;
						}

						i++;

					} while (i < length && open > 0);

					// substituir tudo por ?
					result.append("?");

				}
				// 🔥 CASO 2: parâmetro simples
				else {

					while (i < length && (Character.isLetterOrDigit(sqlQuery.charAt(i)) || sqlQuery.charAt(i) == '_')) {
						i++;
					}

					result.append("?");
				}

			} else {
				result.append(c);
				i++;
			}
		}

		return result.toString();
	}

}

class MaintableAliasGenerator implements TableAliasesGenerator {

	PreparedQuery pq;

	String mainTableName;

	public MaintableAliasGenerator(PreparedQuery pq, String mainTableName) {
		this.pq = pq;
		this.mainTableName = mainTableName;
	}

	@Override
	public void generateAliasForTable(TableConfiguration tabConfig) {
		String alias = SQLUtilities.extractFirstTableAliasOnSqlQuery(this.pq.getQuery());

		if (alias != null) {
			tabConfig.setTableAlias(alias);
		} else {
			tabConfig.setTableAlias(this.mainTableName);
		}
	}
}
