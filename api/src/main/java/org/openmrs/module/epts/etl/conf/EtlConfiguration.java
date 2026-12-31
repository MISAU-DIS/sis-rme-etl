package org.openmrs.module.epts.etl.conf;

import java.io.File;
import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.ConcurrentModificationException;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.openmrs.module.epts.etl.conf.datasource.DynamicSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.EtlConfParamsAsDataSource;
import org.openmrs.module.epts.etl.conf.external.ExternalDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.BaseConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.TableAliasesGenerator;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.physical.PhysicalTableConfigurationRegistry;
import org.openmrs.module.epts.etl.conf.startup.StartupScriptsConfiguration;
import org.openmrs.module.epts.etl.conf.startup.StartupScriptsExecutor;
import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.conf.types.AutoIncrementHandlingType;
import org.openmrs.module.epts.etl.conf.types.EtlOperationType;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.conf.types.ExtraDataSourcesCountMode;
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
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.external.ExternalDataSourceMaterializer;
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
import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseDialects;
import org.openmrs.module.epts.etl.utilities.db.dialect.SqlIdentifiers;
import org.openmrs.module.epts.etl.utilities.io.FileUtilities;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.core.JsonParseException;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;

public class EtlConfiguration extends AbstractBaseConfiguration implements TableAliasesGenerator, EtlDataConfiguration {

	static final Object LOCK_READ = new Object();

	static final Object LOCK_WRITE = new Object();

	public static final String SKIPPED_RECORD_TABLE_NAME = "skipped_record";

	public static final String DEFAULT_GENERATED_OBJECT_KEY_TABLE_NAME = "default_generated_object_key";

	public static final String ETL_RECORD_ERROR_TABLE_NAME = "etl_record_error";

	private static final String DEFAULT_ETL_ELEMENTS_TEMPLATE_DIR = "templates/*.json";

	public static final int DEFAULT_INTRO_MODE_PERCENTAGE = 10;

	private static CommonUtilities utilities = CommonUtilities.getInstance();

	private String etlRootDirectory;

	private String templatesDir;

	private String etlConfDir;

	private String originAppLocationCode;

	private DynamicSourceConfiguration dynamicSrcConf;

	/**
	 * The configuration JSON, with the ${...} placeholders already resolved, kept
	 * by a dynamic configuration to generate one configuration per record of its
	 * dynamic source.
	 */
	@JsonIgnore
	private transient String dynamicTemplateJson;

	private List<EtlItemConfiguration> etlItemConfiguration;

	private EtlItemConfiguration testingEtlItemConfiguration;

	private List<ConnectorEndpointConfiguration> connectors;

	private String defaultSourceConnector;

	private String defaultDestinationConnector;

	private transient ConnectorRegistry connectorRegistry;

	/**
	 * The JDBC connection of the {@link #defaultSourceConnector}. It holds the ETL
	 * state tables.
	 */
	private transient DBConnectionInfo defaultSrcConnInfo;

	/**
	 * The JDBC connection of the {@link #defaultDestinationConnector}, when that
	 * connector is JDBC.
	 */
	private transient DBConnectionInfo defaultDstConnInfo;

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

	/**
	 * Id of the JDBC connector of the database which keeps the stage area. When it
	 * is not defined the stage area is kept on the default source database or, if
	 * that one does not allow the creation of tables, on a file
	 */
	private String stageConnector;

	/**
	 * The database of the stage area, when it is not the default source database
	 */
	private DBConnectionInfo stageConnInfo;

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

	/**
	 * Behavior applied to an exception that carries no behavior of its own. The
	 * behavior configured on an ETL element (for example
	 * missingRequiredObjectBehavior or nullValueBehavior) always takes precedence.
	 */
	private ActionOnEtlIssue defaultExceptionBehavior;

	/**
	 * Optional. When defined, it is applied to every exception and overrides the
	 * behavior configured on the ETL elements as well as
	 * {@link #defaultExceptionBehavior}.
	 */
	private ActionOnEtlIssue forceExceptionBehavior;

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

	/**
	 * The startup scripts, each list bound to one database. See
	 * {@link StartupScriptsConfiguration}
	 */
	private List<StartupScriptsConfiguration> startupScripts;

	private Map<String, String> defaultFieldValues;

	private List<EtlFragmentInclude> include;

	/**
	 * Data not visible from the source database (ex: on the destination database)
	 * which is copied to local tables when the process starts. See
	 * {@link ExternalDataSourceConfiguration}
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
	 * When true, a process whose status file says it was finished (all its etl
	 * items finished on the previous run) is skipped on start without building its
	 * operations, so none of its items is checked.
	 */
	private Boolean quickStatusCheck;

	/**
	 * Defines, for the whole process, whether the extra data sources (and the
	 * destinations applyCondition) are considered when the total of records is
	 * calculated. See {@link ExtraDataSourcesCountMode}. Can be overridden per
	 * operation and per etl item.
	 */
	private ExtraDataSourcesCountMode extraDataSourcesCountMode;

	/**
	 * Intro mode, for configuration sweep tests: each ETL item is finished as soon
	 * as {@link #introModePercentage} of its records are processed, even if records
	 * remain. To complete them later, turn the intro mode off (and, when
	 * resumeFinishedOnNewRecords is off, un-finish the items on the database).
	 */
	private Boolean introMode;

	/**
	 * Percentage (1 to 100) of the records of each ETL item to process in intro
	 * mode. Default: 10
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

	public String getEtlRootDirectory() {
		return this.etlRootDirectory;
	}

	public void setEtlRootDirectory(String etlRootDirectory) {
		this.etlRootDirectory = etlRootDirectory;
	}

	public String getTemplatesDir() {
		return this.templatesDir;
	}

	public void setTemplatesDir(String templatesDir) {
		this.templatesDir = templatesDir;
	}

	public String getEtlConfDir() {
		return this.etlConfDir;
	}

	public void setEtlConfDir(String etlConfDir) {
		this.etlConfDir = etlConfDir;
	}

	public String getOriginAppLocationCode() {
		return this.originAppLocationCode;
	}

	public void setOriginAppLocationCode(String originAppLocationCode) {
		this.originAppLocationCode = originAppLocationCode;
	}

	public DynamicSourceConfiguration getDynamicSrcConf() {
		return this.dynamicSrcConf;
	}

	public void setDynamicSrcConf(DynamicSourceConfiguration dynamicSrcConf) {
		this.dynamicSrcConf = dynamicSrcConf;
	}

	public String getDynamicTemplateJson() {
		return this.dynamicTemplateJson;
	}

	public void setDynamicTemplateJson(String dynamicTemplateJson) {
		this.dynamicTemplateJson = dynamicTemplateJson;
	}

	public List<EtlItemConfiguration> getEtlItemConfiguration() {
		return this.etlItemConfiguration;
	}

	public void setEtlItemConfiguration(List<EtlItemConfiguration> etlItemConfiguration) {

		if (etlItemConfiguration != null) {

			for (EtlItemConfiguration config : etlItemConfiguration) {
				config.setRelatedEtlConfig(this);
			}
		}

		this.etlItemConfiguration = etlItemConfiguration;
	}

	public EtlItemConfiguration getTestingEtlItemConfiguration() {
		return this.testingEtlItemConfiguration;
	}

	public void setTestingEtlItemConfiguration(EtlItemConfiguration testingEtlItemConfiguration) {
		this.testingEtlItemConfiguration = testingEtlItemConfiguration;
	}

	public List<ConnectorEndpointConfiguration> getConnectors() {
		return this.connectors;
	}

	public void setConnectors(List<ConnectorEndpointConfiguration> connectors) {
		this.connectors = connectors;
		this.resetConnectorRegistry();
	}

	public String getDefaultSourceConnector() {
		return this.defaultSourceConnector;
	}

	public void setDefaultSourceConnector(String defaultSourceConnector) {
		this.defaultSourceConnector = defaultSourceConnector;
		this.resetConnectorRegistry();
	}

	public String getDefaultDestinationConnector() {
		return this.defaultDestinationConnector;
	}

	public void setDefaultDestinationConnector(String defaultDestinationConnector) {
		this.defaultDestinationConnector = defaultDestinationConnector;
		this.resetConnectorRegistry();
	}

	@Override
	@JsonIgnore
	public DBConnectionInfo getDefaultSrcConnInfo() {
		return this.defaultSrcConnInfo;
	}

	@JsonIgnore
	public DBConnectionInfo getDefaultDstConnInfo() {
		return this.defaultDstConnInfo;
	}

	@JsonIgnore
	public boolean isDatabaseModelRegenerationMode() {
		return this.databaseModelRegenerationMode;
	}

	@JsonIgnore
	public void setDatabaseModelRegenerationMode(boolean databaseModelRegenerationMode) {
		this.databaseModelRegenerationMode = databaseModelRegenerationMode;
	}

	@JsonIgnore
	public File getRelatedConfFile() {
		return this.relatedConfFile;
	}

	public void setRelatedConfFile(File relatedConfFile) {
		this.relatedConfFile = relatedConfFile;
	}

	public List<EtlOperationConfig> getOperations() {
		return this.operations;
	}

	public void setOperations(List<EtlOperationConfig> operations) {
		this.operations = operations;
	}

	public List<TableConfiguration> getConfiguredTables() {
		return utilities.parseList(this.configuredTables, TableConfiguration.class);
	}

	public void setConfiguredTables(List<AbstractTableConfiguration> configuredTables) {
		this.configuredTables = configuredTables;
	}

	public boolean isManualStart() {
		return this.manualStart;
	}

	public void setManualStart(boolean manualStart) {
		this.manualStart = manualStart;
	}

	public String getChildConfigFilePath() {
		return this.childConfigFilePath;
	}

	public void setChildConfigFilePath(String childConfigFilePath) {
		this.childConfigFilePath = childConfigFilePath;
	}

	public String getConfigFilePath() {
		return this.configFilePath;
	}

	public void setConfigFilePath(String configFilePath) {
		this.configFilePath = configFilePath;
	}

	@JsonIgnore
	public EtlConfiguration getChildConfig() {
		return this.childConfig;
	}

	public void setChildConfig(EtlConfiguration childConfig) {
		this.childConfig = childConfig;
	}

	public boolean isDisabled() {
		return this.disabled;
	}

	public void setDisabled(boolean disabled) {
		this.disabled = disabled;
	}

	@JsonIgnore
	public File getModuleRootDirectory() {
		return this.moduleRootDirectory;
	}

	public void setModuleRootDirectory(File moduleRootDirectory) {
		this.moduleRootDirectory = moduleRootDirectory;
	}

	@JsonIgnore
	public ProcessController getRelatedController() {
		return this.relatedController;
	}

	public void setRelatedController(ProcessController relatedController) {
		this.relatedController = relatedController;
	}

	@JsonIgnore
	public List<AbstractTableConfiguration> getAllTables() {
		return this.allTables;
	}

	public void setAllTables(List<AbstractTableConfiguration> allTables) {
		this.allTables = allTables;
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

	public void setSyncStageSchema(String syncStageSchema) {
		this.syncStageSchema = syncStageSchema;
	}

	public String getStageConnector() {
		return this.stageConnector;
	}

	public void setStageConnector(String stageConnector) {
		this.stageConnector = stageConnector;
	}

	/**
	 * @return the database which keeps the stage area
	 */
	@JsonIgnore
	public DBConnectionInfo getStageConnInfo() {
		return this.stageConnInfo != null ? this.stageConnInfo : this.getDefaultSrcConnInfo();
	}

