package org.openmrs.module.epts.etl.conf;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import org.openmrs.module.epts.etl.conf.datasource.JdbcTablePrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.TransformableDataSource;
import org.openmrs.module.epts.etl.conf.datasource.TransformableDataSourceField;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlValidator;
import org.openmrs.module.epts.etl.conf.interfaces.ValidationRule;
import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.conf.types.EtlDBConnectionType;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.conf.types.ValidationPhase;
import org.openmrs.module.epts.etl.connector.ConnectorEndpoint;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.conf.ConnectorConfigurationResolver;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;
import org.openmrs.module.epts.etl.connector.jdbc.JdbcConnectorRuntimeAdapters;
import org.openmrs.module.epts.etl.etl.processor.EtlProcessor;
import org.openmrs.module.epts.etl.etl.processor.transformer.FieldTransformingInfo;
import org.openmrs.module.epts.etl.exceptions.EmptyTransformedValueException;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.pojo.generic.GenericDatabaseObject;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;

import com.fasterxml.jackson.annotation.JsonIgnore;

public class DefaultEtlValidator extends AbstractEtlDataConfiguration implements EtlValidator {

	public static final CommonUtilities utilities = CommonUtilities.getInstance();

	private static Object lock = new Object();

	public static void tryToValidate(EtlDataConfiguration conf, Connection srcConn, Connection dstConn)
			throws EtlExceptionImpl, DBException {

		if (conf.hasValidator()) {

			for (EtlValidator validator : conf.getValidators()) {

				if (validator.isDisabled()) {
					continue;
				}

				validator.init(conf, srcConn);

				validator.validate(null, null, null, null, srcConn, dstConn);
			}
		}

	}

	private DefaultValidationRule rule;

	private ActionOnEtlIssue behavior;

	private String message;

	private String name;

	private ValidationPhase phase;

	private TransformableDataSourceField value;

	private boolean initialized;

	private EtlDBConnectionType connectionToUse;

	private String connector;

	private EtlDataConfiguration relatedEtlDataConf;

	private Boolean disabled;

	/**
	 * Short form: an expression "expr1 operator expr2" (see {@link ValidatorCheckExpression}).
	 * Exclusive with {@link #value}
	 */
	private String check;

	private ValidatorCheckExpression checkExpression;

	/**
	 * The result of an evaluation: if the validator is satisfied and the obtained value
	 */
	public static class ValidationOutcome {

		private final boolean valid;

		private final Object obtainedValue;

		public ValidationOutcome(boolean valid, Object obtainedValue) {
			this.valid = valid;
			this.obtainedValue = obtainedValue;
		}

		public boolean isValid() {
			return valid;
		}

		public Object getObtainedValue() {
			return obtainedValue;
		}
	}

	public DefaultEtlValidator() {
		phase = ValidationPhase.AFTER_LOAD;
		behavior = ActionOnEtlIssue.ABORT_PROCESS;
		connectionToUse = EtlDBConnectionType.srcConnInfo;
	}

	private String buildMessage(Object obtainedValue) {
		String head = "Validator: " + getName() + " failed"
				+ (utilities.stringHasValue(this.getMessage()) ? " due:" + this.getMessage() + "!" : "!");

		if (isShortForm()) {
			return head + " (check: " + this.check.trim() + "; evaluated: " + obtainedValue + ")";
		}

		return head + " (got " + obtainedValue + ", expected " + this.rule + ")";
	}

	public String getCheck() {
		return check;
	}

	public void setCheck(String check) {
		this.check = check;
	}

	@JsonIgnore
	public boolean isShortForm() {
		return utilities.stringHasValue(this.check);
	}

	/**
	 * Validates the definition of this validator.
	 *
	 * @return the issues found
	 */
	public List<String> validateDefinition() {
		List<String> issues = new ArrayList<>();

		String id = "validator '" + getName() + "': ";

		if (isShortForm()) {
			if (this.value != null || this.rule != null) {
				issues.add(id + "use either 'check' or 'value' with 'rule', not both");
			}

			try {
				ValidatorCheckExpression.parse(this.check);
			}
			catch (EtlConfException e) {
				issues.add(id + e.getMessage());
			}
		} else if (this.value == null || this.rule == null) {
			issues.add(id + "'check' or 'value' with 'rule' is required");
		}

		return issues;
	}

	@Override
	public ActionOnEtlIssue getBehavior() {
		return this.behavior;
	}

	@Override
	public EtlDBConnectionType getConnectionToUse() {
		return this.connectionToUse;
	}

	public String getConnector() {
		return connector;
	}

	public Boolean getDisabled() {
		return disabled;
	}

