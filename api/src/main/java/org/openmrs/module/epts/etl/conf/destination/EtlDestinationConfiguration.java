package org.openmrs.module.epts.etl.conf.destination;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.openmrs.module.epts.etl.conf.AbstractEtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.AbstractTableConfiguration;
import org.openmrs.module.epts.etl.conf.ChildTable;
import org.openmrs.module.epts.etl.conf.EtlChildItemConfiguration;
import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.EtlItemConfiguration;
import org.openmrs.module.epts.etl.conf.IdGeneratorManager;
import org.openmrs.module.epts.etl.conf.JdbcTableDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.Key;
import org.openmrs.module.epts.etl.conf.PrimaryKey;
import org.openmrs.module.epts.etl.conf.UniqueKeyInfo;
import org.openmrs.module.epts.etl.conf.datasource.PreparedQuery;
import org.openmrs.module.epts.etl.conf.datasource.PrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.ConditionalEtlElement;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataSource;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDstConf;
import org.openmrs.module.epts.etl.conf.interfaces.EtlItemConfigurationComponent;
import org.openmrs.module.epts.etl.conf.interfaces.EtlTransformTarget;
import org.openmrs.module.epts.etl.conf.interfaces.ParentTable;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.conf.types.ActionOnLoad;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.conf.types.FieldMappingResolutionStrategy;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;
import org.openmrs.module.epts.etl.connector.file.FileConnectorRecordWriter;
import org.openmrs.module.epts.etl.controller.conf.tablemapping.FieldsMapping;
import org.openmrs.module.epts.etl.etl.processor.transformer.DefaultRecordTransformer;
import org.openmrs.module.epts.etl.etl.processor.transformer.EtlRecordTransformer;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.FieldAvaliableInMultipleDataSources;
import org.openmrs.module.epts.etl.exceptions.FieldsMappingException;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.exceptions.IncompleteFieldsMappingException;
import org.openmrs.module.epts.etl.exceptions.InvalidDataSourceOnFieldDefifitionException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.pojo.generic.DatabaseObjectDAO;
import org.openmrs.module.epts.etl.model.pojo.generic.DatabaseObjectLoaderHelper;
import org.openmrs.module.epts.etl.model.pojo.generic.EtlObjectConfiguration;
import org.openmrs.module.epts.etl.utilities.ObjectMapperProvider;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Connector-neutral aggregate for one ETL destination. It is a complete logical
 * transformation target and may optionally infer one physical adapter.
 */
