package org.openmrs.module.epts.etl.conf;

import java.io.File;
import java.io.IOException;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.openmrs.module.epts.etl.conf.interfaces.EtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlValidator;
import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.conf.types.ValidationPhase;
import org.openmrs.module.epts.etl.connector.ConnectorEndpoint;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.conf.ConnectorConfigurationResolver;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;
import org.openmrs.module.epts.etl.etl.processor.EtlProcessor;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;
import org.openmrs.module.epts.etl.utilities.io.FileUtilities;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * A validator: an expression ("expression") or its parts ("comparison")
 * evaluated when the configuration starts. See {@link ValidatorCheckExpression}
 * for the syntax.
 */
public class DefaultEtlValidator extends AbstractEtlDataConfiguration implements EtlValidator {

	public static final CommonUtilities utilities = CommonUtilities.getInstance();

	private static Object lock = new Object();

	private ActionOnEtlIssue behavior;

	private String message;

	private String name;

	private ValidationPhase phase;

	private boolean initialized;

	private String connector;

	private EtlDataConfiguration relatedEtlDataConf;

	private Boolean disabled;

	/**
	 * The simple form: "leftOperand operator rightOperand" (see
	 * {@link ValidatorCheckExpression})
	 */
	private String expression;

	/**
	 * The detailed form: the parts of the expression. Exclusive with
	 * {@link #expression}
	 */
	private ValidatorComparison comparison;

	private ValidatorCheckExpression parsedExpression;

	public DefaultEtlValidator() {
		this.phase = ValidationPhase.AFTER_LOAD;
		this.behavior = ActionOnEtlIssue.ABORT_PROCESS;
	}

	@Override
	public ActionOnEtlIssue getBehavior() {
		return this.behavior;
	}

	public void setBehavior(ActionOnEtlIssue behavior) {
		this.behavior = behavior;
	}

	@Override
	public String getMessage() {
		return this.message;
	}

	public void setMessage(String message) {
		this.message = message;
	}

	@Override
	public String getName() {

		String text;

		if (utilities.stringHasValue(this.name)) {
			return this.name;
		}

		text = utilities.stringHasValue(this.expression) ? this.expression
				: this.parsedExpression != null ? this.parsedExpression.toString() : null;

		if (text == null) {
			return null;
		}

		text = text.trim().replaceAll("\\s+", " ");

		return text.length() > 60 ? text.substring(0, 60) + "..." : text;
	}

	public void setName(String name) {
		this.name = name;
	}

	@Override
	public ValidationPhase getPhase() {
		return this.phase;
	}

	public void setPhase(ValidationPhase phase) {
		this.phase = phase;
	}

	public String getConnector() {
		return this.connector;
	}

	public void setConnector(String connector) {
		this.connector = connector;
	}

	public Boolean getDisabled() {
		return this.disabled;
	}

	@Override
	public boolean isDisabled() {
		return isTrue(this.disabled);
	}

	public void setDisabled(Boolean disabled) {
		this.disabled = disabled;
	}

	public String getExpression() {
		return this.expression;
	}

	public void setExpression(String expression) {
		this.expression = expression;
	}

	public ValidatorComparison getComparison() {
		return this.comparison;
	}

	public void setComparison(ValidatorComparison comparison) {
		this.comparison = comparison;
	}

	@Override
	public EtlDataConfiguration getParentConf() {
		return this.relatedEtlDataConf;
	}

	private String buildMessage(Object evaluatedValues) {
		return "Validator: " + this.getName() + " failed"
				+ (utilities.stringHasValue(this.getMessage()) ? " due:" + this.getMessage() + "!" : "!") + " ("
				+ this.describeExpression() + "; evaluated: " + evaluatedValues + ")";
	}

	private String describeExpression() {

		if (utilities.stringHasValue(this.expression)) {
			return "expression: " + this.expression.trim();
		}

		return "comparison: " + (this.parsedExpression != null ? this.parsedExpression : "?");
	}

	/**
	 * Parses the expression or the comparison of this validator.
	 */
	@JsonIgnore
	public ValidatorCheckExpression buildExpression() {
		return utilities.stringHasValue(this.expression) ? ValidatorCheckExpression.parse(this.expression)
				: this.comparison.toExpression();
	}

