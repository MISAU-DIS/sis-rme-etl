package org.openmrs.module.epts.etl.etl.processor.transformer;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.openmrs.module.epts.etl.conf.interfaces.EtlTransformTarget;
import org.openmrs.module.epts.etl.conf.interfaces.TransformableField;
import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.etl.processor.EtlProcessor;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.EtlTransformationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

import net.objecthunter.exp4j.Expression;
import net.objecthunter.exp4j.ExpressionBuilder;

/**
 * Field transformer that evaluates arithmetic expressions to produce the
 * destination field value.
 * <p>
 * The expression may contain numeric literals, the operators and functions
 * supported by the {@link net.objecthunter.exp4j} expression engine and
 * dynamic parameters (<code>@name</code>) resolved from the configuration
 * parameters or from the available source objects.
 * </p>
 * <p>
 * Transformer syntax:
 * </p>
 *
 * <pre>
 * ARITHMETIC_TRANSFORMER
 * ARITHMETIC_TRANSFORMER(expression)
 * ARITHMETIC_TRANSFORMER(input:expression,on_error:behavior,default_value:number)
 * </pre>
 * <p>
 * Without parameters the expression is the value of the field. A single
 * parameter that is not named is the expression itself. Named parameters:
 * </p>
 * <ul>
 * <li><b>input</b> – the expression to evaluate;</li>
 * <li><b>on_error</b> – what to do when the expression cannot be evaluated (a
 * missing parameter, a null operand or an invalid expression):
 * <b>ABORT_PROCESS</b> (default), <b>MARK_RECORD_AS_FAILED</b>, <b>LOG</b>,
 * <b>SET_TO_NULL</b> (returns null) or <b>USE_DEFAULT</b> (returns
 * <b>default_value</b>);</li>
 * <li><b>default_value</b> – the value returned when <b>on_error</b> is
 * <b>USE_DEFAULT</b>.</li>
 * </ul>
 * <p>
 * Examples:
 * </p>
 *
 * <pre>
 * ARITHMETIC_TRANSFORMER(@worked_days*@base)
 * ARITHMETIC_TRANSFORMER(input:@weight/(@height*@height),on_error:SET_TO_NULL)
 * </pre>
 */
public class ArithmeticFieldTransformer extends AbstractEtlFieldTransformer {

	public static final String PARAM_INPUT = "input";

	public static final String PARAM_ON_ERROR = "on_error";

	public static final String PARAM_DEFAULT_VALUE = "default_value";

	private static final ActionOnEtlIssue[] SUPPORTED_ON_ERROR = { ActionOnEtlIssue.ABORT_PROCESS,
			ActionOnEtlIssue.MARK_RECORD_AS_FAILED, ActionOnEtlIssue.LOG, ActionOnEtlIssue.SET_TO_NULL,
			ActionOnEtlIssue.USE_DEFAULT };

	private static final Map<String, ArithmeticFieldTransformer> INSTANCES = new ConcurrentHashMap<>();

	private static final Map<String, Expression> CACHE = new ConcurrentHashMap<>();

	/*
	 * These fields are filled by loadParameters, which runs inside the super
	 * constructor; they must not have initializers.
	 */
	private String expression;

	private ActionOnEtlIssue onError;

	private Double defaultValue;

	public ArithmeticFieldTransformer(List<Object> parameters, EtlTransformTarget relatedEtlTargedConf,
			TransformableField field) {
		super(parameters, relatedEtlTargedConf, field);

		if (this.onError == null) {
			this.onError = ActionOnEtlIssue.ABORT_PROCESS;
		}

		if (this.onError == ActionOnEtlIssue.USE_DEFAULT && this.defaultValue == null) {
			throw new EtlConfException(
					"The parameter default_value is required when on_error is USE_DEFAULT on transformer: "
							+ this.getTransformerDsc());
		}
	}

	public String getExpression() {
		return this.expression;
	}

	public ActionOnEtlIssue getOnError() {
		return this.onError;
	}

	public Double getDefaultValue() {
		return this.defaultValue;
	}

	@Override
	protected void loadParameters() {
		String singleParameter;

		if (!utilities.listHasElement(this.parameters)) {
			return;
		}

		singleParameter = this.parameters.get(0).toString().trim();

		if (this.parameters.size() == 1 && !ArithmeticFieldTransformer.isNamedParameter(singleParameter)) {
			this.expression = singleParameter;
			super.setInputExpression(singleParameter);

			return;
		}

		for (Object parameter : this.parameters) {
			String[] nameAndValue = parameter.toString().split(":", 2);
			String paramName;
			String paramValue;

			if (nameAndValue.length != 2 || !ArithmeticFieldTransformer.isNamedParameter(parameter.toString())) {
				throw new EtlConfException("Unsupported parameter '" + parameter + "' on transformer: "
						+ this.getTransformerDsc() + ". Use a single expression or the named parameters input, "
						+ "on_error and default_value.");
			}

			paramName = nameAndValue[0].trim();
			paramValue = nameAndValue[1].trim();

			if (!utilities.stringHasValue(paramValue)) {
				throw new EtlConfException(
						"The parameter " + paramName + " has no value on transformer: " + this.getTransformerDsc());
			}

			if (paramName.equals(ArithmeticFieldTransformer.PARAM_INPUT)) {
				this.expression = paramValue;
				super.setInputExpression(paramValue);
			} else if (paramName.equals(ArithmeticFieldTransformer.PARAM_ON_ERROR)) {
				this.onError = this.parseOnError(paramValue);
			} else {
				this.defaultValue = this.parseDefaultValue(paramValue);
			}
		}
	}

