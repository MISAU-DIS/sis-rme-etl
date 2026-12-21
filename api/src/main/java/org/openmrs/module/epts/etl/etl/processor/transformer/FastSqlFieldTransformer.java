package org.openmrs.module.epts.etl.etl.processor.transformer;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.QueryDataSourceConfig;
import org.openmrs.module.epts.etl.conf.interfaces.EtlTransformTarget;
import org.openmrs.module.epts.etl.conf.interfaces.TransformableField;
import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader;
import org.openmrs.module.epts.etl.connector.jdbc.JdbcConnectorRuntimeAdapters;
import org.openmrs.module.epts.etl.etl.processor.EtlProcessor;
import org.openmrs.module.epts.etl.exceptions.EmptyTransformedValueException;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.EtlTransformationException;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;

/**
 * Field transformer that retrieves the destination field value by executing a
 * SQL query on a JDBC connector.
 * <p>
 * The SQL query is executed through a {@link QueryDataSourceConfig}, which
 * loads the result as a temporary data source during the ETL execution. The
 * query must return at least one column; only the value of the first column of
 * the first returned row will be used as the destination field value.
 * </p>
 * <p>
 * The SQL query is executed lazily: the {@link QueryDataSourceConfig} is
 * created and fully loaded only once, during the first invocation of the
 * transformer. Subsequent transformations reuse the previously loaded
 * configuration.
 * </p>
 * <p>
 * If the query returns no result or the resulting value is {@code null}, the
 * transformer behaves as follows:
 * <ul>
 * <li>If the destination field defines a default value, the transformer returns
 * {@code null} so that the default value can be applied later by the ETL
 * processing pipeline.</li>
 * <li>If no default value is defined, an {@link EmptyTransformedValueException}
 * is thrown.</li>
 * </ul>
 * </p>
 * <p>
 * Example usage:
 * </p>
 * 
 * <pre>
 * FastSqlFieldTransformer("SELECT uuid()")
 * </pre>
 * 
 * In this example the transformer executes the SQL query and assigns the
 * resulting UUID value to the destination field.
 * <p>
 * The query runs on the connector named by the {@code connector} parameter, which must be a JDBC
 * connector of the configuration. When it is omitted, the query runs on the connector of the
 * record being transformed if that connector is JDBC, otherwise on the default source connector.
 * </p>
 */
public class FastSqlFieldTransformer extends AbstractEtlFieldTransformer {

	private static final Map<String, FastSqlFieldTransformer> INSTANCES = new ConcurrentHashMap<>();

	private static final Object LOCK = new Object();

	private String sqlQuery;

	private String name;

	private String connector;

	private ActionOnEtlIssue onMultipleSrcObjectsFound;

	private volatile QueryDataSourceConfig dataSourceConfig;

	private volatile ConnectorResource queryResource;

	public FastSqlFieldTransformer(List<Object> parameters, EtlTransformTarget relatedEtlTransformTarget,
			TransformableField field) {

		super(parameters, relatedEtlTransformTarget, field);

		this.loadSqlField("sqlQuery", relatedEtlTransformTarget == null ? null
				: relatedEtlTransformTarget.retrieveAllAvailableTemplateParameters());
	}

	public String getSqlQuery() {
		return this.sqlQuery;
	}

	public String getConnector() {
		return this.connector;
	}

	public void setConnector(String connector) {
		this.connector = connector;
	}

	@Override
	protected void loadParameters() {
		List<Object> parameters = this.parameters;

		if (parameters == null || parameters.isEmpty()) {
			throw new EtlExceptionImpl("A FastSqlFieldTransformer needs a sqlQuery as parameter.\n"
					+ "ex: org.openmrs.module.epts.etl.etl.processor.transformer.FastSqlFieldTransformer(select uuid())");
		}

		if (parameters.size() == 1 && parameters.get(0).toString().split(":", 2).length == 1) {
			this.sqlQuery = parameters.get(0).toString();

			return;
		}

		for (Object fieldData : parameters) {
			String[] mapping = fieldData.toString().split(":", 2);
			String paramName;
			String paramValue;

			if (mapping.length != 2) {
				throw new EtlExceptionImpl(
						"Wrong format for conditional parameters within the tranformer " + super.getTransformerDsc()
								+ "\n" + "Each object param must be specified as paramName:paramValue");
			}

			paramName = mapping[0];
			paramValue = mapping[1];

			if (!utilities.stringHasValue(paramValue)) {
				throw new EtlExceptionImpl("The paramValue for parameter " + paramName
						+ " has no value on transformer:  " + super.getTransformerDsc());
			}

			if (paramName.equalsIgnoreCase("connector")) {
				this.connector = paramValue.trim();
			} else if (paramName.equalsIgnoreCase("query")) {
				this.sqlQuery = paramValue;
			} else if (paramName.equalsIgnoreCase("name")) {
				this.name = paramValue;
			} else if (paramName.equalsIgnoreCase("onMultipleSrcObjectsFound")) {

				try {
					this.onMultipleSrcObjectsFound = ActionOnEtlIssue.valueOf(paramValue);
				} catch (Exception e) {
					throw new EtlExceptionImpl("Unsupported value paramValue for parameter " + paramName
							+ " on transformer:  " + super.getTransformerDsc());
				}

			} else if (paramName.equalsIgnoreCase("onNullTransformedValue")) {

				try {
					this.onNullTransformedValue = ActionOnEtlIssue.valueOf(paramValue);
				} catch (Exception e) {
					throw new EtlExceptionImpl("Unsupported value paramValue for parameter " + paramName
							+ " on transformer:  " + super.getTransformerDsc());
				}
			} else {
				throw new ForbiddenOperationException(
						"Unsupported parameter " + paramName + " on transformer:  " + super.getTransformerDsc());
			}
		}
	}

