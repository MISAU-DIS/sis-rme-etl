package org.openmrs.module.epts.etl.conf;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import org.openmrs.module.epts.etl.conf.datasource.EtlQueryOrderingInfo;
import org.openmrs.module.epts.etl.conf.datasource.PreparedQuery;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.ParentTable;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.physical.FilePhysicalTableMetadataRepository;
import org.openmrs.module.epts.etl.conf.physical.PhysicalExportedForeignKeyMetadata;
import org.openmrs.module.epts.etl.conf.physical.PhysicalForeignKeyMetadata;
import org.openmrs.module.epts.etl.conf.physical.PhysicalTableConfiguration;
import org.openmrs.module.epts.etl.conf.physical.PhysicalTableIdentity;
import org.openmrs.module.epts.etl.conf.physical.PhysicalTableMetadata;
import org.openmrs.module.epts.etl.conf.physical.PhysicalTableMetadataFingerprint;
import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.conf.types.AutoIncrementHandlingType;
import org.openmrs.module.epts.etl.conf.types.ConflictResolutionType;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;
import org.openmrs.module.epts.etl.databasemodelgeneration.model.DatabaseModelManifest;
import org.openmrs.module.epts.etl.databasemodelgeneration.model.FileDatabaseModelManifestRepository;
import org.openmrs.module.epts.etl.exceptions.DatabaseResourceDoesNotExists;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.exceptions.PojoNotFoundException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.pojo.generic.DatabaseObjectLoaderHelper;
import org.openmrs.module.epts.etl.utilities.db.DBUtilities;
import org.openmrs.module.epts.etl.utilities.db.SQLUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;
import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseDialect;
import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseDialects;

import com.fasterxml.jackson.annotation.JsonIgnore;