	public ProcessFinalizerConf getFinalizer() {
		return this.finalizer;
	}

	public void setFinalizer(ProcessFinalizerConf finalizer) {
		this.finalizer = finalizer;
	}

	public Map<String, String> getParams() {
		return this.params;
	}

	public void setParams(Map<String, String> params) {
		this.params = params;
	}

	public Boolean isInitialized() {
		return isTrue(this.initialized);
	}

	public Boolean getInitialized() {
		return isTrue(this.initialized);
	}

	public void setInitialized(Boolean initialized) {
		this.initialized = initialized;
	}

	public EtlConfigurationTableConf getDefaultGeneratedObjectKeyTabConf() {
		return this.defaultGeneratedObjectKeyTabConf;
	}

	public EtlConfigurationTableConf getRecordWithDefaultParentsInfoTabConf() {
		return this.recordWithDefaultParentsInfoTabConf;
	}

	public void setRecordWithDefaultParentsInfoTabConf(EtlConfigurationTableConf recordWithDefaultParentsInfoTabConf) {
		this.recordWithDefaultParentsInfoTabConf = recordWithDefaultParentsInfoTabConf;
	}

	public EtlConfigurationTableConf getEtlRecordErrorTabCof() {
		return this.etlRecordErrorTabCof;
	}

	public EtlConfigurationTableConf getSkippedRecordTabConf() {
		return this.skippedRecordTabConf;
	}

	public void setSkippedRecordTabConf(EtlConfigurationTableConf skippedRecordTabConf) {
		this.skippedRecordTabConf = skippedRecordTabConf;
	}

	@JsonIgnore
	public List<TableConfiguration> getFullLoadedTables() {
		return this.fullLoadedTables;
	}

	@JsonIgnore
	public PhysicalTableConfigurationRegistry getPhysicalTableConfigurationRegistry() {
		return this.physicalTableConfigurationRegistry;
	}

	public boolean isDoNotTransformsPrimaryKeys() {
		return this.doNotTransformsPrimaryKeys;
	}

	public void setDoNotTransformsPrimaryKeys(boolean doNotTransformsPrimaryKeys) {
		this.doNotTransformsPrimaryKeys = doNotTransformsPrimaryKeys;
	}

	public String getManualMapPrimaryKeyOnField() {
		return this.manualMapPrimaryKeyOnField;
	}

	public void setManualMapPrimaryKeyOnField(String manualMapPrimaryKeyOnField) {
		this.manualMapPrimaryKeyOnField = manualMapPrimaryKeyOnField;
	}

	public int getWaitTimeToCheckStatus() {
		return this.waitTimeToCheckStatus;
	}

	public void setWaitTimeToCheckStatus(int waitTimeToCheckStatus) {
		this.waitTimeToCheckStatus = waitTimeToCheckStatus;
	}

	public EtlConfiguration getParentEtlConf() {
		return this.parentEtlConf;
	}

	public void setParentEtlConf(EtlConfiguration parentEtlConf) {
		this.parentEtlConf = parentEtlConf;
	}

	public AutoIncrementHandlingType getAutoIncrementHandlingType() {
		return this.autoIncrementHandlingType;
	}

	public void setAutoIncrementHandlingType(AutoIncrementHandlingType autoIncrementHandlingType) {
		this.autoIncrementHandlingType = autoIncrementHandlingType;
	}

	public Integer getPrimaryKeyInitialIncrementValue() {
		return this.primaryKeyInitialIncrementValue;
	}

	public void setPrimaryKeyInitialIncrementValue(Integer primaryKeyInitialIncrementValue) {
		this.primaryKeyInitialIncrementValue = primaryKeyInitialIncrementValue;
	}

	public boolean isReRunable() {
		return this.reRunable;
	}

	public void setReRunable(boolean reRunable) {
		this.reRunable = reRunable;
	}

	public ActionOnEtlIssue getDefaultExceptionBehavior() {
		return this.defaultExceptionBehavior;
	}

	public void setDefaultExceptionBehavior(ActionOnEtlIssue defaultExceptionBehavior) {
		this.defaultExceptionBehavior = defaultExceptionBehavior;
	}

	public ActionOnEtlIssue getForceExceptionBehavior() {
		return this.forceExceptionBehavior;
	}

	public void setForceExceptionBehavior(ActionOnEtlIssue forceExceptionBehavior) {
		this.forceExceptionBehavior = forceExceptionBehavior;
	}

	public ActionOnEtlIssue getDefaultInconsistencyBehavior() {
		return this.defaultInconsistencyBehavior;
	}

	public void setDefaultInconsistencyBehavior(ActionOnEtlIssue defaultInconsistencyBehavior) {
		this.defaultInconsistencyBehavior = defaultInconsistencyBehavior;
	}

	public ActionOnEtlIssue getDefaultMissingRequiredObjectBehavior() {
		return this.defaultMissingRequiredObjectBehavior;
	}

	public void setDefaultMissingRequiredObjectBehavior(ActionOnEtlIssue defaultMissingRequiredObjectBehavior) {
		this.defaultMissingRequiredObjectBehavior = defaultMissingRequiredObjectBehavior;
	}

	public List<String> getRelatedEtlSrcTables() {
		return this.relatedEtlSrcTables;
	}

	public void setRelatedEtlSrcTables(List<String> relatedEtlSrcTables) {
		this.relatedEtlSrcTables = relatedEtlSrcTables;
	}

	public RelationshipResolutionStrategy getRelationshipResolutionStrategy() {
		return this.relationshipResolutionStrategy;
	}

	public void setRelationshipResolutionStrategy(RelationshipResolutionStrategy relationshipResolutionStrategy) {
		this.relationshipResolutionStrategy = relationshipResolutionStrategy;
	}

	public String getDefaultSourceTable() {
		return this.defaultSourceTable;
	}

	public void setDefaultSourceTable(String defaultSourceTable) {
		this.defaultSourceTable = defaultSourceTable;
	}

	public Boolean getEnsureEtlStageTablesExist() {
		return this.ensureEtlStageTablesExist;
	}

	public void setEnsureEtlStageTablesExist(Boolean ensureEtlStageTablesExist) {
		this.ensureEtlStageTablesExist = ensureEtlStageTablesExist;
	}

	public Boolean getDisableDefaultObjectCreation() {
		return this.disableDefaultObjectCreation;
	}

	public void setDisableDefaultObjectCreation(Boolean disableDefaultObjectCreation) {
		this.disableDefaultObjectCreation = disableDefaultObjectCreation;
	}

	public List<StartupScriptsConfiguration> getStartupScripts() {
		return this.startupScripts;
	}

	public void setStartupScripts(List<StartupScriptsConfiguration> startupScripts) {
		this.startupScripts = startupScripts;
	}

	public Map<String, String> getDefaultFieldValues() {
		return this.defaultFieldValues;
	}

	public void setDefaultFieldValues(Map<String, String> defaultFieldValues) {
		this.defaultFieldValues = defaultFieldValues;
	}

	@Override
	public List<EtlFragmentInclude> getInclude() {
		return this.include;
	}

	public void setInclude(List<EtlFragmentInclude> include) {
		this.include = include;
	}

	public List<ExternalDataSourceConfiguration> getExternalDataSources() {
		return this.externalDataSources;
	}

	public void setExternalDataSources(List<ExternalDataSourceConfiguration> externalDataSources) {
		this.externalDataSources = externalDataSources;
	}

	public EtlItemConfiguration getDefaultEtlItemConf() {
		return this.defaultEtlItemConf;
	}

	public Boolean getDoNotWarnOnNoDstObjectFound() {
		return this.doNotWarnOnNoDstObjectFound;
	}

	public void setDoNotWarnOnNoDstObjectFound(Boolean doNotWarnOnNoDstObjectFound) {
		this.doNotWarnOnNoDstObjectFound = doNotWarnOnNoDstObjectFound;
	}

	public ActionOnEtlIssue getStageRecordIssueBehavior() {
		return this.stageRecordIssueBehavior;
	}

	public void setStageRecordIssueBehavior(ActionOnEtlIssue stageRecordIssueBehavior) {
		this.stageRecordIssueBehavior = stageRecordIssueBehavior;
	}

	public EtlConfParamsAsDataSource getParamsAsDataSource() {
		return this.paramsAsDataSource;
	}

	public void setParamsAsDataSource(EtlConfParamsAsDataSource paramsAsDataSource) {
		this.paramsAsDataSource = paramsAsDataSource;
	}

	public Boolean getVerifyRecordAfterCreate() {
		return this.verifyRecordAfterCreate;
	}

	public void setVerifyRecordAfterCreate(Boolean verifyRecordAfterCreate) {
		this.verifyRecordAfterCreate = verifyRecordAfterCreate;
	}

	public SchemaMetadataMode getSchemaMetadataMode() {
		return this.dataModel != null && this.dataModel.getSchemaMetadataMode() != null
				? this.dataModel.getSchemaMetadataMode()
				: this.schemaMetadataMode;
	}

