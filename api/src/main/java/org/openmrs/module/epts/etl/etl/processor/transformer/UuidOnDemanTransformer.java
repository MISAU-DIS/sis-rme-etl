package org.openmrs.module.epts.etl.etl.processor.transformer;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.openmrs.module.epts.etl.conf.AbstractTableConfiguration;
import org.openmrs.module.epts.etl.conf.EtlItemConfiguration;
import org.openmrs.module.epts.etl.conf.GenericTableConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.JdbcTablePrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.PreparedQueryInfo;
import org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlTransformTarget;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.TransformableField;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader;
import org.openmrs.module.epts.etl.etl.processor.EtlProcessor;
import org.openmrs.module.epts.etl.exceptions.DatabaseResourceDoesNotExists;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.EtlTransformationException;
import org.openmrs.module.epts.etl.exceptions.FieldAvaliableInMultipleDataSources;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.db.SQLUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;

/**
 * Transformer responsible for retrieving the UUID of an existing destination
 * record or generating a new UUID when no matching record is found.
 *
 * <p>
 * This transformer searches the destination table using a configured lookup
 * condition. If a record matching the condition exists, the UUID of that record
 * is returned. If no matching record is found, a new UUID is generated and
 * returned.
 * </p>
 *
 * <p>
 * This transformer is useful when multiple records may need to reference or
 * reuse the same logical destination entity, even when that entity has not yet
 * been created at the time of transformation.
 * </p>
 *
 * <p>
 * Transformer syntax:
 * </p>
 *
 * <pre>
 * UUID_ON_DEMAND_TRANSFORMER(
 *     table:tableName,
 *     lookup_condition:condition
 * )
 * </pre>
 *
 * <p>
 * Parameters:
 * </p>
 * <ul>
 * <li><b>table:tableName</b> – Destination table where an existing record
 * should be searched.</li>
 * <li><b>lookup_condition:condition</b> – Condition used to search for an
 * existing destination record. If a record matching this condition is found,
 * its UUID is returned.</li>
 * </ul>
 *
 * <p>
 * Behavior:
 * </p>
 * <ol>
 * <li>Evaluate the lookup condition against the destination table.</li>
 * <li>If a matching record exists, return its UUID.</li>
 * <li>If no matching record exists, generate and return a new UUID.</li>
 * </ol>
 *
 * <p>
 * Example:
 * </p>
 *
 * <pre>
 * UUID_ON_DEMAND_TRANSFORMER(
 *     table:encounter,
 *     lookup_condition:encounter_type=${aliases_prefix}_encounter_dst_ds.encounter_type
 *         and patient_id=${patient_id}
 *         and encounter_datetime=${obs_datetime}
 * )
 * </pre>
 *
 * <p>
 * In this example, the transformer searches for an existing encounter for the
 * given patient and encounter date. If one exists, its UUID is reused.
 * Otherwise, a new UUID is generated.
 * </p>
 */
public class UuidOnDemanTransformer extends AbstractEtlFieldTransformer {
	protected static final Map<String, UuidOnDemanTransformer> INSTANCES = new ConcurrentHashMap<>();

	protected final Object lock = new Object();

	private String tableName;

	private String tableAlias;

	private String onDemandCheckCondition;

	private TableConfiguration tableConf;

	private JdbcTablePrimaryDataSourceConfiguration defaultSrcConf;

	private Map<String, Object> placeholdersSrc;

	public UuidOnDemanTransformer(List<Object> parameters, EtlTransformTarget relatedEtlTransformTarget,
			TransformableField field) throws FieldAvaliableInMultipleDataSources, DBException {

		super(parameters, relatedEtlTransformTarget, field);

		this.init();
	}

	public String getOnDemandCheckCondition() {
		return this.onDemandCheckCondition;
	}

	public TableConfiguration getTableConf() {
		return this.tableConf;
	}

	public JdbcTablePrimaryDataSourceConfiguration getDefaultSrcConf() {
		return this.defaultSrcConf;
	}

	@Override
	public EtlDestinationConfiguration getRelatedEtlTransformTarget() {
		return (EtlDestinationConfiguration) super.getRelatedEtlTransformTarget();
	}