public class EtlDestinationConfiguration extends AbstractEtlDataConfiguration
		implements EtlTransformTarget, EtlDataSource, EtlDstConf, EtlItemConfigurationComponent, ConditionalEtlElement {

	private ConnectorResourceConfiguration resource;
	private JdbcTableDestinationConfiguration tableDataDestination;
	private JsonDestinationConfiguration jsonDataDestination;
	private CsvDestinationConfiguration csvDataDestination;
	private SqlDumpDestinationConfiguration sqlDataDestination;
	private ConsoleDestinationConfiguration consoleDataDestination;
	private List<Field> fields;
	private PrimaryKey primaryKey;
	private List<FieldsMapping> joinFields;
	private List<List<FieldsMapping>> generatedJoinFields;
	private List<FieldsMapping> mapping;
	private List<FieldsMapping> allMapping;
	private List<String> excludedFields;
	private List<String> ignorableFields;
	private List<String> patchFields;
	private List<String> preferredDataSource;
	private ActionOnEtlIssue unmappedFieldBehavior;
	private String transformer;
	private Boolean includeAllFieldsFromDataSource;
	private String applyCondition;
	private ActionOnEtlIssue onMultipleDataSourceForSameMapping;
	private ActionOnEtlIssue onMultipleDataSourceWithSameName;
	private Boolean useAsDataSource;
	private Boolean ignoreNoDstIssue;
	private FieldMappingResolutionStrategy mappingResolutionStrategy;
	private ActionOnEtlIssue onMissingRequiredSrcObject;
	private Boolean allowDuplicateDestinationMappings;
	private ActionOnLoad identifiedRecordAction;
	private ActionOnEtlIssue incompleteMappingBehavior;
	private Boolean disabled;
	private PreparedQuery defaultPreparedQuery;
	private Boolean loadedDataSourceInfo;
	private Boolean fullLoaded;
	private Boolean mustLoadChildrenInfo;
	private Boolean fieldsMappingAlreadyGenerated;
	private Integer primaryKeyInitialIncrementValue;
	@JsonIgnore
	private transient Class<? extends EtlDatabaseObject> etlRecordClass;
	@JsonIgnore
	private transient DatabaseObjectLoaderHelper loadHelper;
	@JsonIgnore
	private transient EtlRecordTransformer transformerInstance;
	@JsonIgnore
	private transient EtlDatabaseObject targetDefaultObject;
	@JsonIgnore
	private transient List<EtlDataSource> allAvailableDataSource;
	@JsonIgnore
	private transient List<EtlDataSource> allPreferredDataSource;
	@JsonIgnore
	private transient List<EtlDataSource> allNotPreferredDataSource;
	@JsonIgnore
	private transient DestinationDataConfiguration destinationDataConfiguration;
	@JsonIgnore
	private transient ConnectorResource resolvedResource;
	@JsonIgnore
	private transient volatile IdGeneratorManager idGeneratorManager;
	@JsonIgnore
	private transient EtlItemConfiguration parentItem;
	private ActionOnEtlIssue inconsistencyBehavior;
	private transient boolean flatResourceConfigured;
	private transient boolean nestedResourceConfigured;

	public EtlDestinationConfiguration() {
		this.setEtlSide(EtlSide.DST);
		this.onMultipleDataSourceForSameMapping = ActionOnEtlIssue.ABORT_PROCESS;
		this.onMultipleDataSourceWithSameName = ActionOnEtlIssue.ABORT_PROCESS;
		this.useAsDataSource = Boolean.FALSE;
	}

	@Override
	public ConnectorResourceConfiguration getResource() {
		return this.resource;
	}

	@Override
	public void setResource(ConnectorResourceConfiguration resource) {

		if (resource != null && this.flatResourceConfigured) {
			throw new EtlConfException("Do not mix destination.resource with root resource fields");
		}
		this.nestedResourceConfigured = resource != null;
		this.resource = resource;
	}

	public JdbcTableDestinationConfiguration getTableDataDestination() {
		return this.tableDataDestination;
	}

	public void setTableDataDestination(JdbcTableDestinationConfiguration tableDataDestination) {
		this.tableDataDestination = tableDataDestination;
	}

	public JsonDestinationConfiguration getJsonDataDestination() {
		return this.jsonDataDestination;
	}

	public void setJsonDataDestination(JsonDestinationConfiguration jsonDataDestination) {
		this.jsonDataDestination = jsonDataDestination;
	}

	public CsvDestinationConfiguration getCsvDataDestination() {
		return this.csvDataDestination;
	}

	public void setCsvDataDestination(CsvDestinationConfiguration csvDataDestination) {
		this.csvDataDestination = csvDataDestination;
	}

	public SqlDumpDestinationConfiguration getSqlDataDestination() {
		return this.sqlDataDestination;
	}

	public void setSqlDataDestination(SqlDumpDestinationConfiguration sqlDataDestination) {
		this.sqlDataDestination = sqlDataDestination;
	}

	public ConsoleDestinationConfiguration getConsoleDataDestination() {
		return this.consoleDataDestination;
	}

	public void setConsoleDataDestination(ConsoleDestinationConfiguration consoleDataDestination) {
		this.consoleDataDestination = consoleDataDestination;
	}

	@Override
	@SuppressWarnings("unchecked")
	public <T extends Field> List<T> getFields() {
		return (List<T>) this.fields;
	}

	public void setFields(List<Field> fields) {
		this.fields = fields;
	}

	@Override
	public PrimaryKey getPrimaryKey() {
		return this.primaryKey;
	}

	public void setPrimaryKey(PrimaryKey primaryKey) {
		this.primaryKey = primaryKey;
	}

	public List<FieldsMapping> getJoinFields() {
		return this.joinFields;
	}

	public void setJoinFields(List<FieldsMapping> joinFields) {
		this.joinFields = joinFields;
	}

	public List<List<FieldsMapping>> getGeneratedJoinFields() {
		return this.generatedJoinFields;
	}

	public void setGeneratedJoinFields(List<List<FieldsMapping>> generatedJoinFields) {
		this.generatedJoinFields = generatedJoinFields;
	}

	public List<FieldsMapping> getMapping() {
		return this.mapping;
	}

	@Override
	public void setMapping(List<FieldsMapping> mapping) {
		this.mapping = mapping;
	}

	@Override
	public List<FieldsMapping> getAllMapping() {
		return this.allMapping;
	}

	@Override
	public void setAllMapping(List<FieldsMapping> allMapping) {
		this.allMapping = allMapping;
	}

	public List<String> getExcludedFields() {
		return this.excludedFields;
	}

	public void setExcludedFields(List<String> excludedFields) {
		this.excludedFields = excludedFields;
	}

	@Override
	public List<String> getIgnorableFields() {
		return this.ignorableFields;
	}

	public void setIgnorableFields(List<String> ignorableFields) {
		this.ignorableFields = ignorableFields;
	}

	/** Fields updated by PATCH_EXISTING/PATCH_UPDATE conflict handling. */
	public List<String> getPatchFields() {
		return this.patchFields;
	}

	public void setPatchFields(List<String> patchFields) {
		this.patchFields = this.copy(patchFields);
	}

	public List<String> getPreferredDataSource() {
		return this.preferredDataSource;
	}

	public void setPreferredDataSource(List<String> preferredDataSource) {
		this.preferredDataSource = preferredDataSource;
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

	public String getTransformer() {
		return this.transformer;
	}

	public void setTransformer(String transformer) {
		this.transformer = transformer;
	}

	public Boolean getIncludeAllFieldsFromDataSource() {
		return isTrue(this.includeAllFieldsFromDataSource);
	}

	public void setIncludeAllFieldsFromDataSource(Boolean includeAllFieldsFromDataSource) {
		this.includeAllFieldsFromDataSource = includeAllFieldsFromDataSource;
	}

	public String getApplyCondition() {
		return this.applyCondition;
	}

	public void setApplyCondition(String applyCondition) {
		this.applyCondition = applyCondition;
	}

	public ActionOnEtlIssue getOnMultipleDataSourceForSameMapping() {
		return this.onMultipleDataSourceForSameMapping;
	}

	public void setOnMultipleDataSourceForSameMapping(ActionOnEtlIssue behavior) {
		this.onMultipleDataSourceForSameMapping = behavior;
	}

	public ActionOnEtlIssue getOnMultipleDataSourceWithSameName() {
		return this.onMultipleDataSourceWithSameName;
	}

	public void setOnMultipleDataSourceWithSameName(ActionOnEtlIssue behavior) {
		this.onMultipleDataSourceWithSameName = behavior;
	}

	public Boolean getUseAsDataSource() {
		return this.useAsDataSource;
	}

	public void setUseAsDataSource(Boolean useAsDataSource) {
		this.useAsDataSource = useAsDataSource;
	}

	public Boolean getIgnoreNoDstIssue() {
		return this.ignoreNoDstIssue;
	}

	public void setIgnoreNoDstIssue(Boolean ignoreNoDstIssue) {
		this.ignoreNoDstIssue = ignoreNoDstIssue;
	}

	public FieldMappingResolutionStrategy getMappingResolutionStrategy() {
		return this.mappingResolutionStrategy;
	}

	public void setMappingResolutionStrategy(FieldMappingResolutionStrategy mappingResolutionStrategy) {
		this.mappingResolutionStrategy = mappingResolutionStrategy;
	}

	public ActionOnEtlIssue getOnMissingRequiredSrcObject() {
		return this.onMissingRequiredSrcObject;
	}

	public void setOnMissingRequiredSrcObject(ActionOnEtlIssue onMissingRequiredSrcObject) {
		this.onMissingRequiredSrcObject = onMissingRequiredSrcObject;
	}

	public Boolean getAllowDuplicateDestinationMappings() {
		return this.allowDuplicateDestinationMappings;
	}

	public void setAllowDuplicateDestinationMappings(Boolean allowDuplicateDestinationMappings) {
		this.allowDuplicateDestinationMappings = allowDuplicateDestinationMappings;
	}

	public ActionOnLoad getIdentifiedRecordAction() {
		return this.identifiedRecordAction;
	}

	public void setIdentifiedRecordAction(ActionOnLoad identifiedRecordAction) {
		this.identifiedRecordAction = identifiedRecordAction;
	}

	@Override
	public ActionOnEtlIssue getIncompleteMappingBehavior() {
		return this.incompleteMappingBehavior;
	}

	public void setIncompleteMappingBehavior(ActionOnEtlIssue incompleteMappingBehavior) {
		this.incompleteMappingBehavior = incompleteMappingBehavior;
	}

	public Boolean getDisabled() {
		return this.disabled;
	}

	public Boolean isDisabled() {
		return isTrue(this.disabled);
	}

	public void setDisabled(Boolean disabled) {
		this.disabled = disabled;
	}

	@Override
	public PreparedQuery getDefaultPreparedQuery() {
		return this.defaultPreparedQuery;
	}

	@Override
	public void setDefaultPreparedQuery(PreparedQuery defaultPreparedQuery) {
		this.defaultPreparedQuery = defaultPreparedQuery;
	}

	@Override
	public Boolean isLoadedDataSourceInfo() {
		return isTrue(this.loadedDataSourceInfo);
	}

	public Boolean getLoadedDataSourceInfo() {
		return this.loadedDataSourceInfo;
	}

	public void setLoadedDataSourceInfo(Boolean loadedDataSourceInfo) {
		this.loadedDataSourceInfo = loadedDataSourceInfo;
	}

	@Override
	public Boolean isFullLoaded() {
		EtlObjectConfiguration physical;

		// The physical table may be full loaded by other paths (shared/cloned table
		// configurations). The destination is only full loaded once its own
		// transformation elements (transformer, mappings, data sources) are loaded.
		if (!isTrue(this.fullLoaded)) {
			return false;
		}

		physical = this.physicalObjectConfiguration();
		return physical == null || isTrue(physical.isFullLoaded());
	}

	@Override
	public Boolean isMustLoadChildrenInfo() {
		EtlObjectConfiguration physical = this.physicalObjectConfiguration();

		return physical == null ? isTrue(this.mustLoadChildrenInfo) : physical.isMustLoadChildrenInfo();
	}

	public void setMustLoadChildrenInfo(Boolean mustLoadChildrenInfo) {
		this.mustLoadChildrenInfo = mustLoadChildrenInfo;
	}

	@JsonIgnore
	public Boolean getFieldsMappingAlreadyGenerated() {
		return this.fieldsMappingAlreadyGenerated;
	}

	public void setFieldsMappingAlreadyGenerated(Boolean fieldsMappingAlreadyGenerated) {
		this.fieldsMappingAlreadyGenerated = fieldsMappingAlreadyGenerated;
	}

	public Integer getPrimaryKeyInitialIncrementValue() {
		return this.primaryKeyInitialIncrementValue;
	}

	public void setPrimaryKeyInitialIncrementValue(Integer primaryKeyInitialIncrementValue) {
		this.primaryKeyInitialIncrementValue = primaryKeyInitialIncrementValue;
	}

	@Override
	public Class<? extends EtlDatabaseObject> getEtlRecordClass() {
		EtlObjectConfiguration physical = this.physicalObjectConfiguration();

		return this.etlRecordClass != null ? this.etlRecordClass
				: physical == null ? null : physical.getEtlRecordClass();
	}

	@Override
	public void setEtlRecordClass(Class<? extends EtlDatabaseObject> etlRecordClass) {
		EtlObjectConfiguration physical;

		this.etlRecordClass = etlRecordClass;
		physical = this.physicalObjectConfiguration();

		if (physical != null) {
			physical.setEtlRecordClass(etlRecordClass);
		}
	}

	@JsonIgnore
	public EtlRecordTransformer getTransformerInstance() {
		return this.transformerInstance;
	}

	@JsonIgnore
	public void setTransformerInstance(EtlRecordTransformer transformerInstance) {
		this.transformerInstance = transformerInstance;
	}

	@JsonIgnore
	public List<EtlDataSource> getAllAvailableDataSource() {
		return this.allAvailableDataSource;
	}

	@JsonIgnore
	public void setAllAvailableDataSource(List<EtlDataSource> allAvailableDataSource) {
		this.allAvailableDataSource = allAvailableDataSource;
	}

	@JsonIgnore
	public List<EtlDataSource> getAllPreferredDataSource() {
		return this.allPreferredDataSource;
	}

	@JsonIgnore
	public void setAllPreferredDataSource(List<EtlDataSource> allPreferredDataSource) {
		this.allPreferredDataSource = allPreferredDataSource;
	}

	@JsonIgnore
	public List<EtlDataSource> getAllNotPreferredDataSource() {
		return this.allNotPreferredDataSource;
	}

	@JsonIgnore
	public void setAllNotPreferredDataSource(List<EtlDataSource> allNotPreferredDataSource) {
		this.allNotPreferredDataSource = allNotPreferredDataSource;
	}

	@JsonIgnore
	public DestinationDataConfiguration getDestinationDataConfiguration() {

		if (this.destinationDataConfiguration == null) {
			throw new IllegalStateException("This destination does not define a physical adapter");
		}
		return this.destinationDataConfiguration;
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

		if (resolvedResource != null) {
			this.inferAndConfigureAdapter(resolvedResource);

			if (this.destinationDataConfiguration != this.tableDataDestination) {
				this.validateRecordFields(this.destinationDataConfiguration);
			}
		}
	}

	@JsonIgnore
	public EtlItemConfiguration getParentItem() {
		return this.parentItem;
	}

	public ActionOnEtlIssue getInconsistencyBehavior() {
		return this.inconsistencyBehavior;
	}

	public void setInconsistencyBehavior(ActionOnEtlIssue inconsistencyBehavior) {
		this.inconsistencyBehavior = inconsistencyBehavior;
	}

	@JsonIgnore
	public String getConnector() {
		return this.resource == null ? null : this.resource.getConnector();
	}

	@JsonProperty(value = "connector", access = JsonProperty.Access.WRITE_ONLY)
	public void setConnector(String connector) {
		this.flatResource().setConnector(connector);
	}

	@JsonProperty(value = "alias", access = JsonProperty.Access.WRITE_ONLY)
	public void setAlias(String alias) {
		this.flatResource().setAlias(alias);
	}

	@JsonProperty(value = "connectorProperties", access = JsonProperty.Access.WRITE_ONLY)
	public void setConnectorProperties(java.util.Map<String, Object> properties) {
		this.flatResource().setProperties(properties);
	}

	@Override
	@JsonIgnore
	public String getName() {
		return this.resource == null ? null : this.resource.getName();
	}

	@JsonProperty(value = "name", access = JsonProperty.Access.WRITE_ONLY)
	public void setName(String name) {
		this.flatResource().setName(name);
	}

	public void setSrcObjectCondition(String applyCondition) {
		this.setApplyCondition(applyCondition);
	}

	@Override
	public String getCondition() {
		return this.applyCondition();
	}

	@Override
	public List<EtlDataSource> getAllPrefferredDataSource() {
		return this.allPreferredDataSource;
	}

	@Override
	public void setAllPrefferredDataSource(List<EtlDataSource> dataSources) {
		this.allPreferredDataSource = dataSources;
	}

	@Override
	public List<EtlDataSource> getAllNotPrefferredDataSource() {
		return this.allNotPreferredDataSource;
	}

	@Override
	public void setAllNotPrefferredDataSource(List<EtlDataSource> dataSources) {
		this.allNotPreferredDataSource = dataSources;
	}

	@Override
	public List<EtlDataSource> getAllAvaliableDataSource() {
		return this.allAvailableDataSource;
	}

	@Override
	public void setAllAvaliableDataSource(List<EtlDataSource> dataSources) {
		this.allAvailableDataSource = dataSources;
	}

	@Override
	@JsonIgnore
	public List<UniqueKeyInfo> getUniqueKeys() {
		return this.destinationDataConfiguration == null ? java.util.Collections.emptyList()
				: this.destinationDataConfiguration.getUniqueKeys();
	}

	@Override
	@JsonIgnore
	public List<ParentTable> getParentRefInfo() {
		return this.destinationDataConfiguration == null ? java.util.Collections.emptyList()
				: this.destinationDataConfiguration.getParentRefInfo();
	}

	@Override
	@JsonIgnore
	public List<ChildTable> getChildRefInfo() {
		return this.destinationDataConfiguration == null ? java.util.Collections.emptyList()
				: this.destinationDataConfiguration.getChildRefInfo();
	}

	@Override
	@JsonIgnore
	public String getSharePkWith() {
		return this.destinationDataConfiguration == null ? null : this.destinationDataConfiguration.getSharePkWith();
	}

	public Boolean isDoNotUseSrcConfAsDataSource() {
		return this.getPrimaryDataSource() != null && this.getPrimaryDataSource().doNotUseAsDatasource();
	}

	@Override
	public PrimaryDataSourceConfiguration getPrimaryDataSource() {
		return this.parentItem == null ? null : this.parentItem.getPrimaryDataSource();
	}

	@Override
	public String getQuery() {
		return this.physicalObjectConfiguration() instanceof EtlDataSource
				? ((EtlDataSource) this.physicalObjectConfiguration()).getQuery()
				: null;
	}

	@Override
	public EtlItemConfiguration getParentEtlItemConf() {
		return this.parentItem;
	}

	@Override
	public String getObjectName() {
		return this.getName();
	}

	@Override
	public Boolean isDestinationInstallationType() {
		return Boolean.TRUE;
	}

	@Override
	public EtlConfiguration getRelatedEtlConf() {
		return this.parentItem == null ? null : this.parentItem.getRelatedEtlConf();
	}

	@Override
	public EtlItemConfiguration getParentConf() {
		return this.parentItem;
	}

	public boolean isJdbcDestination() {
		return this.getTableDataDestination() != null;
	}

	public String getFullObjectName() {
		return this.isJdbcDestination() ? this.getTableDataDestination().getFullTableName() : this.getName();
	}

	public ActionOnEtlIssue inconsistencyBehavior() {
		return this.inconsistencyBehavior;
	}

	@Override
	public EtlDatabaseObject createRecordInstance() {
		EtlDatabaseObject obj;

		if (this.isJdbcDestination()) {
			obj = this.getTableDataDestination().createRecordInstance();
		} else {
			obj = EtlTransformTarget.super.createRecordInstance();
		}

		obj.setRelatedConfiguration(this);

		return obj;
	}

	private ConnectorResourceConfiguration flatResource() {

		if (this.nestedResourceConfigured) {
			throw new EtlConfException("Do not mix destination.resource with root resource fields");
		}

		this.flatResourceConfigured = true;

		if (this.resource == null) {
			this.resource = new ConnectorResourceConfiguration();
		}
		return this.resource;
	}

	public FieldsMapping getMappingUsingDstField(String dstFieldName) throws FieldsMappingException {
		List<FieldsMapping> matchedFields = new ArrayList<>();

		for (FieldsMapping field : this.allMapping) {

			if (field.getDstField() == null) {
				continue;
			}

			if (field.getDstField().equals(dstFieldName)) {
				matchedFields.add(field);

				if (matchedFields.size() > 1) {
					throw new FieldsMappingException("Cannot determine the mapping field for '" + dstFieldName
							+ "' since it has multiple matching fields");
				}
			}
		}

		if (matchedFields.isEmpty()) {
			throw new FieldsMappingException("Cannot determine the mapping field for '" + dstFieldName + "'");
		}

		return matchedFields.get(0);
	}

	public String getMappedField(String srcField) {
		List<FieldsMapping> machedFields = new ArrayList<>();

		for (FieldsMapping field : this.allMapping) {

			if (field.getSrcField().equals(srcField)) {
				machedFields.add(field);

				if (machedFields.size() > 1) {
					throw new ForbiddenOperationException("Cannot determine the mapping field for '" + srcField
							+ "' since it has multiple matching fields");
				}
			}
		}

		if (machedFields.isEmpty()) {
			throw new ForbiddenOperationException("Cannot determine the mapping field for '" + srcField + "'");
		}

		return machedFields.get(0).getDstField();
	}

	@JsonIgnore
	public JdbcTableDestinationConfiguration requireJdbcTableDestination() {

		if (this.tableDataDestination == null) {
			throw new ForbiddenOperationException("Destination '" + this.getName() + "' is not JDBC-backed");
		}
		return this.tableDataDestination;
	}

	@JsonIgnore
	public boolean hasPatchFields() {
		return utilities.listHasElement(this.patchFields);
	}

	public Boolean hasJoinFields() {
		return utilities.listHasElement(this.generatedJoinFields);
	}

	@Override
	public ActionOnEtlIssue unmappedFieldBehavior() {
		return this.getUnmappedFieldBehavior();
	}

	public Boolean hasTransformer() {
		return utilities.stringHasValue(this.transformer);
	}

	public Boolean useDefaultTransformer() {
		return this.transformerInstance instanceof DefaultRecordTransformer;
	}

	public Boolean includeAllFieldsFromDataSource() {
		return this.getIncludeAllFieldsFromDataSource();
	}

	@Override
	public String applyCondition() {
		return this.applyCondition;
	}

	@Override
	public ActionOnEtlIssue onMultipleDataSourceForSameMapping() {
		return this.onMultipleDataSourceForSameMapping;
	}

	public ActionOnEtlIssue onMultipleDataSourceWithSameName() {
		return this.onMultipleDataSourceWithSameName;
	}

	@Override
	public Boolean useAsDataSource() {
		return isTrue(this.useAsDataSource);
	}

	public Boolean ignoreNoDstIssue() {
		return isTrue(this.ignoreNoDstIssue);
	}

	@Override
	public FieldMappingResolutionStrategy mappingResolutionStrategy() {
		return this.mappingResolutionStrategy;
	}

	public ActionOnEtlIssue onMissingRequiredSrcObject() {
		return this.onMissingRequiredSrcObject != null ? this.onMissingRequiredSrcObject
				: this.getRelatedEtlConf().getGeneralBehaviourOnEtlException();
	}

	@Override
	public Boolean allowDuplicateDestinationMappings() {
		return isTrue(this.allowDuplicateDestinationMappings);
	}

	public boolean executeUpdateOnIdentifiedRecordAction() {
		return this.identifiedRecordAction == ActionOnLoad.UPDATE;
	}

	public boolean executePatchUpdateOnIdentifiedRecordAction() {
		return this.identifiedRecordAction == ActionOnLoad.PATCH_UPDATE;
	}

	public boolean hasActionWhenRecordIdIsSet() {
		return this.identifiedRecordAction != null;
	}

	@JsonIgnore
	public boolean hasDestinationDataConfiguration() {
		return this.destinationDataConfiguration != null;
	}

	public Boolean useSrcConfAsDataSource() {
		return !this.isDoNotUseSrcConfAsDataSource();
	}

	@Override
	public List<EtlTransformTarget> retrievePreviousDataSourceTargets() {
		List<EtlTransformTarget> previous = new ArrayList<>();

		if (this.parentItem == null || this.parentItem.getDestinations() == null) {
			return previous;
		}

		for (EtlDestinationConfiguration destination : this.parentItem.getDestinations()) {

			if (destination == this) {
				break;
			}

			if (destination.useAsDataSource()) {
				previous.add(destination);
			}
		}
		return java.util.Collections.unmodifiableList(previous);
	}

	public EtlDataSource findParentDataSource(ParentTable reference) {

		for (EtlDataSource dataSource : this.getAllAvaliableDataSource()) {
			TableConfiguration table = dataSource.retrieveRelatedTableConf();

			if (table != null && table.getFullTableName().equals(reference.getFullTableName())) {
				return dataSource;
			}
		}
		throw new EtlConfException("Parent-related data source [" + reference
				+ "] was not found among the available data sources of destination '" + this.getName() + "'");
	}

	@Override
	public void loadDataSourceInfo(Connection conn) throws DBException {

		if (this.isLoadedDataSourceInfo()) {
			return;
		}

		if (this.parentItem == null) {
			throw new EtlConfException("Destination must be attached to an ETL item before loading data sources");
		}

		this.addAllToAvaliableDataSource(this.parentItem.collectAllAvaliableDataSources(conn));

		if (this.useAsDataSource()) {
			this.addToAvaliableDataSource(this);
		}

		this.determinePreferredDataSources();

		this.setLoadedDataSourceInfo(Boolean.TRUE);
	}

	@Override
	public void fullLoad() throws DBException {
		EtlObjectConfiguration physical = this.physicalObjectConfiguration();

		if (physical != null) {
			physical.fullLoad();
			this.synchronizePhysicalFields(physical);
			this.synchronizePhysicalPrimaryKey(physical);
		}

		this.idGeneratorManager = null;

		this.loadTransformationElements(null);
		this.fullLoaded = Boolean.TRUE;
	}

	@Override
	public void fullLoad(Connection conn) throws DBException {
		EtlObjectConfiguration physical = this.physicalObjectConfiguration();

		if (physical != null) {
			physical.fullLoad(conn);
			this.synchronizePhysicalFields(physical);
			this.synchronizePhysicalPrimaryKey(physical);
		}

		this.loadTransformationElements(conn);

		this.fullLoaded = Boolean.TRUE;
	}

	@Override
	public Boolean isAutoIncrementId() {
		TableConfiguration table = this.retrieveRelatedTableConf();

		return table != null ? table.isAutoIncrementId() : Boolean.FALSE;
	}

	@Override
	public EtlDatabaseObject getTargetDefaultObject(Connection srcConn, Connection dstConn) throws DBException {

		if (this.targetDefaultObject == null) {
			this.targetDefaultObject = this.createRecordInstance();
			this.targetDefaultObject.loadWithDefaultValues(srcConn, dstConn);
		}
		return this.targetDefaultObject;
	}

	@Override
	public void setParentConf(EtlDataConfiguration parent) {

		if (!(parent instanceof EtlItemConfiguration)) {
			throw new EtlConfException("A destination must belong to an EtlItemConfiguration");
		}
		this.parentItem = (EtlItemConfiguration) parent;
	}

	@Override
	public void tryToLoadSchemaInfo(EtlDatabaseObject schemaInfoSrc, Connection conn) throws DBException {

		if (this.physicalObjectConfiguration() instanceof EtlDataSource) {
			((EtlDataSource) this.physicalObjectConfiguration()).tryToLoadSchemaInfo(schemaInfoSrc, conn);
		} else {
			this.fullLoaded = Boolean.TRUE;
		}
	}

	private EtlObjectConfiguration physicalObjectConfiguration() {
		return this.destinationDataConfiguration instanceof EtlObjectConfiguration
				? (EtlObjectConfiguration) this.destinationDataConfiguration
				: null;
	}

	private void synchronizePhysicalFields(EtlObjectConfiguration physical) {

		if (this.fields == null && physical != null && physical.getFields() != null) {
			this.fields = new ArrayList<>(physical.getFields());
		}
	}

	private void synchronizePhysicalPrimaryKey(EtlObjectConfiguration physical) {

		if (this.primaryKey == null && physical != null && physical.getPrimaryKey() instanceof PrimaryKey) {
			this.primaryKey = (PrimaryKey) physical.getPrimaryKey();
		}
	}

	private void loadTransformationElements(Connection conn) throws DBException {

		if (!this.hasUnmappedFieldBehavior()) {
			this.setUnmappedFieldBehavior(ActionOnEtlIssue.ABORT_PROCESS);
		}

		if (this.mappingResolutionStrategy == null) {
			this.setMappingResolutionStrategy(FieldMappingResolutionStrategy.MANUAL_THEN_AUTO);
		}

		if (this.hasIncompleteMappingBehavior()) {
			this.getIncompleteMappingBehavior().validateOnIncompleteMapping("incompleteMappingBehavior");
		}

		this.loadDataSourceInfo(conn);
		this.loadTransformer();
		this.loadJoinFields(conn);
		this.generateAllFieldsMapping(conn);
	}

	private void loadConfiguredJoinFields() {

		if (!utilities.listHasElement(this.joinFields) || utilities.listHasElement(this.generatedJoinFields)) {
			return;
		}
		this.generatedJoinFields = new ArrayList<>();
		this.generatedJoinFields.add(new ArrayList<>(this.joinFields));
	}

	private void loadJoinFields(Connection conn) throws DBException {
		AbstractTableConfiguration destinationTable;
		AbstractTableConfiguration sourceTable;

		this.loadConfiguredJoinFields();

		if (!this.isJdbcDestination() || this.getPrimaryDataSource() == null || !this.getPrimaryDataSource().isJdbc()) {
			return;
		}

		destinationTable = this.requireJdbcTableDestination();
		sourceTable = this.getPrimaryDataSource().requireJdbc();

		// Do not try to auto-generate joining field on different named tables
		if (destinationTable.getTableName().equals(sourceTable.getTableName())) {

			if (destinationTable.hasUniqueKeys()) {
				this.tryToAutoGenerateJoinFields(destinationTable, sourceTable, conn);

				if (!this.hasJoinFields() && sourceTable.hasUniqueKeys()) {
					this.tryToAutoGenerateJoinFields(sourceTable, destinationTable, conn);
				}
			} else if (sourceTable.hasUniqueKeys()) {
				this.tryToAutoGenerateJoinFields(sourceTable, destinationTable, conn);
			}
		}
	}

	private void tryToAutoGenerateJoinFields(AbstractTableConfiguration uniqueKeyTable,
			AbstractTableConfiguration targetTable, Connection conn)
			throws FieldAvaliableInMultipleDataSources, DBException {

		for (UniqueKeyInfo uniqueKey : uniqueKeyTable.getUniqueKeys()) {
			UniqueKeyInfo matchingTargetKey = new UniqueKeyInfo(targetTable);

			for (Key key : uniqueKey.getFields()) {

				if (targetTable.containsField(key.getName())) {
					matchingTargetKey.addKey(key);
				} else if (this.destinationUsesSharedPrimaryKey(conn)
						&& this.requireJdbcTableDestination().getSharedKeyRefInfo(conn).containsField(key.getName())) {
					matchingTargetKey.addKey(key);
				}
			}

			if (matchingTargetKey.hasFields() && uniqueKey.equals(matchingTargetKey)) {
				List<FieldsMapping> generated = new ArrayList<>();

				for (Key key : uniqueKey.getFields()) {
					generated.add(FieldsMapping.fastCreate(this, key.getName(), key.getName(), true, conn));
				}
				this.addGeneratedJoinFields(generated);
			}
		}
	}

	private boolean destinationUsesSharedPrimaryKey(Connection conn) throws DBException {
		return this.isJdbcDestination() && this.requireJdbcTableDestination().useSharedPKKey()
				&& this.requireJdbcTableDestination().getSharedKeyRefInfo(conn) != null;
	}

	private void addGeneratedJoinFields(List<FieldsMapping> generated) {

		if (this.generatedJoinFields == null) {
			this.generatedJoinFields = new ArrayList<>();
		}
		this.generatedJoinFields.add(generated);
	}

	@SuppressWarnings("unchecked")
	private void loadTransformer() {

		if (!this.hasTransformer() || DefaultRecordTransformer.class.getCanonicalName().equals(this.transformer)) {
			this.setTransformer(DefaultRecordTransformer.class.getCanonicalName());
			this.setTransformerInstance(DefaultRecordTransformer.getInstance());
			return;
		}

		try {
			ClassLoader loader = EtlRecordTransformer.class.getClassLoader();
			Class<? extends EtlRecordTransformer> transformerClass = (Class<? extends EtlRecordTransformer>) loader
					.loadClass(this.transformer);

			this.setTransformerInstance(transformerClass.getDeclaredConstructor().newInstance());
		} catch (ReflectiveOperationException exception) {
			throw new ForbiddenOperationException(
					"Error loading transformer class [" + this.transformer + "]: " + exception.getLocalizedMessage());
		}
	}

	private void determinePreferredDataSources() {
		List<EtlDataSource> available = this.getAllAvaliableDataSource();

		if (available == null) {
			available = new ArrayList<>();
			this.setAllAvaliableDataSource(available);
		}

		if (utilities.listHasNoElement(this.preferredDataSource)) {
			PrimaryDataSourceConfiguration primary;

			this.preferredDataSource = new ArrayList<>();

			for (EtlDataSource dataSource : available) {

				if (dataSource instanceof PrimaryDataSourceConfiguration
						&& ((PrimaryDataSourceConfiguration) dataSource).doNotUseAsDatasource()) {
					continue;
				}

				if (this == dataSource) {
					// The data source it self cannot be preferred
					break;
				}

				if (this.getName() != null && this.getName().equals(dataSource.getName())) {
					this.preferredDataSource.add(dataSource.getAlias());
					break;
				}
			}

			primary = this.getPrimaryDataSource();

			if (primary != null && this.useSrcConfAsDataSource()
					&& !this.preferredDataSource.contains(primary.getAlias())) {
				this.preferredDataSource.add(primary.getAlias());
			}
		}

		for (String configuredName : this.preferredDataSource) {
			EtlDataSource preferred = this.findUniqueDataSource(configuredName, available);

			if (preferred == null) {
				throw new InvalidDataSourceOnFieldDefifitionException(this.getName(), configuredName);
			}
			this.addToPrefferedDataSource(preferred);
		}

		for (EtlDataSource dataSource : available) {

			if (this.getAllPrefferredDataSource() != null && this.getAllPrefferredDataSource().contains(dataSource)) {
				continue;
			}
			this.addToNotPrefferedDataSource(dataSource);
		}
	}

	private EtlDataSource findUniqueDataSource(String nameOrAlias, List<EtlDataSource> available) {
		EtlDataSource result = null;

		for (EtlDataSource dataSource : available) {

			if (nameOrAlias.equals(dataSource.getAlias()) || nameOrAlias.equals(dataSource.getName())) {

				if (result != null && !this.onMultipleDataSourceWithSameName().useLast()) {
					throw new ForbiddenOperationException("The preferred datasource '" + nameOrAlias
							+ "' occurs more than once; configure its alias instead");
				}
				result = dataSource;
			}
		}
		return result;
	}

	public synchronized void generateAllFieldsMapping(Connection conn) throws DBException {

		if (isTrue(this.fieldsMappingAlreadyGenerated) || !this.useDefaultTransformer()) {
			return;
		}

		this.setAllMapping(new ArrayList<>());

		if (this.mappingResolutionStrategy().allowManual() && utilities.listHasElement(this.mapping)) {

			for (FieldsMapping fieldMapping : this.mapping) {
				this.prepareMapping(fieldMapping);
				fieldMapping.setManuallyConfigured(Boolean.TRUE);
				this.addMapping(fieldMapping);
			}
		}

		if ((this.mappingResolutionStrategy().allowAuto() || this.mappingResolutionStrategy().allowDefault())
				&& utilities.listHasElement(this.fields)) {

			for (Field field : this.fields) {

				FieldsMapping generated;

				if (this.isIgnorableField(field) || this.findMappingByDstField(field.getName()) != null) {
					continue;
				}

				generated = FieldsMapping.fastCreate(this, field.getName(), field.getName(), true, conn);

				this.prepareMapping(generated);

				this.addMapping(generated);
			}
		}

		this.fieldsMappingAlreadyGenerated = Boolean.TRUE;
	}

	private void prepareMapping(FieldsMapping fieldMapping) throws DBException {
		fieldMapping.setTransformationTargetObject(this);

		if (!utilities.stringHasValue(fieldMapping.getDstField())) {
			throw new EtlConfException(
					"A mapping on destination '" + this.getName() + "' does not define dstField: " + fieldMapping);
		}

		fieldMapping.tryToLoadDataSourceInfoFromSrcField(this);
		fieldMapping.tryToLoadTransformer(this);

		if (fieldMapping.hasTransformer() && fieldMapping.isSetToNullValue()) {
			fieldMapping.setSrcValue(null);
		}

		if (fieldMapping.hasDataSourceName()) {
			EtlDataSource dataSource = this.findDataSource(fieldMapping.getDataSourceName());

			if (dataSource == null) {
				throw new InvalidDataSourceOnFieldDefifitionException(fieldMapping.getName(),
						fieldMapping.getDataSourceName());
			}
			fieldMapping.setDataSource(dataSource);
			fieldMapping.setDataSourceName(dataSource.getAlias());
		} else {
			this.tryToLoadDataSourceToFieldMapping(fieldMapping);
		}
	}

	public boolean isIgnorableField(Field field) {

		if (field == null || !utilities.listHasElement(this.ignorableFields)) {
			return false;
		}

		for (String ignorableField : this.ignorableFields) {

			if (utilities.equalsFieldsName(ignorableField, field.getName())) {
				return true;
			}
		}

		return false;
	}

	@Override
	public TableConfiguration findFullConfiguredConfInAllRelatedTable(String fullTableName,
			List<Integer> alreadyCheckedObjects) {
		EtlObjectConfiguration physical = this.physicalObjectConfiguration();

		return physical == null ? null
				: physical.findFullConfiguredConfInAllRelatedTable(fullTableName, alreadyCheckedObjects);
	}

	@Override
	public String generateClassName() {
		EtlObjectConfiguration physical = this.physicalObjectConfiguration();
		String logicalName;
		StringBuilder className;

		if (physical != null) {
			return physical.generateClassName();
		}

		logicalName = this.getName();

		if (!utilities.stringHasValue(logicalName)) {
			throw new EtlConfException("Cannot generate a record class name for an unnamed destination");
		}

		className = new StringBuilder();

		for (String part : logicalName.split("[^A-Za-z0-9]+")) {

			if (!part.isEmpty()) {
				className.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
			}
		}

		return className.append("VO").toString();
	}

	@Override
	public Boolean hasPK() {
		return this.getPrimaryKey() != null;
	}

	@Override
	public Boolean hasPK(Connection conn) throws DBException {
		EtlObjectConfiguration physical = this.physicalObjectConfiguration();

		return physical == null ? this.hasPK() : physical.hasPK(conn);
	}

	@Override
	public Boolean isMetadata() {
		EtlObjectConfiguration physical = this.physicalObjectConfiguration();

		return physical == null ? Boolean.FALSE : physical.isMetadata();
	}

	@Override
	public DBConnectionInfo getRelatedConnInfo() {
		EtlObjectConfiguration physical = this.physicalObjectConfiguration();

		return physical == null ? null : physical.getRelatedConnInfo();
	}

	@Override
	public void generateRelatedPojoClass(EtlSide connInfo, Boolean fullClass) {
		EtlObjectConfiguration physical = this.requirePhysicalObjectConfiguration("generateRelatedPojoClass");

		physical.generateRelatedPojoClass(connInfo, fullClass);

		this.etlRecordClass = physical.getEtlRecordClass();
	}

	@Override
	public DatabaseObjectLoaderHelper getLoadHealper() {
		EtlObjectConfiguration physical = this.physicalObjectConfiguration();

		if (physical != null) {
			return physical.getLoadHealper();
		}

		if (this.loadHelper == null) {
			this.loadHelper = new DatabaseObjectLoaderHelper(this);
		}
		return this.loadHelper;
	}

	@Override
	public String getAlias() {

		EtlObjectConfiguration physical;

		if (this.resource != null && utilities.stringHasValue(this.resource.getAlias())) {
			return this.resource.getAlias();
		}
		physical = this.physicalObjectConfiguration();

		return physical == null ? this.getName() : physical.getAlias();
	}

	@Override
	public String generateSelectFromQuery() {
		return this.requirePhysicalObjectConfiguration("generateSelectFromQuery").generateSelectFromQuery();
	}

	@Override
	public List<String> getExcludedFieldsFromObjectDesc() {
		EtlObjectConfiguration physical = this.physicalObjectConfiguration();

		return physical == null ? java.util.Collections.emptyList() : physical.getExcludedFieldsFromObjectDesc();
	}

	private EtlObjectConfiguration requirePhysicalObjectConfiguration(String operation) {
		EtlObjectConfiguration physical = this.physicalObjectConfiguration();

		if (physical == null) {
			throw new ForbiddenOperationException("Destination '" + this.getName()
					+ "' does not yet provide the physical " + "capability required by " + operation);
		}

		return physical;
	}

	public boolean supports(org.openmrs.module.epts.etl.connector.capability.writer.ConnectorWriteMode mode) {
		return this.destinationDataConfiguration != null && this.destinationDataConfiguration.supports(mode);
	}

	private <T> List<T> copy(List<T> values) {
		return values == null ? null : new ArrayList<>(values);
	}

	public void initialize(EtlItemConfiguration parentItem) {

		if (super.isInitialized()) {
			return;
		}

		this.parentItem = parentItem;

		this.tryToLoadFromTemplate();
		this.applyIncludes();
		this.initializeConfiguredMappings();

		this.resolveDestinationDataConfiguration();

		if (this.inconsistencyBehavior == null && this.isJdbcDestination()) {
			this.inconsistencyBehavior = this.requireJdbcTableDestination().getInconsistencyBehavior();
		}

		if (this.inconsistencyBehavior == null) {
			this.inconsistencyBehavior = ActionOnEtlIssue.ABORT_PROCESS;
		}

		this.markAsInitialized();
	}

	private void initializeConfiguredMappings() {

		List<FieldsMapping> initialized;

		if (!utilities.listHasElement(this.mapping)) {
			return;
		}

		initialized = new ArrayList<>();

		for (FieldsMapping fieldMapping : this.mapping) {
			fieldMapping.setTransformationTargetObject(this);
			fieldMapping.tryToLoadFromTemplate();

			try {
				fieldMapping.init(this);
				initialized.add(fieldMapping);
			} catch (IncompleteFieldsMappingException exception) {

				if (!fieldMapping.hasIncompleteMappingBehavior()
						|| !fieldMapping.getIncompleteMappingBehavior().discardmapping()) {
					throw exception;
				}
			}
		}
		this.mapping = initialized;
	}

	private void resolveDestinationDataConfiguration() {
		List<DestinationDataConfiguration> configured;
		List<String> names;
		DestinationDataConfiguration resolved;

		this.inferFileAdapter(this.resource);
		configured = new ArrayList<>();
		names = new ArrayList<>();

		this.add(configured, names, "tableDataDestination", this.tableDataDestination);
		this.add(configured, names, "jsonDataDestination", this.jsonDataDestination);
		this.add(configured, names, "csvDataDestination", this.csvDataDestination);
		this.add(configured, names, "sqlDataDestination", this.sqlDataDestination);
		this.add(configured, names, "consoleDataDestination", this.consoleDataDestination);

		if (configured.size() > 1) {
			throw new EtlConfException("destination may define at most one of [tableDataDestination, "
					+ "jsonDataDestination, csvDataDestination, sqlDataDestination, consoleDataDestination]; "
					+ "configured: " + names);
		}

		resolved = configured.isEmpty() ? null : configured.get(0);

		this.validateDestinationDataConfiguration(resolved);

		this.destinationDataConfiguration = resolved;

		if (this.destinationDataConfiguration != null) {
			this.destinationDataConfiguration.setParentDestination(this);
		}
		this.configureJdbcAdapter();

		if (this.primaryKey != null && this.tableDataDestination != null) {
			this.tableDataDestination.setPrimaryKey(this.primaryKey);
		}

		if (this.fields == null && this.physicalObjectConfiguration() != null) {
			this.synchronizePhysicalFields(this.physicalObjectConfiguration());
		}
	}

	private void inferAndConfigureAdapter(ConnectorResource resolved) {
		ConnectorType connectorType = resolved.getEndpoint().getType();

		if (this.destinationDataConfiguration == null) {

			if (connectorType == ConnectorType.JDBC) {
				this.tableDataDestination = new JdbcTableDestinationConfiguration(resolved.getName());
				this.destinationDataConfiguration = this.tableDataDestination;
			} else if (connectorType == ConnectorType.FILE) {
				this.inferFileAdapter(this.resource);
				this.destinationDataConfiguration = this.firstRecordAdapter();

				if (this.destinationDataConfiguration == null) {
					throw new EtlConfException("Cannot infer the destination format for file resource '"
							+ resolved.getName() + "'; use a .json/.jsonl/.csv/.sql name, resource.properties.format, "
							+ "or configure the adapter explicitly");
				}
			} else if (connectorType == ConnectorType.JMS || connectorType == ConnectorType.KAFKA) {
				this.jsonDataDestination = new JsonDestinationConfiguration();
				this.destinationDataConfiguration = this.jsonDataDestination;
			} else if (connectorType == ConnectorType.CONSOLE) {
				this.consoleDataDestination = new ConsoleDestinationConfiguration();
				this.destinationDataConfiguration = this.consoleDataDestination;
			}
		}

		if (this.destinationDataConfiguration == null) {
			throw new EtlConfException("Cannot infer a destination adapter for connector type " + connectorType
					+ " and resource '" + resolved.getName() + "'; configure an adapter explicitly or provide "
					+ "resource.properties.format");
		}

		if (this.destinationDataConfiguration != null) {
			this.validateAdapterCompatibility(connectorType);
			this.destinationDataConfiguration.setParentDestination(this);
			this.configureJdbcAdapter();
		}
	}

	private void inferFileAdapter(ConnectorResourceConfiguration configuredResource) {

		Object configuredFormat;
		String format;
		String resourceName;
		String normalizedName;

		if (configuredResource == null || this.tableDataDestination != null || this.firstRecordAdapter() != null) {
			return;
		}
		configuredFormat = configuredResource.getProperties().get("format");
		format = configuredFormat == null ? null : String.valueOf(configuredFormat).trim().toLowerCase(Locale.ROOT);
		resourceName = configuredResource.getName();
		normalizedName = resourceName == null ? "" : resourceName.toLowerCase(Locale.ROOT);

		if ("json".equals(format) || "jsonl".equals(format) || normalizedName.endsWith(".json")
				|| normalizedName.endsWith(".jsonl")) {
			this.jsonDataDestination = new JsonDestinationConfiguration();
		} else if ("csv".equals(format) || normalizedName.endsWith(".csv")) {
			this.csvDataDestination = new CsvDestinationConfiguration();
		} else if (FileConnectorRecordWriter.isSqlDump(configuredResource)) {
			this.sqlDataDestination = new SqlDumpDestinationConfiguration();
		}
	}

	private AbstractRecordDestinationConfiguration firstRecordAdapter() {

		if (this.jsonDataDestination != null) {
			return this.jsonDataDestination;
		}

		if (this.csvDataDestination != null) {
			return this.csvDataDestination;
		}

		if (this.sqlDataDestination != null) {
			return this.sqlDataDestination;
		}

		return this.consoleDataDestination;
	}

	private void validateAdapterCompatibility(ConnectorType connectorType) {

		if ((connectorType == ConnectorType.JMS || connectorType == ConnectorType.KAFKA)
				&& this.destinationDataConfiguration != this.jsonDataDestination) {
			throw new EtlConfException("JMS and KAFKA connectors require jsonDataDestination");
		}

		if (connectorType == ConnectorType.JDBC && this.destinationDataConfiguration != this.tableDataDestination) {
			throw new EtlConfException("A JDBC connector requires tableDataDestination");
		}

		if (connectorType == ConnectorType.FILE && (this.destinationDataConfiguration == this.tableDataDestination
				|| this.destinationDataConfiguration == this.consoleDataDestination)) {
			throw new EtlConfException(
					"A FILE connector requires jsonDataDestination, csvDataDestination or sqlDataDestination");
		}

		if (connectorType == ConnectorType.CONSOLE
				&& this.destinationDataConfiguration != this.consoleDataDestination) {
			throw new EtlConfException("A CONSOLE connector requires consoleDataDestination");
		}

		if (connectorType != ConnectorType.CONSOLE && this.consoleDataDestination != null
				&& this.destinationDataConfiguration == this.consoleDataDestination) {
			throw new EtlConfException("consoleDataDestination requires a CONSOLE connector");
		}
	}

	private void configureJdbcAdapter() {

		if (this.tableDataDestination == null) {
			return;
		}

		if (this.parentItem != null) {
			this.tableDataDestination.setParentConf(this.parentItem);
		}

		if (this.resource != null && utilities.stringHasValue(this.resource.getName())) {
			this.tableDataDestination.setTableName(this.resource.getName());

			if (utilities.stringHasValue(this.resource.getAlias())) {
				this.tableDataDestination.setTableAlias(this.resource.getAlias());
			}
		}

		if (this.primaryKey != null) {
			this.tableDataDestination.setPrimaryKey(this.primaryKey);
		}

		if (this.resolvedResource != null) {
			this.tableDataDestination.setEtlSide(EtlSide.DST);
			this.tableDataDestination.setResolvedResource(this.resolvedResource);

			if (this.resource != null && utilities.stringHasValue(this.resource.getAlias())) {
				this.tableDataDestination.setTableAlias(this.resource.getAlias());
			}

		}
	}

	private void validateDestinationDataConfiguration(DestinationDataConfiguration resolved) {

		if (resolved == this.tableDataDestination && this.tableDataDestination != null
				&& this.tableDataDestination.getResource() != null) {
			throw new EtlConfException(
					"destination.tableDataDestination.resource is not allowed; configure destination.resource instead");
		}

		if (resolved != null && resolved != this.tableDataDestination && this.resource == null) {
			throw new EtlConfException("destination.resource is required for non-JDBC destinations");
		}

		if (this.resource != null && !utilities.stringHasValue(this.resource.getName())) {
			throw new EtlConfException("destination.resource.name is required");
		}

		if ((resolved != null && resolved != this.tableDataDestination)
				|| (resolved == null && this.resource == null)) {
			this.validateRecordFields(resolved);
		}
	}

	private void validateRecordFields(DestinationDataConfiguration resolved) {

		Set<String> names;

		if (this.fields == null || this.fields.isEmpty()) {
			throw new EtlConfException("destination.fields is required for " + this.variantName(resolved));
		}

		names = new HashSet<>();

		for (Field field : this.fields) {

			if (field == null || !utilities.stringHasValue(field.getName())) {
				throw new EtlConfException("Every destination field must have a name");
			}

			if (!names.add(field.getName().trim().toLowerCase(Locale.ROOT))) {
				throw new EtlConfException("Duplicated destination field '" + field.getName() + "'");
			}
		}
	}

	private String variantName(DestinationDataConfiguration configuration) {

		if (configuration == null) {
			return "an adapter-free destination";
		}

		if (configuration == this.jsonDataDestination) {
			return "jsonDataDestination";
		}

		if (configuration == this.sqlDataDestination) {
			return "sqlDataDestination";
		}

		if (configuration == this.consoleDataDestination) {
			return "consoleDataDestination";
		}

		return "csvDataDestination";
	}

	private void add(List<DestinationDataConfiguration> configured, List<String> names, String name,
			DestinationDataConfiguration configuration) {

		if (configuration != null) {
			configured.add(configuration);
			names.add(name);
		}
	}

	@Override
	public void tryToReplacePlaceholders(EtlDatabaseObject schemaInfoSrc) {
		Field.tryToReplacePlaceholders(this.joinFields, schemaInfoSrc);
		Field.tryToReplacePlaceholders(this.mapping, schemaInfoSrc);

		this.ignorableFields = utilities.tryToReplacePlaceholdersAll(this.ignorableFields, schemaInfoSrc);
		this.excludedFields = utilities.tryToReplacePlaceholdersAll(this.excludedFields, schemaInfoSrc);
	}

	@Override
	public String toString() {
		return "EtlDestinationConfiguration[resource=" + this.resource + ", variant="
				+ (this.destinationDataConfiguration == null ? "unresolved"
						: this.destinationDataConfiguration.getClass().getSimpleName())
				+ "]";
	}

	@JsonIgnore
	public boolean useSharedPKKey() {
		return this.isJdbcDestination() && this.getTableDataDestination().useSharedPKKey();
	}

	public boolean useManualGeneratedObjectId() {
		return this.isJdbcDestination() && this.getTableDataDestination().useManualGeneratedObjectId();
	}

	public long retrieveNextRecordId(Connection conn) throws DBException, ForbiddenOperationException {
		return this.getOrInitializeIdGenerator(conn).retrieveNextIdForRecord();
	}

	private IdGeneratorManager getOrInitializeIdGenerator(Connection conn) throws DBException {
		IdGeneratorManager generator = this.idGeneratorManager;

		if (generator == null) {

			synchronized (this) {
				generator = this.idGeneratorManager;

				if (generator == null) {
					generator = new IdGeneratorManager(this, this.determineLastGeneratedId(conn));
					this.idGeneratorManager = generator;
				}
			}
		}

		return generator;
	}

	private long determineLastGeneratedId(Connection conn) throws DBException {
		long lastGeneratedId = this.isJdbcDestination()
				? DatabaseObjectDAO.getLastRecord(this.getTableDataDestination(), conn)
				: 0;

		if (lastGeneratedId == 0) {
			Integer initialValue = this.getPrimaryKeyInitialIncrementValue();

			return initialValue != null ? initialValue - 1L : 0;
		}

		return lastGeneratedId;
	}

	public EtlDestinationConfiguration getParentDstConf() {

		if (this.hasParentDstConf()) {
			return ((EtlChildItemConfiguration) this.getPrimaryDataSource().getParentConf()).getRelatedParentDstConf();
		}

		return null;
	}

	public Boolean hasParentDstConf() {
		return this.getPrimaryDataSource().getParentConf() instanceof EtlChildItemConfiguration;
	}

	public Boolean hasChildDstConf() {
		return this.getParentConf().hasChildItemConf();
	}

	@Override
	public TableConfiguration retrieveRelatedTableConf() {
		return this.isJdbcDestination() ? this.requireJdbcTableDestination() : null;
	}

	public static List<EtlDestinationConfiguration> copyAll(List<EtlDestinationConfiguration> destinations) {

		List<EtlDestinationConfiguration> copies;

		if (destinations == null) {
			return null;
		}
		copies = new ArrayList<>(destinations.size());

		for (EtlDestinationConfiguration destination : destinations) {

			try {
				String json = new ObjectMapperProvider().getContext(EtlDestinationConfiguration.class)
						.writeValueAsString(destination);

				copies.add(new ObjectMapperProvider().getContext(EtlDestinationConfiguration.class).readValue(json,
						EtlDestinationConfiguration.class));
			} catch (java.io.IOException exception) {
				throw new EtlConfException("Could not copy destination configuration", exception);
			}
		}
		return copies;
	}
}
