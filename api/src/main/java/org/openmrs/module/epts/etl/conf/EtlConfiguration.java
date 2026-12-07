package org.openmrs.module.epts.etl.conf;

import java.io.File;
import java.io.IOException;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.ConcurrentModificationException;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;

import org.openmrs.module.epts.etl.conf.datasource.EtlConfParamsAsDataSource;
import org.openmrs.module.epts.etl.conf.datasource.EtlConfigurationSrcConf;
import org.openmrs.module.epts.etl.conf.datasource.EtlItemSrcConf;
import org.openmrs.module.epts.etl.conf.external.ExternalDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.BaseConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.TableAliasesGenerator;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.physical.PhysicalTableConfigurationRegistry;
import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.conf.types.AutoIncrementHandlingType;
import org.openmrs.module.epts.etl.conf.types.EtlDBConnectionType;
import org.openmrs.module.epts.etl.conf.types.EtlOperationType;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.conf.types.RelationshipResolutionStrategy;
import org.openmrs.module.epts.etl.connector.ConnectorEndpoint;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.conf.ConnectorEndpointConfiguration;
import org.openmrs.module.epts.etl.connector.conf.ConnectorRegistry;
import org.openmrs.module.epts.etl.controller.ProcessController;
import org.openmrs.module.epts.etl.databasemodelgeneration.model.DatabaseModelGenerationContext;
import org.openmrs.module.epts.etl.databasemodelgeneration.processor.DatabaseModelGenerationProcessor;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.external.ExternalDataSourceMaterializer;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.base.BaseDAO;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.DataModelClassLoader;
import org.openmrs.module.epts.etl.utilities.DateAndTimeUtilities;
import org.openmrs.module.epts.etl.utilities.ObjectMapperProvider;
import org.openmrs.module.epts.etl.utilities.concurrent.TimeCountDown;
import org.openmrs.module.epts.etl.utilities.db.DBUtilities;
import org.openmrs.module.epts.etl.utilities.db.SQLUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;
import org.openmrs.module.epts.etl.utilities.io.FileUtilities;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.core.JsonParseException;
import com.fasterxml.jackson.databind.JsonMappingException;

public class EtlConfiguration extends AbstractBaseConfiguration implements TableAliasesGenerator, EtlDataConfiguration {

	private static CommonUtilities utilities = CommonUtilities.getInstance();

	static final Object LOCK_READ = new Object();

	static final Object LOCK_WRITE = new Object();

	public static final String SKIPPED_RECORD_TABLE_NAME = "skipped_record";

	public static final String DEFAULT_GENERATED_OBJECT_KEY_TABLE_NAME = "default_generated_object_key";

	public static final String ETL_RECORD_ERROR_TABLE_NAME = "etl_record_error";

	private static final String DEFAULT_ETL_ELEMENTS_TEMPLATE_DIR = "templates/*.json";

	private String etlRootDirectory;

	private String templatesDir;

	private String etlConfDir;

	private String originAppLocationCode;

	private EtlConfigurationSrcConf dynamicSrcConf;

	private List<EtlItemConfiguration> etlItemConfiguration;

	private EtlItemConfiguration testingEtlItemConfiguration;

	private DBConnectionInfo mainConnInfo;

	private DBConnectionInfo srcConnInfo;

	private DBConnectionInfo dstConnInfo;

	private List<ConnectorEndpointConfiguration> connectors;

	private String defaultSourceConnector;

	private String defaultDestinationConnector;

	private transient ConnectorRegistry connectorRegistry;

	private transient boolean databaseModelRegenerationMode;

	private File relatedConfFile;

	private List<EtlOperationConfig> operations;

	private List<AbstractTableConfiguration> configuredTables;

	private boolean manualStart;

	private String childConfigFilePath;

	private String configFilePath;

	private EtlConfiguration childConfig;

	private boolean disabled;

	private File moduleRootDirectory;

	private boolean fullLoaded;

	private ProcessController relatedController;

	private List<AbstractTableConfiguration> allTables;

	private String syncStageSchema;

	private final String stringLock = new String("LOCK_STRING");

	private ProcessFinalizerConf finalizer;

	private Map<String, Integer> qtyLoadedTables;

	private Map<String, String> params;

	private Boolean initialized;

	private EtlConfigurationTableConf defaultGeneratedObjectKeyTabConf;

	private EtlConfigurationTableConf recordWithDefaultParentsInfoTabConf;

	private EtlConfigurationTableConf etlRecordErrorTabCof;

	private EtlConfigurationTableConf skippedRecordTabConf;

	private List<TableConfiguration> fullLoadedTables;

	private final PhysicalTableConfigurationRegistry physicalTableConfigurationRegistry = new PhysicalTableConfigurationRegistry();

	@JsonIgnore
	public PhysicalTableConfigurationRegistry getPhysicalTableConfigurationRegistry() {
		return this.physicalTableConfigurationRegistry;
	}

	@JsonIgnore
	public boolean isDatabaseModelRegenerationMode() {
		return databaseModelRegenerationMode;
	}

	@JsonIgnore
	public void setDatabaseModelRegenerationMode(boolean databaseModelRegenerationMode) {
		this.databaseModelRegenerationMode = databaseModelRegenerationMode;
	}

	private List<String> busyTableAliasName;

	private List<String> generatedItemCodes;

	/*
	 * Indicates if in this process the primary keys are transformed or not. If yes,
	 * the transformed records are given a new pk, if no, the pk is src is the same
	 * in dst
	 */
	private boolean doNotTransformsPrimaryKeys;

	/**
	 * If present, the value from this field will be mapped as a primary key for all
	 * tables that don't have a primary key but have a field with name matching this
	 * field. <br>
	 * This value will be overridden by the correspondent value on
	 * {@link EtlItemConfiguration} if present there
	 */
	private String manualMapPrimaryKeyOnField;

	/**
	 * The time in seconds to wait before check the process status again
	 */
	private int waitTimeToCheckStatus;

	private EtlConfiguration parentEtlConf;

	private AutoIncrementHandlingType autoIncrementHandlingType;

	/**
	 * A numeric value added to the primary key of the very first destination record
	 * for all tables defined in the ETL Item Configuration. For a MySQL destination
	 * whose primary key is AUTO_INCREMENT, this value initializes the native table
	 * counter only while the table is empty; subsequent IDs are generated by the
	 * database. Otherwise it is the initial value used by manual ID generation.
	 */
	private Integer primaryKeyInitialIncrementValue;

	private boolean reRunable;

	private ActionOnEtlIssue defaultExceptionBehavior;

	private ActionOnEtlIssue defaultInconsistencyBehavior;

	private ActionOnEtlIssue defaultMissingRequiredObjectBehavior;

	/**
	 * Defines additional source tables that are not explicitly configured as ETL
	 * sources but are related to the configured source tables.
	 * <p>
	 * These tables must be declared so they are treated as part of the ETL data
	 * domain rather than as metadata tables. This ensures that relationships such
	 * as joins, foreign keys, and dependent records are correctly resolved during
	 * the transformation process.
	 * </p>
	 */
	private List<String> relatedEtlSrcTables;

	private RelationshipResolutionStrategy relationshipResolutionStrategy;

	private String defaultSourceTable;

	private Boolean ensureEtlStageTablesExist;

	private Boolean disableDefaultObjectCreation;

	private List<String> ignorableStartupScripts;

	private Map<String, String> defaultFieldValues;

	private List<EtlFragmentInclude> include;

	/**
	 * Data not visible from the source database (ex: on the destination database) which is copied to
	 * local tables when the process starts. See {@link ExternalDataSourceConfiguration}
	 */
	private List<ExternalDataSourceConfiguration> externalDataSources;

	private EtlItemConfiguration defaultEtlItemConf;

	private Boolean doNotWarnOnNoDstObjectFound;

	private ActionOnEtlIssue stageRecordIssueBehavior;

	private EtlConfParamsAsDataSource paramsAsDataSource;

	private Boolean verifyRecordAfterCreate;

	private SchemaMetadataMode schemaMetadataMode;

	private DataModelConfiguration dataModel;

	private transient DataModelClassLoader dataModelClassLoader;

	private transient Map<String, Class<? extends EtlDatabaseObject>> dataModelClasses = new ConcurrentHashMap<>();

	private Boolean ignoreAllStartupScripts;

	/**
	 * When true, a process whose status file says it was finished (all its etl items
	 * finished on the previous run) is skipped on start without building its
	 * operations, so none of its items is checked.
	 */
	private Boolean quickStatusCheck;

	/**
	 * Intro mode, for configuration sweep tests: each ETL item is finished as soon as
	 * {@link #introModePercentage} of its records are processed, even if records
	 * remain. To complete them later, turn the intro mode off (and, when
	 * resumeFinishedOnNewRecords is off, un-finish the items on the database).
	 */
	private Boolean introMode;

	/**
	 * Percentage (1 to 100) of the records of each ETL item to process in intro mode.
	 * Default: 10
	 */
	private Integer introModePercentage;

	public EtlConfiguration() {
		this.allTables = new ArrayList<>();

		this.initialized = false;

		this.qtyLoadedTables = new HashMap<>();

		this.configuredTables = new ArrayList<>();

		this.busyTableAliasName = new ArrayList<>();

		this.waitTimeToCheckStatus = 5;

		this.defaultExceptionBehavior = ActionOnEtlIssue.ABORT_PROCESS;
		this.relationshipResolutionStrategy = RelationshipResolutionStrategy.RESOLVE;
		this.defaultInconsistencyBehavior = ActionOnEtlIssue.ABORT_PROCESS;
		this.stageRecordIssueBehavior = ActionOnEtlIssue.ABORT_PROCESS;
		this.disableDefaultObjectCreation = false;
		this.defaultEtlItemConf = new EtlItemConfiguration();
		this.defaultEtlItemConf.setRelatedEtlConf(this);
		this.dataModel = new DataModelConfiguration();
	}

	public DatabaseObjectInstantiationMode getDatabaseObjectInstantiationMode() {

		if (isDynamic()) {
			return DatabaseObjectInstantiationMode.DYNAMIC_GENERIC;
		} else if (this.dataModel.isInitialized()) {
			return this.dataModel.getDatabaseObjectInstantiationMode();
		} else {
			throw new EtlConfException("The dataModel is not initialized!");
		}
	}

	public SchemaMetadataMode getSchemaMetadataMode() {
		return dataModel != null && dataModel.getSchemaMetadataMode() != null ? dataModel.getSchemaMetadataMode()
				: schemaMetadataMode;
	}

	public void setSchemaMetadataMode(SchemaMetadataMode schemaMetadataMode) {
		getDataModel().setSchemaMetadataMode(schemaMetadataMode);
	}

	public DataModelConfiguration getDataModel() {

		if (dataModel == null) {
			dataModel = new DataModelConfiguration();
		}
		return dataModel;
	}

	public void setDataModel(DataModelConfiguration dataModel) {
		this.dataModel = dataModel == null ? new DataModelConfiguration() : dataModel;
	}

	public String getSrcPojoPackageName() {

		if (utilities.stringHasValue(getDataModel().getSrcPojoPackageName())) {
			return getDataModel().getSrcPojoPackageName();
		}
		return null;
	}

	public String getDstPojoPackageName() {

		if (utilities.stringHasValue(getDataModel().getDstPojoPackageName())) {
			return getDataModel().getDstPojoPackageName();
		}

		return null;
	}

	public String getSrcSchema() {

		if (utilities.stringHasValue(getDataModel().getSrcSchema())) {
			return getDataModel().getSrcSchema();
		}
		return hasSrcConnInfo() ? getSrcConnInfo().getSchema() : null;
	}

	public String getDstSchema() {

		if (utilities.stringHasValue(getDataModel().getDstSchema())) {
			return getDataModel().getDstSchema();
		}
		return hasDstConnInfo() ? getDstConnInfo().getSchema() : null;
	}

	public boolean shouldOverrideExistingDataModelElement() {
		return getDataModel().shouldOverrideExistingDataModelElement();
	}

	public Boolean getIgnoreAllStartupScripts() {
		return ignoreAllStartupScripts;
	}

	public void setIgnoreAllStartupScripts(Boolean ignoreAllStartupScripts) {
		this.ignoreAllStartupScripts = ignoreAllStartupScripts;
	}

	public Boolean ignoreAllStartupScripts() {
		return isTrue(ignoreAllStartupScripts);
	}

	public Boolean getQuickStatusCheck() {
		return quickStatusCheck;
	}

	public void setQuickStatusCheck(Boolean quickStatusCheck) {
		this.quickStatusCheck = quickStatusCheck;
	}

	public boolean quickStatusCheck() {
		return isTrue(quickStatusCheck);
	}

	public static final int DEFAULT_INTRO_MODE_PERCENTAGE = 10;

	public Boolean getIntroMode() {
		return introMode;
	}

	public void setIntroMode(Boolean introMode) {
		this.introMode = introMode;
	}

	public boolean introMode() {
		return isTrue(introMode);
	}

