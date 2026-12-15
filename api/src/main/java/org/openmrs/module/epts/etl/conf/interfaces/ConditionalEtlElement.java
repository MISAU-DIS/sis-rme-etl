package org.openmrs.module.epts.etl.conf.interfaces;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.openmrs.module.epts.etl.conf.EtlConfCheckEvaluator;
import org.openmrs.module.epts.etl.conf.EtlConfCheckExpression;
import org.openmrs.module.epts.etl.conf.types.EtlConfCheckType;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordWriter;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.EtlTransformationException;
import org.openmrs.module.epts.etl.exceptions.FieldAvaliableInMultipleDataSources;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.exceptions.InvalidDataSourceOnFieldDefifitionException;
import org.openmrs.module.epts.etl.exceptions.MissingEtlConfException;
import org.openmrs.module.epts.etl.exceptions.MissingParameterOnEtlTransformationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

public interface ConditionalEtlElement extends EtlDataConfiguration {

	String getCondition();

	default Boolean hasCondition() {
		return utilities.stringHasValue(this.getCondition());
	}

	default Boolean shouldBeProcessed(EtlDatabaseObject srcObject, Set<EtlDatabaseObject> avaliableSrcObjects,
			ConnectorRecordReader<?> reader, ConnectorRecordWriter<?> writer) throws DBException {
		Connection srcConn = this.unwrapConnection(reader);
		Connection dstConn = this.unwrapConnection(writer);

		if (this.hasCondition()) {
			String condition = this.getCondition();
			String[] orConditions;

			condition = condition.replaceAll("(?i)\\s+or\\s+", "||");
			condition = condition.replaceAll("(?i)\\s+and\\s+", "&&");

			orConditions = condition.split("\\|\\|");

			for (String orCond : orConditions) {

				boolean andResult = true;

				String[] andConditions = orCond.split("&&");

				for (String andCond : andConditions) {

					boolean result;

					andCond = andCond.trim();

					if (this.isEtlConfCheckExpression(andCond)) {
						result = this.evaluateEtlConfCheck(andCond, srcObject, avaliableSrcObjects);
					} else {
						result = this.evaluateCondition(srcObject, avaliableSrcObjects, andCond, srcConn, dstConn);
					}

					if (!result) {
						andResult = false;
						break;
					}
				}

				if (andResult) {
					return true;
				}
			}

			return false;

		} else {
			return true;
		}

	}

