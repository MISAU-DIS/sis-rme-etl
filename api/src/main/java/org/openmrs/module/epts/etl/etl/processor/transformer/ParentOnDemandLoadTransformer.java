package org.openmrs.module.epts.etl.etl.processor.transformer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.openmrs.module.epts.etl.conf.AbstractTableConfiguration;
import org.openmrs.module.epts.etl.conf.EtlChildItemConfiguration;
import org.openmrs.module.epts.etl.conf.EtlItemConfiguration;
import org.openmrs.module.epts.etl.conf.EtlTemplateInfo;
import org.openmrs.module.epts.etl.conf.GenericTableConfiguration;
import org.openmrs.module.epts.etl.conf.JdbcTableDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.JdbcTablePrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.PreparedQueryInfo;
import org.openmrs.module.epts.etl.conf.datasource.SourceResourceConfiguration;
import org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataSource;
import org.openmrs.module.epts.etl.conf.interfaces.EtlTransformTarget;
import org.openmrs.module.epts.etl.conf.interfaces.TransformableField;
import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordWriter;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;
import org.openmrs.module.epts.etl.connector.jdbc.JdbcConnectorRuntimeAdapters;
import org.openmrs.module.epts.etl.controller.conf.tablemapping.FieldsMapping;
import org.openmrs.module.epts.etl.etl.processor.EtlLoadHelper;
import org.openmrs.module.epts.etl.etl.processor.EtlProcessor;
import org.openmrs.module.epts.etl.exceptions.DatabaseResourceDoesNotExists;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.EtlTransformationException;
import org.openmrs.module.epts.etl.exceptions.FieldAvaliableInMultipleDataSources;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.exceptions.InvalidDataSourceOnFieldDefifitionException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.pojo.generic.DatabaseObjectDAO;
import org.openmrs.module.epts.etl.model.pojo.generic.EtlObjectConfiguration;
import org.openmrs.module.epts.etl.model.pojo.generic.Oid;
import org.openmrs.module.epts.etl.utilities.db.SQLUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.InconsistentStateException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;