	public void setSchemaMetadataMode(SchemaMetadataMode schemaMetadataMode) {
		this.getDataModel().setSchemaMetadataMode(schemaMetadataMode);
	}

	public DataModelConfiguration getDataModel() {

		if (this.dataModel == null) {
			this.dataModel = new DataModelConfiguration();
		}
		return this.dataModel;
	}

	public void setDataModel(DataModelConfiguration dataModel) {
		this.dataModel = dataModel == null ? new DataModelConfiguration() : dataModel;
	}

	@JsonIgnore
	public synchronized DataModelClassLoader getDataModelClassLoader() {

		if (this.dataModelClassLoader == null) {
			this.dataModelClassLoader = new DataModelClassLoader(this.getPOJOCompiledFilesDirectory(),
					this.getModuleRootDirectory(), this.getClassPathAsFiles());
		}
		return this.dataModelClassLoader;
	}

	private Map<String, Class<? extends EtlDatabaseObject>> getDataModelClasses() {

		if (this.dataModelClasses == null) {
			this.dataModelClasses = new ConcurrentHashMap<>();
		}
		return this.dataModelClasses;
	}

	public Boolean getIgnoreAllStartupScripts() {
		return this.ignoreAllStartupScripts;
	}

	public void setIgnoreAllStartupScripts(Boolean ignoreAllStartupScripts) {
		this.ignoreAllStartupScripts = ignoreAllStartupScripts;
	}

	public Boolean getQuickStatusCheck() {
		return this.quickStatusCheck;
	}

	public void setQuickStatusCheck(Boolean quickStatusCheck) {
		this.quickStatusCheck = quickStatusCheck;
	}

	public ExtraDataSourcesCountMode getExtraDataSourcesCountMode() {
		return this.extraDataSourcesCountMode;
	}

	public void setExtraDataSourcesCountMode(ExtraDataSourcesCountMode extraDataSourcesCountMode) {
		this.extraDataSourcesCountMode = extraDataSourcesCountMode;
	}

	public Boolean getIntroMode() {
		return this.introMode;
	}

	public void setIntroMode(Boolean introMode) {
		this.introMode = introMode;
	}

	public Integer getIntroModePercentage() {
		return this.introModePercentage;
	}

	public void setIntroModePercentage(Integer introModePercentage) {
		this.introModePercentage = introModePercentage;
	}

	public DatabaseObjectInstantiationMode getDatabaseObjectInstantiationMode() {

		if (this.isDynamic()) {
			return DatabaseObjectInstantiationMode.DYNAMIC_GENERIC;
		} else if (this.dataModel.isInitialized()) {
			return this.dataModel.getDatabaseObjectInstantiationMode();
		} else {
			throw new EtlConfException("The dataModel is not initialized!");
		}
	}

	public boolean isDynamic() {
		return this.getDynamicSrcConf() != null;
	}

	public boolean isDoTransformsPrimaryKeys() {
		return !this.isDoNotTransformsPrimaryKeys();
	}

	@JsonIgnore
	public File getDatabaseModelDirectory() {
		return new File(this.getEtlRootDirectory(), "database-model");
	}

	@JsonIgnore
	public File getDatabaseModelJavaDirectory() {
		return new File(this.getDatabaseModelDirectory(), "java");
	}

	@JsonIgnore
	public File getPOJOCompiledFilesDirectory() {
		return this.getDataModel().getPOJOCompiledFilesDirectory();
	}

	@JsonIgnore
	public File getPOJOSourceFilesDirectory() {
		return this.getDataModel().getPOJOSourceFilesDirectory();
	}

	/** Directory containing persistible physical-schema snapshots. */
	@JsonIgnore
	public File getSchemaMetadataDirectory() {
		return new File(this.getDatabaseModelDirectory(), "schema-metadata");
	}

	/**
	 * @return the directory where the relative paths of the startup scripts are
	 *         resolved
	 */
	public File getStartupScriptsDirectory() {
		return new File(this.getSqlScriptsDirectory() + FileUtilities.getPathSeparator() + "startup");
	}

	@JsonIgnore
	public List<String> getClassPath() {
		return this.getDataModel().getClassPath();
	}

	@JsonIgnore
	public void setClassPath(List<String> classPath) {
		this.getDataModel().setClassPath(classPath);
	}

	@Override
	public EtlConfiguration getRelatedEtlConf() {
		return this.getParentEtlConf() != null ? this.getRelatedEtlConf() : this;
	}

	@Override
	public EtlDataConfiguration getParentConf() {
		return this.getParentEtlConf();
	}

	public String getRecordWithDefaultParentInfoTableName() {
		return "record_with_default_parents";
	}

	@Override
	public ActionOnEtlIssue getGeneralBehaviourOnEtlException() {
		return this.forceExceptionBehavior != null ? this.forceExceptionBehavior : this.defaultExceptionBehavior;
	}

	@Override
	public EtlTemplateInfo getTemplate() {
		return null;
	}

	@Override
	public void setTemplate(EtlTemplateInfo template) {
	}

	public String getConfigFileName() {
		return FileUtilities.generateFileNameFromRealPathWithoutExtension(this.getConfigFilePath());
	}

	public EtlOperationConfig getDefaultOperation() {
		return this.getOperations().get(0);
	}

	@Override
	public List<String> getDynamicElements() {
		return null;
	}

	/**
	 * @return true if the stage area is not on the default source database, so its
	 *         tables cannot be joined with the source tables
	 */
	@JsonIgnore
	public boolean isStageOnAnotherDatabase() {
		return this.stageConnInfo != null;
	}

	public String getSrcPojoPackageName() {

		if (utilities.stringHasValue(this.getDataModel().getSrcPojoPackageName())) {
			return this.getDataModel().getSrcPojoPackageName();
		}
		return null;
	}

	public String getDstPojoPackageName() {

		if (utilities.stringHasValue(this.getDataModel().getDstPojoPackageName())) {
			return this.getDataModel().getDstPojoPackageName();
		}

		return null;
	}

	public String getSrcSchema() {

		if (utilities.stringHasValue(this.getDataModel().getSrcSchema())) {
			return this.getDataModel().getSrcSchema();
		}
		return this.hasDefaultSrcConnInfo() ? this.getDefaultSrcConnInfo().getSchema() : null;
	}

	public String getDstSchema() {

		if (utilities.stringHasValue(this.getDataModel().getDstSchema())) {
			return this.getDataModel().getDstSchema();
		}
		return this.hasDefaultDstConnInfo() ? this.getDefaultDstConnInfo().getSchema() : null;
	}

	public boolean shouldOverrideExistingDataModelElement() {
		return this.getDataModel().shouldOverrideExistingDataModelElement();
	}

	public Boolean ignoreAllStartupScripts() {
		return isTrue(this.ignoreAllStartupScripts);
	}

	public boolean quickStatusCheck() {
		return isTrue(this.quickStatusCheck);
	}

	public boolean introMode() {
		return isTrue(this.introMode);
	}

	/**
	 * @return the intro mode percentage limited to [1, 100], or the default (10)
	 *         when not defined
	 */
	@JsonIgnore
	public int getEffectiveIntroModePercentage() {

		if (this.introModePercentage == null || this.introModePercentage <= 0) {
			return DEFAULT_INTRO_MODE_PERCENTAGE;
		}

		return Math.min(this.introModePercentage, 100);
	}

	@JsonIgnore
	public Class<? extends EtlDatabaseObject> loadDataModelClass(String fullClassName) throws ClassNotFoundException {
		Class<? extends EtlDatabaseObject> loaded = this.getDataModelClasses().get(fullClassName);

		if (loaded != null) {
			return loaded;
		}

		synchronized (this) {
			loaded = this.getDataModelClasses().get(fullClassName);

			if (loaded == null) {
				loaded = this.getDataModelClassLoader().loadDatabaseObjectClass(fullClassName);
				this.getDataModelClasses().put(fullClassName, loaded);
			}
			return loaded;
		}
	}

	/**
	 * Makes newly compiled classes visible without changing identities already
	 * cached.
	 */
	public synchronized void refreshDataModelClassLoader() {
		this.closeDataModelClassLoader();
		this.dataModelClassLoader = null;
	}

	public synchronized void resetDataModelClassLoader() {
		this.closeDataModelClassLoader();
		this.dataModelClassLoader = null;
		this.getDataModelClasses().clear();
	}

	private void closeDataModelClassLoader() {

		if (this.dataModelClassLoader == null) {
			return;
		}

		try {
			this.dataModelClassLoader.close();
		} catch (IOException exception) {
			throw new EtlExceptionImpl("Could not close the data-model class loader", exception);
		}
	}

	public boolean usesPrecompiledSchemaMetadata() {
		return this.getSchemaMetadataMode() != null && this.getSchemaMetadataMode().usesFilesFirst();
	}

	public ActionOnEtlIssue defaultMissingRequiredObjectBehavior() {
		return this.defaultMissingRequiredObjectBehavior;
	}

	public boolean hasExternalDataSources() {
		return utilities.listHasElement(this.externalDataSources);
	}

	public Boolean hasDefaultFieldsValues() {
		return this.getDefaultFieldValues() != null && !this.getDefaultFieldValues().isEmpty();
	}

	public Boolean disableDefaultObjectCreation() {
		return isTrue(this.getDisableDefaultObjectCreation());
	}

	public Boolean ensureEtlStageTablesExist() {
		return this.ensureEtlStageTablesExist != null && this.ensureEtlStageTablesExist;
	}

	public boolean hasParentEtlConf() {
		return this.parentEtlConf != null;
	}

	public int increaseQtyLoadedTables(String tableName) {

		synchronized (this.stringLock) {

			if (this.qtyLoadedTables.containsKey(tableName)) {
				int currentValue = this.qtyLoadedTables.get(tableName);

				this.qtyLoadedTables.put(tableName, currentValue + 1);
			} else {
				this.qtyLoadedTables.put(tableName, 1);
			}

			return this.qtyLoadedTables.get(tableName);
		}
	}

	public Date getStartDate() {
		Object startDate = this.getParamValue("startDate");

		if (utilities.objectHasValue(startDate)) {
			return DateAndTimeUtilities.createDate(startDate.toString());
		}

		return null;
	}