	public String getTable() {
		return this.tableName;
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	public void init() throws FieldAvaliableInMultipleDataSources, DBException {

		String previousParam = null;
		Object previousValue = null;
		Map<String, Object> params;
		OpenConnection conn;

		if (super.parameters == null || super.parameters.size() < 2) {
			throw new ForbiddenOperationException("Error initializing transformer: " + this
					+ "\nA UuidOnDemanTransformer needs at least 2 parameters.\n"
					+ "UuidOnDemanTransformer(table:table_name,lookup_condition:sql_condition)");
		}

		this.placeholdersSrc = new HashMap<>();

		for (Object fieldData : this.getParameters()) {
			String[] mapping = fieldData.toString().split(":", 2);

			if (mapping.length != 2) {

				if (this.isListOfStringParam(previousParam)) {
					// Use case: skip_relationship_resolution_for_fields:value_coded,concept_id

					((List) previousValue).add(mapping[0]);

					continue;
				} else {
					throw new EtlExceptionImpl(
							"Wrong format for Param (" + fieldData + ") within the " + super.getTransformerDsc() + "\n"
									+ "Each object param must be specified as filedName:srcFieldOrValue");
				}
			} else {
				String dstField = mapping[0];
				String srcFieldOrValue = mapping[1];

				if (dstField.equals("table_name")) {

					if (!utilities.stringHasValue(srcFieldOrValue)) {
						throw new ForbiddenOperationException("The table_name field has no value");
					}

					this.tableName = srcFieldOrValue;
				} else if (dstField.equals("table_alias")) {

					if (!utilities.stringHasValue(srcFieldOrValue)) {
						throw new ForbiddenOperationException("The table_alias field has no value");
					}

					this.tableAlias = srcFieldOrValue;
				} else if (dstField.equals("lookup_condition")) {

					if (!utilities.stringHasValue(srcFieldOrValue)) {
						throw new ForbiddenOperationException("The lookup_condition has no value");
					}

					this.onDemandCheckCondition = srcFieldOrValue;
				} else if (dstField.equals("skip_relationship_resolution_for_fields")) {

					if (!utilities.stringHasValue(srcFieldOrValue)) {
						throw new ForbiddenOperationException("The lookup_condition has no value");
					}

					this.skipRelationshipResolutionForFields = utilities.parseArrayToList(srcFieldOrValue.split(","));

					previousValue = this.skipRelationshipResolutionForFields;
				} else {

					if (!utilities.stringHasValue(srcFieldOrValue) || srcFieldOrValue.toLowerCase().equals("null")) {
						srcFieldOrValue = null;
					}

					this.placeholdersSrc.put(dstField, srcFieldOrValue);

					previousValue = this.placeholdersSrc;
				}

				previousParam = dstField;
			}
		}

		if (!utilities.stringHasValue(this.onDemandCheckCondition) || !utilities.stringHasValue(this.tableName)) {
			throw new ForbiddenOperationException(
					"At least 'table' and 'lookup_condition' parameters must be specified");
		}

		if (this.tableAlias != null) {
			this.placeholdersSrc.put("table_alias", this.tableAlias);
		}

		params = super.relatedEtlTransformTarget.retrieveAllAvailableTemplateParameters();

		if (params != null && !params.isEmpty()) {

			for (Entry<String, Object> p : params.entrySet()) {
				this.placeholdersSrc.put(p.getKey(), p.getValue());
			}
		}

		conn = this.getRelatedEtlTransformTarget().openConnection(this);

		try {
			this.tryToLoadDumpScriptContentToFieldAndValidate("onDemandCheckCondition", this.placeholdersSrc, conn);
		} finally {

			if (conn != null) {
				this.finalizeConnection(conn, this);
			}
		}
	}

	private boolean isListOfStringParam(String previusParam) {
		return utilities.isStringIn(previusParam, "skip_relationship_resolution_for_fields");
	}

	@Override
	public FieldTransformingInfo transform(EtlProcessor processor, EtlDatabaseObject srcObject,
			EtlDatabaseObject transformedRecord, List<EtlDatabaseObject> additionalSrcObjects, TransformableField field,
			org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader<?> reader,
			org.openmrs.module.epts.etl.connector.capability.ConnectorRecordWriter<?> writer)
			throws DBException, EtlTransformationException {
		List<OpenConnection> ownedConnections;
		ConnectorRecordReader<?> srcReader;
		Connection srcConn;
		Connection dstConn;

		ownedConnections = new ArrayList<>();

		/*
		 * The lookup runs on the destination of the transformation target. The source connection is only
		 * used to resolve relationships: when the record does not come from a JDBC source, the default
		 * source connector is used.
		 */
		srcReader = TransformerConnectors.isJdbc(reader) ? reader
				: TransformerConnectors.jdbcReader(
						TransformerConnectors.jdbcResource(super.getRelatedEtlConf(), null, this.getTable(),
								super.getTransformerDsc()),
						reader, super.getRelatedEtlConf(), this, ownedConnections);
		srcConn = srcReader.unwrap(Connection.class);
		dstConn = writer.unwrap(Connection.class);

		super.traceTransformationInitialization(field);

		try {
			String uuid = this.retrieveExistingOnDemandUuid(processor, srcObject, additionalSrcObjects, srcReader,
					writer, srcConn, dstConn);

			if (uuid == null) {
				uuid = UUID.randomUUID().toString();
			}

			return new FieldTransformingInfo(field, uuid, null);
		} catch (Exception e) {
			throw new EtlConfException("Error happened while processing transformer " + this, e);
		} finally {
			TransformerConnectors.close(ownedConnections, this);
			super.traceTransformationFinalization(field);
		}

	}

	void ensureTableInitialized(Connection srcConn, Connection dstConn) throws DBException {

		if (this.getTableConf() == null) {

			synchronized (this.lock) {

				if (this.getTableConf() == null) {

					AbstractTableConfiguration defaultTable = new GenericTableConfiguration(this.getTable());
					EtlItemConfiguration itemConf;
					TableConfiguration conf;

					try {
						defaultTable.tryToLoadSchemaInfo(null, srcConn);
					} catch (DatabaseResourceDoesNotExists e) {

						if (this.getRelatedEtlTransformTarget().getRelatedEtlConf().hasDefaultEtlTable()) {
							defaultTable = new GenericTableConfiguration(
									this.getRelatedEtlTransformTarget().getRelatedEtlConf().getDefaultSourceTable());
						} else {
							throw new EtlConfException(
									"The transformer failed while trying to create defaultSourceTable for ["
											+ this.getTable()
											+ "] and no defaultEtlTable was configred with the EtlConfiguration. Error when loading transformer: "
											+ this);
						}
					}

					itemConf = this.getRelatedEtlTransformTarget().getParentConf();

					this.defaultSrcConf = JdbcTablePrimaryDataSourceConfiguration.fastCreate(defaultTable, itemConf,
							srcConn);

					this.defaultSrcConf.setTableAlias(defaultTable.getTableName() + "_for_on_demand_uuid_within_"
							+ itemConf.getPrimaryDataSource().getAlias());

					this.defaultSrcConf.setDoNotLoadJoiningFields(true);

					this.defaultSrcConf.fullLoad(srcConn);

					conf = new GenericTableConfiguration(this.getTable(),
							this.getRelatedEtlTransformTarget().requireRelatedTableConf());
					conf.setEtlSide(EtlSide.DST);

					if (this.tableAlias != null) {
						conf.setTableAlias(this.tableAlias);
					}

					conf.fullLoad(dstConn);

					if (!conf.containsField("uuid")) {
						throw new EtlConfException("The table '" + this.getTable() + "' does not have uuid.");
					}

					this.tableConf = conf;
				}
			}
		}
	}

	private String retrieveExistingOnDemandUuid(EtlProcessor processor, EtlDatabaseObject srcObject,
			List<EtlDatabaseObject> srcObjects,
			org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader<?> reader,
			org.openmrs.module.epts.etl.connector.capability.ConnectorRecordWriter<?> writer, Connection srcConn,
			Connection dstConn) throws DBException, ForbiddenOperationException {

		List<EtlDatabaseObject> allObjs;
		PreparedQueryInfo p;
		EtlDatabaseObject obj;

		this.ensureTableInitialized(srcConn, dstConn);

		allObjs = srcObjects != null ? srcObjects : (srcObject != null ? utilities.parseToList(srcObject) : null);

		p = SQLUtilities.prepareQueryReplacingDataSourceElementsWithParams(this.getOnDemandCheckCondition(),
				utilities.parseToList(this.getTableConf().getAlias()), allObjs, super.getRelatedEtlConf(), reader,
				writer);

		obj = this.getTableConf().find(p.getPreparedQuery(), super.resolveDstValues(srcObject, p.getParameters(),
				this.getDefaultSrcConf(), this.getTableConf(), srcConn, dstConn), dstConn);

		return obj != null ? obj.getFieldValue("uuid").toString() : null;
	}

	public static UuidOnDemanTransformer getInstance(List<Object> parameters,
			EtlTransformTarget relatedEtlTransformTarget, TransformableField field) {

		String key = buildCacheKey(relatedEtlTransformTarget, field, parameters);

		return INSTANCES.computeIfAbsent(key, k -> {

			try {
				return new UuidOnDemanTransformer(parameters, relatedEtlTransformTarget, field);
			} catch (DBException e) {
				throw new EtlExceptionImpl(e);
			}
		});
	}

}