/**
 * Transformer responsible for resolving, reusing, or creating a parent record
 * on demand in the destination table and returning its primary key as the
 * transformed value.
 * <p>
 * This transformer is used when the current record being transformed depends on
 * a parent record that may or may not already exist in the destination
 * database. The transformer first attempts to resolve an existing parent from
 * the source data, then tries to locate an already created on-demand parent in
 * the destination using a configurable condition, and finally creates the
 * parent record on demand when necessary.
 * </p>
 * <p>
 * Transformer syntax:
 * </p>
 *
 * <pre>
 * ParentOnDemandLoadTransformer(
 *      parentTable,
 *      parent_field_in_datasource_object:srcField,
 *      on_demand_check_condition:sqlCondition,
 *      template:templateName,
 *      template_param_paramName:srcFieldOrValue,
 *      dstField1:srcFieldOrValue1,
 *      dstField2:srcFieldOrValue2,
 *      ...
 *      override_fields:field1,field2,...
 * )
 * </pre>
 * <p>
 * Parameters:
 * </p>
 * <ul>
 * <li><b>parentTable</b> – Name of the parent table in the destination database
 * whose record must exist before the child record is saved.</li>
 * <li><b>parent_field_in_datasource_object:srcField</b> – Defines the field
 * from the available source data objects that should be used to resolve the
 * parent record from the source database. This parameter replaces the old
 * positional <code>parentFieldOnDataSourceObject</code> argument.</li>
 * <li><b>on_demand_check_condition:sqlCondition</b> – Optional condition used
 * to search for an already existing parent record previously created on demand
 * in the destination database. If a record matching this condition is found, it
 * will be reused as the parent instead of creating a new one.</li>
 * <li><b>template:templateName</b> – Optional template name used to initialize
 * the {@link org.openmrs.module.epts.etl.conf.EtlItemConfiguration} responsible
 * for creating or loading the parent on demand. Templates allow reuse of
 * predefined ETL configurations.</li>
 * <li><b>template_param_paramName:srcFieldOrValue</b> – Optional parameters
 * used to dynamically inject values into the specified template. These
 * parameters follow a flat prefix-based approach and are resolved at runtime
 * before the template is applied.
 * <p>
 * Supported forms:
 * </p>
 * <ul>
 * <li><b>template_param_x:srcField</b> – copy value from a source field</li>
 * <li><b>template_param_x:constantValue</b> – assign constant value</li>
 * <li><b>template_param_x:@parameter</b> – assign dynamic ETL parameter</li>
 * <li><b>template_param_x:null</b> – explicitly assign <code>null</code></li>
 * <li><b>template_param_x:</b> – implicitly assign <code>null</code></li>
 * </ul>
 * </li>
 * <li><b>dstField:srcFieldOrValue</b> – Optional additional field mappings used
 * when creating the parent record in the destination database. Each parameter
 * defines how a field in the parent record should be populated.
 * <p>
 * Supported forms:
 * </p>
 * <ul>
 * <li><b>dstField:srcField</b> – copy the value from a field available in the
 * source data</li>
 * <li><b>dstField:constantValue</b> – assign a constant value</li>
 * <li><b>dstField:@parameter</b> – assign a dynamic ETL parameter value</li>
 * <li><b>dstField:null</b> – explicitly set the destination field to
 * <code>null</code></li>
 * <li><b>dstField:</b> – omit the value to implicitly assign
 * <code>null</code></li>
 * </ul>
 * </li>
 * <li><b>override_fields:field1,field2,...</b> – Defines which fields should be
 * recomputed and updated when an existing parent record is reused. By default,
 * existing parent records are reused as-is. When this parameter is defined,
 * only the specified fields are recalculated and overwritten using the same
 * transformation logic defined for parent creation.</li>
 * </ul>
 * <p>
 * Behavior:
 * </p>
 * <ol>
 * <li>Attempt to resolve the parent from the source database using
 * <code>parent_field_in_datasource_object</code>.</li>
 * <li>If the source parent exists, attempt to locate the corresponding record
 * in the destination.</li>
 * <li>If no destination parent is found and
 * <code>on_demand_check_condition</code> is defined, search for an already
 * existing parent previously created on demand.</li>
 * <li>If no existing parent is found, initialize the ETL item configuration
 * (optionally using a template and injected template parameters) and create or
 * migrate the parent on demand.</li>
 * <li>If an existing parent is reused and <code>override_fields</code> is
 * defined, recompute and update only the specified fields.</li>
 * <li>Return the parent primary key as the transformed value.</li>
 * </ol>
 * <p>
 * Example:
 * </p>
 *
 * <pre>
 * ParentOnDemandLoadTransformer(
 *     visit,
 *     parent_field_in_datasource_object:visit_id,
 *     on_demand_check_condition:patient_id=patient_id and date_started=encounter_datetime,
 *     template:visit_on_demand_template,
 *     template_param_patient_id:@patient_id,
 *     template_param_visit_date:@encounter_datetime,
 *     visit_type_id:42,
 *     date_started:encounter_datetime,
 *     location_id:@migration_location_id,
 *     date_stopped:null,
 *     indication_concept_id:
 * )
 * </pre>
 * <p>
 * In this example:
 * </p>
 * <ul>
 * <li>The parent record belongs to the <b>visit</b> table.</li>
 * <li>The source parent is resolved using the field <b>visit_id</b>.</li>
 * <li>If no mapped destination parent is found, the transformer checks for an
 * existing visit matching the provided condition.</li>
 * <li>The ETL configuration is initialized using the template
 * <b>visit_on_demand_template</b>.</li>
 * <li>The template parameters <b>patient_id</b> and <b>visit_date</b> are
 * dynamically injected.</li>
 * <li>The field <b>visit_type_id</b> receives the constant value
 * <b>42</b>.</li>
 * <li>The field <b>date_started</b> is populated from
 * <b>encounter_datetime</b>.</li>
 * <li>The field <b>location_id</b> is populated from the ETL parameter
 * <b>@migration_location_id</b>.</li>
 * <li>The field <b>date_stopped</b> is explicitly set to
 * <code>null</code>.</li>
 * <li>The field <b>indication_concept_id</b> is implicitly set to
 * <code>null</code>.</li>
 * </ul>
 * <p>
 * This transformer is intended for high-performance ETL scenarios where parent
 * records must be resolved or created dynamically during child record
 * transformation.
 * </p>
 */
public class ParentOnDemandLoadTransformer extends AbstractEtlFieldTransformer {

	protected final Object lock = new Object();

	protected final String[] listFields = { "override_fields" };

	protected static final Map<String, ParentOnDemandLoadTransformer> INSTANCES = new ConcurrentHashMap<>();

	private OnDemandInfo onDemandInfo;

	private final OnDemandParentService parentService = OnDemandParentService.getInstance();

	public ParentOnDemandLoadTransformer(OnDemandInfo onDemandInfo)
			throws FieldAvaliableInMultipleDataSources, DBException {

		super(onDemandInfo.getOriginalParameters(), onDemandInfo.getRelatedEtlTransformTarget(),
				onDemandInfo.getField());

		this.onDemandInfo = onDemandInfo;
	}

	@Override
	protected void loadParameters()
			throws InvalidDataSourceOnFieldDefifitionException, FieldAvaliableInMultipleDataSources, DBException {
		// We postpone the parameters loading from the super class as it is done from
		// onDemandInfo
	}

