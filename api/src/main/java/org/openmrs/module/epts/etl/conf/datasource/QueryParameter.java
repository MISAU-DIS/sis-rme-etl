package org.openmrs.module.epts.etl.conf.datasource;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.FastEtlTransformingTarget;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.conf.types.DbmsType;
import org.openmrs.module.epts.etl.conf.types.ParameterContextType;
import org.openmrs.module.epts.etl.conf.types.ParameterValueType;
import org.openmrs.module.epts.etl.controller.conf.tablemapping.FieldsMapping;
import org.openmrs.module.epts.etl.etl.processor.EtlProcessor;
import org.openmrs.module.epts.etl.etl.processor.transformer.FieldTransformingInfo;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.FieldAvaliableInMultipleDataSources;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * Describe a query parameter in a {@link QueryDataSourceConfig}
 */
public class QueryParameter extends Field {

	private static final long serialVersionUID = 6278318760048730611L;

	private ParameterValueType valueType;

	private ParameterContextType contextType;

	private PreparedQuery parent;

	public QueryParameter() {
		this.contextType = ParameterContextType.ANKOWN;
	}

	public QueryParameter(PreparedQuery parent, String name) {
		super(name);

		this.parent = parent;
	}

	public ParameterValueType getValueType() {
		return this.valueType;
	}

	public void setValueType(ParameterValueType valueType) {
		this.valueType = valueType;
	}

	public ParameterContextType getContextType() {
		return this.contextType;
	}

	public void setContextType(ParameterContextType contextType) {
		this.contextType = contextType;
	}

	@Override
	public EtlDataConfiguration getParentConf() {
		return this.parent;
	}

	@Override
	public EtlConfiguration getRelatedEtlConf() {
		return this.parent.getRelatedEtlConf();
	}

	public boolean isComposite() {
		return this.getName().startsWith("(") && this.getName().endsWith(")");
	}

	public String getAjustedName() {
		return this.getName().replace("(", "").replace(")", "");
	}

	@Override
	@JsonIgnore
	public String toString() {
		String toString = "[Name: " + super.getName();

		if (super.hasValue()) {
			toString += ", Value " + super.getValue();
		}

		toString += ", Context: " + this.getContextType() + "]";

		return toString;
	}

	@Override
	public void copyFrom(Field f) {
		super.copyFrom(f);

		if (f instanceof QueryParameter) {
			QueryParameter other = (QueryParameter) f;

			this.valueType = other.valueType;

			this.contextType = other.contextType;
		}
	}

	public void determineParameterContext(String sqlQuery, int paramStart, int paramEnd, DbmsType dbmsType) {
		String beforeParam = sqlQuery.substring(0, paramStart).toLowerCase();
		String afterParam = sqlQuery.substring(paramEnd).toLowerCase();

		// Pattern to check if the comparison token exists before the parameter
		Pattern beforeComparisonTokenPattern = Pattern.compile(".*\\s*(=|>|<|>=|<=|!=|<>|like|between|and)\\s*$",
				Pattern.CASE_INSENSITIVE);
		Matcher beforeCompareClauseMatcher = beforeComparisonTokenPattern.matcher(beforeParam);

		// Pattern to check if the comparison token exists after the parameter
		Pattern afterComparisonTokenPattern = Pattern.compile("^\\s*(=|>|<|>=|<=|!=|<>|like|between|and)\\s*",
				Pattern.CASE_INSENSITIVE);
		Matcher afterCompareClauseMatcher = afterComparisonTokenPattern.matcher(afterParam);

		Pattern inClauseBeforePattenern = Pattern.compile(".*\\bin\\s*\\(\\s*$", Pattern.DOTALL);
		Matcher inClauseBeforeMatcher = inClauseBeforePattenern.matcher(beforeParam.toLowerCase());

		Pattern inClauseAfterPattenern = Pattern.compile("(?s)^\\s*\\)\\s*(and|or|$)", Pattern.DOTALL);
		Matcher inClauseAfterMatcher = inClauseAfterPattenern.matcher(afterParam.toLowerCase());

		ParameterContextType type = null;

		if (beforeParam.endsWith(".")) {
			// A qualified name such as alias.@field or schema.@table
			type = ParameterContextType.DB_RESOURCE;
		} else if (beforeCompareClauseMatcher.find() || afterCompareClauseMatcher.find()) {
			type = ParameterContextType.COMPARE_CLAUSE;
		} else if (this.isSelectStarting(beforeParam) && !beforeParam.contains(" from ")
				&& (afterParam.contains(" from ") || !dbmsType.isOracle())) {
			type = ParameterContextType.SELECT_FIELD;
		} else if (inClauseBeforeMatcher.matches() || inClauseAfterMatcher.matches()) {
			type = ParameterContextType.IN_CLAUSE;
		} else if (beforeParam.contains(" from ") || beforeParam.contains(" join ")
				|| beforeParam.contains(" exists ")) {
			type = ParameterContextType.DB_RESOURCE;
		} else {
			type = ParameterContextType.DB_RESOURCE;
		}

		this.setContextType(type);
	}