	public Integer getIntroModePercentage() {
		return introModePercentage;
	}

	public void setIntroModePercentage(Integer introModePercentage) {
		this.introModePercentage = introModePercentage;
	}

	/**
	 * @return the intro mode percentage limited to [1, 100], or the default (10) when
	 *         not defined
	 */
	@JsonIgnore
	public int getEffectiveIntroModePercentage() {
		if (introModePercentage == null || introModePercentage <= 0) {
			return DEFAULT_INTRO_MODE_PERCENTAGE;
		}

		return Math.min(introModePercentage, 100);
	}

	@JsonIgnore
	public synchronized DataModelClassLoader getDataModelClassLoader() {

		if (dataModelClassLoader == null) {
			dataModelClassLoader = new DataModelClassLoader(getPOJOCompiledFilesDirectory(), getModuleRootDirectory(),
					getClassPathAsFiles());
		}
		return dataModelClassLoader;
	}

	@JsonIgnore
	public Class<? extends EtlDatabaseObject> loadDataModelClass(String fullClassName) throws ClassNotFoundException {
		Class<? extends EtlDatabaseObject> loaded = getDataModelClasses().get(fullClassName);

		if (loaded != null) {
			return loaded;
		}

		synchronized (this) {
			loaded = getDataModelClasses().get(fullClassName);

			if (loaded == null) {
				loaded = getDataModelClassLoader().loadDatabaseObjectClass(fullClassName);
				getDataModelClasses().put(fullClassName, loaded);
			}
			return loaded;
		}
	}

	private Map<String, Class<? extends EtlDatabaseObject>> getDataModelClasses() {

		if (dataModelClasses == null) {
			dataModelClasses = new ConcurrentHashMap<>();
		}
		return dataModelClasses;
	}

	/**
	 * Makes newly compiled classes visible without changing identities already
	 * cached.
	 */
	public synchronized void refreshDataModelClassLoader() {
		closeDataModelClassLoader();
		dataModelClassLoader = null;
	}

	public synchronized void resetDataModelClassLoader() {
		closeDataModelClassLoader();
		dataModelClassLoader = null;
		getDataModelClasses().clear();
	}

	private void closeDataModelClassLoader() {

		if (dataModelClassLoader == null) {
			return;
		}

		try {
			dataModelClassLoader.close();
		} catch (IOException exception) {
			throw new EtlExceptionImpl("Could not close the data-model class loader", exception);
		}
	}

	public boolean usesPrecompiledSchemaMetadata() {
		return getSchemaMetadataMode() != null && getSchemaMetadataMode().usesFilesFirst();
	}

	public EtlConfParamsAsDataSource getParamsAsDataSource() {
		return paramsAsDataSource;
	}

	public void setParamsAsDataSource(EtlConfParamsAsDataSource paramsAsDataSource) {
		this.paramsAsDataSource = paramsAsDataSource;
	}

	public void setStageRecordIssueBehavior(ActionOnEtlIssue stageRecordIssueBehavior) {
		this.stageRecordIssueBehavior = stageRecordIssueBehavior;
	}

	public ActionOnEtlIssue getStageRecordIssueBehavior() {
		return this.stageRecordIssueBehavior;
	}

	public Boolean isInitialized() {
		return isTrue(initialized);
	}

	public Boolean getInitialized() {
		return isTrue(initialized);
	}

	public void setInitialized(Boolean initialized) {
		this.initialized = initialized;
	}

	public ActionOnEtlIssue getDefaultMissingRequiredObjectBehavior() {
		return defaultMissingRequiredObjectBehavior;
	}

	public void setDefaultMissingRequiredObjectBehavior(ActionOnEtlIssue defaultMissingRequiredObjectBehavior) {
		this.defaultMissingRequiredObjectBehavior = defaultMissingRequiredObjectBehavior;
	}

	public ActionOnEtlIssue defaultMissingRequiredObjectBehavior() {
		return this.defaultMissingRequiredObjectBehavior;
	}

	public Boolean getDoNotWarnOnNoDstObjectFound() {
		return doNotWarnOnNoDstObjectFound;
	}

	public void setDoNotWarnOnNoDstObjectFound(Boolean doNotWarnOnNoDstObjectFound) {
		this.doNotWarnOnNoDstObjectFound = doNotWarnOnNoDstObjectFound;
	}

	public EtlItemConfiguration getDefaultEtlItemConf() {
		return defaultEtlItemConf;
	}

	@Override
	public List<EtlFragmentInclude> getInclude() {
		return this.include;
	}

	public void setInclude(List<EtlFragmentInclude> include) {
		this.include = include;
	}

	public List<ExternalDataSourceConfiguration> getExternalDataSources() {
		return externalDataSources;
	}

	public void setExternalDataSources(List<ExternalDataSourceConfiguration> externalDataSources) {
		this.externalDataSources = externalDataSources;
	}

	public boolean hasExternalDataSources() {
		return utilities.listHasElement(this.externalDataSources);
	}

	public Map<String, String> getDefaultFieldValues() {
		return defaultFieldValues;
	}

	public void setDefaultFieldValues(Map<String, String> defaultFieldValues) {
		this.defaultFieldValues = defaultFieldValues;
	}

	public Boolean hasDefaultFieldsValues() {
		return this.getDefaultFieldValues() != null && !this.getDefaultFieldValues().isEmpty();
	}

	public List<String> getIgnorableStartupScripts() {
		return ignorableStartupScripts;
	}

	public void setIgnorableStartupScripts(List<String> ignorableStartupScripts) {
		this.ignorableStartupScripts = ignorableStartupScripts;
	}

	public Boolean getDisableDefaultObjectCreation() {
		return disableDefaultObjectCreation;
	}

	public void setDisableDefaultObjectCreation(Boolean disableDefaultObjectCreation) {
		this.disableDefaultObjectCreation = disableDefaultObjectCreation;
	}

	public Boolean disableDefaultObjectCreation() {
		return isTrue(getDisableDefaultObjectCreation());
	}

	public Boolean getEnsureEtlStageTablesExist() {
		return ensureEtlStageTablesExist;
	}

	public void setEnsureEtlStageTablesExist(Boolean ensureEtlStageTablesExist) {
		this.ensureEtlStageTablesExist = ensureEtlStageTablesExist;
	}

	public Boolean ensureEtlStageTablesExist() {
		return this.ensureEtlStageTablesExist != null && this.ensureEtlStageTablesExist;
	}

	public String getDefaultSourceTable() {
		return defaultSourceTable;
	}

	public void setDefaultSourceTable(String defaultSourceTable) {
		this.defaultSourceTable = defaultSourceTable;
	}

	public RelationshipResolutionStrategy getRelationshipResolutionStrategy() {
		return relationshipResolutionStrategy;
	}

	public void setRelationshipResolutionStrategy(RelationshipResolutionStrategy relationshipResolutionStrategy) {
		this.relationshipResolutionStrategy = relationshipResolutionStrategy;
	}

	public List<String> getRelatedEtlSrcTables() {
		return relatedEtlSrcTables;
	}

	public void setRelatedEtlSrcTables(List<String> relatedEtlSrcTables) {
		this.relatedEtlSrcTables = relatedEtlSrcTables;
	}

	public String getTemplatesDir() {
		return templatesDir;
	}

	public void setTemplatesDir(String templatesDir) {
		this.templatesDir = templatesDir;
	}

	public String getEtlConfDir() {
		return etlConfDir;
	}

	public void setEtlConfDir(String etlConfDir) {
		this.etlConfDir = etlConfDir;
	}

	public Integer getPrimaryKeyInitialIncrementValue() {
		return primaryKeyInitialIncrementValue;
	}

	public void setPrimaryKeyInitialIncrementValue(Integer primaryKeyInitialIncrementValue) {
		this.primaryKeyInitialIncrementValue = primaryKeyInitialIncrementValue;
	}

	public AutoIncrementHandlingType getAutoIncrementHandlingType() {
		return autoIncrementHandlingType;
	}

	public void setAutoIncrementHandlingType(AutoIncrementHandlingType autoIncrementHandlingType) {
		this.autoIncrementHandlingType = autoIncrementHandlingType;
	}

	public EtlConfiguration getParentEtlConf() {
		return parentEtlConf;
	}

	public void setParentEtlConf(EtlConfiguration parentEtlConf) {
		this.parentEtlConf = parentEtlConf;
	}

	public boolean hasParentEtlConf() {
		return this.parentEtlConf != null;
	}

	public EtlConfigurationSrcConf getDynamicSrcConf() {
		return dynamicSrcConf;
	}

	public void setDynamicSrcConf(EtlConfigurationSrcConf dynamicSrcConf) {
		this.dynamicSrcConf = dynamicSrcConf;
	}

	public boolean isDynamic() {
		return this.getDynamicSrcConf() != null;
	}

	public void setTestingEtlItemConfiguration(EtlItemConfiguration testingEtlItemConfiguration) {
		this.testingEtlItemConfiguration = testingEtlItemConfiguration;
	}

	public EtlItemConfiguration getTestingEtlItemConfiguration() {
		return testingEtlItemConfiguration;
	}

	public int getWaitTimeToCheckStatus() {
		return waitTimeToCheckStatus;
	}

	public void setWaitTimeToCheckStatus(int waitTimeToCheckStatus) {
		this.waitTimeToCheckStatus = waitTimeToCheckStatus;
	}

	public String getManualMapPrimaryKeyOnField() {
		return manualMapPrimaryKeyOnField;
	}

	public void setManualMapPrimaryKeyOnField(String manualMapPrimaryKeyOnField) {
		this.manualMapPrimaryKeyOnField = manualMapPrimaryKeyOnField;
	}

	public boolean isManualStart() {
		return manualStart;
	}

	public void setManualStart(boolean manualStart) {
		this.manualStart = manualStart;
	}

	public String getConfigFilePath() {
		return configFilePath;
	}

	public void setConfigFilePath(String configFilePath) {
		this.configFilePath = configFilePath;
	}

	public EtlConfigurationTableConf getSkippedRecordTabConf() {
		return skippedRecordTabConf;
	}

	public void setSkippedRecordTabConf(EtlConfigurationTableConf skippedRecordTabConf) {
		this.skippedRecordTabConf = skippedRecordTabConf;
	}

	public EtlConfigurationTableConf getRecordWithDefaultParentsInfoTabConf() {
		return recordWithDefaultParentsInfoTabConf;
	}

	public void setRecordWithDefaultParentsInfoTabConf(EtlConfigurationTableConf recordWithDefaultParentsInfoTabConf) {
		this.recordWithDefaultParentsInfoTabConf = recordWithDefaultParentsInfoTabConf;
	}

	public boolean isDoTransformsPrimaryKeys() {
		return !isDoNotTransformsPrimaryKeys();
	}

	public boolean isDoNotTransformsPrimaryKeys() {
		return doNotTransformsPrimaryKeys;
	}

	public void setDoNotTransformsPrimaryKeys(boolean doNotTransformsPrimaryKeys) {
		this.doNotTransformsPrimaryKeys = doNotTransformsPrimaryKeys;
	}

	public EtlConfigurationTableConf getEtlRecordErrorTabCof() {
		return etlRecordErrorTabCof;
	}

	public EtlConfigurationTableConf getDefaultGeneratedObjectKeyTabConf() {
		return defaultGeneratedObjectKeyTabConf;
	}

	public Map<String, String> getParams() {
		return params;
	}

	public void setParams(Map<String, String> params) {
		this.params = params;
	}

	public List<TableConfiguration> getConfiguredTables() {
		return utilities.parseList(configuredTables, TableConfiguration.class);
	}

	public void setConfiguredTables(List<AbstractTableConfiguration> configuredTables) {
		this.configuredTables = configuredTables;
	}

	public int increaseQtyLoadedTables(String tableName) {

		synchronized (stringLock) {

			if (this.qtyLoadedTables.containsKey(tableName)) {
				int currentValue = this.qtyLoadedTables.get(tableName);

				this.qtyLoadedTables.put(tableName, currentValue + 1);
			} else {
				this.qtyLoadedTables.put(tableName, 1);
			}

			return this.qtyLoadedTables.get(tableName);
		}
	}

	public void setSyncStageSchema(String syncStageSchema) {
		this.syncStageSchema = syncStageSchema;
	}

	@JsonIgnore
	public List<AbstractTableConfiguration> getAllTables() {
		return allTables;
	}

	public void setAllTables(List<AbstractTableConfiguration> allTables) {
		this.allTables = allTables;
	}

	public void setRelatedController(ProcessController relatedController) {
		this.relatedController = relatedController;
	}

	@JsonIgnore
	public ProcessController getRelatedController() {
		return relatedController;
	}

	public boolean isDisabled() {
		return disabled;
	}

	public void setDisabled(boolean disabled) {
		this.disabled = disabled;
	}

	public Date getStartDate() {
		Object startDate = getParamValue("startDate");

		if (utilities.objectHasValue(startDate)) {
			return DateAndTimeUtilities.createDate(startDate.toString());
		}

		return null;
	}