	public void setOnDemandInfo(OnDemandInfo onDemandInfo) {
		this.onDemandInfo = onDemandInfo;
	}

	public OnDemandInfo getOnDemandInfo() {
		return onDemandInfo;
	}

	@Override
	public EtlDestinationConfiguration getRelatedEtlTransformTarget() {
		return (EtlDestinationConfiguration) super.getRelatedEtlTransformTarget();
	}

	public static ParentOnDemandLoadTransformer getInstance(List<Object> parameters,
			EtlTransformTarget relatedEtlTransformTarget, TransformableField field) {

		String key = buildCacheKey(relatedEtlTransformTarget, field, parameters);

		return INSTANCES.computeIfAbsent(key, k -> {

			try {
				return new ParentOnDemandLoadTransformer(OnDemandInfo.create(parameters,
						(EtlDestinationConfiguration) relatedEtlTransformTarget, field));
			} catch (DBException e) {
				throw new EtlExceptionImpl(e);
			}
		});
	}

	@Override
	public List<String> getSkipRelationshipResolutionForFields() {
		return onDemandInfo.getSkipRelationshipResolutionForFields();
	}

	@Override
	public FieldTransformingInfo transform(EtlProcessor processor, EtlDatabaseObject srcObject,
			EtlDatabaseObject transformedRecord, List<EtlDatabaseObject> additionalSrcObjects, TransformableField field,
			ConnectorRecordReader<?> reader, ConnectorRecordWriter<?> writer)
			throws DBException, EtlTransformationException {
		traceTransformationInitialization(field);
		OpenConnection ownedSourceConnection = null;

		try {
			ConnectorResource onDemandSource = onDemandInfo.resolveSourceResource();
			ConnectorRecordReader<?> onDemandReader = reader;

			if (reader.getResource() == null || reader.getResource().getEndpoint() != onDemandSource.getEndpoint()) {
				ownedSourceConnection = getRelatedEtlTransformTarget().getRelatedEtlConf()
						.openResolvedSourceConnectorConnection(onDemandSource, onDemandInfo);
				onDemandReader = JdbcConnectorRuntimeAdapters.reader(ownedSourceConnection);
			}

			EtlDatabaseObject dstParent = parentService.retrieveOrCreate(this, processor, srcObject, transformedRecord,
					additionalSrcObjects, field, onDemandReader, writer);

			if (dstParent == null) {

				if (field.nullValueBehavior().abortProcess()) {
					throw new EtlTransformationException(
							"Error on transforming the parentDstRecord on " + getTransformerDsc(), srcObject,
							ActionOnEtlIssue.ABORT_PROCESS);
				}
			}

			return new FieldTransformingInfo(field, dstParent != null ? dstParent.getObjectId().asSimpleValue() : null,
					dstParent != null ? (EtlDataSource) dstParent.getRelatedConfiguration() : null);
		} finally {

			if (ownedSourceConnection != null) {
				ownedSourceConnection.markAsSuccessifullyTerminated();
				ownedSourceConnection.finalizeConnection(onDemandInfo);
			}
			traceTransformationFinalization(field);
		}

	}

	EtlDatabaseObject resolveSrcParent(EtlProcessor processor, EtlDatabaseObject srcObject,
			EtlDatabaseObject transformedRecord, List<EtlDatabaseObject> additionalSrcObjects,
			ConnectorRecordReader<?> reader, ConnectorRecordWriter<?> writer)
			throws EtlTransformationException, DBException {

		EtlDatabaseObject srcParent = null;

		if (this.getParentSourceIdMapping() != null) {

			FieldTransformingInfo fieldInfo = null;

			fieldInfo = this.getParentSourceIdMapping().getTransformerInstance().transform(processor, srcObject,
					transformedRecord, additionalSrcObjects, getParentSourceIdMapping(), reader, writer);

			if (fieldInfo != null && fieldInfo.getTransformedValue() != null) {
				JdbcTablePrimaryDataSourceConfiguration srcConf = loadSrcConfForExistingSrcParentIfNeeded(reader,
						writer);

				srcParent = DatabaseObjectDAO.getByOid(srcConf,
						Oid.fastCreate(srcConf, fieldInfo.getTransformedValue()),
						reader.unwrap(java.sql.Connection.class));

				if (srcParent == null) {
					throw new InconsistentStateException("The related srcValue (" + fieldInfo.getTransformedValue()
							+ ") does not represent a valid Src Object within " + getTransformerDsc());
				}
			}
		}

		return srcParent;
	}