	/**
	 * Validates the definition of this validator.
	 *
	 * @return the issues found
	 */
	public List<String> validateDefinition() {
		List<String> issues = new ArrayList<>();

		String id = "validator '" + this.getName() + "': ";

		boolean hasExpression = utilities.stringHasValue(this.expression);

		if (hasExpression && this.comparison != null) {
			issues.add(id + "use either 'expression' or 'comparison', not both");
		} else if (!hasExpression && this.comparison == null) {
			issues.add(id + "'expression' or 'comparison' is required");
		} else {

			try {
				this.buildExpression();
			} catch (EtlConfException e) {
				issues.add(id + e.getMessage());
			}
		}

		if (this.behavior != ActionOnEtlIssue.ABORT_PROCESS && this.behavior != ActionOnEtlIssue.LOG
				&& this.behavior != ActionOnEtlIssue.IGNORE) {
			issues.add(id + "unsupported behavior " + this.behavior + " (use ABORT_PROCESS, LOG or IGNORE)");
		}

		return issues;
	}

	@Override
	public EtlConfiguration getRelatedEtlConf() {

		if (this.relatedEtlDataConf == null) {
			return null;
		}

		return this.relatedEtlDataConf instanceof EtlConfiguration ? (EtlConfiguration) this.relatedEtlDataConf
				: this.relatedEtlDataConf.getRelatedEtlConf();
	}

	private void handleFailure(Object evaluatedValues) {
		EtlExceptionImpl e = new EtlExceptionImpl(this.buildMessage(evaluatedValues));

		switch (this.behavior) {
		case LOG:
			this.getRelatedEtlConf().warn(e.getMessage());
			break;

		case IGNORE:
			break;

		case ABORT_PROCESS:
			throw e;

		default:
			throw new EtlExceptionImpl("Unsupported validation fail behavior: " + this.behavior);
		}
	}

	@Override
	public void init(EtlDataConfiguration relatedEtlConfig, Connection conn) throws DBException {
		this.relatedEtlDataConf = relatedEtlConfig;

		if (this.initialized) {
			return;
		}

		synchronized (lock) {

			List<String> issues;
			ValidatorCheckExpression parsed;

			if (this.initialized) {
				return;
			}

			issues = this.validateDefinition();

			if (!issues.isEmpty()) {
				throw new EtlConfException(String.join("; ", issues));
			}

			parsed = this.buildExpression();

			parsed.resolveQueries(this::loadQuery);

			this.parsedExpression = parsed;
			this.initialized = true;
		}
	}

	/**
	 * A query can be the name of a SQL file (relative to dump-scripts or absolute),
	 * like on FAST_SQL_TRANSFORMER and extraConditionForExtract. Its content is
	 * loaded and its placeholders resolved.
	 */
	private String loadQuery(String query) {
		String q = query.trim();
		File file;

		if (q.length() >= 2 && ((q.startsWith("'") && q.endsWith("'")) || (q.startsWith("\"") && q.endsWith("\"")))) {
			String unquoted = q.substring(1, q.length() - 1).trim();

			if (isSqlFileName(unquoted)) {
				q = unquoted;
			}
		}

		if (!isSqlFileName(q)) {
			return stripTrailingSemicolon(q);
		}

		file = new File(q);

		if (!file.isAbsolute()) {
			EtlConfiguration etlConf = this.getRelatedEtlConf();

			if (etlConf == null) {
				throw new EtlConfException("validator '" + this.getName() + "': cannot resolve the SQL file " + q);
			}

			file = new File(etlConf.getSqlScriptsDirectory(), q);
		}

		if (!file.isFile()) {
			throw new EtlConfException(
					"validator '" + this.getName() + "': SQL file not found: " + file.getAbsolutePath());
		}

		try {
			Map<String, Object> templateParameters = this.relatedEtlDataConf != null
					? this.relatedEtlDataConf.retrieveAllAvailableTemplateParameters()
					: null;

			String content = EtlDataConfiguration.resolvePlaceholders(FileUtilities.realAllFileAsString(file), null,
					templateParameters, false);

			return stripTrailingSemicolon(content.trim());
		} catch (IOException e) {
			throw new EtlConfException("validator '" + this.getName() + "': error reading " + file.getAbsolutePath()
					+ ": " + e.getMessage());
		}
	}

	@Override
	public void tryToReplacePlaceholders(EtlDatabaseObject schemaInfoSrc) {

	}