	public Date getEndDate() {
		Object endDate = this.getParamValue("endDate");

		if (utilities.objectHasValue(endDate)) {
			return DateAndTimeUtilities.createDate(endDate.toString());
		}

		return null;
	}

	@JsonIgnore
	public String getPojoPackage(EtlSide side) {

		if (side == null) {
			throw new ForbiddenOperationException("Cannot resolve the POJO package without an ETL side");
		}
		return side.isDst() ? this.getDstPojoPackageName() : this.getSrcPojoPackageName();
	}

	@JsonIgnore
	public String getDataModelId(EtlSide side) {

		if (side == null) {
			throw new ForbiddenOperationException("Cannot resolve the data-model identity without an ETL side");
		}
		return side.isDst() ? this.getDataModel().getDstDataModelId() : this.getDataModel().getSrcDataModelId();
	}

	@JsonIgnore
	public DatabaseModelGenerationContext createDatabaseModelGenerationContext(EtlSide side, Connection connection) {

		if (side == null) {
			throw new ForbiddenOperationException("Cannot create a data-model generation context without an ETL side");
		}

		return side.isDst() ? DatabaseModelGenerationContext.destination(this.getDataModel(), connection)
				: DatabaseModelGenerationContext.source(this.getDataModel(), connection);
	}

	@JsonIgnore
	public String getSchema(DBConnectionInfo connInfo) {

		if (connInfo == null) {
			return null;
		}

		if (connInfo == this.getDefaultDstConnInfo() || connInfo.isDstConn()) {
			return this.getDstSchema();
		}

		if (connInfo == this.getDefaultSrcConnInfo() || connInfo.isSrcConn()) {
			return this.getSrcSchema();
		}
		return utilities.stringHasValue(connInfo.getSchema()) ? connInfo.getSchema() : this.getSrcSchema();
	}

	public boolean hastDefaultSourceConnector() {
		return utilities.stringHasValue(this.defaultSourceConnector);
	}

	private synchronized void initializeConnectorRegistry() {

		if (this.connectorRegistry == null) {
			ConnectorRegistry registry = new ConnectorRegistry(this.connectors);

			this.defaultSrcConnInfo = this.resolveDefaultSrcConnInfo(registry);

			// Startup scripts, schema restoration and specialised processors use the
			// JDBC view of the default destination connector. FILE destinations have
			// no such view.
			if (utilities.stringHasValue(this.defaultDestinationConnector)) {
				ConnectorEndpoint destination = registry.select(this.defaultDestinationConnector, null, EtlSide.DST);

				if (destination.getType() == ConnectorType.JDBC) {
					this.defaultDstConnInfo = destination.unwrap(DBConnectionInfo.class);
				}
			}

			this.connectorRegistry = registry;
		}
	}

	private synchronized void resetConnectorRegistry() {
		this.connectorRegistry = null;
		this.defaultSrcConnInfo = null;
		this.defaultDstConnInfo = null;
	}

	/**
	 * Resolves the JDBC connection of the {@link #defaultSourceConnector}. That
	 * connection holds the ETL state tables, so the default source connector is
	 * required and must be JDBC.
	 *
	 * @param registry the connector registry
	 * @return the JDBC connection of the default source connector
	 */
	private DBConnectionInfo resolveDefaultSrcConnInfo(ConnectorRegistry registry) {

		ConnectorEndpoint endpoint;

		if (!utilities.stringHasValue(this.defaultSourceConnector)) {
			throw new IllegalArgumentException("defaultSourceConnector is required");
		}

		endpoint = registry.get(this.defaultSourceConnector);

		if (endpoint.getType() != ConnectorType.JDBC) {
			throw new IllegalArgumentException(
					"defaultSourceConnector '" + this.defaultSourceConnector + "' must be a JDBC connector");
		}

		return registry.select(this.defaultSourceConnector, null, EtlSide.SRC).unwrap(DBConnectionInfo.class);
	}

	@JsonIgnore
	/**
	 * Initializes the connector registry when needed and returns it. Used to read
	 * dynamic sources, which are read before the configuration that declares them
	 * is initialized.
	 *
	 * @return the connector registry
	 */
	public ConnectorRegistry initializeAndGetConnectorRegistry() {
		this.initializeConnectorRegistry();

		return this.connectorRegistry;
	}

	public ConnectorRegistry getInitializedConnectorRegistry() {

		if (this.connectorRegistry == null) {
			throw new IllegalStateException("Connector registry has not been initialized");
		}

		return this.connectorRegistry;
	}

	public List<String> parseEtlConfigurationsToString_() {
		List<String> tableConfigurationsAsString = new ArrayList<>();

		if (utilities.listHasElement(this.getEtlItemConfiguration())) {

			for (EtlItemConfiguration tc : this.getEtlItemConfiguration()) {
				tableConfigurationsAsString.add(tc.getConfigCode());
			}
		}

		return tableConfigurationsAsString;
	}

	public String generateProcessStatusFolder() {
		return this.getEtlRootDirectory() + FileUtilities.getPathSeparator() + "process_status"
				+ FileUtilities.getPathSeparator() + "destination";
	}