public abstract class AbstractTableConfiguration extends AbstractEtlDataConfiguration
		implements Comparable<AbstractTableConfiguration>, TableConfiguration {

	private String tableName;

	private ConnectorResourceConfiguration resource;

	private transient ConnectorResource resolvedResource;

	private RecordSchemaConfiguration recordSchema;

	private List<String> ignorableFields;

	private String tableAlias;

	private List<ParentTable> parents;

	private List<? extends ParentTable> parentRefInfo;

	private List<ChildTable> childRefInfo;

	private Class<? extends EtlDatabaseObject> etlRecordClass;

	private EtlDataConfiguration parentConf;

	private PrimaryKey primaryKey;

	private String sharePkWith;

	private Boolean metadata;

	protected Boolean fullLoaded;

	private transient boolean fullLoadLogSuppressed;

	private transient boolean physicalMetadataLoadedFromStaticData;

	private transient SchemaMetadataLoadSource schemaMetadataLoadSource = SchemaMetadataLoadSource.NOT_LOADED;

	private Boolean removeForbidden;

	/**
	 * List the field to observe when sync by date (ex: date_created, date_update,
	 * etc)
	 */
	private List<String> observationDateFields;

	private List<UniqueKeyInfo> uniqueKeys;

	/**
	 * If present, the value from this field will be mapped as a primary key for all
	 * tables under this configuration that don't have a primary key but have a
	 * field with name matching this field.
	 */
	private String manualMapPrimaryKeyOnField;

	private List<Field> fields;

	@JsonIgnore
	private PhysicalTableConfiguration physicalTableConfiguration;

	private PreparedQuery defaultPreparedQuery;

	/**
	 * When merge existing records, the incoming dstRecord will win if the listed
	 * fields have the specified values. Note that, for the outer list the join
	 * condition will be "OR" and for the inner list the join condition will be
	 * "AND"
	 */
	private List<List<Field>> winningRecordFieldsInfo;

	private Boolean autoIncrementId;

	private Boolean disabled;

	private Boolean mustLoadChildrenInfo;

	private String extraConditionForExtract;

	private String insertSQLWithObjectId;

	private String insertSQLWithoutObjectId;

	private String updateSql;

	protected DatabaseObjectLoaderHelper loadHealper;

	private Boolean allRelatedTablesFullLoaded;

	private String schema;

	private Boolean usingManualDefinedAlias;

	private String insertSQLQuestionMarksWithObjectId;

	private String insertSQLQuestionMarksWithoutObjectId;

	private Boolean includePrimaryKeyOnInsert;

	private Boolean uniqueKeyInfoLoaded;

	private Boolean primaryKeyInfoLoaded;

	private Boolean fieldsLoaded;

	private Boolean tableNameInfoLoaded;

	private Boolean parentsLoaded;

	private ConflictResolutionType onConflict;

	private Boolean useMysqlInsertIgnore;

	private Boolean ignoreMissingParameters;

	private AutoIncrementHandlingType autoIncrementHandlingType;

	private Integer primaryKeyInitialIncrementValue;

	private EtlQueryOrderingInfo queryOrderingInfo;

	/**
	 * Defines the destination fields that should be updated when the conflict
	 * resolution strategy is {@link ConflictResolutionType#PATCH_EXISTING}.
	 *
	 * <p>
	 * When a conflict is detected and the destination record already exists, only
	 * the fields listed in this property will be updated. All other fields remain
	 * unchanged in the existing destination record.
	 * </p>
	 *
	 * <p>
	 * This property is ignored when the conflict resolution strategy is not
	 * {@code PATCH_EXISTING}.
	 * </p>
	 */
	private List<String> patchFields;

	private List<String> excludedFieldsFromObjectDesc;

	private ActionOnEtlIssue inconsistencyBehavior;

	public AbstractTableConfiguration() {
		this.loadHealper = new DatabaseObjectLoaderHelper(this);
	}

	public AbstractTableConfiguration(String tableName) {
		this();

		this.tableName = tableName;
	}

	public String getTableName() {
		return this.tableName;
	}

	public void setTableName(String tableName) {
		this.tableName = tableName;
	}

	public ConnectorResourceConfiguration getResource() {
		return this.resource;
	}

	public void setResource(ConnectorResourceConfiguration resource) {
		this.resource = resource;
	}

	@JsonIgnore
	public ConnectorResource getResolvedResource() {
		return this.resolvedResource;
	}

	@JsonIgnore
	public void setResolvedResource(ConnectorResource resolvedResource) {
		this.resolvedResource = resolvedResource;
	}

	public RecordSchemaConfiguration getRecordSchema() {
		return this.recordSchema;
	}

	public void setRecordSchema(RecordSchemaConfiguration recordSchema) {
		this.recordSchema = recordSchema;
	}

	@Override
	public List<String> getIgnorableFields() {
		return this.ignorableFields;
	}

	@Override
	public void setIgnorableFields(List<String> ignorableFields) {
		this.ignorableFields = ignorableFields;
	}

	public String getTableAlias() {
		return this.tableAlias;
	}

	public void setTableAlias(String tableAlias) {

		if (this.hasAlias() && !this.hasDynamicAlias() && !tableAlias.equals(this.getTableAlias())) {
			throw new ForbiddenOperationException("This table has already an alias and change is forbidden!");
		}

		this.tableAlias = tableAlias;
	}

	public List<ParentTable> getParents() {
		return this.parents;
	}

	public void setParents(List<ParentTable> parents) {
		this.parents = parents;
	}

	@SuppressWarnings("unchecked")
	@Override
	public List<ParentTable> getParentRefInfo() {
		return (List<ParentTable>) this.parentRefInfo;
	}

	public void setParentRefInfo(List<? extends ParentTable> parentRefInfo) {
		this.parentRefInfo = parentRefInfo;
	}

	@Override
	public List<ChildTable> getChildRefInfo() {

		if (!this.mustLoadChildrenInfo) {
			throw new ForbiddenOperationException(
					"The table configuration is set to not load Children. Please change configuration if you what to access Children ifo.");
		}

		return this.childRefInfo;
	}

	public void setChildRefInfo(List<ChildTable> childRefInfo) {
		this.childRefInfo = childRefInfo;
	}

	public Class<? extends EtlDatabaseObject> getEtlRecordClass() {
		return this.etlRecordClass;
	}

	public void setEtlRecordClass(Class<? extends EtlDatabaseObject> syncRecordClass) {
		this.etlRecordClass = syncRecordClass;
	}

	@Override
	public EtlDataConfiguration getParentConf() {
		return this.parentConf;
	}

	public void setParentConf(EtlDataConfiguration parentConf) {
		this.parentConf = (EtlDataConfiguration) parentConf;
	}

	@Override
	public PrimaryKey getPrimaryKey() {

		OpenConnection conn = null;

		if (this.isPrimaryKeyInfoLoaded()) {
			return this.primaryKey;
		}

		try {
			conn = this.openConnection(this);

			this.tryToManualLoadConfiguredPk(conn);

			this.loadPrimaryKeyInfo(conn);

			return this.primaryKey;
		} catch (DBException e) {
			throw new RuntimeException(e);
		} finally {
			this.finalizeConnection(conn, this);
		}
	}

	public void setPrimaryKey(PrimaryKey primaryKey) {
		this.primaryKey = primaryKey;

		if (this.hasPK()) {
			this.getPrimaryKey().setTabConf(this);
		}
	}

	public String getSharePkWith() {
		return this.sharePkWith;
	}

	public void setSharePkWith(String sharePkWith) {
		this.sharePkWith = sharePkWith;
	}

	@Override
	public Boolean isMetadata() {
		return isTrue(this.metadata);
	}

	public void setMetadata(Boolean metadata) {
		this.metadata = metadata;
	}

	@JsonIgnore
	public Boolean isFullLoaded() {
		return isTrue(this.fullLoaded);
	}

	public void setFullLoaded(Boolean fullLoaded) {
		this.fullLoaded = fullLoaded;
	}

	@Override
	@JsonIgnore
	public boolean isFullLoadLogSuppressed() {
		return this.fullLoadLogSuppressed;
	}

	@Override
	@JsonIgnore
	public SchemaMetadataLoadSource getSchemaMetadataLoadSource() {
		return this.schemaMetadataLoadSource;
	}

	public Boolean isRemoveForbidden() {
		return this.removeForbidden;
	}

	public void setRemoveForbidden(Boolean removeForbidden) {
		this.removeForbidden = removeForbidden;
	}

	public List<String> getObservationDateFields() {
		return this.observationDateFields;
	}

	public void setObservationDateFields(List<String> observationDateFields) {
		this.observationDateFields = observationDateFields;
	}

	public List<UniqueKeyInfo> getUniqueKeys() {
		return this.uniqueKeys;
	}

	public void setUniqueKeys(List<UniqueKeyInfo> uniqueKeys) {
		this.uniqueKeys = uniqueKeys;
	}

	public String getManualMapPrimaryKeyOnField() {
		return this.manualMapPrimaryKeyOnField;
	}

	public void setManualMapPrimaryKeyOnField(String manualMapPrimaryKeyOnField) {
		this.manualMapPrimaryKeyOnField = manualMapPrimaryKeyOnField;
	}

	public List<Field> getFields() {
		return this.fields;
	}

	public void setFields(List<Field> fields) {
		this.fields = fields;
	}

	@JsonIgnore
	public PhysicalTableConfiguration getPhysicalTableConfiguration() {
		return this.physicalTableConfiguration;
	}

	public PreparedQuery getDefaultPreparedQuery() {
		return this.defaultPreparedQuery;
	}

	public void setDefaultPreparedQuery(PreparedQuery defaultPreparedQuery) {
		this.defaultPreparedQuery = defaultPreparedQuery;
	}

	public List<List<Field>> getWinningRecordFieldsInfo() {
		return this.winningRecordFieldsInfo;
	}

	public void setWinningRecordFieldsInfo(List<List<Field>> winningRecordFieldsInfo) {
		this.winningRecordFieldsInfo = winningRecordFieldsInfo;
	}

	public Boolean isAutoIncrementId() {
		return isTrue(this.autoIncrementId);
	}

	public void setAutoIncrementId(Boolean autoIncrementId) {
		this.autoIncrementId = autoIncrementId;
	}

	public Boolean isDisabled() {
		return isTrue(this.disabled);
	}

	public void setDisabled(Boolean disabled) {
		this.disabled = disabled;
	}

	public Boolean isMustLoadChildrenInfo() {
		return isTrue(this.mustLoadChildrenInfo);
	}

	public void setMustLoadChildrenInfo(Boolean mustLoadChildrenInfo) {
		this.mustLoadChildrenInfo = mustLoadChildrenInfo;
	}

	@Override
	public String getExtraConditionForExtract() {
		return this.extraConditionForExtract;
	}

	@Override
	public void setExtraConditionForExtract(String extraConditionForExtract) {
		this.extraConditionForExtract = extraConditionForExtract;
	}

	public String getInsertSQLWithObjectId() {
		return this.insertSQLWithObjectId;
	}

	public void setInsertSQLWithObjectId(String insertSQLWithObjectId) {
		this.insertSQLWithObjectId = insertSQLWithObjectId;
	}

	public String getInsertSQLWithoutObjectId() {
		return this.insertSQLWithoutObjectId;
	}

	public void setInsertSQLWithoutObjectId(String insertSQLWithoutObjectId) {
		this.insertSQLWithoutObjectId = insertSQLWithoutObjectId;
	}

	public String getUpdateSql() {
		return this.updateSql;
	}

	@Override
	public void setUpdateSql(String updateSQL) {
		this.updateSql = updateSQL;
	}

	@Override
	public DatabaseObjectLoaderHelper getLoadHealper() {
		return this.loadHealper;
	}

	public Boolean isAllRelatedTablesFullLoaded() {
		return isTrue(this.allRelatedTablesFullLoaded);
	}

	public void setAllRelatedTablesFullLoaded(Boolean allRelatedTablesFullLoaded) {
		this.allRelatedTablesFullLoaded = allRelatedTablesFullLoaded;
	}

	@Override
	public String getSchema() {
		return this.schema;
	}

	@Override
	public void setSchema(String schema) {
		this.schema = schema;
	}

	@Override
	public Boolean isUsingManualDefinedAlias() {
		return isTrue(this.usingManualDefinedAlias);
	}

	public void setUsingManualDefinedAlias(Boolean usingManualDefinedAlias) {
		this.usingManualDefinedAlias = usingManualDefinedAlias;
	}

	@Override
	public String getInsertSQLQuestionMarksWithObjectId() {
		return this.insertSQLQuestionMarksWithObjectId;
	}

	@Override
	public void setInsertSQLQuestionMarksWithObjectId(String insertSQLQuestionMarksWithObjectId) {
		this.insertSQLQuestionMarksWithObjectId = insertSQLQuestionMarksWithObjectId;
	}

	@Override
	public String getInsertSQLQuestionMarksWithoutObjectId() {
		return this.insertSQLQuestionMarksWithoutObjectId;
	}

	@Override
	public void setInsertSQLQuestionMarksWithoutObjectId(String insertSQLQuestionMarksWithoutObjectId) {
		this.insertSQLQuestionMarksWithoutObjectId = insertSQLQuestionMarksWithoutObjectId;
	}

	public Boolean isIncludePrimaryKeyOnInsert() {
		return isTrue(this.includePrimaryKeyOnInsert);
	}

	@Override
	public void setIncludePrimaryKeyOnInsert(Boolean includePrimaryKeyOnInsert) {
		this.includePrimaryKeyOnInsert = includePrimaryKeyOnInsert;
	}

	@Override
	public Boolean isUniqueKeyInfoLoaded() {
		return isTrue(this.uniqueKeyInfoLoaded);
	}

	@Override
	public void setUniqueKeyInfoLoaded(Boolean uniqueKeyInfoLoaded) {
		this.uniqueKeyInfoLoaded = uniqueKeyInfoLoaded;
	}

	@Override
	public Boolean isPrimaryKeyInfoLoaded() {
		return isTrue(this.primaryKeyInfoLoaded);
	}

	@Override
	public void setPrimaryKeyInfoLoaded(Boolean primaryKeyInfoLoaded) {
		this.primaryKeyInfoLoaded = primaryKeyInfoLoaded;
	}

	@Override
	public Boolean isFieldsLoaded() {
		return isTrue(this.fieldsLoaded);
	}

	@Override
	public void setFieldsLoaded(Boolean fieldsLoaded) {
		this.fieldsLoaded = fieldsLoaded;
	}

	@Override
	public Boolean isTableNameInfoLoaded() {
		return isTrue(this.tableNameInfoLoaded);
	}

	@Override
	public void setTableNameInfoLoaded(Boolean tableNameInfoLoaded) {
		this.tableNameInfoLoaded = tableNameInfoLoaded;
	}

	@Override
	public Boolean isParentsLoaded() {
		return isTrue(this.parentsLoaded);
	}

	@Override
	public void setParentsLoaded(Boolean parentsLoaded) {
		this.parentsLoaded = parentsLoaded;
	}

	public ConflictResolutionType getOnConflict() {
		return this.onConflict;
	}

	public void setOnConflict(ConflictResolutionType onConflict) {
		this.onConflict = onConflict;
	}

	public Boolean isUseMysqlInsertIgnore() {
		return isTrue(this.useMysqlInsertIgnore);
	}

	public void setUseMysqlInsertIgnore(Boolean useMysqlInsertIgnore) {
		this.useMysqlInsertIgnore = useMysqlInsertIgnore;
	}

	public Boolean isIgnoreMissingParameters() {
		return isTrue(this.ignoreMissingParameters);
	}

	public void setIgnoreMissingParameters(Boolean ignoreMissingParameters) {
		this.ignoreMissingParameters = ignoreMissingParameters;
	}

	@Override
	public AutoIncrementHandlingType getAutoIncrementHandlingType() {
		return this.autoIncrementHandlingType;
	}

	@Override
	public void setAutoIncrementHandlingType(AutoIncrementHandlingType autoIncrementHandlingType) {
		this.autoIncrementHandlingType = autoIncrementHandlingType;
	}

	@Override
	public Integer getPrimaryKeyInitialIncrementValue() {
		return this.primaryKeyInitialIncrementValue;
	}

	@Override
	public void setPrimaryKeyInitialIncrementValue(Integer primaryKeyInitialIncrementValue) {
		this.primaryKeyInitialIncrementValue = primaryKeyInitialIncrementValue;
	}

	@Override
	public EtlQueryOrderingInfo getQueryOrderingInfo() {
		return this.queryOrderingInfo;
	}

	@Override
	public void setQueryOrderingInfo(EtlQueryOrderingInfo orderingInfo) {
		this.queryOrderingInfo = orderingInfo;
	}

	public List<String> getPatchFields() {
		return this.patchFields;
	}

	public void setPatchFields(List<String> patchFields) {
		this.patchFields = patchFields;
	}

	@Override
	public List<String> getExcludedFieldsFromObjectDesc() {
		return this.excludedFieldsFromObjectDesc;
	}

	public void setExcludedFieldsFromObjectDesc(List<String> excludedFieldsFromObjectDesc) {
		this.excludedFieldsFromObjectDesc = excludedFieldsFromObjectDesc;
	}

	public ActionOnEtlIssue getInconsistencyBehavior() {
		return this.inconsistencyBehavior;
	}

	public void setInconsistencyBehavior(ActionOnEtlIssue inconsistencyBehavior) {
		this.inconsistencyBehavior = inconsistencyBehavior;
	}

	@Override
	public String getAlias() {
		return this.getTableAlias();
	}

	@JsonIgnore
	public boolean usesNonJdbcResource() {
		return this.resolvedResource != null && this.resolvedResource.getEndpoint().getType() != ConnectorType.JDBC;
	}

	protected void loadConfiguredRecordSchema() throws DBException {

		if (this.recordSchema == null) {
			throw new EtlConfException(
					"recordSchema is required for non-JDBC resource " + this.getResourceDescription());
		}

		this.tryToGenerateTableAlias(this.getRelatedEtlConf());
		this.setFields(this.recordSchema.resolveFields(this.getResourceDescription()));
		this.setFieldsLoaded(true);
		this.setTableNameInfoLoaded(true);
		this.setPrimaryKeyInfoLoaded(true);
		this.setUniqueKeyInfoLoaded(true);
		this.setParentsLoaded(true);
		this.setEtlRecordClass(org.openmrs.module.epts.etl.model.pojo.generic.GenericDatabaseObject.class);
		this.setAutoIncrementId(false);
		this.setIncludePrimaryKeyOnInsert(true);
		this.schemaMetadataLoadSource = SchemaMetadataLoadSource.CONFIGURED_RECORD_SCHEMA;
	}

	private String getResourceDescription() {

		if (this.resolvedResource == null) {
			return String.valueOf(this);
		}
		return this.resolvedResource.getEndpoint().getType() + " resource '" + this.resolvedResource.getName() + "'";
	}

	@Override
	public void clone(TableConfiguration toCloneFrom, EtlDataConfiguration parent, EtlDatabaseObject schemaInfoSrc,
			Connection conn) throws DBException {
		TableConfiguration.super.clone(toCloneFrom, parent, schemaInfoSrc, conn);

		if (toCloneFrom instanceof AbstractTableConfiguration) {
			AbstractTableConfiguration source = (AbstractTableConfiguration) toCloneFrom;
			ConnectorResourceConfiguration sourceResource = source.getResource();

			this.setResource(sourceResource == null ? null : sourceResource.copy());
			this.setRecordSchema(source.getRecordSchema() == null ? null : source.getRecordSchema().copy());
		}
	}

	@Override
	public ActionOnEtlIssue inconsistencyBehavior() {
		return this.inconsistencyBehavior;
	}

	public List<String> requirePatchFields() {

		List<String> patchFields = this.getPatchFields();

		if (!utilities.listHasElement(patchFields)) {
			throw new EtlConfException("No patch field was defined!");
		}

		return patchFields;
	}

	@Override
	public void tryToLoadSchemaInfo(EtlDatabaseObject schemaInfoSrc, Connection conn)
			throws DBException, ForbiddenOperationException, DatabaseResourceDoesNotExists {

		DatabaseDialect dialect;
		Boolean exists;

		TableConfiguration.super.tryToLoadSchemaInfo(schemaInfoSrc, conn);

		if (this.isTableNameInfoLoaded()) {
			return;
		}

		if (this.usesPrecompiledSchemaMetadata()) {

			if (this.getSchema() == null) {
				this.setSchema(this.getRelatedConnInfo().determineSchema());
			}
			this.setTableNameInfoLoaded(true);
			return;
		}

		if (this.getSchema() == null) {
			this.setSchema(DBUtilities.determineSchemaName(conn));
		}

		// The names of some engines are not case sensitive. Only one form is used, as
		// they identify the table on the configuration
		dialect = DatabaseDialects.of(conn);

		this.setSchema(dialect.toEtlName(this.getSchema()));
		this.setTableName(dialect.toEtlName(this.getTableName()));

		exists = DBUtilities.isTableExists(this.getSchema(), this.getTableName(), conn);

		if (!exists) {
			throw new DatabaseResourceDoesNotExists(this.generateFullTableName(conn));
		}

		this.setTableNameInfoLoaded(true);
	}

	@Override
	public void fullLoad(Connection conn) throws DBException {

		boolean alreadyLoaded;

		if (this.usesNonJdbcResource()) {

			if (this.isFullLoaded()) {
				return;
			}

			synchronized (this) {

				if (this.isFullLoaded()) {
					return;
				}
				this.loadConfiguredRecordSchema();
				this.loadOwnElements(null, conn);
				this.setEtlRecordClass(org.openmrs.module.epts.etl.model.pojo.generic.GenericDatabaseObject.class);
				this.setFullLoaded(true);
			}
			return;
		}

		alreadyLoaded = this.isFullLoaded();

		if (!alreadyLoaded) {
			this.schemaMetadataLoadSource = SchemaMetadataLoadSource.NOT_LOADED;
		}

		try {
			this.tryToLoadDumpScriptContentToFieldAndValidate("extraConditionForExtract",
					this.retrieveAllAvailableTemplateParameters(), conn);

			this.tryToLoadSchemaInfo(null, conn);

			this.attachPhysicalTableConfiguration(conn);

			this.fullLoadLogSuppressed = this.physicalMetadataLoadedFromStaticData;

			TableConfiguration.super.fullLoad(conn);

			if (this.isFullLoaded()) {
				this.schemaMetadataLoadSource = this.physicalMetadataLoadedFromStaticData
						? SchemaMetadataLoadSource.STATIC_DATA
						: SchemaMetadataLoadSource.JDBC;
			}
		} finally {
			this.fullLoadLogSuppressed = false;
		}

		if (this.physicalMetadataLoadedFromStaticData && !alreadyLoaded && this.isFullLoaded()) {
			this.getRelatedEtlConf().debug("Full load done using existing static data for table {}", this);
		}
	}

	@Override
	public void init(EtlDataConfiguration relatedParent, EtlDatabaseObject etlSchemaObject, Connection srcConn,
			Connection dstConn) throws DBException {

		TableConfiguration.super.init(relatedParent, etlSchemaObject, srcConn, dstConn);

		if (this.hasParents()) {

			for (ParentTable p : this.getParents()) {
				p.setEtlSide(this.requireEtlSide());
				p.setResolvedResource(this.getResolvedResource());
				p.setParentConf(this.getParentConf());
			}
		}

	}

	private void attachPhysicalTableConfiguration(Connection conn) throws DBException {

		if (this.physicalTableConfiguration != null) {
			return;
		}

		try {
			PhysicalTableMetadata metadata = this.resolvePhysicalTableMetadata(conn);
			PhysicalTableIdentity identity = new PhysicalTableIdentity(this.getRelatedConnInfo().getConnectionURI(),
					this.getRelatedConnInfo().getDataBaseUserName(), "", this.getSchema(), this.getTableName());

			this.physicalTableConfiguration = this.getRelatedEtlConf().getPhysicalTableConfigurationRegistry()
					.getOrCreate(identity);

			if (metadata != null) {
				// A static snapshot is already complete. A JDBC-backed configuration is
				// deliberately populated by the normal TableConfiguration.fullLoad steps.
				this.physicalTableConfiguration.initialize(metadata);
			}
		} catch (java.io.IOException e) {
			throw new DBException(new SQLException(e));
		} catch (SQLException e) {
			throw new DBException(e);
		}
	}

	private PhysicalTableMetadata resolvePhysicalTableMetadata(Connection conn)
			throws java.io.IOException, SQLException {

		SchemaMetadataMode mode;

		if (this.getRelatedEtlConf().isDatabaseModelRegenerationMode()) {
			this.physicalMetadataLoadedFromStaticData = false;
			return null;
		}

		mode = this.getRelatedEtlConf().getSchemaMetadataMode();

		if (mode != null && mode.usesFilesFirst()) {
			FilePhysicalTableMetadataRepository files = new FilePhysicalTableMetadataRepository(
					this.getRelatedEtlConf().getSchemaMetadataDirectory());
			String dataModelId = this.resolveDataModelId();
			java.util.Optional<PhysicalTableMetadata> stored = utilities.stringHasValue(dataModelId)
					? files.find(dataModelId, this.getTableName())
					: files.find(this.resolvePojoPackage(), this.getSchema(), this.getTableName());

			if (stored.isPresent()) {

				try {
					this.validateManifestAssociation(stored.get());
					this.physicalMetadataLoadedFromStaticData = true;
					return stored.get();
				} catch (java.io.IOException exception) {
					this.physicalMetadataLoadedFromStaticData = false;

					if (!mode.allowsJdbcFallback()) {
						throw exception;
					}
					this.logWarn("Ignoring incompatible precompiled metadata for {}.{}: {}", this.getSchema(),
							this.getTableName(), exception.getMessage());
				}
			}

			if (!mode.allowsJdbcFallback()) {
				String modelDescription = utilities.stringHasValue(dataModelId) ? "data model " + dataModelId
						: "schema " + this.getSchema();

				throw new java.io.IOException("Precompiled schema metadata not found for " + modelDescription + "."
						+ this.getTableName() + " under " + this.getRelatedEtlConf().getSchemaMetadataDirectory()
						+ ". Run DATABASE_MODEL_GENERATION to create it.");
			}
		}

		this.physicalMetadataLoadedFromStaticData = false;
		return null;
	}

	private void validateManifestAssociation(PhysicalTableMetadata metadata) throws java.io.IOException {
		java.io.File metadataDirectory = this.getRelatedEtlConf().getSchemaMetadataDirectory();
		java.io.File manifestFile = new java.io.File(metadataDirectory, "manifest.json").getAbsoluteFile();
		DatabaseModelManifest manifest = new FileDatabaseModelManifestRepository(metadataDirectory).read();
		String expectedKey = metadata.getKey().toString();
		String expectedClass = this.generateFullClassName(this.requireEtlSide());
		String expectedFingerprint = PhysicalTableMetadataFingerprint.sha256(metadata);
		DatabaseModelManifest.Entry matchingClass = null;
		List<String> classesForKey = new ArrayList<>();

		for (DatabaseModelManifest.Entry entry : manifest.getEntries()) {

			if (!expectedKey.equals(entry.getMetadataKey())) {
				continue;
			}

			classesForKey.add(entry.getGeneratedClassName());

			if (expectedClass.equals(entry.getGeneratedClassName())) {
				matchingClass = entry;

				if (expectedFingerprint.equals(entry.getMetadataFingerprint())) {
					return;
				}
			}
		}

		if (classesForKey.isEmpty()) {
			throw new java.io.IOException(
					"Manifest metadata key not found: expectedKey=" + expectedKey + ", manifest=" + manifestFile);
		}

		if (matchingClass == null) {
			throw new java.io.IOException(
					"Manifest generated class mismatch: metadataKey=" + expectedKey + ", expectedClass=" + expectedClass
							+ ", foundClasses=" + classesForKey + ", manifest=" + manifestFile);
		}

		throw new java.io.IOException("Manifest metadata fingerprint mismatch: metadataKey=" + expectedKey
				+ ", generatedClass=" + expectedClass + ", expectedFingerprint=" + expectedFingerprint
				+ ", foundFingerprint=" + matchingClass.getMetadataFingerprint() + ", manifest=" + manifestFile);
	}

	private boolean usesPrecompiledSchemaMetadata() {
		return this.getRelatedEtlConf() != null && this.getRelatedEtlConf().usesPrecompiledSchemaMetadata();
	}

	private boolean usesResolvedStaticSchemaMetadata() {
		return this.physicalMetadataLoadedFromStaticData;
	}

	@Override
	public void loadFields(Connection conn) throws DBException {

		if (this.physicalTableConfiguration == null) {
			this.tryToLoadSchemaInfo(null, conn);
			this.attachPhysicalTableConfiguration(conn);
		}

		synchronized (this.physicalTableConfiguration) {

			List<Field> physicalFields;

			if (this.physicalTableConfiguration.hasFields()) {
				this.fields = this.filterIgnorableFields(this.physicalTableConfiguration.copyFields());
				this.setFieldsLoaded(true);
				return;
			}

			this.logDebug("Loading physical fields for table " + this.getFullTableDescription());
			physicalFields = DBUtilities.getTableFields(this.getTableName(), this.getSchema(), conn);
			this.physicalTableConfiguration.initializeFields(physicalFields);
			this.fields = this.filterIgnorableFields(this.physicalTableConfiguration.copyFields());
			this.setFieldsLoaded(true);
		}
	}

	private List<Field> filterIgnorableFields(List<Field> physicalFields) {
		List<Field> contextualFields = new ArrayList<>();

		for (Field field : physicalFields) {

			if (!this.isIgnorableField(field)) {
				contextualFields.add(field);
			}
		}
		return contextualFields;
	}

	@Override
	public void loadPrimaryKeyInfo(Connection conn) throws DBException {

		if (this.isPrimaryKeyInfoLoaded()) {
			return;
		}

		// Explicit/manual PK configuration is contextual and must not populate the
		// physical cache for other usages of the same table.
		if (this.primaryKey != null || this.hasManualMapPrimaryKeyOnField()) {
			TableConfiguration.super.loadPrimaryKeyInfo(conn);
			return;
		}

		if (this.physicalTableConfiguration == null) {
			this.tryToLoadSchemaInfo(null, conn);
			this.attachPhysicalTableConfiguration(conn);
		}

		synchronized (this.physicalTableConfiguration) {

			if (this.physicalTableConfiguration.isPrimaryKeyLoaded()) {
				this.primaryKey = this.physicalTableConfiguration.copyPrimaryKey(this);
				this.setPrimaryKeyInfoLoaded(true);
				return;
			}

			TableConfiguration.super.loadPrimaryKeyInfo(conn);
			this.physicalTableConfiguration.initializePrimaryKey(this.primaryKey);
		}
	}

	@Override
	public void loadUniqueKeys(Connection conn) {

		if (this.isUniqueKeyInfoLoaded()) {
			return;
		}

		if (this.usesResolvedStaticSchemaMetadata()) {
			this.uniqueKeys = this.physicalTableConfiguration.copyUniqueKeys(this);

			if (this.uniqueKeys != null && utilities.listHasElement(this.ignorableFields)) {
				this.uniqueKeys.removeIf(key -> key.getFields().stream().anyMatch(this::isIgnorableField));
			}
			this.setUniqueKeyInfoLoaded(true);
			return;
		}

		// Unique-key discovery currently observes contextual field exclusions and
		// shared-PK relationships. Keep those cases local until physical FK DTOs exist.
		if (this.uniqueKeys != null || this.useSharedPKKey()) {
			TableConfiguration.super.loadUniqueKeys(conn);
			return;
		}

		if (this.physicalTableConfiguration == null) {

			try {
				this.tryToLoadSchemaInfo(null, conn);
				this.attachPhysicalTableConfiguration(conn);
			} catch (DBException e) {
				throw new RuntimeException(e);
			}
		}

		synchronized (this.physicalTableConfiguration) {

			if (this.physicalTableConfiguration.areUniqueKeysLoaded()) {
				this.uniqueKeys = this.physicalTableConfiguration.copyUniqueKeys(this);
				this.setUniqueKeyInfoLoaded(true);
				return;
			}

			TableConfiguration.super.loadUniqueKeys(conn);
			this.physicalTableConfiguration.initializeUniqueKeys(this.uniqueKeys);
		}
	}

	@Override
	public void loadParents(Connection conn) throws DBException {

		List<ParentTable> resolved;

		if (!this.usesResolvedStaticSchemaMetadata()) {
			TableConfiguration.super.loadParents(conn);

			this.physicalTableConfiguration.initializeImportedForeignKeys(this.toPhysicalImportedForeignKeys());

			return;
		}

		if (this.isParentsLoaded()) {
			return;
		}

		resolved = new ArrayList<>();

		for (PhysicalForeignKeyMetadata foreignKey : this.physicalTableConfiguration.getImportedForeignKeys()) {

			ParentTableImpl parent = ParentTableImpl.init(foreignKey.getReferencedTable(), foreignKey.getName(), this);
			List<RefMapping> mappings;

			parent.setEtlSide(this.requireEtlSide());
			parent.setResolvedResource(this.getResolvedResource());
			parent.setSchema(
					this.resolveReferencedSchema(foreignKey.getReferencedSchema(), foreignKey.getReferencedCatalog()));
			parent.setParentConf(this.getParentConf());
			mappings = new ArrayList<>();

			for (PhysicalForeignKeyMetadata.PhysicalForeignKeyMapping physicalMapping : foreignKey.getMappings()) {
				RefMapping mapping;
				Field childField;

				if (utilities.containsAll(this.getIgnorableFields(), physicalMapping.getChildColumn())) {
					continue;
				}
				mapping = RefMapping.fastCreate(physicalMapping.getChildColumn(), physicalMapping.getParentColumn());
				childField = this.getField(physicalMapping.getChildColumn());

				if (childField != null) {
					mapping.getChildField().setDataType(childField.getDataType());
					mapping.getParentField().setDataType(childField.getDataType());
					mapping.setIgnorable(childField.isAllowNull());
				}
				mapping.setParentTabConf(parent);
				mappings.add(mapping);
			}
			parent.setRefMapping(mappings);

			if (!mappings.isEmpty()) {
				this.applyConfiguredParentContext(parent);
				resolved.add(parent);
				this.markSharedPrimaryKey(parent);
			}
		}

		this.addManualOnlyParents(resolved);
		this.setParentRefInfo(resolved);
		this.setParentsLoaded(true);
	}

	@Override
	public void loadChildren(Connection conn) throws SQLException {

		List<ChildTable> children;

		if (!this.usesResolvedStaticSchemaMetadata()) {
			TableConfiguration.super.loadChildren(conn);

			if (this.isMustLoadChildrenInfo()) {
				this.physicalTableConfiguration.initializeExportedForeignKeys(this.toPhysicalExportedForeignKeys());
			}
			return;
		}

		if (!this.isMustLoadChildrenInfo()) {
			return;
		}
		children = new ArrayList<>();

		for (PhysicalExportedForeignKeyMetadata foreignKey : this.physicalTableConfiguration.getExportedForeignKeys()) {
			ChildTable child = ChildTable.init(foreignKey.getChildTable(), foreignKey.getName(), this);
			List<RefMapping> mappings;

			child.setEtlSide(this.requireEtlSide());
			child.setResolvedResource(this.getResolvedResource());
			child.setSchema(this.resolveReferencedSchema(foreignKey.getChildSchema(), foreignKey.getChildCatalog()));
			child.setParentConf(this.getParentConf());
			mappings = new ArrayList<>();

			for (PhysicalForeignKeyMetadata.PhysicalForeignKeyMapping physicalMapping : foreignKey.getMappings()) {
				RefMapping mapping = RefMapping.fastCreate(physicalMapping.getChildColumn(),
						physicalMapping.getParentColumn());
				Field parentField = this.getField(physicalMapping.getParentColumn());

				if (parentField != null) {
					mapping.getChildField().setDataType(parentField.getDataType());
					mapping.getParentField().setDataType(parentField.getDataType());
				}
				mapping.setChildTabConf(child);
				mappings.add(mapping);
			}
			child.setRefMapping(mappings);
			children.add(child);
		}
		this.setChildRefInfo(children);
	}

	private List<PhysicalForeignKeyMetadata> toPhysicalImportedForeignKeys() {
		List<PhysicalForeignKeyMetadata> foreignKeys = new ArrayList<>();

		if (!this.hasParentRefInfo()) {
			return foreignKeys;
		}

		for (ParentTable parent : this.getParentRefInfo()) {
			List<PhysicalForeignKeyMetadata.PhysicalForeignKeyMapping> mappings;
			String portableSchema;

			if (Boolean.TRUE.equals(parent.isManualyConfigured()) || !parent.hasMapping()) {
				continue;
			}
			mappings = new ArrayList<>();

			for (RefMapping mapping : parent.getRefMapping()) {
				mappings.add(new PhysicalForeignKeyMetadata.PhysicalForeignKeyMapping(mapping.getChildFieldName(),
						mapping.getParentFieldName()));
			}
			portableSchema = this.toPortableReferencedSchema(parent.getSchema());
			foreignKeys.add(new PhysicalForeignKeyMetadata(parent.getRefCode(), portableSchema, portableSchema,
					parent.getTableName(), mappings));
		}
		return foreignKeys;
	}

	private List<PhysicalExportedForeignKeyMetadata> toPhysicalExportedForeignKeys() {
		List<PhysicalExportedForeignKeyMetadata> foreignKeys = new ArrayList<>();

		if (!this.hasChildRefInfo()) {
			return foreignKeys;
		}

		for (ChildTable child : this.getChildRefInfo()) {
			List<PhysicalForeignKeyMetadata.PhysicalForeignKeyMapping> mappings;
			String portableSchema;

			if (Boolean.TRUE.equals(child.isManualyConfigured()) || !child.hasMapping()) {
				continue;
			}
			mappings = new ArrayList<>();

			for (RefMapping mapping : child.getRefMapping()) {
				mappings.add(new PhysicalForeignKeyMetadata.PhysicalForeignKeyMapping(mapping.getChildFieldName(),
						mapping.getParentFieldName()));
			}
			portableSchema = this.toPortableReferencedSchema(child.getSchema());
			foreignKeys.add(new PhysicalExportedForeignKeyMetadata(child.getRefCode(), portableSchema, portableSchema,
					child.getTableName(), mappings));
		}
		return foreignKeys;
	}

	/**
	 * Internal references in a named data model are stored without a physical
	 * schema. They are rebound to the schema of the current connection when the
	 * reusable metadata is loaded elsewhere. Cross-schema references retain their
	 * explicit schema.
	 */
	private String toPortableReferencedSchema(String referencedSchema) {
		String dataModelId = this.resolveDataModelId();

		if (utilities.stringHasValue(dataModelId) && this.sameSchema(referencedSchema, this.getSchema())) {
			return "";
		}
		return referencedSchema;
	}

	private String resolveDataModelId() {
		return this.getRelatedEtlConf().getDataModelId(this.requireEtlSide());
	}

	private String resolvePojoPackage() {
		return this.getRelatedEtlConf().getPojoPackage(this.requireEtlSide());
	}

	private String resolveReferencedSchema(String schema, String catalog) {

		if (utilities.stringHasValue(schema)) {
			return schema;
		}

		if (utilities.stringHasValue(catalog)) {
			return catalog;
		}
		return this.getSchema();
	}

	private boolean sameSchema(String first, String second) {
		return first == null ? second == null : second != null && first.equalsIgnoreCase(second);
	}

	/**
	 * Copies the definitive state produced by TableConfiguration.fullLoad into the
	 * reusable physical representation. This also covers configurations that were
	 * already full-loaded before the physical registry entry was attached.
	 */
	public void synchronizePhysicalTableConfiguration() {

		if (this.physicalTableConfiguration == null) {
			throw new IllegalStateException(
					"No physical table configuration attached to " + this.getFullTableDescription());
		}

		if (!this.isFullLoaded()) {
			throw new IllegalStateException(
					"Cannot synchronize a table that is not full-loaded: " + this.getFullTableDescription());
		}
		this.physicalTableConfiguration.synchronizeFromLoadedTable(this.getFields(), this.getPrimaryKey(),
				this.getUniqueKeys(), this.toPhysicalImportedForeignKeys(), this.toPhysicalExportedForeignKeys());
	}

	private void applyConfiguredParentContext(ParentTableImpl discovered) {

		if (!utilities.listHasElement(this.getParents())) {
			return;
		}

		for (ParentTable configured : this.getParents()) {
			boolean sameReference = utilities.stringHasValue(configured.getRefCode())
					&& configured.getRefCode().equals(discovered.getRefCode());

			if (!sameReference && !configured.getTableName().equals(discovered.getTableName())) {
				continue;
			}
			discovered.setConditionalFields(configured.getConditionalFields());
			discovered.setDefaultValueDueInconsistency(configured.getDefaultValueDueInconsistency());
			discovered.setSetNullDueInconsistency(configured.isSetNullDueInconsistency());
			discovered.setIgnorableFields(configured.getIgnorableFields());

			if (configured.hasMapping()) {

				for (RefMapping mapping : discovered.getRefMapping()) {
					RefMapping configuredMapping = configured.findRefMapping(mapping.getChildFieldName(),
							mapping.getParentFieldName());

					if (configuredMapping == null) {
						throw new ForbiddenOperationException("Configured parent mapping " + mapping
								+ " does not match physical foreign key " + discovered.getRefCode());
					}
					mapping.setIgnorable(configuredMapping.isIgnorable() || mapping.isIgnorable());
					mapping.setDefaultValueDueInconsistency(configuredMapping.getDefaultValueDueInconsistency());
					mapping.setSetNullDueInconsistency(configuredMapping.isSetNullDueInconsistency());
				}
			}
			return;
		}
	}

	private void addManualOnlyParents(List<ParentTable> resolved) {

		if (!utilities.listHasElement(this.getParents())) {
			return;
		}

		for (ParentTable configured : this.getParents()) {
			boolean alreadyResolved = false;

			configured.setRelatedTabConf(this);

			for (ParentTable parent : resolved) {

				if ((utilities.stringHasValue(configured.getRefCode())
						&& configured.getRefCode().equals(parent.getRefCode()))
						|| (configured.hasMapping() && configured.equals(parent))) {
					alreadyResolved = true;
					break;
				}
			}

			if (!alreadyResolved && configured.hasMapping()) {
				configured.setChildTableConf(this);
				configured.setParentConf(this.getParentConf());
				configured.setEtlSide(this.requireEtlSide());
				configured.setResolvedResource(this.getResolvedResource());
				configured.setManualyConfigured(true);
				resolved.add(configured);
			}
		}
	}

	private void markSharedPrimaryKey(ParentTableImpl parent) {
		List<String> primaryKeyFields;
		List<String> childFields;

		if (this.getPrimaryKey() == null || parent.getRefMapping() == null) {
			return;
		}
		primaryKeyFields = this.getPrimaryKey().generateListFromFieldsNames();
		childFields = new ArrayList<>();
		for (RefMapping mapping : parent.getRefMapping())
			childFields.add(mapping.getChildFieldName());

		if (primaryKeyFields.size() == childFields.size() && childFields.containsAll(primaryKeyFields)) {
			this.setSharePkWith(parent.getTableName());
		}
	}

	@Override
	public Boolean useAutoIncrementId(Connection conn) throws DBException {
		Field primaryKeyField;

		if (!this.usesResolvedStaticSchemaMetadata()) {
			return TableConfiguration.super.useAutoIncrementId(conn);
		}

		if (this.getPrimaryKey() == null || this.getPrimaryKey().isCompositeKey()) {
			return false;
		}
		primaryKeyField = this.getField(this.getPrimaryKey().retrieveSimpleKeyColumnName());
		return primaryKeyField != null && Boolean.TRUE.equals(primaryKeyField.isAutoIncrement());
	}

	@Override
	public void loadOwnElements(EtlDatabaseObject schemaInfo, Connection conn) throws DBException {

		if (this.hasExtraConditionForExtract()) {

			if (!SQLUtilities.isValidSelectSqlQuery("select * from where " + this.getExtraConditionForExtract(),
					null)) {
				throw new EtlConfException("Invalid extraConditionForExtract  \n" + this.getExtraConditionForExtract());
			}
		}

		if (this.inconsistencyBehavior == null) {
			this.inconsistencyBehavior = this.getRelatedEtlConf().getDefaultInconsistencyBehavior();
		}

		if (this.loadHealper == null) {
			this.loadHealper = new DatabaseObjectLoaderHelper(this);
		}

		if (this.onConflict == null) {
			this.onConflict = ConflictResolutionType.MAKE_YOUR_DECISION;
		} else {

			if (!this.onConflict.isAllowedForConfiguration()) {
				throw new EtlConfException("The value for onConflict " + this.onConflict
						+ " is not allowed for table configuration [" + this.getTableAlias() + "]");
			}
		}

		try {
			this.setEtlRecordClass(this.generateEtlRecordClass(this.requireEtlSide()));
		} catch (PojoNotFoundException e) {
		}
	}

	public Boolean ignoreMissingParameters() {
		return isTrue(this.ignoreMissingParameters);
	}

	@Override
	public Boolean useMysqlInsertIgnore() {
		return this.isUseMysqlInsertIgnore();
	}

	@Override
	public Boolean includePrimaryKeyOnInsert() {
		return isTrue(this.includePrimaryKeyOnInsert);
	}

	@Override
	public void loadManualConfiguredPk(Connection conn) throws ForbiddenOperationException, DBException {

		if (this.primaryKey != null) {

			if (!this.isPrimaryKeyInfoLoaded()) {
				this.primaryKey.setManualConfigured(true);

				try {
					this.primaryKey.setTabConf(this);
				} catch (NullPointerException e) {
					throw e;
				}

				this.setPrimaryKeyInfoLoaded(true);
				this.primaryKey.setKeyName("pk");

				if (!this.isFieldsLoaded()) {
					this.loadFields(conn);
				}

				for (Field key : this.primaryKey.getFields()) {
					Field field = this.getField(key.getName());

					if (field != null) {
						key.setDataType(field.getDataType());
					} else {
						throw new ForbiddenOperationException(
								"The field '" + key.getName() + "' defined as part of primaryKey cannot found on table "
										+ this.getFullTableName() + "'");
					}
				}
			}
		} else {
			throw new ForbiddenOperationException("The primaryKey is null!");
		}
	}

	private void tryToManualLoadConfiguredPk(Connection conn) throws DBException {

		try {
			this.loadManualConfiguredPk(conn);
		} catch (ForbiddenOperationException e) {
		}
	}

	@Override
	public ConflictResolutionType onConflict() {
		return this.getOnConflict();
	}

	public Boolean hasWinningRecordsInfo() {
		return this.winningRecordFieldsInfo != null;
	}

	@Override
	public Boolean hasPK() {
		return this.primaryKey != null;
	}

	@Override
	@JsonIgnore
	public String toString() {
		String toString = "Table [" + this.getFullTableDescription();

		toString += this.hasPK() ? ", pk: " + this.primaryKey : "";

		toString += ", schemaMetadataLoadSource: " + this.schemaMetadataLoadSource;

		toString += "]";

		return toString;
	}

	@Override
	public boolean equals(Object obj) {

		if (obj == null) {
			return false;
		}

		if (!(obj instanceof AbstractTableConfiguration)) {
			return false;
		}

		return this.getFullTableName().equalsIgnoreCase(((AbstractTableConfiguration) obj).getFullTableName());
	}

	@Override
	public int compareTo(AbstractTableConfiguration o) {

		if (this.equals(o)) {
			return 0;
		}

		return this.tableName.compareTo(o.getTableName());
	}

	public void tryToReplacePlaceholders(EtlDatabaseObject schemaInfoSrc) {
		this.setIgnorableFields(utilities.tryToReplacePlaceholdersAll(this.getIgnorableFields(), schemaInfoSrc));
		this.setTableAlias(utilities.tryToReplacePlaceholders(this.getTableAlias(), schemaInfoSrc));

		if (this.hasParents()) {

			for (ParentTable p : this.getParents()) {
				p.tryToReplacePlaceholders(schemaInfoSrc);
			}
		}

		if (this.hasPK()) {
			this.getPrimaryKey().tryToReplacePlaceholders(schemaInfoSrc);
		}

		this.setSharePkWith(utilities.tryToReplacePlaceholders(this.getSharePkWith(), schemaInfoSrc));

		this.setObservationDateFields(
				utilities.tryToReplacePlaceholders(this.getObservationDateFields(), schemaInfoSrc));

		if (this.hasUniqueKeys()) {
			UniqueKeyInfo.tryToReplacePlaceholders(this.getUniqueKeys(), schemaInfoSrc);
		}

		this.setExtraConditionForExtract(
				utilities.tryToReplacePlaceholders(this.getExtraConditionForExtract(), schemaInfoSrc));

		this.tryToReplacePlaceholdersOnOwnElements(schemaInfoSrc);
	}

	@Override
	public void tryToLoadFromTemplate() {
		super.tryToLoadFromTemplate();

		this.loadHealper.setTableConf(this);
	}

	public abstract void tryToReplacePlaceholdersOnOwnElements(EtlDatabaseObject schemaInfoSrc);

}