	public Date getEndDate() {
		Object endDate = getParamValue("endDate");

		if (utilities.objectHasValue(endDate)) {
			return DateAndTimeUtilities.createDate(endDate.toString());
		}

		return null;
	}

	@JsonIgnore
	public EtlConfiguration getChildConfig() {
		return childConfig;
	}

	public void setChildConfig(EtlConfiguration childConfig) {
		this.childConfig = childConfig;
	}

	public String getChildConfigFilePath() {
		return childConfigFilePath;
	}

	public void setChildConfigFilePath(String childConfigFilePath) {
		this.childConfigFilePath = childConfigFilePath;
	}

	@JsonIgnore
	public String getPojoPackage(EtlSide side) {

		if (side == null) {
			throw new ForbiddenOperationException("Cannot resolve the POJO package without an ETL side");
		}
		return side.isDst() ? getDstPojoPackageName() : getSrcPojoPackageName();
	}

	@JsonIgnore
	public String getDataModelId(EtlSide side) {

		if (side == null) {
			throw new ForbiddenOperationException("Cannot resolve the data-model identity without an ETL side");
		}
		return side.isDst() ? getDataModel().getDstDataModelId() : getDataModel().getSrcDataModelId();
	}

	@JsonIgnore
	public DatabaseModelGenerationContext createDatabaseModelGenerationContext(EtlSide side, Connection connection) {

		if (side == null) {
			throw new ForbiddenOperationException("Cannot create a data-model generation context without an ETL side");
		}

		return side.isDst() ? DatabaseModelGenerationContext.destination(getDataModel(), connection)
				: DatabaseModelGenerationContext.source(getDataModel(), connection);
	}

	@JsonIgnore
	public String getSchema(DBConnectionInfo connInfo) {

		if (connInfo == null) {
			return null;
		}

		if (connInfo == getDstConnInfo() || connInfo.isDstConn()) {
			return getDstSchema();
		}

		if (connInfo == getSrcConnInfo() || connInfo == getMainConnInfo() || connInfo.isSrcConn()
				|| connInfo.isMainConn()) {
			return getSrcSchema();
		}
		return utilities.stringHasValue(connInfo.getSchema()) ? connInfo.getSchema() : getSrcSchema();
	}

	public DBConnectionInfo getMainConnInfo() {
		return mainConnInfo;
	}

	public void setMainConnInfo(DBConnectionInfo mainConnInfo) {
		this.mainConnInfo = mainConnInfo;
	}

	@Override
	public DBConnectionInfo getSrcConnInfo() {
		return srcConnInfo;
	}

	public void setSrcConnInfo(DBConnectionInfo srcConnInfo) {
		this.srcConnInfo = srcConnInfo;
		this.connectorRegistry = null;
	}

	public DBConnectionInfo getDstConnInfo() {
		return dstConnInfo;
	}

	public void setDstConnInfo(DBConnectionInfo dstConnInfo) {
		this.dstConnInfo = dstConnInfo;
		this.connectorRegistry = null;
	}

	public List<ConnectorEndpointConfiguration> getConnectors() {
		return connectors;
	}

	public void setConnectors(List<ConnectorEndpointConfiguration> connectors) {
		this.connectors = connectors;
		this.connectorRegistry = null;
	}

	public boolean hastDefaultSourceConnector() {
		return utilities.stringHasValue(this.defaultSourceConnector);
	}

	public String getDefaultSourceConnector() {
		return defaultSourceConnector;
	}

	public void setDefaultSourceConnector(String defaultSourceConnector) {
		this.defaultSourceConnector = defaultSourceConnector;
		this.connectorRegistry = null;
	}

	public String getDefaultDestinationConnector() {
		return defaultDestinationConnector;
	}

	public void setDefaultDestinationConnector(String defaultDestinationConnector) {
		this.defaultDestinationConnector = defaultDestinationConnector;
	}

	private synchronized void initializeConnectorRegistry() {

		if (this.connectorRegistry == null) {
			this.connectorRegistry = new ConnectorRegistry(this.connectors, this.srcConnInfo, this.dstConnInfo);

			if (this.srcConnInfo == null) {
				this.srcConnInfo = resolveRequiredSrcConnInfo(this.connectorRegistry);
			}

			// Startup scripts, schema restoration and specialised processors still
			// use the JDBC destination view even when endpoints are configured only
			// through the connector catalog. FILE destinations have no such view.
			if (this.dstConnInfo == null && utilities.stringHasValue(this.defaultDestinationConnector)) {
				ConnectorEndpoint destination = this.connectorRegistry.select(this.defaultDestinationConnector,
						null, EtlSide.DST, false);
				if (destination.getType() == ConnectorType.JDBC) {
					this.dstConnInfo = destination.unwrap(DBConnectionInfo.class);
				}
			}
		}
	}

	private DBConnectionInfo resolveRequiredSrcConnInfo(ConnectorRegistry registry) {

		if (this.srcConnInfo != null) {
			return this.srcConnInfo;
		}

		if (!utilities.stringHasValue(this.defaultSourceConnector)) {
			throw new IllegalArgumentException("srcConnInfo is required when defaultSourceConnector is not configured");
		}

		ConnectorEndpoint endpoint = registry.get(this.defaultSourceConnector);

		if (endpoint.getType() != ConnectorType.JDBC) {
			throw new IllegalArgumentException("srcConnInfo is required when defaultSourceConnector '"
					+ this.defaultSourceConnector + "' is not JDBC");
		}

		registry.select(this.defaultSourceConnector, null, EtlSide.SRC, false);
		return endpoint.unwrap(DBConnectionInfo.class);
	}

	@JsonIgnore
	public ConnectorRegistry getInitializedConnectorRegistry() {

		if (this.connectorRegistry == null) {
			throw new IllegalStateException("Connector registry has not been initialized");
		}

		return this.connectorRegistry;
	}

	public List<EtlItemConfiguration> getEtlItemConfiguration() {
		return this.etlItemConfiguration;
	}

	public List<String> parseEtlConfigurationsToString_() {
		List<String> tableConfigurationsAsString = new ArrayList<>();

		if (utilities.listHasElement(getEtlItemConfiguration())) {

			for (EtlItemConfiguration tc : getEtlItemConfiguration()) {
				tableConfigurationsAsString.add(tc.getConfigCode());
			}
		}

		return tableConfigurationsAsString;
	}

	public String getEtlRootDirectory() {
		return this.etlRootDirectory;
	}

	public void setEtlRootDirectory(String etlRootDirectory) {
		this.etlRootDirectory = etlRootDirectory;
	}

	public String generateProcessStatusFolder() {
		return this.getEtlRootDirectory() + FileUtilities.getPathSeparator() + "process_status"
				+ FileUtilities.getPathSeparator() + "destination";
	}

	public void setEtlItemConfiguration(List<EtlItemConfiguration> etlItemConfiguration) {

		if (etlItemConfiguration != null) {

			for (EtlItemConfiguration config : etlItemConfiguration) {
				config.setRelatedEtlConfig(this);
			}
		}

		this.etlItemConfiguration = etlItemConfiguration;
	}

	/**
	 * Resolves the root ETL items assigned to an operation. Child item
	 * configurations are intentionally not considered independently; they follow
	 * their selected root item.
	 */
	public List<EtlItemConfiguration> resolveEtlItems(EtlOperationConfig operation) {
		List<EtlItemConfiguration> resolved = new ArrayList<>();

		if (!hasEtlItemsConf()) {
			return resolved;
		}

		Set<String> whiteList = new LinkedHashSet<>(operation.resolveEtlItemConfigCodeWhiteList());
		Set<String> blackList = new LinkedHashSet<>(operation.resolveEtlItemConfigCodeBlackList());

		for (EtlItemConfiguration item : this.getEtlItemConfiguration()) {
			String configCode = item.getConfigCode();
			boolean included = whiteList.isEmpty() || whiteList.contains(configCode);

			if (included && !blackList.contains(configCode)) {
				resolved.add(item);
			}
		}

		return resolved;
	}

	public String getSyncStageSchema() {
		String schema;

		if (utilities.stringHasValue(this.syncStageSchema)) {
			schema = this.syncStageSchema;
		} else {
			schema = "sync_stage_area";
		}

		return schema.toLowerCase();
	}

	public String getOriginAppLocationCode() {
		return originAppLocationCode;
	}

	public void setOriginAppLocationCode(String originAppLocationCode) {
		this.originAppLocationCode = originAppLocationCode;
	}

	public void setRelatedConfFile(File relatedConfFile) {
		this.relatedConfFile = relatedConfFile;
	}

	@JsonIgnore
	public File getRelatedConfFile() {
		return relatedConfFile;
	}

	public static <T extends EtlDatabaseObject> EtlConfiguration loadFromFile(File file)
			throws IOException, ForbiddenOperationException {

		String json = FileUtilities.realAllFileAsString(file);

		EtlConfiguration conf = EtlConfiguration
				.loadFromJSON(EtlDataConfiguration.resolvePlaceholders(json, null, null, true), file);

		conf.setConfigFilePath(file.getAbsolutePath());

		conf.setRelatedConfFile(file);

		return conf;
	}

	/**
	 * Loads the code for each
	 *
	 * @throws ForbiddenOperationException
	 * @throws DBException
	 */
	public void init(OpenConnection conn) throws ForbiddenOperationException, DBException {

		if (this.isInitialized() || this.isDisabled()) {
			return;
		}

		if (isDynamic()) {
			throw new EtlExceptionImpl("Initialization of dynamic EtlConf is forbidden!");
		}

		synchronized (LOCK_READ) {

			if (this.isInitialized()) {
				return;
			}

			OpenConnection srcConn = null;

			OpenConnection dstConn = null;

			try {

				this.ensureEtlConfDirResolved();

				this.applyIncludes();

				this.initializeConnectorRegistry();

				this.getDataModel().init(this);

				this.defaultGeneratedObjectKeyTabConf = new EtlConfigurationTableConf(
						EtlConfiguration.DEFAULT_GENERATED_OBJECT_KEY_TABLE_NAME, this);

				this.skippedRecordTabConf = new EtlConfigurationTableConf(EtlConfiguration.SKIPPED_RECORD_TABLE_NAME,
						this);

				this.etlRecordErrorTabCof = new EtlConfigurationTableConf(EtlConfiguration.ETL_RECORD_ERROR_TABLE_NAME,
						this);

				this.recordWithDefaultParentsInfoTabConf = new EtlConfigurationTableConf(
						this.getRecordWithDefaultParentInfoTableName(), this);

				this.recordWithDefaultParentsInfoTabConf.setParentConf(this);

				if (this.hasMainConnInfo()) {
					this.getMainConnInfo().init(this);
				}

				if (this.hasSrcConnInfo()) {
					this.getSrcConnInfo().init(this);
				}

				if (this.hasDstConnInfo()) {
					this.getDstConnInfo().init(this);
				}

				if (this.getAutoIncrementHandlingType() == null) {

					if (this.getPrimaryKeyInitialIncrementValue() != null
							&& this.getPrimaryKeyInitialIncrementValue() > 0) {
						this.autoIncrementHandlingType = AutoIncrementHandlingType.IGNORE_SCHEMA_DEFINITION;
					} else {
						this.autoIncrementHandlingType = AutoIncrementHandlingType.AS_SCHEMA_DEFINED;
					}
				}

				if (this.getPrimaryKeyInitialIncrementValue() == null) {
					this.setPrimaryKeyInitialIncrementValue(0);
				}

				if (this.templatesDir == null) {
					this.templatesDir = this.getRelatedConfFile().getParent() + File.separator
							+ DEFAULT_ETL_ELEMENTS_TEMPLATE_DIR;
				}

				for (EtlOperationConfig operation : this.getOperations()) {
					operation.init(this);
				}

				DatabaseModelGenerationProcessor.prepareForRegeneration(this);

				srcConn = this.openSrcConn(this);

				ensureEtlBaseSchemaTablesExists(srcConn);

				materializeExternalDataSources();

				dstConn = tryOpenDstConn(this);

				if (hasEtlItemsConf()) {

					List<EtlItemConfiguration> allItem = new ArrayList<>();

					EtlCounter counter = new EtlCounter();

					for (EtlItemConfiguration item : this.getEtlItemConfiguration()) {
						counter.increase();

						item.setRelatedEtlConfig(this);

						if (item.isDynamic()) {
							List<EtlItemConfiguration> dynamicItems = item.generateDynamicItems(this, srcConn);

							if (utilities.listHasElement(dynamicItems)) {
								debug("Found Dynamic Item on position [" + counter.getCounter() + "] whith "
										+ dynamicItems.size() + " returned item!");

								for (EtlItemConfiguration dItem : dynamicItems) {
									allItem.add(dItem);

									dItem.init(this, false, srcConn);
								}

							} else {
								warn("No Item was returned on dynamic item [" + counter.getCounter() + "]");
							}

						} else {

							if (item.getAutoIncrementHandlingType() == null) {
								item.setAutoIncrementHandlingType(this.getAutoIncrementHandlingType());
							}

							if (item.getPrimaryKeyInitialIncrementValue() == null) {
								item.setPrimaryKeyInitialIncrementValue(this.getPrimaryKeyInitialIncrementValue());
							}

							allItem.add(item);

							info("Starting initialization of item " + counter);

							item.init(this, false, srcConn);

							info("Item initialized: " + item.getConfigCode());
						}
					}

					this.setEtlItemConfiguration(allItem);
				}

				if (this.hasTestingItem()) {
					this.getTestingEtlItemConfiguration().init(this, true, srcConn);
				}

				if (this.relatedEtlSrcTables != null) {

					for (String tableName : this.relatedEtlSrcTables) {
						addConfiguredTable(new GenericTableConfiguration(tableName));
					}
				}

				DefaultEtlValidator.tryToValidate(this, srcConn, dstConn);

				this.initParamsDataSource(srcConn, dstConn);

				this.setInitialized(true);
			} finally {
				finalizeConnection(srcConn, this);
				finalizeConnection(dstConn, this);
			}
		}
	}