	/**
	 * Resolves the root ETL items assigned to an operation. Child item
	 * configurations are intentionally not considered independently; they follow
	 * their selected root item.
	 */
	public List<EtlItemConfiguration> resolveEtlItems(EtlOperationConfig operation) {
		List<EtlItemConfiguration> resolved = new ArrayList<>();
		Set<String> whiteList;
		Set<String> blackList;

		if (!this.hasEtlItemsConf()) {
			return resolved;
		}

		whiteList = new LinkedHashSet<>(operation.resolveEtlItemConfigCodeWhiteList());
		blackList = new LinkedHashSet<>(operation.resolveEtlItemConfigCodeBlackList());

		for (EtlItemConfiguration item : this.getEtlItemConfiguration()) {
			String configCode = item.getConfigCode();
			boolean included = whiteList.isEmpty() || whiteList.contains(configCode);

			if (included && !blackList.contains(configCode)) {
				resolved.add(item);
			}
		}

		return resolved;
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

		if (this.isDynamic()) {
			throw new EtlExceptionImpl("Initialization of dynamic EtlConf is forbidden!");
		}

		synchronized (LOCK_READ) {

			OpenConnection srcConn = null;
			OpenConnection dstConn = null;

			if (this.isInitialized()) {
				return;
			}

			try {

				this.ensureEtlConfDirResolved();

				this.applyIncludes();

				this.initializeConnectorRegistry();

				this.getDataModel().init(this);

				this.defaultGeneratedObjectKeyTabConf = new EtlConfigurationTableConf(
						EtlConfiguration.DEFAULT_GENERATED_OBJECT_KEY_TABLE_NAME, this);

				this.defaultGeneratedObjectKeyTabConf.setParentConf(this);

				this.skippedRecordTabConf = new EtlConfigurationTableConf(EtlConfiguration.SKIPPED_RECORD_TABLE_NAME,
						this);

				this.skippedRecordTabConf.setParentConf(this);

				this.etlRecordErrorTabCof = new EtlConfigurationTableConf(EtlConfiguration.ETL_RECORD_ERROR_TABLE_NAME,
						this);

				this.etlRecordErrorTabCof.setParentConf(this);

				this.recordWithDefaultParentsInfoTabConf = new EtlConfigurationTableConf(
						this.getRecordWithDefaultParentInfoTableName(), this);

				this.recordWithDefaultParentsInfoTabConf.setParentConf(this);

				if (this.hasDefaultSrcConnInfo()) {
					this.getDefaultSrcConnInfo().init(this);
				}

				if (this.hasDefaultDstConnInfo()) {
					this.getDefaultDstConnInfo().init(this);
				}

				this.checkIfEnginesSupportOperations();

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

				this.prepareStageArea(srcConn);

				this.materializeExternalDataSources();

				dstConn = this.tryOpenDstConn(this);

				if (this.hasEtlItemsConf()) {

					List<EtlItemConfiguration> allItem = new ArrayList<>();

					EtlCounter counter = new EtlCounter();

					for (EtlItemConfiguration item : this.getEtlItemConfiguration()) {
						counter.increase();

						item.setRelatedEtlConfig(this);

						if (item.isDynamic()) {
							List<EtlItemConfiguration> dynamicItems = item.generateDynamicItems(this, srcConn);

							if (utilities.listHasElement(dynamicItems)) {
								this.debug("Found Dynamic Item on position [" + counter.getCounter() + "] whith "
										+ dynamicItems.size() + " returned item!");

								for (EtlItemConfiguration dItem : dynamicItems) {
									allItem.add(dItem);

									dItem.init(this, false, srcConn);
								}

							} else {
								this.warn("No Item was returned on dynamic item [" + counter.getCounter() + "]");
							}

						} else {

							if (item.getAutoIncrementHandlingType() == null) {
								item.setAutoIncrementHandlingType(this.getAutoIncrementHandlingType());
							}

							if (item.getPrimaryKeyInitialIncrementValue() == null) {
								item.setPrimaryKeyInitialIncrementValue(this.getPrimaryKeyInitialIncrementValue());
							}

							allItem.add(item);

							this.info("Starting initialization of item " + counter);

							item.init(this, false, srcConn);

							this.info("Item initialized: " + item.getConfigCode());
						}
					}

					this.setEtlItemConfiguration(allItem);
				}

				if (this.hasTestingItem()) {
					this.getTestingEtlItemConfiguration().init(this, true, srcConn);
				}

				if (this.relatedEtlSrcTables != null) {

					for (String tableName : this.relatedEtlSrcTables) {
						this.addConfiguredTable(new GenericTableConfiguration(tableName));
					}
				}

				DefaultEtlValidator.tryToValidate(this, srcConn, dstConn);

				this.initParamsDataSource(srcConn, dstConn);

				this.setInitialized(true);
			} finally {
				this.finalizeConnection(srcConn, this);
				this.finalizeConnection(dstConn, this);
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
		return this.getDatabaseObjectInstantiationMode().isPreCompiled();
	}

	public boolean usesPrecompiledPojoObjectsWithFallBack() {
		return this.getDatabaseObjectInstantiationMode().isPreCompiledWithFallBack();
	}

	public boolean usesDynamicGenericObjects() {
		return this.getDatabaseObjectInstantiationMode().isDynamic();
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

		if (this.hasTestingItem()) {
			this.getTestingEtlItemConfiguration().ensureEtlStageTableExists(counter, this.getDefaultOperation(),
					srcConn);
		}

	}

	/**
	 * Determines the database of the stage area and creates its base tables
	 */
	private void prepareStageArea(OpenConnection srcConn) throws DBException {

		if (utilities.stringHasValue(this.stageConnector)) {
			this.useStageDatabase(this.resolveStageConnector());
			this.ensureEtlBaseSchemaTablesExists(this.toStageConnection(srcConn));

			return;
		}

		// The progress saved on previous executions must be found again
		if (this.generateStageDatabaseFile(".mv.db").exists()) {
			this.useStageFile(srcConn);

			return;
		}

		try {
			this.ensureEtlBaseSchemaTablesExists(srcConn);
		} catch (DBException e) {

			if (!e.isAccessDeniedException()) {
				throw e;
			}

			this.warn("The stage area cannot be created on the default source database: " + e.getLocalizedMessage());

			try {
				srcConn.rollback();
			} catch (SQLException rollbackError) {
				throw new DBException(rollbackError);
			}

			this.useStageFile(srcConn);
		}
	}

	private DBConnectionInfo resolveStageConnector() {
		ConnectorEndpoint endpoint = this.getInitializedConnectorRegistry().get(this.stageConnector);

		if (endpoint.getType() != ConnectorType.JDBC) {
			throw new EtlConfException("The stageConnector '" + this.stageConnector + "' is " + endpoint.getType()
					+ ". Only JDBC connectors can keep the stage area");
		}

		return endpoint.unwrap(DBConnectionInfo.class);
	}

	private void useStageFile(OpenConnection srcConn) throws DBException {
		String file = this.generateStageDatabaseFile("").getAbsolutePath().replace('\\', '/');

		this.warn("The stage area is kept on the file " + file + ".mv.db");

		this.useStageDatabase(DBConnectionInfo.forFile(file));

		try {
			this.ensureEtlBaseSchemaTablesExists(this.toStageConnection(srcConn));
		} catch (DBException e) {
			throw new DBException("The stage area could not be opened on the file " + file
					+ ".mv.db. If another ETL process is using it, define a different syncStageSchema or a stageConnector: "
					+ e.getLocalizedMessage(), e);
		}
	}

	private File generateStageDatabaseFile(String extension) {
		return new File(new File(this.getEtlRootDirectory(), "stage"), this.getSyncStageSchema() + extension);
	}

	private void useStageDatabase(DBConnectionInfo connInfo) {
		connInfo.init(this);

		if (connInfo.equals(this.getDefaultSrcConnInfo())) {
			return;
		}

		this.stageConnInfo = connInfo;

		this.checkIfOperationsAreSupported("the stage area is on another database",
				"Give the user of the default source database permission to create the schema '"
						+ this.getSyncStageSchema() + "' and remove the stageConnector, if defined");
	}

	/**
	 * Refuses, before any change is done, the operations which only work on MySQL
	 */
	void checkIfEnginesSupportOperations() {

		for (DBConnectionInfo connInfo : new DBConnectionInfo[] { this.getDefaultSrcConnInfo(),
				this.getDefaultDstConnInfo() }) {

			if (connInfo != null && !connInfo.isMySQLConnection()) {
				this.checkIfOperationsAreSupported(
						"the default " + (connInfo == this.getDefaultDstConnInfo() ? "destination" : "source")
								+ " connector uses " + connInfo.getDialect(),
						"This operation is only available between MySQL databases");
			}
		}
	}

	private void checkIfOperationsAreSupported(String reason, String solution) {

		if (!this.hasOperation()) {
			return;
		}

		for (EtlOperationConfig operation : this.getOperations()) {
			EtlOperationConfig current = operation;

			while (current != null) {

				if (!current.isDisabled() && !current.getOperationType().isSupportedOnAllEngines()) {
					throw new EtlConfException("The operation " + current.getOperationType()
							+ " cannot be executed because " + reason + ". " + solution);
				}

				current = current.getChild();
			}
		}
	}

	/**
	 * Every access to the tables of the stage area must use the connection returned
	 * by this method. It is committed and closed with the given connection.
	 */
	public OpenConnection toStageConnection(OpenConnection conn) throws DBException {
		return this.stageConnInfo == null ? conn : conn.getStageConnection(this.stageConnInfo);
	}

	/**
	 * @see #toStageConnection(OpenConnection)
	 */
	public Connection toStageConnection(Connection conn) throws DBException {

		if (this.stageConnInfo == null) {
			return conn;
		}

		if (!(conn instanceof OpenConnection)) {
			throw new ForbiddenOperationException("The stage area is on another database and needs an ETL connection");
		}

		return this.toStageConnection((OpenConnection) conn);
	}

	private void ensureEtlBaseSchemaTablesExists(OpenConnection conn) throws DBException {

		if (!this.isImportStageSchemaExists(conn)) {
			this.createStageSchema(conn);
		}

		if (!this.existInconsistenceInfoTable(conn)) {
			this.createInconsistenceInfoTable(conn);
		}

		if (!this.existOperationProgressInfoTable(conn)) {
			this.createTableOperationProgressInfo(conn);
		}

		if (!this.existsDefaultGeneratedObjectKeyTable(conn)) {
			this.createDefaultGeneratedObjectKeyTable(conn);
		}

		if (!this.existEtlRecordErrorTable(conn)) {
			this.createEtlRecordErrorTable(conn);
		}

		if (!this.existsSkippedRecordsTable(conn)) {
			this.createSkippedRecordsTable(conn);
		}

		if (!this.existRelatedRecursiveRecordInfoTable(conn)) {
			this.debug("GENERATING RELATED RECURSIVE TABLE");

			this.createRecordWithDefaultParentInfoTable(conn);

			this.debug("RELATEDRECURSIVE TABLE GENERATED");
		}

		if (this.hasDefaultDstConnInfo()) {

			// Try to openConnection to determine if db schama exists
			boolean dstDbExists = false;
			OpenConnection dstConn = null;

			try {
				dstConn = this.getDefaultDstConnInfo().openConnection(this);

				dstDbExists = true;
			} catch (DBException | RuntimeException e) {

				// Only a database which does not exist can be created from its schema file
				if (!EtlConfiguration.isUnknownDatabase(e)) {
					throw e;
				}
			}

			finally {
				this.finalizeConnection(dstConn, this);
			}

			if (!dstDbExists) {
				this.getDefaultDstConnInfo().restoreDump(this);
			}
		}

		this.tryToExecuteStartupScripts();
	}

	/**
	 * Copies the external data sources to their local tables. Runs after the
	 * startup scripts and before the initialization of the items, so the items can
	 * reference the local tables. Dynamic configurations (with parent) use the
	 * tables materialized by the parent.
	 */
	private void materializeExternalDataSources() throws DBException {

		if (this.hasParentEtlConf() || !this.hasExternalDataSources()) {
			return;
		}

		new ExternalDataSourceMaterializer(this).materializeAll(this.getExternalDataSources());
	}

	/**
	 * Executes the startup scripts explicitly declared on "startupScripts". Nothing
	 * is discovered from the startup scripts directory: each list names its scripts
	 * and the database where they run (see {@link StartupScriptsExecutor}).
	 */
	private void tryToExecuteStartupScripts() throws DBException {

		if (this.ignoreAllStartupScripts()) {
			this.warn("All startup scripts are ignored (ignoreAllStartupScripts)");

			return;
		}

		if (this.hasParentEtlConf()) {
			return;
		}

		new StartupScriptsExecutor(this).executeAll(this.getStartupScripts());
	}

	public boolean hasTestingItem() {
		return this.getTestingEtlItemConfiguration() != null && !this.getTestingEtlItemConfiguration().isDisabled();
	}

	synchronized String finalizeItemCodeGeneration(String code) {

		String newCode;
		int i = 1;

		if (this.generatedItemCodes == null) {
			this.generatedItemCodes = new ArrayList<>();
		}

		newCode = code + "_001";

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
					this.debug("PERFORMING FULL CONFIGURATION LOAD ON ETL '" + conf.getConfigCode() + "'");
					conf.fullLoad(null);
				}

				this.debug("THE FULL CONFIGURATION LOAD HAS DONE ON ETL '" + conf.getConfigCode() + "'");
			}

			this.fullLoaded = true;
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
	}

	private void initDynamic() {

		if (!this.isDynamic()) {
			throw new EtlExceptionImpl("This initialization is on only allowed for dynamic EtlConf!");
		}

		if (this.isInitialized()) {
			return;
		}

		synchronized (LOCK_READ) {

			if (this.isInitialized()) {
				return;
			}

			if (this.getChildConfigFilePath() != null) {
				throw new EtlConfException("A dynamic configuration cannot define childConfigFilePath");
			}

			this.getDynamicSrcConf().validateDefinition("The dynamicSrcConf");

			this.setInitialized(true);
		}

	}