	@Override
	public FieldTransformingInfo transform(EtlProcessor processor, EtlDatabaseObject srcObject,
			EtlDatabaseObject transformedRecord, List<EtlDatabaseObject> additionalSrcObjects, TransformableField field,
			org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader<?> reader,
			org.openmrs.module.epts.etl.connector.capability.ConnectorRecordWriter<?> writer)
			throws DBException, EtlTransformationException {

		Connection conn;
		ConnectorRecordReader<?> queryReader;
		List<OpenConnection> ownedConnections;

		ownedConnections = new ArrayList<>();

		if (this.hasOverrideConnection()) {
			conn = super.getOverrideConnection();
			queryReader = JdbcConnectorRuntimeAdapters.reader(conn);
		} else if (TransformerConnectors.writerConnection(this.resolveQueryResource(reader), writer) != null) {
			conn = TransformerConnectors.writerConnection(this.resolveQueryResource(reader), writer);
			queryReader = JdbcConnectorRuntimeAdapters.reader(conn);
		} else {
			queryReader = TransformerConnectors.jdbcReader(this.resolveQueryResource(reader), reader,
					super.getRelatedEtlTransformTarget().getRelatedEtlConf(), super.getRelatedEtlTransformTarget(),
					ownedConnections);
			conn = queryReader.unwrap(Connection.class);
		}

		try {
			return this.transform(processor, srcObject, transformedRecord, additionalSrcObjects, field, queryReader,
					conn);
		} finally {
			TransformerConnectors.close(ownedConnections, super.getRelatedEtlTransformTarget());
		}
	}

	/**
	 * Resolves the JDBC resource on which the query runs.
	 *
	 * @param reader the reader of the record being transformed
	 * @return the resource of the query
	 */
	ConnectorResource resolveQueryResource(ConnectorRecordReader<?> reader) {

		if (this.queryResource == null) {

			synchronized (LOCK) {

				if (this.queryResource == null) {
					EtlConfiguration etl;
					String resourceName;

					etl = super.getRelatedEtlTransformTarget().getRelatedEtlConf();

					if (!utilities.stringHasValue(this.connector) && reader != null && reader.getResource() != null
							&& TransformerConnectors.isJdbc(reader)) {
						this.queryResource = reader.getResource();

						return this.queryResource;
					}

					resourceName = utilities.stringHasValue(this.name) ? this.name : "fast_sql_query";

					this.queryResource = TransformerConnectors.jdbcResource(etl, this.connector, resourceName,
							super.getTransformerDsc());
				}
			}
		}

		return this.queryResource;
	}

	private FieldTransformingInfo transform(EtlProcessor processor, EtlDatabaseObject srcObject,
			EtlDatabaseObject transformedRecord, List<EtlDatabaseObject> additionalSrcObjects, TransformableField field,
			ConnectorRecordReader<?> queryReader, Connection conn) throws DBException, EtlTransformationException {

		super.traceTransformationInitialization(field);

		if (this.dataSourceConfig == null) {

			synchronized (LOCK) {

				if (this.dataSourceConfig == null) {
					EtlTransformTarget target;
					EtlConfiguration relatedEtlConfiguration;
					QueryDataSourceConfig conf;

					this.validateSqlField("sqlQuery", conn);

					target = super.getRelatedEtlTransformTarget();
					relatedEtlConfiguration = target.getRelatedEtlConf();

					conf = new QueryDataSourceConfig(this.sqlQuery, target.getPrimaryDataSource());

					conf.setRelatedEtlConf(relatedEtlConfiguration);
					/*
					 * This query data source is created lazily, after configuration initialization.
					 * Bind it to the capability that actually executes the query instead of
					 * inheriting the transformation target's primary source.
					 */
					conf.setEtlSide(EtlSide.SRC);
					conf.setResolvedResource(queryReader.getResource());

					conf.setName(this.name);

					conf.setOnMultipleSrcObjectsFound(this.onMultipleSrcObjectsFound);

					conf.fullLoad(conn);

					this.dataSourceConfig = conf;
				}
			}
		}

		try {
			EtlDatabaseObject srcObj = this.dataSourceConfig.loadRelatedSrcObject(processor, srcObject,
					transformedRecord, additionalSrcObjects, queryReader);

			Object dstValue = null;

			if (srcObj != null && srcObj.getFields() != null && !srcObj.getFields().isEmpty()) {

				dstValue = srcObj.getFields().get(0).getValue();
			}

			if (dstValue != null) {
				return new FieldTransformingInfo(field, dstValue, null);
			}

			if (field.getDefaultValue() == null) {

				EtlDatabaseObject obj;

				if (this.getOnNullTransformedValue() != null && this.getOnNullTransformedValue().setToNull()) {
					return new FieldTransformingInfo(field, null, null);
				}

				obj = utilities.listHasElement(additionalSrcObjects) ? additionalSrcObjects.get(0) : null;

				throw new EmptyTransformedValueException(obj,
						field.getSrcField() != null ? field.getSrcField() : field.getDstField(), this,
						ActionOnEtlIssue.ABORT_PROCESS);
			}
		} finally {
			super.traceTransformationFinalization(field);
		}

		return null;
	}

	public static FastSqlFieldTransformer getInstance(List<Object> parameters,
			EtlTransformTarget relatedEtlTransformTarget, TransformableField field) {

		String key = buildCacheKey(relatedEtlTransformTarget, field, parameters);

		return INSTANCES.computeIfAbsent(key,
				k -> new FastSqlFieldTransformer(parameters, relatedEtlTransformTarget, field));
	}

}