	EtlDatabaseObject resolveParent(EtlProcessor processor, EtlDatabaseObject srcParent, EtlDatabaseObject srcObject,
			EtlDatabaseObject transformedRecord, List<EtlDatabaseObject> additionalSrcObjects,
			ConnectorRecordReader<?> reader, ConnectorRecordWriter<?> writer)
			throws EtlTransformationException, DBException {

		if (srcParent != null) {
			ensureEtlTransformTargetForExistingSrcParentInitialized(reader, writer);

			EtlObjectConfiguration bkp = srcParent.getRelatedConfiguration();

			srcParent.setRelatedConfiguration(getEtlTransformTargetForExistingSrcParent(reader, writer));

			EtlDatabaseObject dstObject = DatabaseObjectDAO.getByUniqueKeys(srcParent,
					writer.unwrap(java.sql.Connection.class));

			srcParent.setRelatedConfiguration(bkp);

			return dstObject;

		} else {
			return null;
		}
	}

	EtlDatabaseObject createParent(EtlProcessor processor, EtlDatabaseObject srcParent, EtlDatabaseObject srcObject,
			EtlDatabaseObject transformedRecord, List<EtlDatabaseObject> additionalSrcObjects, TransformableField field,
			ConnectorRecordReader<?> reader, ConnectorRecordWriter<?> writer) throws DBException {

		processor.logDebug("Performing on-demand creation of "
				+ this.loadSrcConfForNonExistingSrcParentIfNeeded(reader, writer).getTableName() + " For "
				+ srcObject.getRelatedConfiguration().getObjectName());

		EtlDestinationConfiguration etlTransformTarget = null;

		TransformationType transformationType = TransformationType.PRINCIPAL;

		if (usesTemplate()) {
			JdbcTablePrimaryDataSourceConfiguration srcConf = null;

			if (srcParent == null) {
				srcConf = loadSrcConfForNonExistingSrcParentIfNeeded(reader, writer);
			} else {
				srcConf = loadSrcConfForExistingSrcParentIfNeeded(reader, writer);
			}

			if (!srcConf.doNotUseAsDatasource()) {
				List<EtlDatabaseObject> recs;
				logTrace("Searching recs on demand for: " + this);

				recs = srcConf.searchRecords(null, srcObject, additionalSrcObjects, reader);

				logTrace("OnDemand Searching recs finalized: " + this);

				if (recs.isEmpty()) {
					throw new EtlExceptionImpl("No src record was returned with " + this);
				}

				srcParent = recs.get(0);
			} else {
			}
		}

		if (srcParent != null && sourceParentMayExists()) {
			this.ensureEtlTransformTargetForExistingSrcParentInitialized(reader, writer);

			etlTransformTarget = this.getEtlTransformTargetForExistingSrcParent(reader, writer);
		} else {
			this.ensureEtlTransformTargetForNonExistingSrcParentInitialized(false, reader, writer);

			etlTransformTarget = this.getEtlTransformTargetForNonExistingSrcParent(reader, writer);

			if (srcParent == null) {
				srcParent = srcObject.createACopy();
				srcParent.setAuxLoadObject(null);
			}

			transformationType = TransformationType.ON_DEMAND;
		}

		srcParent.setAuxLoadObject(!srcParent.hasAuxLoadObject() ? new ArrayList<>() : srcParent.getAuxLoadObject());
		srcParent.getAuxLoadObject().addAll(additionalSrcObjects);

		EtlLoadHelper loadHelper = EtlLoadHelper.fastLoadRecord(processor, srcParent, etlTransformTarget,
				transformationType, reader, writer);

		List<EtlDatabaseObject> migratedRecs = loadHelper.getAllSuccedTransformedObjects(etlTransformTarget);

		if (utilities.listHasElement(migratedRecs)) {
			return migratedRecs.get(0);
		}

		return null;

	}

	EtlDatabaseObject retrieveExistingOnDemandParent(EtlProcessor processor, EtlDatabaseObject srcObject,
			List<EtlDatabaseObject> srcObjects, ConnectorRecordReader<?> reader, ConnectorRecordWriter<?> writer)
			throws DBException, ForbiddenOperationException {

		if (!utilities.stringHasValue(this.getOnDemandCheckCondition())) {
			return null;
		}

		this.ensureEtlTransformTargetForNonExistingSrcParentInitialized(false, reader, writer);

		EtlDestinationConfiguration dstConf = this.getEtlTransformTargetForNonExistingSrcParent(reader, writer);

		List<EtlDatabaseObject> allObjs = srcObjects != null ? srcObjects
				: (srcObject != null ? utilities.parseToList(srcObject) : null);

		String onDemand = this.getOnDemandCheckCondition();

		logTrace(onDemand);

		PreparedQueryInfo p = this.prepareOnDemandParentLookup(allObjs, reader, writer);

		JdbcTablePrimaryDataSourceConfiguration srcConf = this.loadSrcConfForNonExistingSrcParentIfNeeded(reader,
				writer);

		return dstConf.getTableDataDestination().find(p.getPreparedQuery(),
				resolveDstValues(srcObject, p.getParameters(), srcConf, dstConf.getTableDataDestination(),
						reader.unwrap(java.sql.Connection.class), writer.unwrap(java.sql.Connection.class)),
				writer.unwrap(java.sql.Connection.class));
	}