	default Connection unwrapConnection(ConnectorRecordReader<?> reader) {

		if (reader == null) {
			return null;
		}

		try {
			return reader.unwrap(Connection.class);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	default Connection unwrapConnection(ConnectorRecordWriter<?> writer) {

		if (writer == null) {
			return null;
		}

		try {
			return writer.unwrap(Connection.class);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	default boolean isEtlConfCheckExpression(String condition) {
		return condition != null && condition.trim().matches("(?i)^ETL_CONF_CHECK\\s*\\(.*\\)$");
	}

	default boolean evaluateEtlConfCheck(String expressionText, EtlDatabaseObject srcObject,
			Set<EtlDatabaseObject> avaliableSrcObjects) throws EtlTransformationException, DBException {

		EtlConfCheckExpression expression = this.parseEtlConfCheckExpression(expressionText);

		Object result = new EtlConfCheckEvaluator().evaluate(expression, srcObject, avaliableSrcObjects);

		if (!(result instanceof Boolean)) {
			throw new EtlConfException("ETL_CONF_CHECK must return a boolean value when used as a condition. "
					+ "Expression: " + expressionText + ", returned: " + result);
		}

		return (Boolean) result;
	}

	default EtlConfCheckExpression parseEtlConfCheckExpression(String expressionText) {

		String text = expressionText.trim();

		Pattern pattern = Pattern.compile("(?i)^ETL_CONF_CHECK\\s*\\((.*)\\)$");

		Matcher matcher = pattern.matcher(text);
		String body;
		Map<String, String> params;
		String confName;
		String operation;
		String field;
		EtlConfCheckExpression expression;

		if (!matcher.find()) {
			throw new EtlConfException("Invalid ETL_CONF_CHECK expression: " + expressionText);
		}

		body = matcher.group(1).trim();

		params = this.parseEtlConfCheckParams(body);

		confName = params.get("conf_name");
		operation = params.get("operation");
		field = params.get("field");

		if (confName == null || confName.isBlank()) {
			throw new EtlConfException("ETL_CONF_CHECK requires parameter 'confName'.");
		}

		if (operation == null || operation.isBlank()) {
			throw new EtlConfException("ETL_CONF_CHECK requires parameter 'operation'.");
		}

		expression = new EtlConfCheckExpression();

		expression.setConfName(confName);
		expression.setOperation(EtlConfCheckType.valueOf(operation.trim().toUpperCase()));
		expression.setField(field);

		try {
			expression.init(this);
		} catch (MissingEtlConfException e) {

			if (!expression.allowMissingEtlConf()) {
				throw e;
			}
		}

		return expression;
	}

	default Map<String, String> parseEtlConfCheckParams(String body) {

		Map<String, String> params = new LinkedHashMap<>();
		String[] parts;

		if (body == null || body.isBlank()) {
			return params;
		}

		parts = body.split("\\s*,\\s*");

		for (String part : parts) {

			String[] keyValue = part.split("\\s*:\\s*", 2);

			if (keyValue.length != 2) {
				throw new EtlConfException("Invalid ETL_CONF_CHECK parameter: " + part);
			}

			params.put(keyValue[0].trim(), this.stripQuotes(keyValue[1].trim()));
		}

		return params;
	}

	default Boolean evaluateCondition(EtlDatabaseObject obj, Set<EtlDatabaseObject> avaliableSrcObjects,
			String condition, Connection srcConn, Connection dstConn)
			throws FieldAvaliableInMultipleDataSources, DBException {

		List<EtlDatabaseObject> list = utilities.setHasElement(avaliableSrcObjects)
				? new ArrayList<>(avaliableSrcObjects)
				: utilities.parseToList(obj);
		// operadores de comparação
		String operator = null;
		String[] parts;
		String field;
		String expected;
		Object value;
		String actual;

		try {
			condition = org.openmrs.module.epts.etl.utilities.db.SQLUtilities
					.ensureDataSourceElementsReplaced(condition, null, list, this.getRelatedEtlConf(), dstConn);
		} catch (MissingParameterOnEtlTransformationException | InvalidDataSourceOnFieldDefifitionException e) {

			if (e instanceof InvalidDataSourceOnFieldDefifitionException) {
				throw e;
			}

			return false;
		}

		// NOT IN
		if (condition.matches("(?i).+\\s+not\\s+in\\s*\\(.+\\)")) {
			return this.evaluateIn(obj, condition, true);
		}

		// IN
		if (condition.matches("(?i).+\\s+in\\s*\\(.+\\)")) {
			return this.evaluateIn(obj, condition, false);
		}

		// LIKE
		if (condition.matches("(?i).+\\s+like\\s+.+")) {
			return this.evaluateLike(obj, condition);
		}

		if (condition.contains(">=")) {
			operator = ">=";
		} else if (condition.contains("<=")) {
			operator = "<=";
		} else if (condition.contains("!=")) {
			operator = "!=";
		} else if (condition.contains(">")) {
			operator = ">";
		} else if (condition.contains("<")) {
			operator = "<";
		} else if (condition.contains("=")) {
			operator = "=";
		}

		if (operator == null) {
			throw new IllegalArgumentException("Unsupported condition: " + condition);
		}

		parts = condition.split("\\Q" + operator + "\\E");

		field = parts[0].trim();
		expected = this.stripQuotes(parts[1].trim());

		try {
			value = obj.getFieldValue(field);
		} catch (ForbiddenOperationException e) {
			value = field;
		}

		if (value == null) {
			value = "null";
		}

		actual = value.toString();

		switch (operator) {

		case "=":
			return actual.equals(expected);

		case "!=":
			return !actual.equals(expected);

		case ">":
			return this.compare(actual, expected) > 0;

		case "<":
			return this.compare(actual, expected) < 0;

		case ">=":
			return this.compare(actual, expected) >= 0;

		case "<=":
			return this.compare(actual, expected) <= 0;

		default:
			throw new IllegalArgumentException("Unsupported operator");
		}
	}

	default int compare(String a, String b) {

		try {
			double da = Double.parseDouble(a);
			Double db = Double.valueOf(b);

			return Double.compare(da, db);

		} catch (NumberFormatException e) {
			return a.compareTo(b);
		}
	}

	default Boolean evaluateIn(EtlDatabaseObject obj, String condition, boolean negated) {

		String operator;
		Pattern pattern;
		Matcher matcher;
		String field;
		String valuesPart;
		Object value = null;
		String actual;
		boolean found = false;

		if (condition == null || condition.trim().isEmpty()) {
			return false;
		}

		operator = negated ? "\\bNOT\\s+IN\\b" : "\\bIN\\b";

		pattern = Pattern.compile("^\\s*(.*?)\\s+" + operator + "\\s*\\((.*)\\)\\s*$",
				Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

		matcher = pattern.matcher(condition);

		if (!matcher.matches()) {
			throw new IllegalArgumentException("Invalid IN condition: " + condition);
		}

		field = matcher.group(1).trim();
		valuesPart = matcher.group(2).trim();

		try {
			value = obj.getFieldValue(field);
		} catch (ForbiddenOperationException e) {
			// Treat field as a literal value.
		}

		if (value == null) {
			value = this.stripQuotes(field);
		}

		actual = String.valueOf(value);

		for (String item : valuesPart.split(",")) {

			String expected = this.stripQuotes(item.trim());

			if (actual.equals(expected)) {
				found = true;
				break;
			}
		}

		return negated ? !found : found;
	}

	default Boolean evaluateLike(EtlDatabaseObject obj, String condition) {

		String[] parts = condition.split("(?i)like");

		String field = parts[0].trim();
		String pattern = this.stripQuotes(parts[1].trim());

		Object value = obj.getFieldValue(field);
		String actual;
		String regex;

		if (value == null) {
			value = field;
		}

		actual = value.toString();

		regex = pattern.replace("%", ".*").replace("_", ".");

		return actual.matches(regex);
	}

	default String stripQuotes(String s) {
		return s.replaceAll("^['\"]|['\"]$", "");
	}

}