	private void ensureEtlConfDirResolved() {

		if (this.etlConfDir == null) {
			File currDir = new File(this.getRelatedConfFile().getParent());

			while (this.etlConfDir == null && currDir != null) {

				if (currDir.getName().equals("conf")) {
					this.etlConfDir = currDir.getAbsolutePath();
				} else {
					currDir = currDir.getParentFile();
				}
			}

			if (currDir == null) {
				this.etlConfDir = this.getRelatedConfFile().getParent();
			}

		}
	}

	public boolean usesPrecompiledPojoObjects() {
		return getDatabaseObjectInstantiationMode().isPreCompiled();
	}

	public boolean usesPrecompiledPojoObjectsWithFallBack() {
		return getDatabaseObjectInstantiationMode().isPreCompiledWithFallBack();
	}

	public boolean usesDynamicGenericObjects() {
		return getDatabaseObjectInstantiationMode().isDynamic();
	}

	private void initParamsDataSource(Connection srcConn, Connection dstConn) throws DBException {
		this.paramsAsDataSource = new EtlConfParamsAsDataSource(this);
		this.paramsAsDataSource.fullLoad(srcConn);
	}

	public boolean hasEtlItemsConf() {
		return utilities.listHasElement(this.getEtlItemConfiguration());
	}

	public void ensureEtlStageTablesExist(Connection srcConn, Connection dstConn) throws DBException {
		EtlCounter counter = new EtlCounter();

		for (EtlItemConfiguration item : this.getEtlItemConfiguration()) {
			item.ensureEtlStageTableExists(counter, this.getDefaultOperation(), srcConn);
		}

		if (hasTestingItem()) {
			this.getTestingEtlItemConfiguration().ensureEtlStageTableExists(counter, this.getDefaultOperation(),
					srcConn);
		}

	}

	private void ensureEtlBaseSchemaTablesExists(OpenConnection conn) throws DBException {

		if (!this.isImportStageSchemaExists(conn)) {
			this.createStageSchema(conn);
		}

		if (!existInconsistenceInfoTable(conn)) {
			createInconsistenceInfoTable(conn);
		}

		if (!existOperationProgressInfoTable(conn)) {
			createTableOperationProgressInfo(conn);
		}

		if (!existsDefaultGeneratedObjectKeyTable(conn)) {
			createDefaultGeneratedObjectKeyTable(conn);
		}

		if (!existEtlRecordErrorTable(conn)) {
			createEtlRecordErrorTable(conn);
		}

		if (!existsSkippedRecordsTable(conn)) {
			createSkippedRecordsTable(conn);
		}

		if (!existRelatedRecursiveRecordInfoTable(conn)) {
			debug("GENERATING RELATED RECURSIVE TABLE");

			createRecordWithDefaultParentInfoTable(conn);

			debug("RELATEDRECURSIVE TABLE GENERATED");
		}

		if (this.hasDstConnInfo()) {

			// Try to openConnection to determine if db schama exists
			boolean dstDbExists = false;
			OpenConnection dstConn = null;

			try {
				dstConn = getDstConnInfo().openConnection(this);

				dstDbExists = true;
			} catch (DBException e) {

				if (DBUtilities.determineDataBaseFromException(e).equals(DBUtilities.MYSQL_DATABASE)) {

					if (!DBException.checkIfExceptionContainsMessage(e, "Unknown database")) {
						throw e;
					}
				} else {
					throw e;
				}
			} catch (Exception e) {
				e.printStackTrace();

				err("Error happened while handling dstConn", e);
			}

			finally {
				finalizeConnection(dstConn, this);
			}

			if (!dstDbExists) {
				this.getDstConnInfo().restoreDump(this);
			}
		}

		tryToExecuteStartupScripts(getSrcConnInfo(), getDstConnInfo());
	}

	/**
	 * Copies the external data sources to their local tables. Runs after the startup scripts and before
	 * the initialization of the items, so the items can reference the local tables. Dynamic
	 * configurations (with parent) use the tables materialized by the parent.
	 */
	private void materializeExternalDataSources() throws DBException {
		if (this.hasParentEtlConf() || !this.hasExternalDataSources()) {
			return;
		}

		new ExternalDataSourceMaterializer(this).materializeAll(this.getExternalDataSources());
	}

	private void tryToExecuteStartupScripts(DBConnectionInfo srcConnInfo, DBConnectionInfo dstConnInfo)
			throws DBException {

		if (ignoreAllStartupScripts()) {
			return;
		}

		if (!this.hasParentEtlConf()) {

			warn("Ensuring execution of startup scripts...");

			executeStartupScripts(EtlSide.SRC, srcConnInfo, this.getSrcSqlStartupScriptsDirectory());
			executeStartupScripts(EtlSide.DST, dstConnInfo, this.getDstSqlStartupScriptsDirectory());
		}
	}

	/**
	 * Executes the startup scripts of one side on the database of that side. The executions are
	 * recorded on the database itself (see {@link StartupScriptExecutionRegistry}), so a new database
	 * receives the scripts even when they were already executed on another database.
	 */
	private void executeStartupScripts(EtlSide etlSide, DBConnectionInfo connInfo, File scriptsDir)
			throws DBException {

		File[] scripts = scriptsDir.listFiles(File::isFile);

		if (scripts == null || scripts.length == 0) {
			return;
		}

		if (connInfo == null) {
			throw new ForbiddenOperationException("There are " + etlSide + " startup scripts on '" + scriptsDir
					+ "' but no " + etlSide + " connection is configured");
		}

		Arrays.sort(scripts, Comparator.comparing(File::getName));

		debug("Found " + scripts.length + " scripts on " + etlSide + " startup scripts!");

		StartupScriptExecutionRegistry registry = new StartupScriptExecutionRegistry(connInfo, etlSide, this);

		for (File script : scripts) {
			boolean ignorable = isIgnorableStartupScript(script);

			StartupScriptExecutionRegistry.Decision decision = StartupScriptExecutionRegistry.decide(ignorable,
					!ignorable && registry.isExecuted(script), !ignorable && legacyScriptMarkerExists(etlSide, script));

			switch (decision) {
				case SKIP_IGNORED:
					break;
				case SKIP_ALREADY_EXECUTED:
					warn("Script was already executed on database '" + connInfo.determineSchema() + "': " + script);
					break;
				case REGISTER_LEGACY_EXECUTION:
					warn("Script '" + script + "' was marked as executed by a previous ETL version. Recording it on database '"
							+ connInfo.determineSchema() + "' without executing it again");

					registry.markAsExecuted(script, this.generateProcessId(), true);
					retireLegacyScriptMarker(etlSide, script);
					break;
				case EXECUTE:
					try {
						DBUtilities.runScriptOnDbServer(connInfo, script.getAbsolutePath());
					}
					catch (Exception e) {
						err("Error found while executing script '" + script + "'", e);

						throw e;
					}

					registry.markAsExecuted(script, this.generateProcessId(), false);
					break;
			}
		}
	}

	private boolean isIgnorableStartupScript(File script) {

		if (utilities.listHasElement(this.getIgnorableStartupScripts())) {

			for (String s : this.getIgnorableStartupScripts()) {

				if (s.equals(script.getName())) {
					return true;
				}
			}
		}

		return false;
	}

	/**
	 * Path of the file used by previous ETL versions to mark a startup script as executed. These
	 * markers do not say on which database the script ran; they are only read to record the scripts
	 * already executed on the database in use, and are then retired.
	 */
	private String generateLegacyExecutedScriptPath(EtlSide etlSide, File script) {
		return this.getEtlRootDirectory() + "/process_status/executed-startup-scripts/" + etlSide + "_"
				+ FileUtilities.generateFileName(script);
	}

	private boolean legacyScriptMarkerExists(EtlSide etlSide, File script) {
		return new File(generateLegacyExecutedScriptPath(etlSide, script)).exists();
	}

	private void retireLegacyScriptMarker(EtlSide etlSide, File script) {
		File marker = new File(generateLegacyExecutedScriptPath(etlSide, script));
		File retired = new File(marker.getAbsolutePath() + ".migrated");

		if (retired.exists()) {
			retired.delete();
		}

		if (!marker.renameTo(retired)) {
			warn("Could not retire the legacy startup script marker '" + marker + "'");
		}
	}

	public boolean hasTestingItem() {
		return this.getTestingEtlItemConfiguration() != null && !this.getTestingEtlItemConfiguration().isDisabled();
	}

	synchronized String finalizeItemCodeGeneration(String code) {

		if (this.generatedItemCodes == null) {
			this.generatedItemCodes = new ArrayList<>();
		}

		String newCode = code + "_001";

		int i = 1;

		while (this.generatedItemCodes.contains(newCode)) {
			newCode = code + "_" + utilities.garantirXCaracterOnNumber(++i, 3);
		}

		this.generatedItemCodes.add(newCode);

		return newCode;
	}

	public void addConfiguredTable(AbstractTableConfiguration tableConfiguration) {

		if (!this.configuredTables.contains(tableConfiguration)) {
			this.configuredTables.add(tableConfiguration);
		}
	}