	EtlDatabaseObject retrieveExistingParent_(EtlProcessor processor, EtlDatabaseObject srcParent,
			EtlDatabaseObject srcObject, EtlDatabaseObject transformedRecord,
			List<EtlDatabaseObject> additionalSrcObjects, ConnectorRecordReader<?> reader,
			ConnectorRecordWriter<?> writer) throws DBException {
		EtlDatabaseObject parent = srcParent != null
				? resolveParent(processor, srcParent, srcObject, transformedRecord, additionalSrcObjects, reader,
						writer)
				: null;

		return parent != null ? parent
				: retrieveExistingOnDemandParent(processor, srcObject, additionalSrcObjects, reader, writer);
	}

	String buildParentRequestKey(EtlDatabaseObject srcParent, EtlDatabaseObject srcObject,
			List<EtlDatabaseObject> additionalSrcObjects, ConnectorRecordReader<?> reader,
			ConnectorRecordWriter<?> writer) throws DBException {

		String keyPrefix = getRelatedEtlTransformTarget().getFullObjectName() + "->" + getParentTableName();

		if (utilities.stringHasValue(getOnDemandCheckCondition())) {
			ensureEtlTransformTargetForNonExistingSrcParentInitialized(false, reader, writer);

			JdbcTablePrimaryDataSourceConfiguration srcConf = loadSrcConfForNonExistingSrcParentIfNeeded(reader,
					writer);
			EtlDestinationConfiguration dstConf = this.getEtlTransformTargetForNonExistingSrcParent(reader, writer);

			List<EtlDatabaseObject> allObjects = additionalSrcObjects != null ? additionalSrcObjects
					: (srcObject != null ? utilities.parseToList(srcObject) : null);

			PreparedQueryInfo lookup = this.prepareOnDemandParentLookup(allObjects, reader, writer);

			Object[] values = this.resolveDstValues(srcObject, lookup.getParameters(), srcConf,
					dstConf.getTableDataDestination(), reader.unwrap(java.sql.Connection.class),
					writer.unwrap(java.sql.Connection.class));

			return keyPrefix + "|" + lookup.getPreparedQuery() + "|" + Arrays.deepToString(values);
		}

		if (srcParent != null && srcParent.getObjectId() != null) {
			return keyPrefix + "|src-parent|" + srcParent.getObjectId();
		}

		return keyPrefix;
	}

	private PreparedQueryInfo prepareOnDemandParentLookup(List<EtlDatabaseObject> sourceObjects,
			ConnectorRecordReader<?> reader, ConnectorRecordWriter<?> writer) throws DBException {
		return SQLUtilities.prepareQueryReplacingDataSourceElementsWithParams(getOnDemandCheckCondition(), null,
				sourceObjects, getRelatedEtlConf(), reader, writer);
	}

	EtlDestinationConfiguration getEtlTransformTargetForExistingSrcParent(ConnectorRecordReader<?> reader,
			ConnectorRecordWriter<?> writer) throws DBException {
		return this.getExistingParentItemConf().getDestinations().get(0);
	}

	protected EtlDestinationConfiguration getEtlTransformTargetForNonExistingSrcParent(ConnectorRecordReader<?> reader,
			ConnectorRecordWriter<?> writer) throws DBException {
		return this.getOnDemandCreateParentItemConf().getDestinations().get(0);
	}

	JdbcTablePrimaryDataSourceConfiguration loadSrcConfForNonExistingSrcParentIfNeeded(ConnectorRecordReader<?> reader,
			ConnectorRecordWriter<?> writer) throws DBException {
		ensureEtlItemConfForNonExistingSrcParentInitialized(reader, writer);

		return this.getOnDemandCreateParentItemConf().requireJdbcPrimaryDataSource();
	}

	JdbcTablePrimaryDataSourceConfiguration loadSrcConfForExistingSrcParentIfNeeded(ConnectorRecordReader<?> reader,
			ConnectorRecordWriter<?> writer) throws DBException {
		ensureEtlItemConfForExistingSrcParentInitialized(reader, writer);

		return this.getExistingParentItemConf().requireJdbcPrimaryDataSource();
	}

