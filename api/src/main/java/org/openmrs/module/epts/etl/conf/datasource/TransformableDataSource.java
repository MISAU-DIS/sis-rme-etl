package org.openmrs.module.epts.etl.conf.datasource;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import org.openmrs.module.epts.etl.conf.AbstractEtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.ChildTable;
import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.EtlTemplateInfo;
import org.openmrs.module.epts.etl.conf.Extension;
import org.openmrs.module.epts.etl.conf.UniqueKeyInfo;
import org.openmrs.module.epts.etl.conf.interfaces.EtlAdditionalDataSource;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataSource;
import org.openmrs.module.epts.etl.conf.interfaces.EtlSrcConf;
import org.openmrs.module.epts.etl.conf.interfaces.EtlTransformTarget;
import org.openmrs.module.epts.etl.conf.interfaces.JavaObjectFieldsValuesGenerator;
import org.openmrs.module.epts.etl.conf.interfaces.ParentTable;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.conf.types.FieldMappingResolutionStrategy;
import org.openmrs.module.epts.etl.conf.types.ObjectLanguageType;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;
import org.openmrs.module.epts.etl.controller.conf.tablemapping.FieldsMapping;
import org.openmrs.module.epts.etl.etl.processor.EtlProcessor;
import org.openmrs.module.epts.etl.etl.processor.transformer.FieldTransformingInfo;
import org.openmrs.module.epts.etl.etl.processor.transformer.SimpleValueTransformer;
import org.openmrs.module.epts.etl.exceptions.DatabaseResourceDoesNotExists;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.EtlTransformationException;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.exceptions.PojoNotFoundException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.pojo.generic.DatabaseObjectLoaderHelper;
import org.openmrs.module.epts.etl.model.pojo.generic.GenericDatabaseObject;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

import com.fasterxml.jackson.annotation.JsonIgnore;