	public EtlItemConfiguration findSyncEtlConfiguration(String configCode) {
		EtlItemConfiguration tableConfiguration = new EtlItemConfiguration();

		tableConfiguration.setConfigCode(configCode);

		return this.find(tableConfiguration);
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

	public EtlOperationConfig findOperation(EtlOperationType operationType) {
		EtlOperationConfig toFind = EtlOperationConfig.fastCreate(operationType, this);

		for (EtlOperationConfig op : this.getOperations()) {

			EtlOperationConfig child;

			if (op.equals(toFind)) {
				return op;
			}

			child = op.getChild();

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
			EtlOperationConfig child;

			operationsAsList.add(op);

			child = op.getChild();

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
		List<EtlOperationType> supportedOperations;
		String connIssue;

		if (!utilities.stringHasValue(this.getOriginAppLocationCode())) {
			errorMsg += ++errNum + ". You must specify value for 'originAppLocationCode' parameter \n";
		}

		if (!utilities.stringHasValue(this.getEtlRootDirectory())) {
			errorMsg += ++errNum + ". You must specify value for 'etlRootDirectory' parameter\n";
		}

		if (!this.hasOperation()) {
			this.setOperations(utilities.parseToList(EtlOperationConfig.createDefaultOperation(this)));
		}

		for (EtlOperationConfig operation : this.getOperations()) {
			operation.setRelatedEtlConf(this);

			operation.validate();

			if (this.hasTestingItem()) {
				operation.setDoNotSaveOperationProgress(true);
			}
		}

		for (String selectionIssue : this.validateEtlItemOperationSelections()) {
			errorMsg += ++errNum + ". " + selectionIssue + "\n";
		}

		for (String connectorIssue : this.validateConnectorConfigurations()) {
			errorMsg += ++errNum + ". " + connectorIssue + "\n";
		}

		if (this.hasFinalizer()) {
			this.getFinalizer().loadFinalizer();

			if (this.getFinalizer().getFinalizerClazz() == null) {
				errorMsg += ++errNum + ". The Finalizer class [" + this.getFinalizer().getFinalizerFullClassName()
						+ "] cannot be found\n";
			}

		}

		supportedOperations = EtlOperationConfig.getSupportedOperations();

		if (supportedOperations != null) {

			for (EtlOperationType operationType : supportedOperations) {

				if (!this.isOperationConfigured(operationType) && !this.operationCanBeOmitted(operationType)) {
					errorMsg += ++errNum + ". The operation '" + operationType + " is not configured\n";
				}
			}
		}

		if (!this.hasDefaultSrcConnInfo()) {
			errorMsg += ++errNum + ". No JDBC defaultSourceConnector was configured!";
		}

		connIssue = this.validateTransationConf();

		if (utilities.stringHasValue(connIssue)) {
			errorMsg += ++errNum + ". " + connIssue;
		}

		if (!this.getDefaultExceptionBehavior().allowedOnEtlConfiguration()) {
			errorMsg += ++errNum + ". The defaultExceptionBehavior: "
					+ (this.getDefaultExceptionBehavior() + " is not allowed!");
		}

		if (this.getForceExceptionBehavior() != null
				&& !this.getForceExceptionBehavior().allowedAsForcedExceptionBehavior()) {
			errorMsg += ++errNum + ". The forceExceptionBehavior: " + this.getForceExceptionBehavior()
					+ " is not allowed! Allowed values: "
					+ java.util.Arrays.toString(ActionOnEtlIssue.FORCEABLE_EXCEPTION_BEHAVIOR);
		}

		if (!this.getDefaultInconsistencyBehavior().allowedOnEtlConfiguration()) {
			errorMsg += ++errNum + ". The defaultInconsistencyBehavior: "
					+ (this.getDefaultInconsistencyBehavior() + " is not allowed!");
		}

		if (this.containsOperation(EtlOperationType.DATABASE_MODEL_GENERATION)) {

			if (!utilities.listHasElement(this.getClassPathAsFiles())) {
				errorMsg += ++errNum
						+ ". dataModel.classPath must contain the dependencies required to compile POJOs during the DATABASE_MODEL_GENERATION operation.";
			}

			if (this.hasDefaultSrcConnInfo() && !utilities.stringHasValue(this.getSrcPojoPackageName())) {
				errorMsg += ++errNum
						+ ". dataModel.srcPojoPackageName must be set for the DATABASE_MODEL_GENERATION operation.";
			}

			if (this.hasDefaultDstConnInfo() && !utilities.stringHasValue(this.getDstPojoPackageName())) {
				errorMsg += ++errNum
						+ ". dataModel.dstPojoPackageName must be set when defaultDestinationConnector is JDBC for the DATABASE_MODEL_GENERATION operation.";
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
			registry = new ConnectorRegistry(this.connectors);
		} catch (RuntimeException e) {
			issues.add("Invalid connectors: " + e.getMessage());
			return issues;
		}

		this.validateDefaultConnector(registry, this.defaultSourceConnector, EtlSide.SRC, issues);

		try {
			this.resolveDefaultSrcConnInfo(registry);
		} catch (RuntimeException e) {
			issues.add("Invalid source state connection: " + e.getMessage());
		}
		this.validateDefaultConnector(registry, this.defaultDestinationConnector, EtlSide.DST, issues);

		if (this.hasEtlItemsConf()) {

			for (EtlItemConfiguration item : this.getEtlItemConfiguration()) {
				this.validateItemConnectorConfigurations(item, registry, issues);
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
				this.validateItemConnectorConfigurations(child, registry, issues);
			}
		}
	}

	private void validateDefaultConnector(ConnectorRegistry registry, String connectorId, EtlSide direction,
			List<String> issues) {

		if (!utilities.stringHasValue(connectorId)) {
			return;
		}

		try {
			registry.select(connectorId, null, direction);
		} catch (RuntimeException e) {
			issues.add(
					"Invalid " + (direction == EtlSide.SRC ? "defaultSourceConnector" : "defaultDestinationConnector")
							+ ": " + e.getMessage());
		}
	}

	List<String> validateEtlItemOperationSelections() {
		List<String> issues = new ArrayList<>();
		Map<String, Integer> codeOccurrences = new LinkedHashMap<>();
		Set<String> availableCodes;

		if (this.hasEtlItemsConf()) {

			for (EtlItemConfiguration item : this.getEtlItemConfiguration()) {
				String configCode = item.getConfigCode();

				if (!utilities.stringHasValue(configCode)) {
					issues.add("Every root etlItemConfiguration must resolve to a non-empty configCode");
					continue;
				}
				codeOccurrences.put(configCode, codeOccurrences.getOrDefault(configCode, 0) + 1);
			}
		}

		availableCodes = new LinkedHashSet<>();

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

			this.validateOperationConfigCodeList(operationName, "etlItemConfigCodeWhiteList", whiteList, availableCodes,
					issues);
			this.validateOperationConfigCodeList(operationName, "etlItemConfigCodeBlackList", blackList, availableCodes,
					issues);

			if ((!whiteList.isEmpty() || !blackList.isEmpty()) && this.resolveEtlItems(operation).isEmpty()) {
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

		if (!this.hasOperation()) {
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
		String issues = "";

		this.initConnInfo();

		issues = this.validateTransationConf(this.getDefaultSrcConnInfo());

		if (utilities.stringHasValue(issues)) {
			return issues;
		}

		issues = this.validateTransationConf(this.getDefaultDstConnInfo());

		if (utilities.stringHasValue(issues)) {
			return issues;
		}

		return null;
	}

	private String validateTransationConf(DBConnectionInfo connInfo) {
		String operationsWithShareConn = null;

		if (connInfo != null && connInfo.isAutoCommit()) {

			if (this.hasOperation()) {

				for (EtlOperationConfig operation : this.getOperations()) {
					operationsWithShareConn = this.validateTransationConf(operation, connInfo, operationsWithShareConn);
				}

				if (operationsWithShareConn != null) {
					return "The default " + connInfo.getConnType()
							+ " connector: autoCommit=true is forbiden when use SharedConnectionPerThread. Affected Operations: "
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
			return this.validateTransationConf(operation.getChild(), connInfo, operationsWithShareConn);
		}

		return operationsWithShareConn;
	}

	private void initConnInfo() {

		if (this.hasDefaultSrcConnInfo()) {
			this.getDefaultSrcConnInfo().setConnType(EtlSide.SRC);

			if (utilities.stringHasValue(this.getDataModel().getSrcSchema())) {
				this.getDefaultSrcConnInfo().setSchema(this.getDataModel().getSrcSchema());
			}
		}

		if (this.hasDefaultDstConnInfo()) {
			this.getDefaultDstConnInfo().setConnType(EtlSide.DST);

			if (utilities.stringHasValue(this.getDataModel().getDstSchema())) {
				this.getDefaultDstConnInfo().setSchema(this.getDataModel().getDstSchema());
			}
		}
	}

	public boolean hasFinalizer() {
		return this.getFinalizer() != null;
	}

	private boolean hasOperation() {
		return utilities.listHasElement(this.getOperations());
	}

	private boolean isOperationConfigured(EtlOperationType operationType) {
		EtlOperationConfig operation = new EtlOperationConfig();

		operation.setOperationType(operationType);

		for (EtlOperationConfig op : this.getOperations()) {

			EtlOperationConfig child;

			if (operation.equals(op)) {
				return true;
			}

			child = op.getChild();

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

		EtlConfiguration otherObj;

		if (this == obj) {
			return true;
		}

		if ((obj == null) || !(obj instanceof EtlConfiguration)) {
			return false;
		}

		otherObj = (EtlConfiguration) obj;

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
	public File getSqlScriptsDirectory() {
		String scriptsDir = this.getEtlRootDirectory() + FileUtilities.getPathSeparator() + "dump-scripts";

		return new File(scriptsDir);
	}

	public void refreshTables() {

		List<AbstractTableConfiguration> tablesConfigurations;

		if (UUID.randomUUID() != null) {
			throw new ForbiddenOperationException("Please revier this mathod");
		}

		tablesConfigurations = new ArrayList<>();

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

		if (utilities.stringHasValue(this.getOriginAppLocationCode())) {
			controllerId += "_on_" + this.getOriginAppLocationCode();
		}

		return controllerId;
	}

	@JsonIgnore
	public File getPojoPackageAsDirectory(EtlSide side) {
		return this.getPojoPackageAsDirectory(this.getPojoPackage(side));
	}

	@JsonIgnore
	public File getPojoPackageAsDirectory(String pojoPackageName) {
		String path = this.getPOJOCompiledFilesDirectory().getAbsolutePath() + FileUtilities.getPathSeparator();

		path += this.getPojoPackageRelativePath(pojoPackageName).replaceAll("/",
				Matcher.quoteReplacement(FileUtilities.getPathSeparator()));
		return new File(path);
	}

	@JsonIgnore
	public String getPojoPackageRelativePath(EtlSide side) {
		return this.getPojoPackageRelativePath(this.getPojoPackage(side));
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

	public boolean hasDefaultSrcConnInfo() {
		return this.getDefaultSrcConnInfo() != null;
	}

	public boolean hasDefaultDstConnInfo() {
		return this.getDefaultDstConnInfo() != null;
	}

	public void finalizeAllApps() {

		if (this.hasDefaultSrcConnInfo()) {
			this.getDefaultSrcConnInfo().finalize();
		}

		if (this.hasDefaultDstConnInfo()) {
			this.getDefaultDstConnInfo().finalize();
		}

		if (this.isStageOnAnotherDatabase()) {
			this.stageConnInfo.finalize();
		}
	}

	@SuppressWarnings("rawtypes")
	public boolean hasDefinedParameter(String paramName) {

		String[] paramElements;
		Object paramObject;

		if (this.hasConfiguredParams()) {

			if (this.getParams().containsKey(paramName)) {
				return true;
			}
		}

		paramElements = paramName.split("\\.");

		paramObject = this;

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

		String[] paramElements;
		Object paramObject;

		if (this.hasConfiguredParams()) {

			if (this.getParams().containsKey(paramName)) {
				return this.getParams().get(paramName);
			}
		}

		paramElements = paramName.split("\\.");

		paramObject = this;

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

	/** Files configured as external inputs for compilation and class loading. */
	@JsonIgnore
	public List<File> getClassPathAsFiles() {
		List<File> files = new ArrayList<>();

		if (this.getClassPath() != null) {

			for (String path : this.getClassPath()) {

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
		List<File> files = this.getClassPathAsFiles();

		return files.isEmpty() ? null : files.get(0);
	}

	public TableConfiguration findTableInSrc_(TableConfiguration tableConf, Connection srcConn) throws DBException {
		String srcSchema = this.getDefaultSrcConnInfo().determineSchema();
		TableConfiguration fullLoadedTable;

		if (!DBUtilities.isTableExists(srcSchema, tableConf.getTableName(), srcConn)) {
			throw new ForbiddenOperationException(
					"The table " + tableConf.getTableName() + " does not exists on src schema " + srcSchema);
		}

		fullLoadedTable = this.findOnFullLoadedTables(tableConf.getTableName(), srcSchema);

		if (fullLoadedTable != null) {
			return fullLoadedTable;
		} else {
			GenericTableConfiguration gt = new GenericTableConfiguration();

			gt.tryToGenerateTableAlias(this);

			gt.fullLoad(srcConn);

			return gt;
		}
	}

	public void addToFullLoadedTables(TableConfiguration tableConfiguration) {

		synchronized (LOCK_WRITE) {

			if (this.getFullLoadedTables() == null) {
				this.fullLoadedTables = new ArrayList<>();
			}

			this.fullLoadedTables.add(tableConfiguration);
		}
	}

	public TableConfiguration findOnFullLoadedTables(String tableName, String schema) {

		if (this.getFullLoadedTables() == null) {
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
					this.trace(
							"ConcurrentModificationException found when finding on loaded table. The aplication will retry");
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

		int i = 1;
		String tableName;
		String generatedTableAlias;

		if (tabConfig.hasAlias()) {
			return;
		}

		if (this.busyTableAliasName == null) {
			this.busyTableAliasName = new ArrayList<>();
		}

		tableName = SQLUtilities.extractTableNameFromFullTableName(tabConfig.getTableName());

		generatedTableAlias = tableName + "_" + i;

		while (this.busyTableAliasName.contains(generatedTableAlias)) {
			generatedTableAlias = tableName + "_" + ++i;
		}

		this.busyTableAliasName.add(generatedTableAlias);

		tabConfig.setTableAlias(generatedTableAlias);
	}

	public OpenConnection tryOpenDstConn(BaseConfiguration opendFrom) throws DBException {

		try {
			return this.openDstConn(opendFrom);
		} catch (ForbiddenOperationException e) {
			return null;
		} catch (DBException e) {
			return null;
		}
	}

	public OpenConnection openDstConn(BaseConfiguration opendFrom) throws DBException, ForbiddenOperationException {
		OpenConnection dstConn = null;

		if (this.hasDefaultDstConnInfo()) {
			dstConn = this.getDefaultDstConnInfo().openConnection(opendFrom);

			if (this.doNotResolveRelationship()) {
				DBUtilities.disableForegnKeyChecks(dstConn);
			}

		} else {
			throw new ForbiddenOperationException("No dst conn config defined!");
		}

		return dstConn;
	}

	public OpenConnection openSrcConn(BaseConfiguration opendFrom) throws DBException, ForbiddenOperationException {
		OpenConnection conn;

		this.initializeConnectorRegistry();

		conn = this.getDefaultSrcConnInfo().openConnection(opendFrom);

		if (this.doNotResolveRelationship()) {
			DBUtilities.disableForegnKeyChecks(conn);
		}

		return conn;
	}

	OpenConnection openSourceConnectorConnection(ConnectorResource resource, BaseConfiguration openedFrom)
			throws DBException {

		DBConnectionInfo connectionInfo;
		OpenConnection connection;

		if (resource == null || resource.getEndpoint().getType() != ConnectorType.JDBC) {
			throw new ForbiddenOperationException("A JDBC source connection requires a resolved JDBC resource");
		}

		connectionInfo = resource.getEndpoint().unwrap(DBConnectionInfo.class);
		connection = connectionInfo.openConnection(openedFrom);

		if (this.doNotResolveRelationship()) {
			DBUtilities.disableForegnKeyChecks(connection);
		}

		return connection;
	}

	public OpenConnection openResolvedSourceConnectorConnection(ConnectorResource resource,
			BaseConfiguration openedFrom) throws DBException {
		return this.openSourceConnectorConnection(resource, openedFrom);
	}

	OpenConnection openDestinationConnectorConnection(ConnectorResource resource, BaseConfiguration openedFrom)
			throws DBException {

		DBConnectionInfo connectionInfo;
		OpenConnection connection;

		if (resource == null || resource.getEndpoint().getType() != ConnectorType.JDBC) {
			throw new ForbiddenOperationException("A JDBC destination connection requires a resolved JDBC resource");
		}
		connectionInfo = resource.getEndpoint().unwrap(DBConnectionInfo.class);
		connection = connectionInfo.openConnection(openedFrom);

		if (this.doNotResolveRelationship()) {
			DBUtilities.disableForegnKeyChecks(connection);
		}
		return connection;
	}

	public boolean doNotResolveRelationship() {
		return this.getRelationshipResolutionStrategy().skip();
	}

	/**
	 * Generates the configuration related to one record of the dynamic source. The
	 * configuration JSON is parsed again with every {@code @field} placeholder
	 * replaced by the value of the field of the record, so every property
	 * (connectors, items, operations, ...) can depend on the record.
	 *
	 * @param schemaInfoSrc a record of the dynamic source
	 * @return the generated configuration, already initialized
	 */
	public EtlConfiguration cloneDynamic(EtlDatabaseObject schemaInfoSrc) {

		ObjectMapper mapper;
		ObjectNode root;
		Class<?>[] types;
		EtlConfiguration clonedEtlConf;

		if (!this.isInitialized()) {
			throw new ForbiddenOperationException("The main EtlConfiguration is not initialized!");
		}

		if (!utilities.stringHasValue(this.getDynamicTemplateJson())) {
			throw new ForbiddenOperationException("The dynamic configuration has no template to generate from!");
		}

		types = new Class<?>[1];
		types[0] = ParentTableImpl.class;

		try {
			mapper = new ObjectMapperProvider(types).getContext(EtlConfiguration.class);
			root = (ObjectNode) mapper.readTree(this.getDynamicTemplateJson());
			root.remove("dynamicSrcConf");

			EtlConfiguration.replaceDynamicPlaceholders(root, schemaInfoSrc);

			clonedEtlConf = mapper.treeToValue(root, EtlConfiguration.class);
			clonedEtlConf.setConfigFilePath(this.getConfigFilePath());
			clonedEtlConf.setRelatedConfFile(this.getRelatedConfFile());
			clonedEtlConf.setModuleRootDirectory(this.getModuleRootDirectory());
			clonedEtlConf.init(null);
		} catch (IOException | DBException e) {
			throw new EtlExceptionImpl(e);
		}

		return clonedEtlConf;
	}

	public String generateFullRecursiveInfoTableName() {
		return this.generateStageTableName(this.getRecordWithDefaultParentInfoTableName());
	}

	@Override
	public void tryToReplacePlaceholders(EtlDatabaseObject schemaInfoSrc) {
	}

	public boolean reRunable() {
		return this.isReRunable();
	}

	/**
	 * Determines how an exception must be handled. The precedence is:
	 * <ol>
	 * <li>{@code forceExceptionBehavior}, when defined;</li>
	 * <li>the behavior carried by the exception, which comes from the configuration
	 * of the ETL element that raised it (for example missingRequiredObjectBehavior
	 * or nullValueBehavior);</li>
	 * <li>{@code defaultExceptionBehavior}.</li>
	 * </ol>
	 *
	 * @param exceptionBehavior the behavior carried by the exception, may be null
	 * @return the behavior to apply: LOG, IGNORE, MARK_RECORD_AS_FAILED or
	 *         ABORT_PROCESS
	 */
	public ActionOnEtlIssue resolveExceptionBehavior(ActionOnEtlIssue exceptionBehavior) {

		if (this.forceExceptionBehavior != null) {
			return this.forceExceptionBehavior;
		}

		if (exceptionBehavior != null && exceptionBehavior.isExceptionHandling()) {
			return exceptionBehavior;
		}

		return this.defaultExceptionBehavior != null ? this.defaultExceptionBehavior : ActionOnEtlIssue.ABORT_PROCESS;
	}

	public String generateDatabaseSchemaFullPath(DBConnectionInfo dbConnConf) {

		if (!dbConnConf.hasDatabaseSchemaPath()) {
			throw new EtlExceptionImpl("No databaseSchemaPath was defined for thos dbConnConf");
		}

		return this.getSqlScriptsDirectory() + FileUtilities.getPathSeparator() + dbConnConf.getDatabaseSchemaPath();
	}

	/**
	 * @return the name of a table of the stage area, preceded by its schema
	 */
	public String generateStageTableName(String tableName) {
		return SqlIdentifiers.qualify(this.getSyncStageSchema(), tableName);
	}

	private void createStageSchema(Connection conn) throws DBException {

		try {
			DatabaseDialects.of(conn).createSchema(this.getSyncStageSchema(), conn);

			if (!conn.getAutoCommit()) {
				conn.commit();
			}
		} catch (SQLException e) {
			throw e instanceof DBException ? (DBException) e : new DBException(e);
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

		sql += "CREATE TABLE " + this.generateStageTableName("table_operation_progress_info") + " (\n";
		sql += DBUtilities.generateTableAutoIncrementField("id", conn) + ",\n";
		sql += DBUtilities.generateTableVarcharField("operation_id", 250, "NOT NULL", conn) + ",\n";
		sql += DBUtilities.generateTableVarcharField("operation_name", 250, "NOT NULL", conn) + ",\n";
		sql += DBUtilities.generateTableVarcharField("table_name", 200, "NOT NULL", conn) + ",\n";
		sql += DBUtilities.generateTableVarcharField("record_origin_location_code", 100, "NOT NULL", conn) + ",\n";
		sql += DBUtilities.generateTableDateTimeField("started_at", "NOT NULL", conn) + ",\n";
		sql += DBUtilities.generateTableDateTimeField("last_refresh_at", "NOT NULL", conn) + ",\n";
		sql += DBUtilities.generateTableDecimalField("processing_time", 20, 0, "NOT NULL", conn) + ",\n";
		sql += DBUtilities.generateTableDecimalField("pause_time", 20, 0, "NOT NULL", conn) + ",\n";
		sql += DBUtilities.generateTableBigIntField("min_record_id", "NOT NULL", conn) + ",\n";
		sql += DBUtilities.generateTableBigIntField("max_record_id", "NOT NULL", conn) + ",\n";
		sql += DBUtilities.generateTableBigIntField("total_records", "NOT NULL", conn) + ",\n";
		sql += DBUtilities.generateTableBigIntField("total_processed_records", "NOT NULL", conn) + ",\n";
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

		String tableName = EtlConfiguration.SKIPPED_RECORD_TABLE_NAME;

		sql += "CREATE TABLE " + this.generateStageTableName(tableName) + "(\n";
		sql += DBUtilities.generateTableAutoIncrementField("id", conn) + endLineMarker;
		sql += DBUtilities.generateTableVarcharField("table_name", 100, notNullConstraint, conn) + endLineMarker;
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
		String checkCondition = "status IN ('PENDING', 'ERR')";
		String keyName;
		String indexName;
		String indexFields = "record_origin_location_code";
		String idxDefinition;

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
		keyName = "CHK_" + tableName + "_STATUS".toUpperCase();

		sql += DBUtilities.generateTableCheckConstraintDefinition(keyName, checkCondition, conn) + endLineMarker;

		sql += DBUtilities.generateTableUniqueKeyDefinition(tableName + "_unq_record_key".toLowerCase(),
				"src_rec_id, parent_table, parent_field", conn) + endLineMarker;

		sql += DBUtilities.generateTablePrimaryKeyDefinition("id", tableName + "_pk", conn);
		sql += ")";

		indexName = tableName + "location_idx";
		idxDefinition = DBUtilities.generateIndexDefinition(this.generateFullRecursiveInfoTableName(), indexName,
				indexFields, conn);

		BaseDAO.executeBatch(conn, sql, idxDefinition);
	}

	private void createDefaultGeneratedObjectKeyTable(Connection conn) throws DBException {

		String sql = "";
		String notNullConstraint = "NOT NULL";
		String endLineMarker = ",\n";

		String tableName = EtlConfiguration.DEFAULT_GENERATED_OBJECT_KEY_TABLE_NAME;

		sql += "CREATE TABLE " + this.generateStageTableName(tableName) + "(\n";
		sql += DBUtilities.generateTableAutoIncrementField("id", conn) + endLineMarker;
		sql += DBUtilities.generateTableVarcharField("table_name", 100, notNullConstraint, conn) + endLineMarker;
		sql += DBUtilities.generateTableVarcharField("column_name", 100, notNullConstraint, conn) + endLineMarker;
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

		String tableName = EtlConfiguration.ETL_RECORD_ERROR_TABLE_NAME;
		String idxDefinition;

		sql += "CREATE TABLE " + this.generateStageTableName(tableName) + "(\n";
		sql += DBUtilities.generateTableAutoIncrementField("id", conn) + endLineMarker;
		sql += DBUtilities.generateTableBigIntField("record_id", notNullConstraint, conn) + endLineMarker;
		sql += DBUtilities.generateTableVarcharField("table_name", 100, notNullConstraint, conn) + endLineMarker;
		sql += DBUtilities.generateTableVarcharField("origin_location_code", 50, notNullConstraint, conn)
				+ endLineMarker;
		sql += DBUtilities.generateTableVarcharField("exception", 200, notNullConstraint, conn) + endLineMarker;
		sql += DBUtilities.generateTableVarcharField("exception_description", 1000, notNullConstraint, conn)
				+ endLineMarker;
		sql += DBUtilities.generateTableDateTimeFieldWithDefaultValue("creation_date", conn) + endLineMarker;
		sql += DBUtilities.generateTablePrimaryKeyDefinition("id", tableName + "_pk", conn) + "\n";
		sql += ")";

		idxDefinition = DBUtilities.generateIndexDefinition(this.generateStageTableName(tableName),
				tableName + "_idx".toLowerCase(), "table_name, origin_location_code", conn) + ";";

		BaseDAO.executeBatch(conn, sql, idxDefinition);
	}

	private void createInconsistenceInfoTable(Connection conn) throws DBException {
		String notNullConstraint = "NOT NULL";
		String endLineMarker = ",\n";

		String sql = "";

		sql += "CREATE TABLE " + this.generateStageTableName("inconsistence_info") + " (\n";
		sql += DBUtilities.generateTableAutoIncrementField("id", conn) + endLineMarker;
		sql += DBUtilities.generateTableVarcharField("table_name", 100, notNullConstraint, conn) + endLineMarker;
		sql += DBUtilities.generateTableBigIntField("record_id", notNullConstraint, conn) + endLineMarker;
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
		File scriptDir;
		File fileToCheck;

		if (path == null || path.trim().isEmpty()) {
			return false;
		}
		scriptDir = this.getSqlScriptsDirectory();

		fileToCheck = new File(scriptDir.getAbsoluteFile() + File.separator + path);

		return fileToCheck.isFile();
	}

	public String readDumpScriptContent(String path) {
		File scriptDir = this.getSqlScriptsDirectory();

		File file = new File(scriptDir.getAbsoluteFile() + File.separator + path);

		try {
			return FileUtilities.realAllFileAsString(file);
		} catch (IOException e) {
			throw new EtlExceptionImpl(e);
		}
	}

	public JdbcTableDestinationConfiguration tryToFindDstWithInitialIncrementValue(TableConfiguration dstTable)
			throws DBException {

		for (EtlItemConfiguration conf : this.getRelatedEtlConf().getEtlItemConfiguration()) {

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
		return isTrue(this.doNotWarnOnNoDstObjectFound);
	}

	public Boolean verifyRecordAfterCreate() {
		return isTrue(this.verifyRecordAfterCreate);
	}

	public boolean autoGenerateDataModelForParents() {
		return this.getDataModel().autoGenerateDataModelForParents();
	}

	private static boolean isUnknownDatabase(Throwable error) {

		for (Throwable cause = error; cause != null; cause = cause.getCause()) {

			if (cause instanceof SQLException && new DBException((SQLException) cause).isUnknownDatabaseException()) {
				return true;
			}
		}

		return false;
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

	public static <T extends EtlDatabaseObject> EtlConfiguration loadFromJSON(String json, File srcFile)
			throws ForbiddenOperationException {

		try {
			Class<?>[] types = new Class<?>[1];
			EtlConfiguration etlConfiguration;

			types[0] = ParentTableImpl.class;

			etlConfiguration = new ObjectMapperProvider(types).getContext(EtlConfiguration.class).readValue(json,
					EtlConfiguration.class);

			etlConfiguration.setConfigFilePath(srcFile.getAbsolutePath());

			etlConfiguration.setRelatedConfFile(srcFile);

			if (!etlConfiguration.isDynamic()) {
				etlConfiguration.init(null);
			} else {
				etlConfiguration.setDynamicTemplateJson(json);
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

	/**
	 * Replaces, in every text value of the node, the {@code @field} placeholders
	 * whose field exists in the record. Placeholders of fields that the record does
	 * not have are left untouched.
	 */
	private static void replaceDynamicPlaceholders(JsonNode node, EtlDatabaseObject record) {

		Iterator<Map.Entry<String, JsonNode>> fields;
		Map.Entry<String, JsonNode> field;
		ArrayNode array;

		if (node instanceof ObjectNode) {
			fields = node.fields();

			while (fields.hasNext()) {
				field = fields.next();

				if (field.getValue().isTextual()) {
					field.setValue(new TextNode(
							EtlConfiguration.replaceDynamicPlaceholders(field.getValue().asText(), record)));
				} else {
					EtlConfiguration.replaceDynamicPlaceholders(field.getValue(), record);
				}
			}
		} else if (node instanceof ArrayNode) {
			array = (ArrayNode) node;

			for (int i = 0; i < array.size(); i++) {

				if (array.get(i).isTextual()) {
					array.set(i,
							new TextNode(EtlConfiguration.replaceDynamicPlaceholders(array.get(i).asText(), record)));
				} else {
					EtlConfiguration.replaceDynamicPlaceholders(array.get(i), record);
				}
			}
		}
	}

	static String replaceDynamicPlaceholders(String text, EtlDatabaseObject record) {

		Matcher matcher;
		StringBuffer result;
		Object value;

		matcher = Pattern.compile("@(\\w+)").matcher(text);
		result = new StringBuffer();

		while (matcher.find()) {
			value = EtlConfiguration.tryGetFieldValue(record, matcher.group(1));

			if (value != null && !value.toString().isEmpty()) {
				matcher.appendReplacement(result, Matcher.quoteReplacement(value.toString()));
			} else {
				matcher.appendReplacement(result, Matcher.quoteReplacement(matcher.group()));
			}
		}

		matcher.appendTail(result);

		return result.toString();
	}

	private static Object tryGetFieldValue(EtlDatabaseObject record, String fieldName) {

		try {
			return record.getFieldValue(fieldName);
		} catch (RuntimeException e) {
			return null;
		}
	}
}