	protected void ensureEtlTransformTargetForNonExistingSrcParentInitialized(boolean skipFullLoad,
			ConnectorRecordReader<?> reader, ConnectorRecordWriter<?> writer) throws DBException {

		synchronized (lock) {
			this.ensureEtlItemConfForNonExistingSrcParentInitialized(reader, writer);

			EtlDestinationConfiguration etlTransformTarget = this.getEtlTransformTargetForNonExistingSrcParent(reader,
					writer);

			if (skipFullLoad && !etlTransformTarget.isFullLoaded()) {
				etlTransformTarget.getTableDataDestination()
						.tryToGenerateTableAlias(etlTransformTarget.getRelatedEtlConf());

				if (!usesTemplate()) {
					etlTransformTarget.setMapping(this.getOnDemandParentFieldMappings());
				}

				etlTransformTarget
						.addAllToAvaliableDataSource(this.relatedEtlTransformTarget.getAllAvaliableDataSource());
				etlTransformTarget
						.addAllToPreferredDataSource(this.relatedEtlTransformTarget.getAllPrefferredDataSource());
			} else if (!etlTransformTarget.isFullLoaded()) {

				if (!etlTransformTarget.isFullLoaded()) {

					if (!usesTemplate()) {
						etlTransformTarget.getPrimaryDataSource().requireJdbc().setDoNotUseAsDatasource(true);
						etlTransformTarget.setMapping(this.getOnDemandParentFieldMappings());
					}

					etlTransformTarget
							.addAllToAvaliableDataSource(this.relatedEtlTransformTarget.getAllAvaliableDataSource());
					etlTransformTarget
							.addAllToPreferredDataSource(this.relatedEtlTransformTarget.getAllPrefferredDataSource());

					etlTransformTarget.fullLoad(writer.unwrap(java.sql.Connection.class));

				}
			}
		}
	}

	public String getParentTableName() {
		return onDemandInfo.getParentTableName();
	}

	public String getParentSourceField() {
		return onDemandInfo.getParentSourceField();
	}

	public boolean usesTemplate() {
		return onDemandInfo.usesTemplate();
	}

	public FieldsMapping getParentSourceIdMapping() {
		return onDemandInfo.getParentSourceIdMapping();
	}

	public boolean sourceParentMayExists() {
		return this.onDemandInfo.sourceParentMayExists();
	}

	public String getOnDemandCheckCondition() {
		return this.onDemandInfo.getOnDemandCheckCondition();
	}

	public List<FieldsMapping> getOnDemandParentFieldMappings() {
		return this.onDemandInfo.getOnDemandParentFieldMappings();
	}

	public String getOverrideFieldsStr() {
		return onDemandInfo.getOverrideFieldsStr();
	}

	public List<FieldsMapping> getOverrideFields() {
		return onDemandInfo.getOverrideFields();
	}

	@Override
	public String getTemplateName() {
		return onDemandInfo.getTemplateName();
	}

	public Map<String, Object> getTemplateParams() {
		return onDemandInfo.getTemplateParams();
	}

	void ensureOverrideFieldsInitialized(ConnectorRecordReader<?> reader, ConnectorRecordWriter<?> writer)
			throws DBException {

		if (!existingSrcParentIsApplicable()) {
			throw new ForbiddenOperationException("The override fields are not applicable for this transformer!");
		}

		if (utilities.stringHasValue(this.onDemandInfo.getOverrideFieldsStr())) {

			synchronized (lock) {
				ensureEtlItemConfForNonExistingSrcParentInitialized(reader, writer);

				List<FieldsMapping> onDemandFields = getOnDemandParentFieldMappings() != null
						? getOnDemandParentFieldMappings()
						: getEtlTransformTargetForNonExistingSrcParent(reader, writer).getMapping();

				String[] toOverride = this.getOverrideFieldsStr().split(",");

				for (String to : toOverride) {
					FieldsMapping f = new FieldsMapping();
					f.setDstField(to);

					int i = onDemandFields.indexOf(f);

					if (i < 0) {
						throw new EtlExceptionImpl("The field to override '" + f.getDstField()
								+ "' is not listed on onDemandFields on transformer \n" + this);
					}

					if (this.getOverrideFieldsStr() == null) {
						this.onDemandInfo.setOverrideFields(new ArrayList<>());
					}

					this.getOverrideFields().add(onDemandFields.get(i));

				}
			}

		}
	}