	@Override
	public String getMessage() {
		return this.message;
	}

	@Override
	public String getName() {
		if (utilities.stringHasValue(this.name)) {
			return this.name;
		}

		if (isShortForm()) {
			String sql = this.check.trim().replaceAll("\\s+", " ");

			return sql.length() > 60 ? sql.substring(0, 60) + "..." : sql;
		}

		return this.value != null ? this.value.getName() : null;
	}

	@Override
	public EtlDataConfiguration getParentConf() {
		return this.relatedEtlDataConf;
	}

	@Override
	public ValidationPhase getPhase() {
		return this.phase;
	}

	@Override
	public EtlConfiguration getRelatedEtlConf() {
		return this.relatedEtlDataConf.getRelatedEtlConf();
	}

	@Override
	public ValidationRule getRule() {
		return rule;
	}

	@Override
	public TransformableDataSourceField getValue() {
		return this.value;
	}

	private void handleFailure(EtlDatabaseObject transformedRecord, Object obtainedValue) {
		EtlExceptionImpl e = new EtlExceptionImpl(buildMessage(obtainedValue));

		switch (behavior) {
		case LOG:
			getRelatedEtlConf().warn(e.getMessage());
			break;

		case IGNORE:
			break;

		case MARK_RECORD_AS_FAILED:
			transformedRecord.getEtlInfo().setExceptionOnEtl(e);
			break;

		case ABORT_PROCESS:
			throw e;

		default:
			throw new EtlExceptionImpl("Unsupported validation fail behavior: " + behavior);
		}
	}

	@Override
	public void init(EtlDataConfiguration relatedEtlConfig, Connection conn) throws DBException {
		this.relatedEtlDataConf = relatedEtlConfig;

		if (initialized)
			return;

		synchronized (lock) {
			List<String> issues = validateDefinition();

			if (!issues.isEmpty()) {
				throw new EtlConfException(String.join("; ", issues));
			}

			if (isShortForm()) {
				this.checkExpression = ValidatorCheckExpression.parse(this.check);
				this.initialized = true;

				return;
			}

			EtlConfiguration etlConf = relatedEtlConfig instanceof EtlConfiguration
					? (EtlConfiguration) relatedEtlConfig
					: relatedEtlConfig.getRelatedEtlConf();

			getValue().tryToLoadTransformer(FastEtlTransformingTarget.fastCreate(etlConf,
					GenericDatabaseObject.createDefaultObjectListUsingConfParams(etlConf), conn));

			if (getValue().getParent() == null) {

				JdbcTablePrimaryDataSourceConfiguration srcConf = new JdbcTablePrimaryDataSourceConfiguration();

				srcConf.setParentConf(etlConf.getDefaultEtlItemConf());

				TransformableDataSource objConf = new TransformableDataSource();
				objConf.setParentConf(srcConf);

				srcConf.setTableName(EtlConfiguration.ETL_RECORD_ERROR_TABLE_NAME);

				getValue().setParent(objConf);
			}

			initialized = true;
		}
	}

	@Override
	public boolean isDisabled() {
		return isTrue(disabled);
	}

	public void setBehavior(ActionOnEtlIssue behavior) {
		this.behavior = behavior;
	}

	public void setConnectionToUse(EtlDBConnectionType connectionToUse) {
		this.connectionToUse = connectionToUse;
	}

	public void setConnector(String connector) {
		this.connector = connector;
	}

	public void setDisabled(Boolean disabled) {
		this.disabled = disabled;
	}

	public void setMessage(String message) {
		this.message = message;
	}

	public void setName(String name) {
		this.name = name;
	}

	public void setPhase(ValidationPhase phase) {
		this.phase = phase;
	}

	public void setRule(DefaultValidationRule rule) {
		this.rule = rule;
	}

	public void setValue(TransformableDataSourceField value) {
		this.value = value;
	}

	@Override
	public void tryToReplacePlaceholders(EtlDatabaseObject schemaInfoSrc) {

	}

	@Override
	public void validate(EtlProcessor processor, EtlDatabaseObject srcObject, EtlDatabaseObject transformedRecord,
			List<EtlDatabaseObject> additionalSrcObjects, Connection srcConn, Connection dstConn)
			throws EtlExceptionImpl, DBException {

		ValidationOutcome outcome = evaluate(processor, srcObject, transformedRecord, additionalSrcObjects, srcConn,
				dstConn);

		if (!outcome.isValid()) {
			handleFailure(transformedRecord, outcome.getObtainedValue());
		}
	}