	@Override
	public FieldTransformingInfo transform(EtlProcessor processor, EtlDatabaseObject srcObject,
			EtlDatabaseObject transformedRecord, List<EtlDatabaseObject> additionalSrcObjects, TransformableField field,
			org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader<?> reader,
			org.openmrs.module.epts.etl.connector.capability.ConnectorRecordWriter<?> writer)
			throws DBException, EtlTransformationException {

		Object expressionToEvaluate;
		FieldTransformingInfo transformingInfo;

		super.traceTransformationInitialization(field);

		if (additionalSrcObjects == null || additionalSrcObjects.isEmpty()) {
			throw new EtlExceptionImpl("ArithmeticFieldTransformer requires at least one source object.");
		}

		expressionToEvaluate = this.expression != null ? this.expression : field.getValueToTransform();

		if (expressionToEvaluate == null) {
			throw new EtlTransformationException("Source value must be provided for arithmetic transformation.",
					srcObject, ActionOnEtlIssue.ABORT_PROCESS);
		}

		try {
			String srcValueWithParamsReplaced = EtlFieldTransformer
					.tryToReplaceParametersOnSrcValue(field.getTransformationTargetObject().getRelatedEtlConf(),
							additionalSrcObjects, expressionToEvaluate)
					.toString();

			transformingInfo = new FieldTransformingInfo(field, this.evaluateExpression(srcValueWithParamsReplaced),
					null);
		} catch (Exception e) {
			transformingInfo = this.handleEvaluationError(srcObject, field, expressionToEvaluate, e);
		} finally {
			super.traceTransformationFinalization(field);
		}

		transformingInfo.setLoadedWithDefaultValue(true);

		return transformingInfo;
	}

	private FieldTransformingInfo handleEvaluationError(EtlDatabaseObject srcObject, TransformableField field,
			Object expressionToEvaluate, Exception e) throws EtlTransformationException {

		String msg = "Failed to evaluate arithmetic expression: " + expressionToEvaluate;

		switch (this.onError) {

		case SET_TO_NULL:
			return new FieldTransformingInfo(field, null, null);

		case USE_DEFAULT:
			return new FieldTransformingInfo(field, this.defaultValue, null);

		case MARK_RECORD_AS_FAILED:
		case LOG:
			throw new EtlTransformationException(msg, e, srcObject, this.onError);

		default:
			throw new EtlTransformationException(msg, e, srcObject, ActionOnEtlIssue.ABORT_PROCESS);
		}
	}

	private ActionOnEtlIssue parseOnError(String value) {
		ActionOnEtlIssue action;

		try {
			action = ActionOnEtlIssue.valueOf(value);
		} catch (IllegalArgumentException e) {
			action = null;
		}

		if (action == null || !utilities.existOnArray(SUPPORTED_ON_ERROR, action)) {
			throw new EtlConfException("Unsupported on_error value '" + value + "' on transformer: "
					+ this.getTransformerDsc() + ". Supported values: ABORT_PROCESS, MARK_RECORD_AS_FAILED, LOG, "
					+ "SET_TO_NULL, USE_DEFAULT");
		}

		return action;
	}

	private Double parseDefaultValue(String value) {

		try {
			return Double.valueOf(value);
		} catch (NumberFormatException e) {
			throw new EtlConfException("The default_value '" + value + "' is not a number on transformer: "
					+ this.getTransformerDsc());
		}
	}

	private Double evaluateExpression(String expression) {

		Expression expr = CACHE.computeIfAbsent(expression, e -> new ExpressionBuilder(e).build());

		return expr.evaluate();
	}

	public static ArithmeticFieldTransformer getInstance(List<Object> parameters,
			EtlTransformTarget relatedEtlTargedConf, TransformableField field) {

		String key = buildCacheKey(relatedEtlTargedConf, field, parameters);

		return INSTANCES.computeIfAbsent(key,
				k -> new ArithmeticFieldTransformer(parameters, relatedEtlTargedConf, field));
	}

	static boolean isNamedParameter(String parameter) {
		String name;

		if (parameter == null || !parameter.contains(":")) {
			return false;
		}

		name = parameter.substring(0, parameter.indexOf(":")).trim();

		return name.equals(PARAM_INPUT) || name.equals(PARAM_ON_ERROR) || name.equals(PARAM_DEFAULT_VALUE);
	}

}