	void ensureEtlTransformTargetForExistingSrcParentInitialized(ConnectorRecordReader<?> reader,
			ConnectorRecordWriter<?> writer) throws DBException {

		if (!sourceParentMayExists()) {
			throw new EtlExceptionImpl(
					"Error On " + this + "\nExisting SrcParent not applicable as no parentSourceIdMapping is defined!");
		}

		ensureEtlItemConfForExistingSrcParentInitialized(reader, writer);

		EtlDestinationConfiguration etlTransformTarget = this.getEtlTransformTargetForExistingSrcParent(reader, writer);

		if (!etlTransformTarget.isFullLoaded()) {

			synchronized (lock) {

				if (!etlTransformTarget.isFullLoaded()) {

					List<EtlDataSource> avaliableDataSource = null;
					List<EtlDataSource> preferredDataSource = null;

					if (this.getRelatedEtlTransformTarget().useSharedPKKey()
							&& etlTransformTarget.getTableDataDestination().getTableName()
									.equals(this.getRelatedEtlTransformTarget().getSharePkWith())) {

						preferredDataSource = new ArrayList<>();
						avaliableDataSource = new ArrayList<>();

						for (EtlDataSource p : this.relatedEtlTransformTarget.getAllAvaliableDataSource()) {

							if (p != this.relatedEtlTransformTarget.getPrimaryDataSource().requireJdbc()
									.getSharedKeyRefInfo(writer.unwrap(java.sql.Connection.class))) {
								avaliableDataSource.add(p);
							}
						}

						for (EtlDataSource p : this.relatedEtlTransformTarget.getAllPrefferredDataSource()) {

							if (p != this.relatedEtlTransformTarget.getPrimaryDataSource().requireJdbc()
									.getSharedKeyRefInfo(writer.unwrap(java.sql.Connection.class))) {
								preferredDataSource.add(p);
							}
						}

					} else {
						avaliableDataSource = this.relatedEtlTransformTarget.getAllAvaliableDataSource();
						preferredDataSource = this.relatedEtlTransformTarget.getAllPrefferredDataSource();

					}

					ensureOverrideFieldsInitialized(reader, writer);

					etlTransformTarget.setMapping(this.getOverrideFields());

					etlTransformTarget.addAllToAvaliableDataSource(avaliableDataSource);

					etlTransformTarget.addToPrefferedDataSource(etlTransformTarget.getPrimaryDataSource());
					etlTransformTarget.addAllToPreferredDataSource(preferredDataSource);

					etlTransformTarget.fullLoad(writer.unwrap(java.sql.Connection.class));
				}
			}
		}
	}

	protected void ensureEtlItemConfForNonExistingSrcParentInitialized(ConnectorRecordReader<?> reader,
			ConnectorRecordWriter<?> writer) throws DBException {

		if (this.getOnDemandCreateParentItemConf() == null) {

			synchronized (lock) {

				if (getOnDemandCreateParentItemConf() == null) {

					EtlItemConfiguration conf = this.generateEtlItemConf(reader, writer);

					this.onDemandInfo.setOnDemandCreateParentItemConf(conf);
				}
			}
		}
	}

	private EtlItemConfiguration generateEtlItemConf(ConnectorRecordReader<?> reader, ConnectorRecordWriter<?> writer)
			throws DBException {
		boolean useMainEtlTable = false;

		AbstractTableConfiguration parentConf = new GenericTableConfiguration(this.getParentTableName());

		try {
			parentConf.tryToLoadSchemaInfo(null, reader.unwrap(java.sql.Connection.class));
		} catch (DatabaseResourceDoesNotExists e) {

			if (this.getRelatedEtlTransformTarget().getRelatedEtlConf().hasDefaultEtlTable()) {

				parentConf = new GenericTableConfiguration(
						this.getRelatedEtlTransformTarget().getRelatedEtlConf().getDefaultSourceTable());

				useMainEtlTable = true;
			} else {
				throw new EtlConfException("The defined parentTableName [" + this.getParentTableName()
						+ "] cannot be found on the srcDb and no defaultEtlTable was configred with the EtlConfiguration. Error when loading transformer: "
						+ this);
			}
		}

		EtlChildItemConfiguration conf = EtlChildItemConfiguration.fastCreate(parentConf,
				reader.unwrap(java.sql.Connection.class));
		conf.setRelatedEtlConf(this.getRelatedEtlTransformTarget().getRelatedEtlConf());
		ConnectorResourceConfiguration principalDestinationResource = getRelatedEtlTransformTarget().getResource();
		conf.setGeneratedDestinationConnector(
				principalDestinationResource == null ? null : principalDestinationResource.getConnector());
		SourceResourceConfiguration sourceResource = new SourceResourceConfiguration();
		sourceResource.setConnector(onDemandInfo.getSourceResource().getConnector());
		// The fallback changes the physical source, while the requested parent remains the destination.
		sourceResource.setName(useMainEtlTable ? parentConf.getTableName() : onDemandInfo.getSourceResource().getName());
		sourceResource.setAlias(onDemandInfo.getSourceResource().getAlias());
		sourceResource.setProperties(onDemandInfo.getSourceResource().getProperties());
		conf.getSource().setConnector(sourceResource.getConnector());
		conf.getSource().setResource(sourceResource);

		EtlTemplateInfo template = usesTemplate() ? new EtlTemplateInfo(this.getTemplateName()) : null;

		if (template != null) {
			template.setParameters(this.getTemplateParams());
			conf.setSource(null);
			conf.setTemplate(template);

			conf.getRelatedEtlConf().trace("Template within transformer loaded!");
		} else if (useMainEtlTable) {
			org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration destination = new org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration();
			ConnectorResourceConfiguration resource = buildOnDemandDestinationResource();
			resource.setName(getParentTableName());
			destination.setResource(resource);
			destination.setTableDataDestination(new JdbcTableDestinationConfiguration(getParentTableName()));
			conf.setDestinations(utilities.parseToList(destination));
		}

		conf.setParentItemConf(this.getRelatedEtlTransformTarget().getParentConf());
		conf.setRelatedParentDstConfName(this.getRelatedEtlTransformTarget().getAlias());

		conf.setDoNotFullLoadDestinations(true);

		conf.init(relatedEtlTransformTarget.getRelatedEtlConf(), false, reader.unwrap(java.sql.Connection.class));

		conf.init(getRelatedEtlConf(), false, reader.unwrap(java.sql.Connection.class));

		conf.fullLoad(relatedEtlTransformTarget.getRelatedEtlConf().getOperations().get(0));

		for (JdbcTableDestinationConfiguration dstC : conf.getJdbcDestinations()) {
			dstC.setUnmappedFieldBehavior(this.onDemandInfo.unmappedFieldBehavior());
			dstC.setMappingResolutionStrategy(this.onDemandInfo.getMappingResolutionStrategy());
			dstC.setOnMultipleDataSourceWithSameName(ActionOnEtlIssue.USE_LAST);
			dstC.setAutoIncrementHandlingType(onDemandInfo.getAutoIncrementHandlingType());
		}

		return conf;
	}