	boolean isSelectStarting(String query) {

		String selectRegex = "(?i)\\s*select\\s+.+?\\s*";

		if (query.toLowerCase().startsWith("select")) {
			return true;
		}

		return query.toLowerCase().matches(selectRegex);
	}

	public FieldTransformingInfo transformParam(EtlProcessor processor, EtlDatabaseObject srcObject,
			EtlDatabaseObject dstObject, List<EtlDatabaseObject> avaliableSrcObjects, Connection conn)
			throws FieldAvaliableInMultipleDataSources, DBException {

		EtlDatabaseObject fakeSrcObject = srcObject != null ? srcObject
				: (avaliableSrcObjects != null ? avaliableSrcObjects.get(0) : null);

		FieldsMapping map;

		FastEtlTransformingTarget target = FastEtlTransformingTarget.fastCreate(this.getRelatedEtlConf(),
				avaliableSrcObjects, conn);

		target.setRelatedEtlConfig(this.getRelatedEtlConf());

		if (this.isComposite()) {
			map = FieldsMapping.fastCreate(target, this.getAjustedName(), conn);

			if (!map.hasDataSourceName()) {
				throw new EtlExceptionImpl("The field " + this.getAjustedName()
						+ " cannot be transformed as it does not occure in any datasource");
			}

			map.tryToLoadTransformer(target);

		} else {
			map = FieldsMapping.fastCreate(target, "@" + this.getName(), this.getName(), conn);
		}

		map.setNullValueBehavior(ActionOnEtlIssue.SET_TO_NULL);

		return map.getTransformerInstance().transform(null, fakeSrcObject, fakeSrcObject, avaliableSrcObjects, map,
				org.openmrs.module.epts.etl.connector.jdbc.JdbcConnectorRuntimeAdapters.reader(conn),
				org.openmrs.module.epts.etl.connector.jdbc.JdbcConnectorRuntimeAdapters.writer(conn));

	}

	public static QueryParameter fastCreateWithValue(PreparedQuery parent, String paramName, Object paramValue) {
		QueryParameter q = new QueryParameter(parent, paramName);

		q.setValue(paramValue);

		return q;
	}

	public static int getPosOnArrayParameter(String paramName) throws ForbiddenOperationException {
		validateParam(paramName);

		if (isArrayParameter(paramName)) {
			String strValue = (paramName.split("[")[1]).split("\\]")[0];

			return Integer.parseInt(strValue);
		} else {
			throw new ForbiddenOperationException("The param " + paramName + " is not an array!");
		}

	}

	public static boolean isArrayParameter(String paramName) {
		validateParam(paramName);

		return paramName.split("\\[").length > 1;

	}

	public static void validateParam(String paramName) throws ForbiddenOperationException {
		String[] paramElements = paramName.split("\\.");

		if (paramElements.length > 1) {

			for (String element : paramElements) {
				String[] arrayParamElements = element.split("\\[");

				if (arrayParamElements.length > 1) {
					String[] arrayParamsLeft = (arrayParamElements[1]).split("]");

					if (arrayParamsLeft.length == 1) {

						if (!utilities.isNumeric(arrayParamsLeft[0])) {
							throw new ForbiddenOperationException(
									"The argument on param '" + paramName + "' must be numeric!");
						}
					} else {
						throw new ForbiddenOperationException(
								"The argument on param '" + paramName + "' must be numeric!");
					}
				}

			}
		}

	}

	public static List<QueryParameter> cloneAll(List<QueryParameter> configParams) {
		List<QueryParameter> allCloned;

		if (configParams == null) {
			return null;
		}

		allCloned = new ArrayList<>(configParams.size());

		for (QueryParameter configuredParam : configParams) {
			QueryParameter cloned = new QueryParameter();

			cloned.copyFrom(configuredParam);

			allCloned.add(cloned);
		}

		return allCloned;
	}

}