	@Override
	public void validate(EtlProcessor processor, EtlDatabaseObject srcObject, EtlDatabaseObject transformedRecord,
			List<EtlDatabaseObject> additionalSrcObjects, Connection srcConn, Connection dstConn)
			throws EtlExceptionImpl, DBException {

		ValidationOutcome outcome = this.evaluate(srcConn);

		if (!outcome.isValid()) {
			this.handleFailure(outcome.getObtainedValue());
		}
	}

	/**
	 * Evaluates the expression without applying the {@link #getBehavior()}.
	 *
	 * @param defaultConn the connection of the queries without connector when the
	 *                    validator has no connector
	 * @return the outcome of the evaluation
	 */
	public ValidationOutcome evaluate(Connection defaultConn) throws EtlExceptionImpl, DBException {

		if (!this.initialized) {
			throw new EtlExceptionImpl("The Validator is not initialized!");
		}

		if (utilities.stringHasValue(this.connector)) {
			OpenConnection connection = this.openConnectorConnection(this.connector);

			try {
				ValidationOutcome outcome = this.evaluateExpression(connection);

				connection.markAsSuccessifullyTerminated();

				return outcome;
			} finally {
				connection.finalizeConnection(this);
			}
		}

		return this.evaluateExpression(defaultConn);
	}

	private OpenConnection openConnectorConnection(String connectorId) throws DBException {
		EtlConfiguration etl = this.getRelatedEtlConf();
		ConnectorEndpoint endpoint = etl.getInitializedConnectorRegistry().get(connectorId);
		ConnectorResourceConfiguration configuration;
		ConnectorResource resource;

		if (endpoint.getType() != ConnectorType.JDBC) {
			throw new EtlConfException("Validator connector '" + connectorId + "' must be JDBC");
		}
		ConnectorConfigurationResolver.requireDirectionCapability(endpoint, EtlSide.SRC);
		configuration = new ConnectorResourceConfiguration();
		configuration.setConnector(connectorId);
		configuration.setName(utilities.stringHasValue(this.name) ? this.name : "validator");
		resource = ConnectorConfigurationResolver.resolveResource(configuration, null, EtlSide.SRC, endpoint);

		return etl.openResolvedSourceConnectorConnection(resource, this);
	}

	private ValidationOutcome evaluateExpression(Connection defaultConn) throws DBException {
		ValidatorCheckExpression.Evaluation evaluation = this.parsedExpression
				.evaluate((queryConnector, sql) -> this.runQuery(queryConnector, sql, defaultConn));

		return new ValidationOutcome(evaluation.isValid(), evaluation.getDescription());
	}

	private ValidatorCheckExpression.QueryResult runQuery(String queryConnector, String sql, Connection defaultConn)
			throws DBException {

		OpenConnection connection;

		if (queryConnector == null) {

			if (defaultConn == null) {
				throw new EtlConfException("validator '" + this.getName() + "': there is no connection for the query "
						+ sql + ". Set 'connector' or use SQL[connector](...)");
			}

			return this.runQuery(sql, defaultConn);
		}

		connection = this.openConnectorConnection(queryConnector);

		try {
			ValidatorCheckExpression.QueryResult result = this.runQuery(sql, connection);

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
		} catch (SQLException e) {
			throw new DBException("Error executing a query of the validator '" + this.getName() + "': " + sql, e);
		}
	}

	/**
	 * @return the failure message of this validator
	 */
	public String generateFailureMessage(Object evaluatedValues) {
		return this.buildMessage(evaluatedValues);
	}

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

	static boolean isSqlFileName(String text) {
		return text.toLowerCase().endsWith(".sql") && !text.matches("(?s).*\\s.*");
	}

	private static String stripTrailingSemicolon(String sql) {
		String s = sql.trim();

		while (s.endsWith(";")) {
			s = s.substring(0, s.length() - 1).trim();
		}

		return s;
	}

	/**
	 * The result of an evaluation: if the validator is satisfied and the evaluated
	 * values
	 */
	public static class ValidationOutcome {

		private final boolean valid;

		private final Object obtainedValue;

		public ValidationOutcome(boolean valid, Object obtainedValue) {
			this.valid = valid;
			this.obtainedValue = obtainedValue;
		}

		public boolean isValid() {
			return this.valid;
		}

		public Object getObtainedValue() {
			return this.obtainedValue;
		}
	}
}