	public void fullLoad() {

		if (this.fullLoaded) {
			return;
		}

		try {

			for (EtlItemConfiguration conf : this.getEtlItemConfiguration()) {

				if (!conf.isFullLoaded()) {
					debug("PERFORMING FULL CONFIGURATION LOAD ON ETL '" + conf.getConfigCode() + "'");
					conf.fullLoad(null);
				}

				debug("THE FULL CONFIGURATION LOAD HAS DONE ON ETL '" + conf.getConfigCode() + "'");
			}

			this.fullLoaded = true;
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
	}

	public static <T extends EtlDatabaseObject> EtlConfiguration loadFromJSON(String json, File srcFile)
			throws ForbiddenOperationException {

		try {
			Class<?>[] types = new Class<?>[1];

			types[0] = ParentTableImpl.class;

			EtlConfiguration etlConfiguration = new ObjectMapperProvider(types).getContext(EtlConfiguration.class)
					.readValue(json, EtlConfiguration.class);

			etlConfiguration.setConfigFilePath(srcFile.getAbsolutePath());

			etlConfiguration.setRelatedConfFile(srcFile);

			if (!etlConfiguration.isDynamic()) {
				etlConfiguration.init(null);
			} else {
				etlConfiguration.initDynamic();
			}

			return etlConfiguration;
		} catch (DBException e) {
			throw new RuntimeException(e);
		} catch (JsonParseException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		} catch (JsonMappingException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		} catch (IOException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		}
	}

	private void initDynamic() {

		if (!isDynamic()) {
			throw new EtlExceptionImpl("This initialization is on only allowed for dynamic EtlConf!");
		}

		if (isInitialized()) {
			return;
		}

		synchronized (LOCK_READ) {

			if (isInitialized()) {
				return;
			}

			this.getMainConnInfo().setRelatedEtlConf(this);

			for (EtlItemConfiguration item : this.getEtlItemConfiguration()) {
				item.setRelatedEtlConfig(this);

				item.getPrimaryDataSource().setParentConf(item);

				if (item.hasDestinations()) {

					for (org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration dst : item
							.getDestinations()) {
						dst.initialize(item);
					}
				}
			}

			this.setInitialized(true);
		}

	}

	public EtlItemConfiguration findSyncEtlConfiguration(String configCode) {
		EtlItemConfiguration tableConfiguration = new EtlItemConfiguration();
		tableConfiguration.setConfigCode(configCode);

		return find(tableConfiguration);
	}

	public AbstractTableConfiguration findSyncTableConfigurationOnAllTables(String tableName) {
		AbstractTableConfiguration tableConfiguration = new GenericTableConfiguration();
		tableConfiguration.setTableName(tableName);

		return utilities.findOnList(this.allTables, tableConfiguration);
	}

	public EtlItemConfiguration find(EtlItemConfiguration config) {
		return utilities.findOnList(this.etlItemConfiguration, config);
	}

	public AbstractTableConfiguration find(AbstractTableConfiguration config) {
		return utilities.findOnList(this.configuredTables, config);
	}

	public List<EtlOperationConfig> getOperations() {
		return operations;
	}

	public void setOperations(List<EtlOperationConfig> operations) {
		this.operations = operations;
	}

	public EtlOperationConfig findOperation(EtlOperationType operationType) {
		EtlOperationConfig toFind = EtlOperationConfig.fastCreate(operationType, this);

		for (EtlOperationConfig op : this.getOperations()) {

			if (op.equals(toFind)) {
				return op;
			}

			EtlOperationConfig child = op.getChild();

			while (child != null) {

				if (child.equals(toFind)) {
					return child;
				}

				child = child.getChild();
			}
		}

		throw new ForbiddenOperationException("THE OPERATION '" + operationType + "' WAS NOT FOUND!!!!");
	}

	@JsonIgnore
	public List<EtlOperationConfig> getOperationsAsList() {
		List<EtlOperationConfig> operationsAsList = new ArrayList<>();

		for (EtlOperationConfig op : this.getOperations()) {
			operationsAsList.add(op);

			EtlOperationConfig child = op.getChild();

			while (child != null) {
				operationsAsList.add(child);

				child = child.getChild();
			}
		}

		return operationsAsList;
	}

	public void validate() throws ForbiddenOperationException {
		String errorMsg = "";
		int errNum = 0;

		if (!utilities.stringHasValue(getOriginAppLocationCode())) {
			errorMsg += ++errNum + ". You must specify value for 'originAppLocationCode' parameter \n";
		}

		if (!utilities.stringHasValue(getEtlRootDirectory())) {
			errorMsg += ++errNum + ". You must specify value for 'etlRootDirectory' parameter\n";
		}

		if (!hasOperation()) {
			this.setOperations(utilities.parseToList(EtlOperationConfig.createDefaultOperation(this)));
		}

		for (EtlOperationConfig operation : this.getOperations()) {
			operation.setRelatedEtlConf(this);

			operation.validate();

			if (this.hasTestingItem()) {
				operation.setDoNotSaveOperationProgress(true);
			}
		}

		for (String selectionIssue : validateEtlItemOperationSelections()) {
			errorMsg += ++errNum + ". " + selectionIssue + "\n";
		}

		for (String connectorIssue : validateConnectorConfigurations()) {
			errorMsg += ++errNum + ". " + connectorIssue + "\n";
		}

		if (this.hasFinalizer()) {
			this.getFinalizer().loadFinalizer();

			if (this.getFinalizer().getFinalizerClazz() == null) {
				errorMsg += ++errNum + ". The Finalizer class [" + this.getFinalizer().getFinalizerFullClassName()
						+ "] cannot be found\n";
			}

			if (this.getFinalizer().getConnectionToUse().isMain() && !this.hasMainConnInfo()) {
				errorMsg += ++errNum
						+ ". The Finalizer 'connectionToUse' is set to 'mainConnInfo' but there is no mainConnInfo  \n";
			}

		}

		List<EtlOperationType> supportedOperations = EtlOperationConfig.getSupportedOperations();

		if (supportedOperations != null) {

			for (EtlOperationType operationType : supportedOperations) {

				if (!isOperationConfigured(operationType) && !operationCanBeOmitted(operationType)) {
					errorMsg += ++errNum + ". The operation '" + operationType + " is not configured\n";
				}
			}
		}

		if (!hasSrcConnInfo()) {
			errorMsg += ++errNum + ". No Src conn were configured!";
		}

		String connIssue = validateTransationConf();

		if (utilities.stringHasValue(connIssue)) {
			errorMsg += ++errNum + ". " + connIssue;
		}

		if (!getDefaultExceptionBehavior().allowedOnEtlConfiguration()) {
			errorMsg += ++errNum + ". The defaultExceptionBehavior: "
					+ (this.getDefaultExceptionBehavior() + " is not allowed!");
		}

		if (!getDefaultInconsistencyBehavior().allowedOnEtlConfiguration()) {
			errorMsg += ++errNum + ". The defaultInconsistencyBehavior: "
					+ (this.getDefaultExceptionBehavior() + " is not allowed!");
		}

		if (this.containsOperation(EtlOperationType.DATABASE_MODEL_GENERATION)) {

			if (!utilities.listHasElement(this.getClassPathAsFiles())) {
				errorMsg += ++errNum
						+ ". dataModel.classPath must contain the dependencies required to compile POJOs during the DATABASE_MODEL_GENERATION operation.";
			}

			if (hasSrcConnInfo() && !utilities.stringHasValue(this.getSrcPojoPackageName())) {
				errorMsg += ++errNum
						+ ". dataModel.srcPojoPackageName must be set when srcConnInfo is configured for the DATABASE_MODEL_GENERATION operation.";
			}

			if (hasDstConnInfo() && !utilities.stringHasValue(this.getDstPojoPackageName())) {
				errorMsg += ++errNum
						+ ". dataModel.dstPojoPackageName must be set when dstConnInfo is configured for the DATABASE_MODEL_GENERATION operation.";
			}

		}

		if (utilities.stringHasValue(errorMsg)) {
			errorMsg = "There are errors on Configuration file " + this.relatedConfFile.getAbsolutePath() + "\n"
					+ errorMsg;
			throw new ForbiddenOperationException(errorMsg);
		} else if (this.childConfig != null) {
			this.childConfig.validate();
		}

	}

	List<String> validateConnectorConfigurations() {
		List<String> issues = new ArrayList<>();
		ConnectorRegistry registry;

		try {
			registry = new ConnectorRegistry(connectors, srcConnInfo, dstConnInfo);
		} catch (RuntimeException e) {
			issues.add("Invalid connectors: " + e.getMessage());
			return issues;
		}

		validateDefaultConnector(registry, defaultSourceConnector, EtlSide.SRC, issues);

		try {
			resolveRequiredSrcConnInfo(registry);
		} catch (RuntimeException e) {
			issues.add("Invalid source state connection: " + e.getMessage());
		}
		validateDefaultConnector(registry, defaultDestinationConnector, EtlSide.DST, issues);

		if (hasEtlItemsConf()) {

			for (EtlItemConfiguration item : getEtlItemConfiguration()) {
				validateItemConnectorConfigurations(item, registry, issues);
			}
		}
		return issues;
	}

	private void validateItemConnectorConfigurations(EtlItemConfiguration item, ConnectorRegistry registry,
			List<String> issues) {
		item.setRelatedEtlConf(this);
		item.validateConnectorResources(registry, issues);

		if (utilities.listHasElement(item.getChildItemConf())) {

			for (EtlChildItemConfiguration child : item.getChildItemConf()) {
				validateItemConnectorConfigurations(child, registry, issues);
			}
		}
	}

	private void validateDefaultConnector(ConnectorRegistry registry, String connectorId, EtlSide direction,
			List<String> issues) {

		if (!utilities.stringHasValue(connectorId)) {
			return;
		}

		try {
			registry.select(connectorId, null, direction, false);
		} catch (RuntimeException e) {
			issues.add(
					"Invalid " + (direction == EtlSide.SRC ? "defaultSourceConnector" : "defaultDestinationConnector")
							+ ": " + e.getMessage());
		}
	}

	List<String> validateEtlItemOperationSelections() {
		List<String> issues = new ArrayList<>();
		Map<String, Integer> codeOccurrences = new LinkedHashMap<>();

		if (hasEtlItemsConf()) {

			for (EtlItemConfiguration item : this.getEtlItemConfiguration()) {
				String configCode = item.getConfigCode();

				if (!utilities.stringHasValue(configCode)) {
					issues.add("Every root etlItemConfiguration must resolve to a non-empty configCode");
					continue;
				}
				codeOccurrences.put(configCode, codeOccurrences.getOrDefault(configCode, 0) + 1);
			}
		}

		Set<String> availableCodes = new LinkedHashSet<>();

		for (Map.Entry<String, Integer> occurrence : codeOccurrences.entrySet()) {
			availableCodes.add(occurrence.getKey());

			if (occurrence.getValue() > 1) {
				issues.add("Root etlItemConfiguration configCode '" + occurrence.getKey()
						+ "' is duplicated. Config codes must be unique");
			}
		}

		for (EtlOperationConfig operation : this.getOperationsAsList()) {
			List<String> whiteList = operation.resolveEtlItemConfigCodeWhiteList();
			List<String> blackList = operation.resolveEtlItemConfigCodeBlackList();
			String operationName = String.valueOf(operation.getOperationType());

			validateOperationConfigCodeList(operationName, "etlItemConfigCodeWhiteList", whiteList, availableCodes,
					issues);
			validateOperationConfigCodeList(operationName, "etlItemConfigCodeBlackList", blackList, availableCodes,
					issues);

			if ((!whiteList.isEmpty() || !blackList.isEmpty()) && resolveEtlItems(operation).isEmpty()) {
				issues.add("Operation '" + operationName + "' does not select any root etlItemConfiguration");
			}
		}

		return issues;
	}

	private void validateOperationConfigCodeList(String operationName, String propertyName, List<String> configCodes,
			Set<String> availableCodes, List<String> issues) {

		Set<String> visited = new LinkedHashSet<>();

		for (String configCode : configCodes) {

			if (!utilities.stringHasValue(configCode)) {
				issues.add("Operation '" + operationName + "' has an empty configCode in " + propertyName);
			} else if (!visited.add(configCode)) {
				issues.add(
						"Operation '" + operationName + "' repeats configCode '" + configCode + "' in " + propertyName);
			} else if (!availableCodes.contains(configCode)) {
				issues.add("Operation '" + operationName + "' references unknown root etlItemConfiguration configCode '"
						+ configCode + "' in " + propertyName);
			}
		}
	}

	private boolean containsOperation(EtlOperationType operation) {

		if (!hasOperation()) {
			return false;
		}

		for (EtlOperationConfig op : this.getOperations()) {

			if ((op.getOperationType() == operation) || op.containsChild(operation)) {
				return true;
			}
		}

		return false;
	}

	private String validateTransationConf() {
		initConnInfo();

		String issues = "";

		issues = validateTransationConf(this.getSrcConnInfo());

		if (utilities.stringHasValue(issues)) {
			return issues;
		}

		issues = validateTransationConf(this.getDstConnInfo());

		if (utilities.stringHasValue(issues)) {
			return issues;
		}

		issues = validateTransationConf(this.getMainConnInfo());

		if (utilities.stringHasValue(issues)) {
			return issues;
		}

		return null;
	}

	private String validateTransationConf(DBConnectionInfo connInfo) {
		String operationsWithShareConn = null;

		if (connInfo != null && connInfo.isAutoCommit()) {

			if (hasOperation()) {

				for (EtlOperationConfig operation : this.getOperations()) {
					operationsWithShareConn = validateTransationConf(operation, connInfo, operationsWithShareConn);
				}

				if (operationsWithShareConn != null) {
					return connInfo.getConnType()
							+ ": autoCommit=true is forbiden when use SharedConnectionPerThread. Affected Operations: "
							+ operationsWithShareConn;
				}
			}
		}

		return null;
	}

	private String validateTransationConf(EtlOperationConfig operation, DBConnectionInfo connInfo,
			String operationsWithShareConn) {

		if (operation.isUseSharedConnectionPerThread()) {
			operationsWithShareConn = utilities.addAtributeToValidationString(operationsWithShareConn,
					operation.getOperationType().name(), ",");
		}

		if (operation.hasChild()) {
			return validateTransationConf(operation.getChild(), connInfo, operationsWithShareConn);
		}

		return operationsWithShareConn;
	}

	private void initConnInfo() {

		if (this.hasSrcConnInfo()) {
			this.getSrcConnInfo().setConnType(EtlDBConnectionType.srcConnInfo);

			if (utilities.stringHasValue(getDataModel().getSrcSchema())) {
				this.getSrcConnInfo().setSchema(getDataModel().getSrcSchema());
			}
		}

		if (this.hasDstConnInfo()) {
			this.getDstConnInfo().setConnType(EtlDBConnectionType.dstConnInfo);

			if (utilities.stringHasValue(getDataModel().getDstSchema())) {
				this.getDstConnInfo().setSchema(getDataModel().getDstSchema());
			}
		}

		if (this.hasMainConnInfo()) {
			this.getMainConnInfo().setConnType(EtlDBConnectionType.mainConnInfo);
		}
	}

	public boolean hasFinalizer() {
		return this.getFinalizer() != null;
	}

	public ProcessFinalizerConf getFinalizer() {
		return finalizer;
	}

	public void setFinalizer(ProcessFinalizerConf finalizer) {
		this.finalizer = finalizer;
	}

	private boolean hasOperation() {
		return utilities.listHasElement(this.getOperations());
	}

	private boolean isOperationConfigured(EtlOperationType operationType) {
		EtlOperationConfig operation = new EtlOperationConfig();
		operation.setOperationType(operationType);

		for (EtlOperationConfig op : this.getOperations()) {

			if (operation.equals(op)) {
				return true;
			}

			EtlOperationConfig child = op.getChild();

			while (child != null) {

				if (operation.equals(child)) {
					return true;
				}

				child = child.getChild();
			}
		}

		return false;
	}

	private boolean operationCanBeOmitted(EtlOperationType operationType) {
		return operationType.isDatabasePreparation() || operationType.isDbExtract()
				|| operationType.isDatabaseModelGeneration();
	}

	@Override
	public boolean equals(Object obj) {

		if (this == obj) {
			return true;
		}

		if ((obj == null) || !(obj instanceof EtlConfiguration)) {
			return false;
		}

		EtlConfiguration otherObj = (EtlConfiguration) obj;

		if (!utilities.stringHasValue(this.getConfigFilePath())
				|| !utilities.stringHasValue(otherObj.getConfigFilePath())) {
			return false;
		}

		return new File(this.getConfigFilePath()).getAbsoluteFile()
				.equals(new File(otherObj.getConfigFilePath()).getAbsoluteFile());
	}

	@Override
	public int hashCode() {

		if (!utilities.stringHasValue(this.getConfigFilePath())) {
			return System.identityHashCode(this);
		}

		return new File(this.getConfigFilePath()).getAbsoluteFile().hashCode();
	}

	public boolean existsOnArray(List<EtlConfiguration> syncConfigs) {
		return utilities.findOnArray(syncConfigs, this) != null;
	}

	@JsonIgnore
	public File getDatabaseModelDirectory() {
		return new File(getEtlRootDirectory(), "database-model");
	}

	@JsonIgnore
	public File getDatabaseModelJavaDirectory() {
		return new File(getDatabaseModelDirectory(), "java");
	}

	@JsonIgnore
	public File getPOJOCompiledFilesDirectory() {
		return getDataModel().getPOJOCompiledFilesDirectory();
	}

	@JsonIgnore
	public File getPOJOSourceFilesDirectory() {
		return getDataModel().getPOJOSourceFilesDirectory();
	}

	/** Directory containing persistible physical-schema snapshots. */
	@JsonIgnore
	public File getSchemaMetadataDirectory() {
		return new File(getDatabaseModelDirectory(), "schema-metadata");
	}

	@JsonIgnore
	public File getSqlScriptsDirectory() {
		String scriptsDir = getEtlRootDirectory() + FileUtilities.getPathSeparator() + "dump-scripts";

		return new File(scriptsDir);
	}

	public File getSrcSqlStartupScriptsDirectory() {
		String scriptsDir = getSqlScriptsDirectory() + FileUtilities.getPathSeparator() + "startup"
				+ FileUtilities.getPathSeparator() + "src";

		return new File(scriptsDir);
	}

	public File getDstSqlStartupScriptsDirectory() {
		String scriptsDir = getSqlScriptsDirectory() + FileUtilities.getPathSeparator() + "startup"
				+ FileUtilities.getPathSeparator() + "dst";

		return new File(scriptsDir);
	}

	public void refreshTables() {

		if (UUID.randomUUID() != null) {
			throw new ForbiddenOperationException("Please revier this mathod");
		}

		List<AbstractTableConfiguration> tablesConfigurations = new ArrayList<>();

		for (AbstractTableConfiguration conf : this.allTables) {

			if (!conf.isDisabled()) {
				tablesConfigurations.add(conf);

				// Newly activated table
				if (this.find(conf) == null) {

					try {
						conf.fullLoad();
					} catch (DBException e) {
						throw new RuntimeException(e);
					}
				}
			}
		}

		// this.etlConfiguration = tablesConfigurations;
	}

	@JsonIgnore
	public String parseToJSON() {
		return utilities.parseToJSON(this);
	}

	public String generateProcessId() {
		String controllerId = this.getConfigFileName();

		if (utilities.stringHasValue(getOriginAppLocationCode())) {
			controllerId += "_on_" + getOriginAppLocationCode();
		}

		return controllerId;
	}

	@JsonIgnore
	public File getModuleRootDirectory() {
		return moduleRootDirectory;
	}

	public void setModuleRootDirectory(File moduleRootDirectory) {
		this.moduleRootDirectory = moduleRootDirectory;
	}

	@JsonIgnore
	public File getPojoPackageAsDirectory(EtlSide side) {
		return getPojoPackageAsDirectory(getPojoPackage(side));
	}

	@JsonIgnore
	public File getPojoPackageAsDirectory(String pojoPackageName) {
		String path = getPOJOCompiledFilesDirectory().getAbsolutePath() + FileUtilities.getPathSeparator();
		path += getPojoPackageRelativePath(pojoPackageName).replaceAll("/",
				Matcher.quoteReplacement(FileUtilities.getPathSeparator()));
		return new File(path);
	}

	@JsonIgnore
	public String getPojoPackageRelativePath(EtlSide side) {
		return getPojoPackageRelativePath(this.getPojoPackage(side));
	}

	@JsonIgnore
	public String getPojoPackageRelativePath(String pojoPackageName) {
		String relativePathSeparator = "/";

		String pojoPackageDir = "";

		pojoPackageDir += "org" + relativePathSeparator;
		pojoPackageDir += "openmrs" + relativePathSeparator;
		pojoPackageDir += "module" + relativePathSeparator;
		pojoPackageDir += "epts" + relativePathSeparator;
		pojoPackageDir += "etl" + relativePathSeparator;
		pojoPackageDir += "model" + relativePathSeparator;
		pojoPackageDir += "pojo" + relativePathSeparator;

		pojoPackageDir += pojoPackageName + relativePathSeparator;

		return pojoPackageDir;
	}

	public boolean hasSrcConnInfo() {
		return getSrcConnInfo() != null;
	}

	public boolean hasDstConnInfo() {
		return getDstConnInfo() != null;
	}

	public boolean hasMainConnInfo() {
		return getMainConnInfo() != null;
	}

	public void finalizeAllApps() {

		if (hasSrcConnInfo()) {
			getSrcConnInfo().finalize();
		}

		if (hasDstConnInfo()) {
			getDstConnInfo().finalize();
		}

		if (hasMainConnInfo()) {
			getMainConnInfo().finalize();
		}
	}

	@SuppressWarnings("rawtypes")
	public boolean hasDefinedParameter(String paramName) {

		if (this.hasConfiguredParams()) {

			if (this.getParams().containsKey(paramName)) {
				return true;
			}
		}

		String[] paramElements = paramName.split("\\.");

		Object paramObject = this;

		// Try to lookup for parameter inside the configuration fields
		for (String paramElement : paramElements) {

			String[] arrayParamElements = paramElement.split("\\[");

			String simpleParamName = arrayParamElements[0];

			try {

				if (paramObject instanceof List) {

					int pos = Integer.parseInt((arrayParamElements[1]).split("\\]")[0]);

					paramObject = ((List) paramObject).get(pos);
				} else {
					paramObject = utilities.getFieldValue(paramObject, simpleParamName);
				}

				return true;

			} catch (ForbiddenOperationException e) {
				return false;
			}
		}

		return false;
	}

	public boolean hasConfiguredParams() {
		return this.params != null && !this.params.isEmpty();
	}

	@SuppressWarnings("rawtypes")
	public Object getParamValue(String paramName) {

		if (hasConfiguredParams()) {

			if (this.getParams().containsKey(paramName)) {
				return this.getParams().get(paramName);
			}
		}

		String[] paramElements = paramName.split("\\.");

		Object paramObject = this;

		// Try to lookup for parameter inside the configuration fields
		for (String paramElement : paramElements) {

			String[] arrayParamElements = paramElement.split("\\[");

			String simpleParamName = arrayParamElements[0];

			try {

				if (paramObject instanceof List) {

					int pos = Integer.parseInt((arrayParamElements[1]).split("\\]")[0]);

					paramObject = ((List) paramObject).get(pos);
				} else {
					paramObject = utilities.getFieldValue(paramObject, simpleParamName);
				}

			} catch (ForbiddenOperationException e) {
				return null;
			}
		}

		return paramObject;
	}

	@JsonIgnore
	public List<String> getClassPath() {
		return getDataModel().getClassPath();
	}

	@JsonIgnore
	public void setClassPath(List<String> classPath) {
		getDataModel().setClassPath(classPath);
	}

	/** Files configured as external inputs for compilation and class loading. */
	@JsonIgnore
	public List<File> getClassPathAsFiles() {
		List<File> files = new ArrayList<>();

		if (getClassPath() != null) {

			for (String path : getClassPath()) {

				if (utilities.stringHasValue(path)) {
					files.add(new File(path).toPath().normalize().toFile());
				}
			}
		}
		return files;
	}

	/**
	 * Legacy writable class-path target. Operations that can update only one JAR
	 * use the first configured entry.
	 */
	@JsonIgnore
	public File getClassPathAsFile() {
		List<File> files = getClassPathAsFiles();
		return files.isEmpty() ? null : files.get(0);
	}

	public TableConfiguration findTableInSrc_(TableConfiguration tableConf, Connection srcConn) throws DBException {
		String srcSchema = getSrcConnInfo().determineSchema();

		if (!DBUtilities.isTableExists(srcSchema, tableConf.getTableName(), srcConn)) {
			throw new ForbiddenOperationException(
					"The table " + tableConf.getTableName() + " does not exists on src schema " + srcSchema);
		}

		TableConfiguration fullLoadedTable = findOnFullLoadedTables(tableConf.getTableName(), srcSchema);

		if (fullLoadedTable != null) {
			return fullLoadedTable;
		} else {
			GenericTableConfiguration gt = new GenericTableConfiguration();

			gt.tryToGenerateTableAlias(this);

			gt.fullLoad(srcConn);

			return gt;
		}
	}

	@JsonIgnore
	public List<TableConfiguration> getFullLoadedTables() {
		return fullLoadedTables;
	}

	public void addToFullLoadedTables(TableConfiguration tableConfiguration) {

		synchronized (LOCK_WRITE) {

			if (getFullLoadedTables() == null) {
				fullLoadedTables = new ArrayList<>();
			}

			fullLoadedTables.add(tableConfiguration);
		}
	}

	public TableConfiguration findOnFullLoadedTables(String tableName, String schema) {

		if (getFullLoadedTables() == null) {
			return null;
		}

		synchronized (LOCK_READ) {

			boolean done = false;

			while (!done) {

				try {

					for (TableConfiguration tab : this.getFullLoadedTables()) {

						if (tab.getSchema().equals(schema) && tab.getTableName().equals(tableName)) {
							return tab;
						}
					}

					done = true;
				} catch (ConcurrentModificationException e) {
					trace("ConcurrentModificationException found when finding on loaded table. The aplication will retry");
					TimeCountDown.sleep(2);
				}
			}
			return null;
		}

	}

	public void tryToAddToBusyTableAliasName(String tableAlias) {

		if (this.busyTableAliasName == null) {
			this.busyTableAliasName = new ArrayList<>();
		}

		if (!this.busyTableAliasName.contains(tableAlias)) {
			this.busyTableAliasName.add(tableAlias);
		}
	}

	@Override
	public synchronized void generateAliasForTable(TableConfiguration tabConfig) {

		if (tabConfig.hasAlias()) {
			return;
		}

		if (this.busyTableAliasName == null) {
			this.busyTableAliasName = new ArrayList<>();
		}

		int i = 1;

		String tableName = SQLUtilities.extractTableNameFromFullTableName(tabConfig.getTableName());

		String generatedTableAlias = tableName + "_" + i;

		while (this.busyTableAliasName.contains(generatedTableAlias)) {
			generatedTableAlias = tableName + "_" + ++i;
		}

		this.busyTableAliasName.add(generatedTableAlias);

		tabConfig.setTableAlias(generatedTableAlias);
	}

	public OpenConnection tryOpenDstConn(BaseConfiguration opendFrom) throws DBException {

		try {
			return openDstConn(opendFrom);
		} catch (ForbiddenOperationException e) {
			return null;
		} catch (DBException e) {
			return null;
		}
	}

	public OpenConnection tryOpenMainConn(BaseConfiguration opendFrom) throws DBException {

		try {
			return openMainConn(opendFrom);
		} catch (ForbiddenOperationException e) {
			return null;
		}
	}

	public OpenConnection openDstConn(BaseConfiguration opendFrom) throws DBException, ForbiddenOperationException {
		OpenConnection dstConn = null;

		if (hasDstConnInfo()) {
			dstConn = getDstConnInfo().openConnection(opendFrom);

			if (this.doNotResolveRelationship()) {
				DBUtilities.disableForegnKeyChecks(dstConn);
			}

		} else {
			throw new ForbiddenOperationException("No dst conn config defined!");
		}

		return dstConn;
	}

	public OpenConnection openMainConn(BaseConfiguration opendFrom) throws DBException, ForbiddenOperationException {
		OpenConnection mainConn = null;

		if (hasMainConnInfo()) {
			mainConn = getMainConnInfo().openConnection(opendFrom);
		} else {
			throw new ForbiddenOperationException("No main conn config defined!");
		}

		return mainConn;
	}

	public OpenConnection openSrcConn(BaseConfiguration opendFrom) throws DBException, ForbiddenOperationException {
		this.initializeConnectorRegistry();

		OpenConnection conn = this.getSrcConnInfo().openConnection(opendFrom);

		if (this.doNotResolveRelationship()) {
			DBUtilities.disableForegnKeyChecks(conn);
		}

		return conn;
	}

	OpenConnection openSourceConnectorConnection(ConnectorResource resource, BaseConfiguration openedFrom)
			throws DBException {

		if (resource == null || resource.getEndpoint().getType() != ConnectorType.JDBC) {
			throw new ForbiddenOperationException("A JDBC source connection requires a resolved JDBC resource");
		}

		DBConnectionInfo connectionInfo = resource.getEndpoint().unwrap(DBConnectionInfo.class);
		OpenConnection connection = connectionInfo.openConnection(openedFrom);

		if (doNotResolveRelationship()) {
			DBUtilities.disableForegnKeyChecks(connection);
		}

		return connection;
	}

	public OpenConnection openResolvedSourceConnectorConnection(ConnectorResource resource,
			BaseConfiguration openedFrom) throws DBException {
		return openSourceConnectorConnection(resource, openedFrom);
	}

	OpenConnection openDestinationConnectorConnection(ConnectorResource resource, BaseConfiguration openedFrom)
			throws DBException {

		if (resource == null || resource.getEndpoint().getType() != ConnectorType.JDBC) {
			throw new ForbiddenOperationException("A JDBC destination connection requires a resolved JDBC resource");
		}
		DBConnectionInfo connectionInfo = resource.getEndpoint().unwrap(DBConnectionInfo.class);
		OpenConnection connection = connectionInfo.openConnection(openedFrom);

		if (doNotResolveRelationship()) {
			DBUtilities.disableForegnKeyChecks(connection);
		}
		return connection;
	}

	public boolean doNotResolveRelationship() {
		return this.getRelationshipResolutionStrategy().skip();
	}

	@Override
	public EtlConfiguration getRelatedEtlConf() {
		return this.getParentEtlConf() != null ? this.getRelatedEtlConf() : this;
	}

	@Override
	public EtlDataConfiguration getParentConf() {
		return this.getParentEtlConf();
	}

	public EtlConfiguration cloneDynamic(EtlDatabaseObject schemaInfoSrc) {

		if (!isInitialized()) {
			throw new ForbiddenOperationException("The main EtlConfiguration is not initialized!");
		}

		EtlConfiguration clonedEtlConf = new EtlConfiguration();

		clonedEtlConf.setEtlRootDirectory(tryToLoadPlaceHolders(this.getEtlRootDirectory(), schemaInfoSrc));

		clonedEtlConf.setOriginAppLocationCode(tryToLoadPlaceHolders(this.getOriginAppLocationCode(), schemaInfoSrc));

		clonedEtlConf.setEtlItemConfiguration(new ArrayList<>());

		if (this.hasTestingItem()) {
			clonedEtlConf.setTestingEtlItemConfiguration(this.getTestingEtlItemConfiguration());
		}

		clonedEtlConf.setMainConnInfo(this.getMainConnInfo());

		clonedEtlConf.setSrcConnInfo(new DBConnectionInfo());
		clonedEtlConf.getSrcConnInfo().copyFromOther(this.getSrcConnInfo());
		clonedEtlConf.getSrcConnInfo().tryToLoadPlaceHolders(schemaInfoSrc);

		clonedEtlConf.setDstConnInfo(new DBConnectionInfo());
		clonedEtlConf.getDstConnInfo().copyFromOther(this.getDstConnInfo());
		clonedEtlConf.getDstConnInfo().tryToLoadPlaceHolders(schemaInfoSrc);

		clonedEtlConf.setRelatedConfFile(this.getRelatedConfFile());
		clonedEtlConf.setOperations(this.getOperations());
		clonedEtlConf.setManualStart(this.isManualStart());
		clonedEtlConf.setChildConfigFilePath(tryToLoadPlaceHolders(this.getChildConfigFilePath(), schemaInfoSrc));
		clonedEtlConf.setConfigFilePath(this.getChildConfigFilePath());
		clonedEtlConf.setDisabled(this.isDisabled());
		clonedEtlConf.setModuleRootDirectory(this.getModuleRootDirectory());
		clonedEtlConf.setSyncStageSchema(tryToLoadPlaceHolders(this.getSyncStageSchema(), schemaInfoSrc));
		clonedEtlConf.setFinalizer(this.getFinalizer());
		clonedEtlConf.setParams(tryToLoadPlaceHolders(getParams(), schemaInfoSrc));
		clonedEtlConf.setClassPath(this.getClassPath());
		clonedEtlConf.setDoNotTransformsPrimaryKeys(this.isDoNotTransformsPrimaryKeys());
		clonedEtlConf.setManualMapPrimaryKeyOnField(this.getManualMapPrimaryKeyOnField());
		clonedEtlConf.setWaitTimeToCheckStatus(this.getWaitTimeToCheckStatus());
		clonedEtlConf.setRelationshipResolutionStrategy(this.getRelationshipResolutionStrategy());
		clonedEtlConf.setPrimaryKeyInitialIncrementValue(this.getPrimaryKeyInitialIncrementValue());
		clonedEtlConf.setAutoIncrementHandlingType(this.getAutoIncrementHandlingType());
		clonedEtlConf.setConfigFilePath(this.getConfigFilePath());
		clonedEtlConf.setDataModel(this.getDataModel());

		OpenConnection conn = null;

		try {
			conn = clonedEtlConf.openSrcConn(this);

			for (EtlOperationConfig o : this.getOperations()) {
				o.setInitialized(false);
			}

			for (EtlItemConfiguration item : this.getEtlItemConfiguration()) {

				EtlItemConfiguration cloned = new EtlItemConfiguration();

				cloned.copyFromOther(item, clonedEtlConf, true, conn);
				cloned.tryToReplacePlaceholders(schemaInfoSrc);

				if (item.getEtlItemSrcConf() != null) {
					cloned.setEtlItemSrcConf(new EtlItemSrcConf());
					cloned.getEtlItemSrcConf().copyFromOther(item.getEtlItemSrcConf(), null, cloned, conn);
				}

				clonedEtlConf.getEtlItemConfiguration().add(cloned);
			}

			clonedEtlConf.init(conn);

		} catch (DBException e) {
			throw new EtlExceptionImpl(e);
		} finally {
			finalizeConnection(conn, this);
		}

		return clonedEtlConf;
	}

	private Map<String, String> tryToLoadPlaceHolders(Map<String, String> params, EtlDatabaseObject schemaInfoSrc) {

		if (params != null) {

			Map<String, String> newMap = new LinkedHashMap<>();

			for (Map.Entry<String, String> entry : params.entrySet()) {
				newMap.put(entry.getKey(), SQLUtilities.tryToReplaceParamsInQuery(entry.getValue(), schemaInfoSrc));
			}

			return newMap;
		} else {
			return null;
		}
	}

	private String tryToLoadPlaceHolders(String str, EtlDatabaseObject schemaInfoSrc) {
		return SQLUtilities.tryToReplaceParamsInQuery(str, schemaInfoSrc);
	}

	public String getRecordWithDefaultParentInfoTableName() {
		return "record_with_default_parents";
	}

	public String generateFullRecursiveInfoTableName() {
		return getSyncStageSchema() + "." + getRecordWithDefaultParentInfoTableName();
	}

	@Override
	public void tryToReplacePlaceholders(EtlDatabaseObject schemaInfoSrc) {
	}

	public boolean isReRunable() {
		return reRunable;
	}

	public void setReRunable(boolean reRunable) {
		this.reRunable = reRunable;
	}

	public boolean reRunable() {
		return isReRunable();
	}

	@Override
	public ActionOnEtlIssue getGeneralBehaviourOnEtlException() {
		return this.defaultExceptionBehavior;
	}

	public ActionOnEtlIssue getDefaultExceptionBehavior() {
		return defaultExceptionBehavior;
	}

	public void setDefaultExceptionBehavior(ActionOnEtlIssue defaultExceptionBehavior) {
		this.defaultExceptionBehavior = defaultExceptionBehavior;
	}

	public ActionOnEtlIssue getDefaultInconsistencyBehavior() {
		return defaultInconsistencyBehavior;
	}

	public void setDefaultInconsistencyBehavior(ActionOnEtlIssue defaultInconsistencyBehavior) {
		this.defaultInconsistencyBehavior = defaultInconsistencyBehavior;
	}

	@Override
	public void setTemplate(EtlTemplateInfo template) {
	}

	@Override
	public EtlTemplateInfo getTemplate() {
		return null;
	}

	public String getConfigFileName() {
		return FileUtilities.generateFileNameFromRealPathWithoutExtension(this.getConfigFilePath());
	}

	public String generateDatabaseSchemaFullPath(DBConnectionInfo dbConnConf) {

		if (!dbConnConf.hasDatabaseSchemaPath()) {
			throw new EtlExceptionImpl("No databaseSchemaPath was defined for thos dbConnConf");
		}

		return getSqlScriptsDirectory() + FileUtilities.getPathSeparator() + dbConnConf.getDatabaseSchemaPath();
	}

	private void createStageSchema(Connection conn) throws DBException {

		if (DBUtilities.isMySQLDB(conn)) {
			DBUtilities.createDb(getSrcConnInfo(), this.getSyncStageSchema());
		} else {
			BaseDAO.executeBatch(conn, "CREATE SCHEMA " + this.getSyncStageSchema());
		}
	}

	private boolean isImportStageSchemaExists(Connection conn) throws DBException {
		return DBUtilities.isResourceExist(null, null, DBUtilities.RESOURCE_TYPE_SCHEMA, this.getSyncStageSchema(),
				conn);
	}

	private boolean existRelatedRecursiveRecordInfoTable(Connection conn) throws DBException {
		String schema = this.getSyncStageSchema();
		String resourceType = DBUtilities.RESOURCE_TYPE_TABLE;
		String tabName = this.getRecordWithDefaultParentInfoTableName();

		return DBUtilities.isResourceExist(schema, null, resourceType, tabName, conn);
	}

	public boolean existInconsistenceInfoTable(Connection conn) throws DBException {
		String schema = this.getSyncStageSchema();
		String resourceType = DBUtilities.RESOURCE_TYPE_TABLE;
		String tabName = "inconsistence_info";

		return DBUtilities.isResourceExist(schema, null, resourceType, tabName, conn);

	}

	public boolean existsDefaultGeneratedObjectKeyTable(Connection conn) throws DBException {

		String schema = this.getSyncStageSchema();
		String resourceType = DBUtilities.RESOURCE_TYPE_TABLE;
		String tabName = EtlConfiguration.DEFAULT_GENERATED_OBJECT_KEY_TABLE_NAME;

		return DBUtilities.isResourceExist(schema, null, resourceType, tabName, conn);

	}

	public boolean existsSkippedRecordsTable(Connection conn) throws DBException {
		String schema = this.getSyncStageSchema();
		String resourceType = DBUtilities.RESOURCE_TYPE_TABLE;
		String tabName = EtlConfiguration.SKIPPED_RECORD_TABLE_NAME;

		return DBUtilities.isResourceExist(schema, null, resourceType, tabName, conn);
	}

	public boolean existOperationProgressInfoTable(Connection conn) throws DBException {
		String schema = this.getSyncStageSchema();
		String resourceType = DBUtilities.RESOURCE_TYPE_TABLE;
		String tabName = "table_operation_progress_info";

		return DBUtilities.isResourceExist(schema, null, resourceType, tabName, conn);
	}

	public boolean existEtlRecordErrorTable(Connection conn) throws DBException {
		String schema = this.getSyncStageSchema();
		String resourceType = DBUtilities.RESOURCE_TYPE_TABLE;
		String tabName = EtlConfiguration.ETL_RECORD_ERROR_TABLE_NAME;

		return DBUtilities.isResourceExist(schema, null, resourceType, tabName, conn);
	}

	private void createTableOperationProgressInfo(Connection conn) throws DBException {

		EtlConfiguration config = this;

		String sql = "";

		sql += "CREATE TABLE " + config.getSyncStageSchema() + ".table_operation_progress_info (\n";
		sql += DBUtilities.generateTableAutoIncrementField("id", conn) + ",\n";
		sql += DBUtilities.generateTableVarcharField("operation_id", 250, "NOT NULL", conn) + ",\n";
		sql += DBUtilities.generateTableVarcharField("operation_name", 250, "NOT NULL", conn) + ",\n";
		sql += DBUtilities.generateTableVarcharField("table_name", 200, "NOT NULL", conn) + ",\n";
		sql += DBUtilities.generateTableVarcharField("record_origin_location_code", 100, "NOT NULL", conn) + ",\n";
		sql += DBUtilities.generateTableDateTimeField("started_at", "NOT NULL", conn) + ",\n";
		sql += DBUtilities.generateTableDateTimeField("last_refresh_at", "NOT NULL", conn) + ",\n";
		sql += DBUtilities.generateTableDecimalField("processing_time", 20, 0, "NOT NULL", conn) + ",\n";
		sql += DBUtilities.generateTableDecimalField("pause_time", 20, 0, "NOT NULL", conn) + ",\n";
		sql += DBUtilities.generateTableIntegerField("min_record_id", 11, "NOT NULL", conn) + ",\n";
		sql += DBUtilities.generateTableIntegerField("max_record_id", 11, "NOT NULL", conn) + ",\n";
		sql += DBUtilities.generateTableIntegerField("total_records", 11, "NOT NULL", conn) + ",\n";
		sql += DBUtilities.generateTableIntegerField("total_processed_records", 11, "NOT NULL", conn) + ",\n";
		sql += DBUtilities.generateTableVarcharField("status", 50, "NOT NULL", conn) + ",\n";
		sql += DBUtilities.generateTableTimeStampField("creation_date", conn) + ",\n";
		sql += DBUtilities.generateTableUniqueKeyDefinition(
				config.getSyncStageSchema() + "_UNQ_OPERATION_ID".toLowerCase(), "operation_id", conn) + ",\n";
		sql += DBUtilities.generateTablePrimaryKeyDefinition("id", "table_operation_progress_info_pk", conn) + "\n";

		sql += ");\n";

		BaseDAO.executeBatch(conn, sql);
	}

	private void createSkippedRecordsTable(Connection conn) throws DBException {
		String sql = "";
		String notNullConstraint = "NOT NULL";
		String endLineMarker = ",\n";

		String schema = this.getSyncStageSchema();

		String tableName = EtlConfiguration.SKIPPED_RECORD_TABLE_NAME;

		sql += "CREATE TABLE " + schema + "." + tableName + "(\n";
		sql += DBUtilities.generateTableAutoIncrementField("id", conn) + endLineMarker;
		sql += DBUtilities.generateTableVarcharField("table_name", 30, notNullConstraint, conn) + endLineMarker;
		sql += DBUtilities.generateTableVarcharField("object_id", 100, notNullConstraint, conn) + endLineMarker;
		sql += DBUtilities.generateTableDateTimeFieldWithDefaultValue("creation_date", conn) + endLineMarker;
		sql += DBUtilities.generateTableUniqueKeyDefinition(tableName + "_unq_key".toLowerCase(),
				"table_name, object_id", conn) + endLineMarker;
		sql += DBUtilities.generateTablePrimaryKeyDefinition("id", tableName + "_pk", conn) + "\n";
		sql += ")";

		BaseDAO.executeBatch(conn, sql);
	}

	private void createRecordWithDefaultParentInfoTable(Connection conn) throws DBException {
		String tableName = this.getRecordWithDefaultParentInfoTableName();

		String sql = "";
		String notNullConstraint = "NOT NULL";
		String endLineMarker = ",\n";

		sql += "CREATE TABLE " + this.generateFullRecursiveInfoTableName() + "(\n";
		sql += DBUtilities.generateTableAutoIncrementField("id", conn) + endLineMarker;
		sql += DBUtilities.generateTableVarcharField("record_origin_location_code", 100, notNullConstraint, conn)
				+ endLineMarker;
		sql += DBUtilities.generateTableVarcharField("src_table_name", 100, notNullConstraint, conn) + endLineMarker;
		sql += DBUtilities.generateTableVarcharField("dst_table_name", 100, notNullConstraint, conn) + endLineMarker;
		sql += DBUtilities.generateTableBigIntField("src_rec_id", notNullConstraint, conn) + endLineMarker;
		sql += DBUtilities.generateTableBigIntField("dst_rec_id", notNullConstraint, conn) + endLineMarker;
		sql += DBUtilities.generateTableVarcharField("parent_table", 50, notNullConstraint, conn) + endLineMarker;
		sql += DBUtilities.generateTableVarcharField("parent_field", 50, notNullConstraint, conn) + endLineMarker;
		sql += DBUtilities.generateTableBigIntField("src_parent_id", notNullConstraint, conn) + endLineMarker;
		sql += DBUtilities.generateTableNumericField("inconsistent_parent", 1, notNullConstraint, -1, conn)
				+ endLineMarker;
		sql += DBUtilities.generateTableVarcharField("status", 50, notNullConstraint, "'PENDING'", conn)
				+ endLineMarker;
		sql += DBUtilities.generateTableVarcharField("last_err", 500, "NULL", conn) + endLineMarker;
		sql += DBUtilities.generateTableDateTimeFieldWithDefaultValue("creation_date", conn) + endLineMarker;
		String checkCondition = "status IN ('PENDING', 'ERR')";
		String keyName = "CHK_" + tableName + "_STATUS".toUpperCase();

		sql += DBUtilities.generateTableCheckConstraintDefinition(keyName, checkCondition, conn) + endLineMarker;

		sql += DBUtilities.generateTableUniqueKeyDefinition(tableName + "_unq_record_key".toLowerCase(),
				"src_rec_id, parent_table, parent_field", conn) + endLineMarker;

		sql += DBUtilities.generateTablePrimaryKeyDefinition("id", tableName + "_pk", conn);
		sql += ")";

		String indexName = tableName + "location_idx";
		String indexFields = "record_origin_location_code";

		String idxDefinition = DBUtilities.generateIndexDefinition(this.generateFullRecursiveInfoTableName(), indexName,
				indexFields, conn);

		BaseDAO.executeBatch(conn, sql, idxDefinition);
	}

	private void createDefaultGeneratedObjectKeyTable(Connection conn) throws DBException {

		String sql = "";
		String notNullConstraint = "NOT NULL";
		String endLineMarker = ",\n";

		String schema = this.getSyncStageSchema();

		String tableName = EtlConfiguration.DEFAULT_GENERATED_OBJECT_KEY_TABLE_NAME;

		sql += "CREATE TABLE " + schema + "." + tableName + "(\n";
		sql += DBUtilities.generateTableAutoIncrementField("id", conn) + endLineMarker;
		sql += DBUtilities.generateTableVarcharField("table_name", 30, notNullConstraint, conn) + endLineMarker;
		sql += DBUtilities.generateTableVarcharField("column_name", 30, notNullConstraint, conn) + endLineMarker;
		sql += DBUtilities.generateTableVarcharField("key_value", 100, notNullConstraint, conn) + endLineMarker;
		sql += DBUtilities.generateTableDateTimeFieldWithDefaultValue("creation_date", conn) + endLineMarker;
		sql += DBUtilities.generateTableUniqueKeyDefinition(tableName + "_unq_key".toLowerCase(),
				"table_name, column_name", conn) + endLineMarker;
		sql += DBUtilities.generateTablePrimaryKeyDefinition("id", tableName + "_pk", conn) + "\n";
		sql += ")";

		BaseDAO.executeBatch(conn, sql);
	}

	private void createEtlRecordErrorTable(Connection conn) throws DBException {
		String sql = "";
		String notNullConstraint = "NOT NULL";
		String endLineMarker = ",\n";

		String schema = this.getSyncStageSchema();

		String tableName = EtlConfiguration.ETL_RECORD_ERROR_TABLE_NAME;

		sql += "CREATE TABLE " + schema + "." + tableName + "(\n";
		sql += DBUtilities.generateTableAutoIncrementField("id", conn) + endLineMarker;
		sql += DBUtilities.generateTableBigIntField("record_id", notNullConstraint, conn) + endLineMarker;
		sql += DBUtilities.generateTableVarcharField("table_name", 50, notNullConstraint, conn) + endLineMarker;
		sql += DBUtilities.generateTableVarcharField("origin_location_code", 50, notNullConstraint, conn)
				+ endLineMarker;
		sql += DBUtilities.generateTableVarcharField("exception", 200, notNullConstraint, conn) + endLineMarker;
		sql += DBUtilities.generateTableVarcharField("exception_description", 1000, notNullConstraint, conn)
				+ endLineMarker;
		sql += DBUtilities.generateTableDateTimeFieldWithDefaultValue("creation_date", conn) + endLineMarker;
		sql += DBUtilities.generateTablePrimaryKeyDefinition("id", tableName + "_pk", conn) + "\n";
		sql += ")";

		String idxDefinition = DBUtilities.generateIndexDefinition(schema + "." + tableName,
				tableName + "_idx".toLowerCase(), "table_name, origin_location_code", conn) + ";";

		BaseDAO.executeBatch(conn, sql, idxDefinition);
	}

	private void createInconsistenceInfoTable(Connection conn) throws DBException {
		String notNullConstraint = "NOT NULL";
		String endLineMarker = ",\n";

		String sql = "";

		sql += "CREATE TABLE " + this.getSyncStageSchema() + ".inconsistence_info (\n";
		sql += DBUtilities.generateTableAutoIncrementField("id", conn) + endLineMarker;
		sql += DBUtilities.generateTableVarcharField("table_name", 100, notNullConstraint, conn) + endLineMarker;
		sql += DBUtilities.generateTableIntegerField("record_id", 11, notNullConstraint, conn) + endLineMarker;
		sql += DBUtilities.generateTableVarcharField("parent_table_name", 100, notNullConstraint, conn) + endLineMarker;
		sql += DBUtilities.generateTableBigIntField("parent_id", notNullConstraint, conn) + endLineMarker;
		sql += DBUtilities.generateTableBigIntField("default_parent_id", "NULL", conn) + endLineMarker;
		sql += DBUtilities.generateTableVarcharField("record_origin_location_code", 100, notNullConstraint, conn)
				+ endLineMarker;
		sql += DBUtilities.generateTableDateTimeFieldWithDefaultValue("creation_date", conn) + endLineMarker;
		sql += DBUtilities.generateTablePrimaryKeyDefinition("id", "inconsistence_info_pk", conn);
		sql += ");";

		BaseDAO.executeBatch(conn, sql);
	}

	public boolean checkIfIsValidDumpScript(String path) {
		if (path == null || path.trim().isEmpty()) return false;
		File scriptDir = getSqlScriptsDirectory();

		File fileToCheck = new File(scriptDir.getAbsoluteFile() + File.separator + path);

		return fileToCheck.isFile();
	}

	public String readDumpScriptContent(String path) {
		File scriptDir = getSqlScriptsDirectory();

		File file = new File(scriptDir.getAbsoluteFile() + File.separator + path);

		try {
			return FileUtilities.realAllFileAsString(file);
		} catch (IOException e) {
			throw new EtlExceptionImpl(e);
		}
	}

	public EtlOperationConfig getDefaultOperation() {
		return this.getOperations().get(0);
	}

	@Override
	public List<String> getDynamicElements() {
		return null;
	}

	public JdbcTableDestinationConfiguration tryToFindDstWithInitialIncrementValue(TableConfiguration dstTable)
			throws DBException {

		for (EtlItemConfiguration conf : getRelatedEtlConf().getEtlItemConfiguration()) {

			if (conf.containsDstTable(dstTable.getTableName())) {

				for (JdbcTableDestinationConfiguration dst : conf.getJdbcDestinations()) {

					if (dst.getTableName().equals(dstTable.getTableName())) {

						if (dst.getPrimaryKeyInitialIncrementValue() != null) {
							return dst;
						}

					}
				}
			}
		}

		return null;
	}

	public ActionOnEtlIssue determineFinalActionOnIssue(ActionOnEtlIssue action) {

		if (!action.comparable(this.getDefaultExceptionBehavior())) {
			throw new EtlExceptionImpl(
					"The action " + action + " Is Not comparable To etlConfiguration defaultExceptionBehavior: "
							+ this.getDefaultExceptionBehavior());
		}

		return action.compareTo(this.getDefaultExceptionBehavior()) > 0 ? action : this.getDefaultExceptionBehavior();
	}

	public boolean hasDefaultEtlTable() {
		return utilities.stringHasValue(this.getDefaultSourceTable());
	}

	public Boolean mustCreateArquiveTables() {

		if (this.hasOperation()) {

			for (EtlOperationConfig op : this.getOperations()) {

				if (op.moveProcessedRecordsToStageArea()) {
					return true;
				}
			}
		}

		return false;
	}

	public boolean doNotWarnOnNoDstObjectFound() {
		return isTrue(doNotWarnOnNoDstObjectFound);
	}

	public Boolean verifyRecordAfterCreate() {
		return isTrue(verifyRecordAfterCreate);
	}

	public Boolean getVerifyRecordAfterCreate() {
		return verifyRecordAfterCreate;
	}

	public void setVerifyRecordAfterCreate(Boolean verifyRecordAfterCreate) {
		this.verifyRecordAfterCreate = verifyRecordAfterCreate;
	}

	public boolean autoGenerateDataModelForParents() {
		return getDataModel().autoGenerateDataModelForParents();
	}

}