public class TransformableDataSource extends AbstractEtlDataConfiguration
		implements EtlAdditionalDataSource, EtlSrcConf, EtlTransformTarget {

	private ConnectorResourceConfiguration resource;

	private transient ConnectorResource resolvedResource;

	private String name;

	private ObjectLanguageType objectLanguage;

	private List<TransformableDataSourceField> objectFields;

	private Boolean fullLoaded;

	private PrimaryDataSourceConfiguration relatedPrimaryDataSource;

	private Boolean required;

	private String fieldsValuesGenerator;

	private JavaObjectFieldsValuesGenerator fieldsValuesGeneratorInstance;

	private EtlTemplateInfo template;

	private List<String> dynamicElements;

	private List<String> prefferredDataSource;

	private List<EtlDataSource> allAvaliableDataSource;

	private List<EtlDataSource> allNotPrefferredDataSource;

	private List<EtlDataSource> allPrefferredDataSource;

	private List<FieldsMapping> allMapping;

	private ActionOnEtlIssue onMultipleDataSourceForSameMapping;

	private Boolean loadedDataSourceInfo;

	private ActionOnEtlIssue unmappedFieldBehavior;

	/**
	 * Defines how field mappings should be resolved for this destination
	 * configuration.
	 * <p>
	 * The ETL engine supports both manually configured mappings and automatically
	 * inferred mappings. This strategy determines whether the engine should use
	 * only manual mappings, only automatic mappings, or manual mappings followed by
	 * automatic inference for unmapped fields.
	 * </p>
	 * <p>
	 * If not specified, the default strategy is
	 * {@link FieldMappingResolutionStrategy#MANUAL_THEN_AUTO}.
	 * </p>
	 */
	private FieldMappingResolutionStrategy mappingResolutionStrategy;

	private String applyCondition;

	private List<String> excludedFieldsFromObjectDesc;

	private ActionOnEtlIssue incompleteMappingBehavior;

	private Class<? extends EtlDatabaseObject> etlRecordClass;

	public TransformableDataSource() {
		this.onMultipleDataSourceForSameMapping = ActionOnEtlIssue.USE_LAST;
	}

	@Override
	public ConnectorResourceConfiguration getResource() {
		return this.resource;
	}

	@Override
	public void setResource(ConnectorResourceConfiguration resource) {
		this.resource = resource;
	}

	@Override
	@JsonIgnore
	public ConnectorResource getResolvedResource() {
		return this.resolvedResource;
	}

	@Override
	@JsonIgnore
	public void setResolvedResource(ConnectorResource resolvedResource) {
		this.resolvedResource = resolvedResource;
	}

	@Override
	public String getName() {
		return this.name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public ObjectLanguageType getObjectLanguage() {
		return this.objectLanguage;
	}

	public void setObjectLanguage(ObjectLanguageType objectLanguage) {
		this.objectLanguage = objectLanguage;
	}

	public List<TransformableDataSourceField> getObjectFields() {
		return this.objectFields;
	}

	public void setObjectFields(List<TransformableDataSourceField> objectFields) {
		this.objectFields = objectFields;
	}

	@Override
	public Boolean isFullLoaded() {
		return isTrue(this.fullLoaded);
	}

	public Boolean getFullLoaded() {
		return this.fullLoaded;
	}

	public void setFullLoaded(Boolean fullLoaded) {
		this.fullLoaded = fullLoaded;
	}

	@Override
	public PrimaryDataSourceConfiguration getRelatedPrimaryDataSource() {
		return this.relatedPrimaryDataSource;
	}

	@Override
	public void setRelatedPrimaryDataSource(PrimaryDataSourceConfiguration primaryDataSource) {
		this.relatedPrimaryDataSource = primaryDataSource;
	}

	@Override
	public Boolean isRequired() {
		return isTrue(this.required);
	}

	public Boolean getRequired() {
		return this.required;
	}

	public void setRequired(Boolean required) {
		this.required = required;
	}

	public String getFieldsValuesGenerator() {
		return this.fieldsValuesGenerator;
	}

	public void setFieldsValuesGenerator(String fieldsValuesGenerator) {
		this.fieldsValuesGenerator = fieldsValuesGenerator;
	}

	public JavaObjectFieldsValuesGenerator getFieldsValuesGeneratorInstance() {
		return this.fieldsValuesGeneratorInstance;
	}

	public void setFieldsValuesGeneratorInstance(JavaObjectFieldsValuesGenerator fieldsValuesGeneratorInstance) {
		this.fieldsValuesGeneratorInstance = fieldsValuesGeneratorInstance;
	}

	@Override
	public EtlTemplateInfo getTemplate() {
		return this.template;
	}

	@Override
	public void setTemplate(EtlTemplateInfo template) {
		this.template = template;
	}

	@Override
	public List<String> getDynamicElements() {
		return this.dynamicElements;
	}

	public void setDynamicElements(List<String> dynamicElements) {
		this.dynamicElements = dynamicElements;
	}

	public List<String> getPrefferredDataSource() {
		return this.prefferredDataSource;
	}

	public void setPrefferredDataSource(List<String> prefferredDataSource) {
		this.prefferredDataSource = prefferredDataSource;
	}

	@Override
	public List<EtlDataSource> getAllAvaliableDataSource() {
		return this.allAvaliableDataSource;
	}

	@Override
	public void setAllAvaliableDataSource(List<EtlDataSource> allAvaliableDataSource) {
		this.allAvaliableDataSource = allAvaliableDataSource;
	}

	@Override
	public List<EtlDataSource> getAllNotPrefferredDataSource() {
		return this.allNotPrefferredDataSource;
	}

	@Override
	public void setAllNotPrefferredDataSource(List<EtlDataSource> allNotPrefferredDataSource) {
		this.allNotPrefferredDataSource = allNotPrefferredDataSource;
	}

	@Override
	public List<EtlDataSource> getAllPrefferredDataSource() {
		return this.allPrefferredDataSource;
	}

	@Override
	public void setAllPrefferredDataSource(List<EtlDataSource> allPrefferredDataSource) {
		this.allPrefferredDataSource = allPrefferredDataSource;
	}

	@Override
	public List<FieldsMapping> getAllMapping() {
		return this.allMapping;
	}

	@Override
	public void setAllMapping(List<FieldsMapping> allMapping) {
		this.allMapping = allMapping;
	}

	public ActionOnEtlIssue getOnMultipleDataSourceForSameMapping() {
		return this.onMultipleDataSourceForSameMapping;
	}

	public void setOnMultipleDataSourceForSameMapping(ActionOnEtlIssue onMultipleDataSourceForSameMapping) {
		this.onMultipleDataSourceForSameMapping = onMultipleDataSourceForSameMapping;
	}

	@Override
	public Boolean isLoadedDataSourceInfo() {
		return isTrue(this.loadedDataSourceInfo);
	}

	public ActionOnEtlIssue getUnmappedFieldBehavior() {
		return this.unmappedFieldBehavior;
	}

	public void setUnmappedFieldBehavior(ActionOnEtlIssue unmappedFieldBehavior) {

		if (unmappedFieldBehavior != null && !unmappedFieldBehavior.allowedOnMissingFieldsMapping()) {
			throw new EtlConfException("Value not allowed unmappedFieldBehavior [" + unmappedFieldBehavior + "]");
		}

		this.unmappedFieldBehavior = unmappedFieldBehavior;
	}

	public FieldMappingResolutionStrategy getMappingResolutionStrategy() {
		return this.mappingResolutionStrategy;
	}

	public void setMappingResolutionStrategy(FieldMappingResolutionStrategy mappingResolutionStrategy) {
		this.mappingResolutionStrategy = mappingResolutionStrategy;
	}

	public String getApplyCondition() {
		return this.applyCondition;
	}

	public void setApplyCondition(String applyCondition) {
		this.applyCondition = applyCondition;
	}

	@Override
	public List<String> getExcludedFieldsFromObjectDesc() {
		return this.excludedFieldsFromObjectDesc;
	}

	public void setExcludedFieldsFromObjectDesc(List<String> excludedFieldsFromObjectDesc) {
		this.excludedFieldsFromObjectDesc = excludedFieldsFromObjectDesc;
	}

	public ActionOnEtlIssue getIncompleteMappingBehavior() {
		return this.incompleteMappingBehavior;
	}

	public void setIncompleteMappingBehavior(ActionOnEtlIssue incompleteMappingBehavior) {
		this.incompleteMappingBehavior = incompleteMappingBehavior;
	}

	@Override
	public Class<? extends EtlDatabaseObject> getEtlRecordClass() throws ForbiddenOperationException {
		return this.etlRecordClass;
	}

	@Override
	public void setEtlRecordClass(Class<? extends EtlDatabaseObject> syncRecordClass) {
		this.etlRecordClass = syncRecordClass;
	}

	@Override
	public EtlConfiguration getRelatedEtlConf() {
		return this.relatedPrimaryDataSource.getRelatedEtlConf();
	}

	@Override
	public EtlDataConfiguration getParentConf() {
		return this.relatedPrimaryDataSource;
	}

	@Override
	public String getObjectName() {
		return this.name;
	}

	@SuppressWarnings("unchecked")
	@Override
	public List<? extends Field> getFields() {
		return this.objectFields;
	}

	@Override
	public UniqueKeyInfo getPrimaryKey() {
		return null;
	}

	@Override
	public String getSharePkWith() {
		return null;
	}

	@Override
	public Boolean isMetadata() {
		return false_();
	}

	@Override
	public Boolean isAutoIncrementId() {
		return true;
	}

	@Override
	public DBConnectionInfo getRelatedConnInfo() {
		return this.relatedPrimaryDataSource.getRelatedConnInfo();
	}

	@Override
	public Boolean isDestinationInstallationType() {
		return false_();
	}

	@Override
	public List<ParentTable> getParentRefInfo() {
		return null;
	}

	@Override
	public List<ChildTable> getChildRefInfo() {
		return null;
	}

	@Override
	public DatabaseObjectLoaderHelper getLoadHealper() {
		return null;
	}

	@Override
	public Boolean isMustLoadChildrenInfo() {
		return false_();
	}

	@Override
	public String getAlias() {
		return this.getName();
	}

	@Override
	public List<Extension> getExtension() {
		return null;
	}

	@Override
	public void setExtension(List<Extension> extension) {
	}

	@Override
	public String getQuery() {
		return null;
	}

	@Override
	public ActionOnEtlIssue getGeneralBehaviourOnEtlException() {
		return this.getRelatedEtlConf().getGeneralBehaviourOnEtlException();
	}

	@Override
	public PreparedQuery getDefaultPreparedQuery() {
		throw new ForbiddenOperationException("Forbiden Method");
	}

	@Override
	public void setDefaultPreparedQuery(PreparedQuery defaultPreparedQuery) {
		throw new ForbiddenOperationException("Forbiden Method");
	}

	@Override
	public PrimaryDataSourceConfiguration getPrimaryDataSource() {
		return this.relatedPrimaryDataSource;
	}

	@Override
	public void setMapping(List<FieldsMapping> mapping) {
	}

	@Override
	public String getCondition() {
		return this.getApplyCondition();
	}

	@Override
	public List<String> getIgnorableFields() {
		return null;
	}

	@Override
	public ActionOnEtlIssue unmappedFieldBehavior() {
		return this.getUnmappedFieldBehavior();
	}

	@Override
	public synchronized void fullLoad() throws DBException {
		this.fullLoad(null);
	}

	public Boolean hasObjectFields() {
		return utilities.listHasElement(this.getObjectFields());
	}

	@Override
	public synchronized void fullLoad(Connection conn) throws DBException {

		if (this.isFullLoaded()) {
			return;
		}

		if (!this.hasUnmappedFieldBehavior()) {
			this.setUnmappedFieldBehavior(ActionOnEtlIssue.IGNORE);
		}

		if (this.hasIncompleteMappingBehavior()) {
			this.getIncompleteMappingBehavior().validateOnIncompleteMapping("incompleteMappingBehavior");
		}

		this.loadDataSourceInfo(conn);

		this.tryToLoadFieldValueGenerator();

		if (this.hasObjectFields()) {

			for (TransformableDataSourceField field : this.getObjectFields()) {
				FieldsMapping auxFieldMapping;

				field.setParent(this);

				auxFieldMapping = FieldsMapping.fastCreate(this, field, conn);

				if (auxFieldMapping.hasDataSourceName()) {
					field.setValue(null);
					field.setSrcField(null);

					field.setAuxFieldMapping(auxFieldMapping);

					field.setTransformer(SimpleValueTransformer.class.getCanonicalName());
					field.setTransformerInstance(SimpleValueTransformer.getInstance(null, this, field));
				}

				field.loadType(this, this);
			}
		} else {
			throw new ForbiddenOperationException(
					"You must specify the 'objectFields' on extraObjectDataSource configuration (" + this.getName()
							+ ")");
		}

		try {
			this.setEtlRecordClass(this.generateEtlRecordClass(this.requireEtlSide()));
		} catch (PojoNotFoundException e) {
		}

		this.setFullLoaded(true);
	}

	@Override
	public String generateClassName() {
		return this.generateClassName(this.name + "_transformable_data_source");
	}

	private String generateClassName(String tableName) {
		String[] nameParts = tableName.split("_");

		String className = utilities.capitalize(nameParts[0]);

		for (int i = 1; i < nameParts.length; i++) {
			className += utilities.capitalize(nameParts[i]);
		}

		return className + "VO";
	}

	@Override
	public Boolean hasPK() {
		return false_();
	}

	@Override
	public Boolean hasPK(Connection conn) throws DBException {
		return false_();
	}

	@Override
	public void generateRelatedPojoClass(EtlSide connInfo, Boolean fullClass) {
	}

	@Override
	public String generateSelectFromQuery() {
		return null;
	}

	@Override
	public Class<? extends EtlDatabaseObject> generateEtlRecordClass(EtlSide side) throws PojoNotFoundException {

		try {
			return EtlAdditionalDataSource.super.generateEtlRecordClass(side);
		} catch (PojoNotFoundException e) {
			this.setEtlRecordClass(GenericDatabaseObject.class);
		}

		return this.getEtlRecordClass();
	}

	@Override
	public EtlDatabaseObject loadRelatedSrcObject(EtlProcessor processor, EtlDatabaseObject srcObject,
			EtlDatabaseObject dstObject, List<EtlDatabaseObject> avaliableSrcObjects, ConnectorRecordReader<?> reader)
			throws DBException {
		Connection conn = reader.unwrap(Connection.class);
		Map<String, FieldTransformingInfo> values;
		EtlDatabaseObject obj;

		if (avaliableSrcObjects != null) {

			if (!this.shouldBeProcessed(srcObject, new LinkedHashSet<>(avaliableSrcObjects), reader,
					org.openmrs.module.epts.etl.connector.jdbc.JdbcConnectorRuntimeAdapters.writer(conn))) {
				return null;
			}
		}

		values = this.getFieldsValuesGeneratorInstance().generateObjectFields(processor, srcObject, dstObject, this,
				avaliableSrcObjects, conn, conn);

		if (values == null || values.isEmpty()) {
			srcObject.getRelatedConfiguration().getRelatedEtlConf().err(
					"A transformable DataSource returned null values for fields. Src object:{} Dst Object:", srcObject,
					dstObject);

			throw new EtlTransformationException(
					"A transformable DataSource returned null values for fields. Src object: " + srcObject
							+ ", dstObject: " + dstObject);
		}

		obj = this.newInstance();

		for (TransformableDataSourceField field : this.getObjectFields()) {
			FieldTransformingInfo valueInfo = values.get(field.getName());

			if (valueInfo != null) {
				obj.setFieldValue(field.getName(), valueInfo.getTransformedValue());

				obj.getField(field.getName()).setTransformingInfo(valueInfo);
			} else {
				valueInfo = new FieldTransformingInfo(field, null, null);
			}

			valueInfo.setTransformationDatasource(this);
		}

		return obj;
	}

	public Boolean hasFieldsValuesGenerator() {
		return utilities.stringHasValue(this.fieldsValuesGenerator);
	}

	@SuppressWarnings({ "unchecked", "deprecation" })
	public void tryToLoadFieldValueGenerator() {

		if (this.hasFieldsValuesGenerator()) {

			try {
				ClassLoader loader = JavaObjectFieldsValuesGenerator.class.getClassLoader();

				Class<? extends JavaObjectFieldsValuesGenerator> transformerClazz = (Class<? extends JavaObjectFieldsValuesGenerator>) loader
						.loadClass(this.getFieldsValuesGenerator());

				this.setFieldsValuesGeneratorInstance(transformerClazz.newInstance());
			} catch (Exception e) {
				throw new ForbiddenOperationException("Error loading fields generator class ["
						+ this.getFieldsValuesGenerator() + "]!!! " + e.getLocalizedMessage());
			}
		} else {
			this.setFieldsValuesGenerator((DefaultObjectFieldsValuesGenerator.class.getCanonicalName()));

			this.setFieldsValuesGeneratorInstance(DefaultObjectFieldsValuesGenerator.getInstance());
		}
	}

	@Override
	public TableConfiguration findFullConfiguredConfInAllRelatedTable(String fullTableName, List<Integer> a) {
		return null;
	}

	public void clone(TransformableDataSource toCloneFrom, PrimaryDataSourceConfiguration relatedPrimaryDataSource,
			Connection conn) throws DBException {
		this.setName(toCloneFrom.getName());
		this.setRelatedPrimaryDataSource(relatedPrimaryDataSource);
		this.setRequired(toCloneFrom.isRequired());

		this.setObjectLanguage(toCloneFrom.getObjectLanguage());

		this.setObjectFields(TransformableDataSourceField.cloneAll_(toCloneFrom.getObjectFields(), this));
		this.setRelatedPrimaryDataSource(relatedPrimaryDataSource);
		this.setRequired(toCloneFrom.isRequired());
		this.setFieldsValuesGenerator(toCloneFrom.getFieldsValuesGenerator());
		this.setFieldsValuesGeneratorInstance(toCloneFrom.getFieldsValuesGeneratorInstance());
		this.setResource(toCloneFrom.getResource() == null ? null : toCloneFrom.getResource().copy());
	}

	@Override
	public void tryToReplacePlaceholders(EtlDatabaseObject schemaInfoSrc) {
		DataSourceField.tryToReplacePlaceholders(this.getObjectFields(), schemaInfoSrc);
	}

	@Override
	public String toString() {
		String fields = this.objectFields != null ? this.objectFields.toString() : "";

		fields = utilities.stringHasValue(fields) ? "(" + fields + ")" : "";

		return this.getName() + fields;
	}

	@Override
	public void tryToLoadSchemaInfo(EtlDatabaseObject schemaInfoSrc, Connection conn)
			throws DBException, ForbiddenOperationException, DatabaseResourceDoesNotExists {
	}

	@Override
	public void setParentConf(EtlDataConfiguration relatedParent) {

		if (!(relatedParent instanceof PrimaryDataSourceConfiguration)) {
			throw new ForbiddenOperationException(
					"The parent of TransformableDataSource must be a primary data source");
		}
		this.relatedPrimaryDataSource = (PrimaryDataSourceConfiguration) relatedParent;
	}

	@Override
	public void loadDataSourceInfo(Connection conn) throws DBException {
		org.openmrs.module.epts.etl.conf.EtlItemConfiguration item;

		this.addToAvaliableDataSource((EtlDataSource) this.relatedPrimaryDataSource);
		this.addAllToAvaliableDataSource(
				this.relatedPrimaryDataSource.getParentSource().getAvailableAdditionalDataSources());
		item = this.relatedPrimaryDataSource.getParentItemConfiguration();

		if (item instanceof org.openmrs.module.epts.etl.conf.EtlChildItemConfiguration) {
			this.addAllToAvaliableDataSource(item.collectAllAvaliableDataSources(conn));
		}

		this.setAllNotPrefferredDataSource(this.getAllAvaliableDataSource());
	}

	@Override
	public ActionOnEtlIssue onMultipleDataSourceForSameMapping() {
		return this.onMultipleDataSourceForSameMapping;
	}

	@Override
	public String applyCondition() {
		return null;
	}

	@Override
	public EtlDatabaseObject getTargetDefaultObject(Connection srcConn, Connection dstConn) throws DBException {
		throw new ForbiddenOperationException("Default Target Object is not Allowed!");
	}

	@Override
	public FieldMappingResolutionStrategy mappingResolutionStrategy() {
		return this.mappingResolutionStrategy;
	}

	@Override
	public TableConfiguration retrieveRelatedTableConf() {
		return null;
	}

	public static List<TransformableDataSource> cloneAll(List<TransformableDataSource> allToCloneFrom,
			PrimaryDataSourceConfiguration relatedPrimaryDataSource, Connection conn) throws DBException {

		List<TransformableDataSource> allCloned = null;

		if (utilities.listHasElement(allToCloneFrom)) {
			allCloned = new ArrayList<>(allToCloneFrom.size());

			for (TransformableDataSource aux : allToCloneFrom) {
				TransformableDataSource cloned = new TransformableDataSource();

				cloned.clone(aux, relatedPrimaryDataSource, conn);

				allCloned.add(cloned);
			}
		}

		return allCloned;
	}

	public static void tryToReplacePlaceholders(List<TransformableDataSource> extraObjectDataSource,
			EtlDatabaseObject schemaInfoSrc) {

		if (utilities.listHasElement(extraObjectDataSource)) {

			for (TransformableDataSource a : extraObjectDataSource) {
				a.tryToReplacePlaceholders(schemaInfoSrc);
			}
		}

	}
}