	private ConnectorResourceConfiguration buildOnDemandDestinationResource() {
		ConnectorResourceConfiguration resource = new ConnectorResourceConfiguration();
		ConnectorResourceConfiguration principal = getRelatedEtlTransformTarget().getResource();

		if (principal != null) {
			resource.setConnector(principal.getConnector());
			resource.setProperties(principal.getProperties());
		}
		resource.setName(getParentTableName());
		resource.setAlias(onDemandInfo.getTableAlias());
		return resource;
	}

	boolean existingSrcParentIsApplicable() {
		return this.getParentSourceIdMapping() != null;
	}

	void ensureEtlItemConfForExistingSrcParentInitialized(ConnectorRecordReader<?> reader,
			ConnectorRecordWriter<?> writer) throws DBException {

		if (this.getParentSourceIdMapping() == null) {
			throw new EtlExceptionImpl("Existing SrcParent not applicable as no parentSourceIdMapping is defined!");
		}

		if (this.getExistingParentItemConf() == null) {

			synchronized (lock) {

				if (getExistingParentItemConf() == null) {

					EtlItemConfiguration conf = generateEtlItemConf(reader, writer);

					this.onDemandInfo.setExistingParentItemConf(conf);
				}
			}
		}
	}

	@Override
	public void init() throws DBException {
		OpenConnection srcConn = null;
		OpenConnection dstConn = null;

		try {
			ConnectorResource sourceResource = this.onDemandInfo.resolveSourceResource();

			srcConn = getRelatedEtlTransformTarget().getRelatedEtlConf()
					.openResolvedSourceConnectorConnection(sourceResource, this);
			dstConn = getRelatedEtlTransformTarget().openConnection(this);

			ConnectorRecordReader<?> reader = JdbcConnectorRuntimeAdapters.reader(srcConn);
			ConnectorRecordWriter<?> writer = JdbcConnectorRuntimeAdapters.writer(dstConn);

			if (sourceParentMayExists()) {
				this.ensureEtlTransformTargetForExistingSrcParentInitialized(reader, writer);
			}

			this.ensureEtlTransformTargetForNonExistingSrcParentInitialized(true, reader, writer);

			srcConn.markAsSuccessifullyTerminated();
			dstConn.markAsSuccessifullyTerminated();
		} finally {

			if (srcConn != null) {
				this.finalizeConnection(dstConn, this);
			}

			if (dstConn != null) {
				this.finalizeConnection(dstConn, this);
			}
		}
	}

	public EtlItemConfiguration getExistingParentItemConf() {
		return onDemandInfo.getExistingParentItemConf();
	}

	public EtlItemConfiguration getOnDemandCreateParentItemConf() {
		return onDemandInfo.getOnDemandCreateParentItemConf();
	}
}