	/**
	 * Evaluates the rule without applying the {@link #getBehavior()}.
	 *
	 * @return the outcome of the evaluation
	 */
	public ValidationOutcome evaluate(EtlProcessor processor, EtlDatabaseObject srcObject, EtlDatabaseObject transformedRecord,
			List<EtlDatabaseObject> additionalSrcObjects, Connection srcConn, Connection dstConn)
			throws EtlExceptionImpl, DBException {

		if (!initialized)
			throw new EtlExceptionImpl("The Validator is not initialized!");

		if (utilities.stringHasValue(connector)) {
			OpenConnection connection = openConnectorConnection(connector);

			try {
				ValidationOutcome outcome = evaluateValue(processor, srcObject, transformedRecord, additionalSrcObjects,
						connection, connection);
				connection.markAsSuccessifullyTerminated();

				return outcome;
			} finally {
				connection.finalizeConnection(this);
			}
		}

		if (isShortForm()) {
			return evaluateValue(processor, srcObject, transformedRecord, additionalSrcObjects,
					connectionToUse != null && connectionToUse.isDst() ? dstConn : srcConn, dstConn);
		}

		if (connectionToUse != null && connectionToUse.isDst()) {
			getValue().getTransformerInstance().setOverrideConnection(dstConn);
		}

		try {
			return evaluateValue(processor, srcObject, transformedRecord, additionalSrcObjects, srcConn, dstConn);
		} finally {

			if (connectionToUse != null && connectionToUse.isDst()) {
				getValue().getTransformerInstance().setOverrideConnection(null);
			}
		}
	}

	private OpenConnection openConnectorConnection(String connectorId) throws DBException {
		EtlConfiguration etl = getRelatedEtlConf();
		ConnectorEndpoint endpoint = etl.getInitializedConnectorRegistry().get(connectorId);

		if (endpoint.getType() != ConnectorType.JDBC) {
			throw new EtlConfException("Validator connector '" + connectorId + "' must be JDBC");
		}
		ConnectorConfigurationResolver.requireDirectionCapability(endpoint, EtlSide.SRC);
		ConnectorResourceConfiguration configuration = new ConnectorResourceConfiguration();
		configuration.setConnector(connectorId);
		configuration.setName(utilities.stringHasValue(name) ? name : "validator");
		ConnectorResource resource = ConnectorConfigurationResolver.resolveResource(configuration, null, EtlSide.SRC,
				endpoint);

		return etl.openResolvedSourceConnectorConnection(resource, this);
	}

	private ValidationOutcome evaluateValue(EtlProcessor processor, EtlDatabaseObject srcObject,
			EtlDatabaseObject transformedRecord, List<EtlDatabaseObject> additionalSrcObjects, Connection srcConn,
			Connection dstConn) throws DBException {

		if (isShortForm()) {
			ValidatorCheckExpression.Evaluation evaluation = this.checkExpression
					.evaluate((queryConnector, sql) -> runQuery(queryConnector, sql, srcConn));

			return new ValidationOutcome(evaluation.isValid(), evaluation.getDescription());
		}

		try {
			FieldTransformingInfo value = getValue().transform(processor, srcObject, transformedRecord,
					additionalSrcObjects, JdbcConnectorRuntimeAdapters.reader(srcConn),
					JdbcConnectorRuntimeAdapters.writer(dstConn));

			Object obtained = value.getTransformedValue();

			return new ValidationOutcome(this.getRule().evaluate(obtained), obtained);
		} catch (EmptyTransformedValueException e) {
			return new ValidationOutcome(false, null);
		}
	}

	private ValidatorCheckExpression.QueryResult runQuery(String queryConnector, String sql, Connection defaultConn)
			throws DBException {

		if (queryConnector == null) {
			return runQuery(sql, defaultConn);
		}

		OpenConnection connection = openConnectorConnection(queryConnector);

		try {
			ValidatorCheckExpression.QueryResult result = runQuery(sql, connection);
			connection.markAsSuccessifullyTerminated();

			return result;
		} finally {
			connection.finalizeConnection(this);
		}
	}

	private ValidatorCheckExpression.QueryResult runQuery(String sql, Connection conn) throws DBException {
		try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
			return rs.next() ? new ValidatorCheckExpression.QueryResult(true, rs.getObject(1))
					: new ValidatorCheckExpression.QueryResult(false, null);
		}
		catch (SQLException e) {
			throw new DBException("Error executing a query of the validator '" + getName() + "': " + sql, e);
		}
	}

	/**
	 * @return the failure message of this validator
	 */
	public String generateFailureMessage(Object obtainedValue) {
		return buildMessage(obtainedValue);
	}
}
