package org.openmrs.module.epts.etl.conf;

import java.sql.Connection;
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

	public DefaultEtlValidator() {
		phase = ValidationPhase.AFTER_LOAD;
		behavior = ActionOnEtlIssue.ABORT_PROCESS;
		connectionToUse = EtlDBConnectionType.srcConnInfo;
	}

	private String buildMessage() {
		return "Validator: " + getName() + " failed"
				+ (utilities.stringHasValue(this.getMessage()) ? " due:" + this.getMessage() + "!" : "!");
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
		return this.name;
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

	private void handleFailure(EtlDatabaseObject transformedRecord) {
		EtlExceptionImpl e = new EtlExceptionImpl(buildMessage());

		switch (behavior) {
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

		if (!evaluate(processor, srcObject, transformedRecord, additionalSrcObjects, srcConn, dstConn)) {
			handleFailure(transformedRecord);
		}
	}

	/**
	 * Evaluates the rule without applying the {@link #getBehavior()}.
	 *
	 * @return true if the rule is satisfied
	 */
	public boolean evaluate(EtlProcessor processor, EtlDatabaseObject srcObject, EtlDatabaseObject transformedRecord,
			List<EtlDatabaseObject> additionalSrcObjects, Connection srcConn, Connection dstConn)
			throws EtlExceptionImpl, DBException {

		if (!initialized)
			throw new EtlExceptionImpl("The Validator is not initialized!");

		if (utilities.stringHasValue(connector)) {
			EtlConfiguration etl = getRelatedEtlConf();
			ConnectorEndpoint endpoint = etl.getInitializedConnectorRegistry().get(connector);

			if (endpoint.getType() != ConnectorType.JDBC) {
				throw new EtlConfException("Validator connector '" + connector + "' must be JDBC");
			}
			ConnectorConfigurationResolver.requireDirectionCapability(endpoint, EtlSide.SRC);
			ConnectorResourceConfiguration configuration = new ConnectorResourceConfiguration();
			configuration.setConnector(connector);
			configuration.setName(utilities.stringHasValue(name) ? name : "validator");
			ConnectorResource resource = ConnectorConfigurationResolver.resolveResource(configuration, null,
					EtlSide.SRC, endpoint);
			OpenConnection connection = etl.openResolvedSourceConnectorConnection(resource, this);

			try {
				boolean valid = evaluateValue(processor, srcObject, transformedRecord, additionalSrcObjects, connection,
						connection);
				connection.markAsSuccessifullyTerminated();

				return valid;
			} finally {
				connection.finalizeConnection(this);
			}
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

	private boolean evaluateValue(EtlProcessor processor, EtlDatabaseObject srcObject,
			EtlDatabaseObject transformedRecord, List<EtlDatabaseObject> additionalSrcObjects, Connection srcConn,
			Connection dstConn) throws DBException {

		try {
			FieldTransformingInfo value = getValue().transform(processor, srcObject, transformedRecord,
					additionalSrcObjects, JdbcConnectorRuntimeAdapters.reader(srcConn),
					JdbcConnectorRuntimeAdapters.writer(dstConn));

			return this.getRule().evaluate(value.getTransformedValue());
		} catch (EmptyTransformedValueException e) {
			return false;
		}
	}

	/**
	 * @return the failure message of this validator
	 */
	public String generateFailureMessage() {
		return buildMessage();
	}
}
