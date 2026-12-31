package org.openmrs.module.epts.etl.conf.interfaces;

import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseDialect;
import org.openmrs.module.epts.etl.model.TypePrecision;
import org.openmrs.module.epts.etl.conf.AbstractRelatedTable;
import org.openmrs.module.epts.etl.conf.ChildTable;
import org.openmrs.module.epts.etl.conf.EtlConfigurationTableConf;
import org.openmrs.module.epts.etl.conf.EtlItemConfiguration;
import org.openmrs.module.epts.etl.conf.FastEtlTransformingTarget;
import org.openmrs.module.epts.etl.conf.JdbcTableDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.Key;
import org.openmrs.module.epts.etl.conf.ParentTableImpl;
import org.openmrs.module.epts.etl.conf.PrimaryKey;
import org.openmrs.module.epts.etl.conf.RefMapping;
import org.openmrs.module.epts.etl.conf.RefType;
import org.openmrs.module.epts.etl.conf.SchemaMetadataLoadSource;
import org.openmrs.module.epts.etl.conf.UniqueKeyInfo;
import org.openmrs.module.epts.etl.conf.datasource.AuxExtractTable;
import org.openmrs.module.epts.etl.conf.datasource.EtlQueryOrderingInfo;
import org.openmrs.module.epts.etl.conf.datasource.JdbcTablePrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.TableConfigurationUtils;
import org.openmrs.module.epts.etl.conf.datasource.TableDataSourceConfig;
import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.conf.types.AutoIncrementHandlingType;
import org.openmrs.module.epts.etl.conf.types.ConflictResolutionType;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.conf.types.SqlOrderingType;
import org.openmrs.module.epts.etl.controller.conf.tablemapping.FieldsMapping;
import org.openmrs.module.epts.etl.engine.Engine;
import org.openmrs.module.epts.etl.etl.model.EtlDatabaseObjectSearchParams;
import org.openmrs.module.epts.etl.etl.model.stage.StageAreaStorageManager;
import org.openmrs.module.epts.etl.exceptions.DatabaseResourceDoesNotExists;
import org.openmrs.module.epts.etl.exceptions.DuplicateMappingException;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.FieldAvaliableInMultipleDataSources;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.exceptions.InvalidDataSourceOnFieldDefifitionException;
import org.openmrs.module.epts.etl.exceptions.MissingJoiningElementsException;
import org.openmrs.module.epts.etl.model.DefaultObjectGenerationContext;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.base.BaseDAO;
import org.openmrs.module.epts.etl.model.pojo.generic.RecordWithDefaultParentInfo;
import org.openmrs.module.epts.etl.model.pojo.generic.DatabaseObjectDAO;
import org.openmrs.module.epts.etl.utilities.AttDefinedElements;
import org.openmrs.module.epts.etl.utilities.DatabaseEntityPOJOGenerator;
import org.openmrs.module.epts.etl.utilities.db.DBUtilities;
import org.openmrs.module.epts.etl.utilities.db.SQLUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;
import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseDialects;
import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseMetadataReader;
import org.openmrs.module.epts.etl.utilities.db.dialect.ForeignKeyColumn;
import org.openmrs.module.epts.etl.utilities.db.dialect.SqlIdentifiers;

import com.fasterxml.jackson.annotation.JsonIgnore;

public interface TableConfiguration extends EtlDataSource {

	// void setLoadHealper(DatabaseObjectLoaderHelper loadHealper);

	public static final String STAGE_TABLE_DST_UNIQUE_KEYS = "_dst_unique_keys";

	public static final String STAGE_TABLE_SRC_UNIQUE_KEYS_SUFIX = "_src_unique_keys";

	public static final String STAGE_TABLE_DST_SUFIX = "_dst_stage";

	/** Oracle accepts at most 1000 values on a list */
	int MAX_SKIPPED_RECORDS_BY_CLAUSE = 1000;

	public static final String STAGE_TABLE_SRC_SUFIX = "_src_stage";

	public static final String STAGE_TABLE_PROCESSED_SUFIX = "_processed_rec";

	public static final String[] REMOVABLE_METADATA = {};

	public static final Object lock = new Object();

	EtlQueryOrderingInfo getQueryOrderingInfo();

	void setQueryOrderingInfo(EtlQueryOrderingInfo orderingInfo);

	String getTableName();

	void setTableName(String tableName);

	AutoIncrementHandlingType getAutoIncrementHandlingType();

	void setAutoIncrementHandlingType(AutoIncrementHandlingType autoIncrementHandlingType);

	String getTableAlias();

	void setTableAlias(String tableAlias);

	String getAlias();

	List<String> getPatchFields();

	/**
	 * @return the initial ID for the table's native auto-increment counter, or for
	 *         manual generation when the schema has no native auto-increment
	 */
	Integer getPrimaryKeyInitialIncrementValue();

	void setPrimaryKeyInitialIncrementValue(Integer primaryKeyInitialIncrementValue);

	String getInsertSQLWithObjectId();

	void setInsertSQLWithObjectId(String sql);

	String getInsertSQLWithoutObjectId();

	void setInsertSQLWithoutObjectId(String string);

	String getUpdateSql();

	void setUpdateSql(java.lang.String generateUpdateSQL);

	String getExtraConditionForExtract();

	void setExtraConditionForExtract(String extraConditionForExtract);

	Boolean isMustLoadChildrenInfo();

	void setMustLoadChildrenInfo(Boolean mustLoadChildrenInfo);

	Boolean isAutoIncrementId();

	void setAutoIncrementId(Boolean autoIncrementId);

	List<List<Field>> getWinningRecordFieldsInfo();

	void setWinningRecordFieldsInfo(List<List<Field>> winningRecordFieldsInfo);

	List<String> getIgnorableFields();

	void setIgnorableFields(List<String> ignorable);

	void setIncludePrimaryKeyOnInsert(Boolean includePrimaryKeyOnInsert);

	Boolean isUniqueKeyInfoLoaded();

	void setUniqueKeyInfoLoaded(Boolean uniqueKeyInfoLoaded);

	Boolean isPrimaryKeyInfoLoaded();

	void setPrimaryKeyInfoLoaded(Boolean primaryKeyInfoLoaded);

	Boolean isFieldsLoaded();

	void setFieldsLoaded(Boolean fieldsLoaded);

	Boolean isTableNameInfoLoaded();

	void setTableNameInfoLoaded(Boolean tableNameInfoLoaded);

	Boolean isParentsLoaded();

	void setParentsLoaded(Boolean parentsLoaded);

	ConflictResolutionType getOnConflict();

	void setOnConflict(ConflictResolutionType onConflict);

	void setParentRefInfo(List<? extends ParentTable> parentRefInfo);

	void setChildRefInfo(List<ChildTable> childRefInfo);

	List<UniqueKeyInfo> getUniqueKeys();

	void setUniqueKeys(List<UniqueKeyInfo> uniqueKeys);

	List<String> getObservationDateFields();

	void setObservationDateFields(List<String> observationDateFields);

	Boolean isRemoveForbidden();

	public void setRemoveForbidden(Boolean removeForbidden);

	List<ParentTable> getParents();

	void setParents(List<ParentTable> parents);

	Boolean isUsingManualDefinedAlias();

	void setUsingManualDefinedAlias(Boolean usingManualDefinedAlias);

	void setSharePkWith(String sharePkWith);

	void setParentConf(EtlDataConfiguration parentConf);

	@Override
	PrimaryKey getPrimaryKey();

	void setPrimaryKey(PrimaryKey primaryKey);

	void setMetadata(Boolean metadata);

	public Boolean isDisabled();

	public void setDisabled(Boolean disabled);

	void setFields(List<Field> tableFields);

	void setFullLoaded(Boolean fullLoaded);

	String getInsertSQLQuestionMarksWithObjectId();

	void setInsertSQLQuestionMarksWithObjectId(String insertQuestionMarks);

	String getInsertSQLQuestionMarksWithoutObjectId();

	void setInsertSQLQuestionMarksWithoutObjectId(String insertQuestionMarks);

	String getSchema();

	void setSchema(String schema);

	Boolean isAllRelatedTablesFullLoaded();

	void setAllRelatedTablesFullLoaded(Boolean b);

	/**
	 * If present, the value from this method will be mapped as a primary key for
	 * this table if the table does not have a primary key but have a field with
	 * name matching this field.
	 */
	String getManualMapPrimaryKeyOnField();

	void setManualMapPrimaryKeyOnField(String manualMapPrimaryKeyOnField);

	@JsonIgnore
	default String getId() {
		return this.getRelatedEtlConf().getConfigFileName() + "_" + this.getTableName();
	}

	default String getObjectName() {
		return this.getTableName();
	}

	/** True only while logs from a non-JDBC full load must remain hidden. */
	@JsonIgnore
	default boolean isFullLoadLogSuppressed() {
		return false;
	}

	/**
	 * Describes the origin of the schema metadata currently loaded in this table.
	 */
	@JsonIgnore
	default SchemaMetadataLoadSource getSchemaMetadataLoadSource() {
		return SchemaMetadataLoadSource.NOT_LOADED;
	}

	/**
	 * By default an metadata cannot be removed, but there are situations where is
	 * needed to remove a metadata
	 * 
	 * @return
	 */
	@JsonIgnore
	default Boolean isRemovableMetadata() {
		return utilities.existOnArray(utilities.parseArrayToList(TableConfiguration.REMOVABLE_METADATA),
				this.getTableName());
	}

	@JsonIgnore
	default String getSyncStageSchema() {
		return this.getRelatedEtlConf().getSyncStageSchema();
	}

	default String getFullTableName() {
		return this.hasSchema() ? this.getSchema() + "." + this.getTableName() : this.getTableName();
	}

	default String getFullTableDescription() {
		return this.getFullTableName() + (this.hasAlias() ? " as " + this.getTableAlias() : "");
	}

	@JsonIgnore
	default Boolean isDestinationInstallationType() {
		return true;
	}

	public abstract Boolean isGeneric();

	/**
	 * @return the full name of this table to use on a SQL command
	 */
	default String generateSqlTableName() {
		return SqlIdentifiers.qualify(this.hasSchema() ? this.getSchema() : null, this.getTableName());
	}

	void loadManualConfiguredPk(Connection conn) throws ForbiddenOperationException, DBException;

	Boolean includePrimaryKeyOnInsert();

	ConflictResolutionType onConflict();

	Boolean ignoreMissingParameters();

	Boolean useMysqlInsertIgnore();

	default Boolean hasPatchFields() {
		return utilities.listHasElement(this.getPatchFields());
	}

	@Override
	default Boolean hasPK(Connection conn) throws DBException {

		if (!this.isPrimaryKeyInfoLoaded()) {
			this.loadPrimaryKeyInfo(conn);
		}

		return this.getPrimaryKey() != null;
	}

	default Boolean hasTableName() {
		return this.getTableName() != null && !this.getTableName().isEmpty();
	}

	/**
	 * @return the connection to the database which has this table. The tables of
	 *         the stage area can be on another database
	 */
	default Connection resolveConnection(Connection conn) throws DBException {
		return conn;
	}

	default void createTable(Connection conn) throws DBException {
		conn = this.getRelatedEtlConf().toStageConnection(conn);

		synchronized (lock) {

			if (!DBUtilities.isTableExists(this.getSyncStageSchema(), this.getTableName(), conn)) {

				String notNullConstraint = "NOT NULL";
				String nullConstraint = "NULL";
				DatabaseDialect dialect = DatabaseDialects.of(conn);
				List<String> definitions;
				String sql;

				if (!this.hasFields()) {
					throw new ForbiddenOperationException("There is no field for creation table!!");
				}

				if (!this.hasTableName()) {
					throw new ForbiddenOperationException("The table has no table name!!");
				}

				definitions = new ArrayList<>();

				for (Field f : this.getFields()) {
					String constraint = f.allowNull() ? nullConstraint : notNullConstraint;

					if (!dialect.isMysql() && f.hasDataType()) {
						TypePrecision precision = f.getPrecision() == null ? TypePrecision.init(0, 0)
								: f.getPrecision();
						String type = dialect.getColumnType(f.getDataType(),
								precision.getLength() == null ? 0 : precision.getLength(),
								precision.getDecimalDigits() == null ? 0 : precision.getDecimalDigits(),
								this.isKeyColumn(f.getName()));

						definitions.add(dialect.defineColumn(f.getName(), type, constraint, null));
					} else if (f.isClob()) {
						definitions.add(DBUtilities.generateTableClobField(f.getName(), constraint, conn));
					} else if (f.isTextField()) {
						definitions.add(DBUtilities.generateTableTextField(f.getName(), constraint, conn));
					} else if (f.isString()) {
						definitions.add(DBUtilities.generateTableVarcharField(f.getName(), f.getPrecision().getLength(),
								constraint, conn));
					} else if (f.isLongField() || "BIGINT".equalsIgnoreCase(f.getDataType())) {
						definitions.add(DBUtilities.generateTableBigIntField(f.getName(), constraint, conn));
					} else if (f.isIntegerField() || f.isSmallIntType()
							|| "SMALLINT".equalsIgnoreCase(f.getDataType())) {
						definitions.add(DBUtilities.generateTableIntegerField(f.getName(), f.getPrecision().getLength(),
								constraint, conn));
					} else if (f.isBooleanColumnType()) {
						definitions.add(DBUtilities.generateTableIntegerField(f.getName(), 1, constraint, conn));
					} else if (f.isNumberOfAnyScale()) {
						definitions.add(DBUtilities.generateTableDecimalField(f.getName(), 38, 10, constraint, conn));
					} else if (f.isDateField()) {
						definitions.add(DBUtilities.generateTableDateTimeField(f.getName(), constraint, conn));
					} else if (f.isDecimalField()) {
						definitions.add(DBUtilities.generateTableDecimalField(f.getName(), f.getPrecision().getLength(),
								f.getPrecision().getDecimalDigits(), constraint, conn));

					} else {
						definitions.add(DBUtilities.generateTableVarcharField(f.getName(), f.getPrecision().getLength(),
								constraint, conn));
					}
				}

				if (this.hasPK()) {
					definitions.add(DBUtilities.generateTablePrimaryKeyDefinition(
							this.getPrimaryKey().parseFieldNamesToCommaSeparatedString(), this.getTableName() + "_pk",
							conn));
				}

				if (this.hasUniqueKeys()) {

					for (UniqueKeyInfo uk : this.getUniqueKeys()) {
						definitions.add(DBUtilities.generateTableUniqueKeyDefinition(uk.getKeyName(),
								uk.parseFieldNamesToCommaSeparatedString(), conn));
					}
				}

				sql = "CREATE TABLE " + this.generateSqlTableName() + "(\n" + String.join(",\n", definitions) + "\n)";

				BaseDAO.executeBatch(conn, sql);
			}
		}
	}

	/**
	 * @return true if the column belongs to the primary key or to a unique key
	 */
	default boolean isKeyColumn(String column) {
		List<UniqueKeyInfo> keys = new ArrayList<>();

		if (this.hasPK()) {
			keys.add(this.getPrimaryKey());
		}

		if (this.hasUniqueKeys()) {
			keys.addAll(this.getUniqueKeys());
		}

		return keys.stream().flatMap(key -> key.getFields().stream())
				.anyMatch(field -> field.getName().equalsIgnoreCase(column));
	}

	default Boolean useManualGeneratedObjectId() {
		return !this.isAutoIncrementId() && this.useSimpleNumericPk();
	}

	default Boolean hasAlias() {
		return utilities.stringHasValue(this.getTableAlias());
	}

	default Boolean hasWinningRecordsInfo() {
		return this.getWinningRecordFieldsInfo() != null;
	}

	default Boolean hasExtraConditionForExtract() {
		return utilities.stringHasValue(this.getExtraConditionForExtract());
	}

	@JsonIgnore
	default String getParentsAsString() {
		String sourceFoldersAsString = "";

		if (utilities.listHasElement(this.getParents())) {

			for (int i = 0; i < this.getParents().size() - 1; i++) {
				sourceFoldersAsString += this.getParents().get(i).getTableName() + ",";
			}

			sourceFoldersAsString += this.getParents().get(this.getParents().size() - 1).getTableName();
		}

		return sourceFoldersAsString;
	}

	/**
	 * Clones gives list of UniqueKeys to this tableConfiguration
	 * 
	 * @param uniqueKeys to clone to this table
	 */
	default void cloneUnikeKeys(List<UniqueKeyInfo> uniqueKeys) {

		if (utilities.listHasElement(uniqueKeys)) {
			this.setUniqueKeys(new ArrayList<>(uniqueKeys.size()));

			for (UniqueKeyInfo uk : UniqueKeyInfo.cloneAll_(uniqueKeys)) {
				uk.setTabConf(this);

				this.getUniqueKeys().add(uk);
			}

		} else {
			this.setUniqueKeys(null);
		}
	}

	default void clone(TableConfiguration toCloneFrom, EtlDataConfiguration parent, EtlDatabaseObject schemaInfoSrc,
			Connection conn) throws DBException {
		this.setTableName(toCloneFrom.getTableName());

		if (!this.hasAlias() && toCloneFrom.hasDynamicAlias()) {
			this.setTableAlias(toCloneFrom.getAlias());
			this.setUsingManualDefinedAlias(true);
		}

		try {
			this.tryToLoadSchemaInfo(schemaInfoSrc, conn);
		} catch (DatabaseResourceDoesNotExists e) {

			if (toCloneFrom instanceof EtlItemConfigurationComponent) {
				EtlItemConfiguration item = ((EtlItemConfigurationComponent) toCloneFrom).getParentEtlItemConf();

				if (item != null && item.isDynamic()) {
					item.getRelatedEtlConf().debug(
							"Cloning from dynamic table {}. Ignoring DatabaseResourceDoesNotExists", toCloneFrom);
				} else {
					throw e;
				}
			} else {
				throw e;
			}

		}

		if (!this.hasSchema()) {
			this.setSchema(toCloneFrom.getSchema());
		}

		this.setParents(toCloneFrom.getParents());
		this.setMustLoadChildrenInfo(toCloneFrom.isMustLoadChildrenInfo());
		this.setOnConflict(toCloneFrom.onConflict());
		this.setFullLoaded(toCloneFrom.isFullLoaded());
		this.setUniqueKeyInfoLoaded(toCloneFrom.isUniqueKeyInfoLoaded());
		this.setPrimaryKeyInfoLoaded(toCloneFrom.isPrimaryKeyInfoLoaded());
		this.setFieldsLoaded(toCloneFrom.isFieldsLoaded());
		this.setTableNameInfoLoaded(toCloneFrom.isTableNameInfoLoaded());
		this.setParentsLoaded(toCloneFrom.isParentsLoaded());
		this.setPrimaryKeyInitialIncrementValue(toCloneFrom.getPrimaryKeyInitialIncrementValue());

		if (this.isMustLoadChildrenInfo()) {
			this.setChildRefInfo(toCloneFrom.getChildRefInfo());
		}

		this.setParentRefInfo(toCloneFrom.getParentRefInfo());
		this.setEtlRecordClass(toCloneFrom.getEtlRecordClass());
		this.setParentConf(parent != null ? parent : toCloneFrom.getParentConf());
		this.setFields(toCloneFrom.getFields());
		this.setIgnorableFields(toCloneFrom.getIgnorableFields());

		if (toCloneFrom.hasPK()) {
			this.setPrimaryKey(toCloneFrom.getPrimaryKey());
			this.getPrimaryKey().setTabConf(this);
		}

		this.setWinningRecordFieldsInfo(toCloneFrom.getWinningRecordFieldsInfo());

		this.setSharePkWith(toCloneFrom.getSharePkWith());
		this.setMetadata(toCloneFrom.isMetadata());
		this.setRemoveForbidden(toCloneFrom.isRemoveForbidden());
		this.setObservationDateFields(toCloneFrom.getObservationDateFields());

		this.cloneUnikeKeys(toCloneFrom.getUniqueKeys());

		this.setFullLoaded(toCloneFrom.isFullLoaded());

		this.setInsertSQLWithObjectId(toCloneFrom.getInsertSQLWithObjectId());
		this.setInsertSQLWithoutObjectId(toCloneFrom.getInsertSQLWithoutObjectId());
		this.setUpdateSql(toCloneFrom.getUpdateSql());

		if (toCloneFrom.getRelatedEtlConf() != null) {
			this.tryToGenerateTableAlias(toCloneFrom.getRelatedEtlConf());
		}

		if (toCloneFrom.hasExtraConditionForExtract() && !toCloneFrom.isUsingManualDefinedAlias()) {
			// First try to replace the alias
			this.setExtraConditionForExtract(toCloneFrom.getExtraConditionForExtract()
					.replaceAll(toCloneFrom.getTableAlias() + "\\.", this.getTableAlias() + "\\."));
			// Second try to replace tableName

			this.setExtraConditionForExtract(this.getExtraConditionForExtract()
					.replaceAll(toCloneFrom.getTableName() + "\\.", this.getTableAlias() + "\\."));

		} else {
			this.setExtraConditionForExtract(null);
		}

		if (this.isFullLoaded()) {
			this.loadOwnElements(schemaInfoSrc, conn);
		}

	}

	default Boolean hasDynamicAlias() {
		return this.hasAlias() && this.getAlias().contains("@");
	}

	default Boolean useDynamicTableName() {
		return this.getTableName().contains("@");
	}

	@JsonIgnore
	default Boolean useSharedPKKey() {
		return utilities.stringHasValue(this.getSharePkWith());
	}

	default void loadPrimaryKeyInfo(Connection conn) throws DBException {
		PrimaryKey primaryKey = null;

		if (!this.isPrimaryKeyInfoLoaded()) {

			if (this.hasPK()) {
				this.loadManualConfiguredPk(conn);
			} else {

				this.tryToLoadSchemaInfo(null, conn);

				this.loadFields(conn);

				try {

					DatabaseMetadataReader reader = new DatabaseMetadataReader(conn);
					List<String> columns = new ArrayList<>();

					reader.readPrimaryKey(this.getSchema(), this.getTableName()).values().forEach(columns::addAll);

					Collections.sort(columns);

					for (String column : columns) {
						Key pk;

						primaryKey = new PrimaryKey(this);
						primaryKey.setKeyName("pk");

						pk = new Key();
						pk.setName(column);

						pk.setDataType(this.getField(pk.getName()).getDataType());

						primaryKey.addKey(pk);
					}

					this.setPrimaryKey(primaryKey);
				} catch (SQLException e) {
					throw new DBException(e);
				}

				if (primaryKey == null && this.hasManualMapPrimaryKeyOnField()) {

					if (this.containsField(this.getManualMapPrimaryKeyOnField())) {
						primaryKey = new PrimaryKey();

						primaryKey.addKey(Key.fastCreateKey(this.getManualMapPrimaryKeyOnField()));

						this.setPrimaryKey(primaryKey);

						this.loadManualConfiguredPk(conn);
					}
				}
			}

			this.setPrimaryKeyInfoLoaded(true);
		}
	}

	default Boolean hasManualMapPrimaryKeyOnField() {
		return this.getManualMapPrimaryKeyOnField() != null;
	}

	/**
	 * Returns the default object of this table on the destination, generating and
	 * saving it if it does not exist. Recursive relationships between the default
	 * objects (e.g. person <-> users or users.creator -> users) are resolved
	 * through {@link DefaultObjectGenerationContext}.
	 */
	@SuppressWarnings("deprecation")
	default EtlDatabaseObject generateAndSaveDefaultObject(Connection srcConn, Connection dstConn) throws DBException {

		synchronized (DefaultObjectGenerationContext.LOCK) {

			try {

				TableConfiguration dst = this.getRelatedEtlConf().tryToFindDstWithInitialIncrementValue(this);
				EtlDatabaseObject defaultObject;

				if (dst == null) {
					dst = this;
				}

				defaultObject = dst.getDefaultObject(dstConn);

				if (defaultObject != null) {
					return defaultObject;
				} else {
					EtlConfigurationTableConf defaultGeneratedObjectKeyTabConf;
					DefaultObjectGenerationContext generationContext;

					generationContext = DefaultObjectGenerationContext.begin(dst, dstConn);

					try {
						defaultObject = dst.createRecordInstance();

						generationContext.attachRecord(defaultObject);

						defaultObject.loadWithDefaultValues(srcConn, dstConn);

						if (dst.useManualGeneratedObjectId()
								&& !dst.getRelatedEtlConf().isDoNotTransformsPrimaryKeys()) {
							defaultObject.loadObjectIdData();
							defaultObject.getObjectId().asSimpleKey()
									.setValue(dst.getPrimaryKeyInitialIncrementValue());
						}

						try {
							defaultObject.save(dst, dstConn);
						} catch (DBException e) {

							if (!e.isDuplicatePrimaryOrUniqueKeyException()) {
								throw e;
							}
						}

						defaultObject = dst.getDefaultObject(dstConn);

						generationContext.complete(defaultObject);
					} finally {
						generationContext.end();
					}

					defaultGeneratedObjectKeyTabConf = this.getRelatedEtlConf().getDefaultGeneratedObjectKeyTabConf();

					if (!defaultGeneratedObjectKeyTabConf.isFullLoaded()) {

						// The schema is already set on the stage table configuration
						defaultGeneratedObjectKeyTabConf.setTableAlias(defaultGeneratedObjectKeyTabConf.getTableName());
						defaultGeneratedObjectKeyTabConf.fullLoad();
					}

					for (Key key : defaultObject.getObjectId().getFields()) {
						EtlDatabaseObject keyInfo = defaultGeneratedObjectKeyTabConf.getEtlRecordClass().newInstance();

						keyInfo.setRelatedConfiguration(defaultGeneratedObjectKeyTabConf);

						keyInfo.setFieldValue("table_name", defaultObject.getRelatedConfiguration().getObjectName());
						keyInfo.setFieldValue("column_name", key.getName());
						keyInfo.setFieldValue("key_value", key.getValue());

						keyInfo.save(defaultGeneratedObjectKeyTabConf, srcConn);
					}

					return defaultObject;
				}
			} catch (InstantiationException | IllegalAccessException | ForbiddenOperationException e) {
				throw new RuntimeException(e);
			}
		}
	}

	default void deleteAllSkippedRecord(Connection srcConn) throws DBException {
		EtlConfigurationTableConf skippedRecordTabConf = this.getRelatedEtlConf().getSkippedRecordTabConf();

		DatabaseObjectDAO.removeAll(skippedRecordTabConf, "table_name = '" + this.getTableName() + "'", srcConn);
	}

	default void saveSkippedRecord(EtlDatabaseObject skippedrecord, Connection srcConn) throws DBException {
		EtlConfigurationTableConf skippedRecordTabConf = this.getRelatedEtlConf().getSkippedRecordTabConf();

		if (!skippedRecordTabConf.isFullLoaded()) {
			skippedRecordTabConf.fullLoad();
		}

		try {
			@SuppressWarnings("deprecation")
			EtlDatabaseObject keyInfo = skippedRecordTabConf.getEtlRecordClass().newInstance();

			keyInfo.setRelatedConfiguration(skippedRecordTabConf);

			keyInfo.setFieldValue("table_name", skippedrecord.getObjectName());
			keyInfo.setFieldValue("object_id", skippedrecord.getObjectId().getSimpleValue());

			keyInfo.save(skippedRecordTabConf, ConflictResolutionType.KEEP_EXISTING, srcConn);
		} catch (InstantiationException | IllegalAccessException e) {
			throw new RuntimeException(e);
		}
	}

	/**
	 * Generates the conditions which select the records waiting for their parents.
	 * There is one condition if the stage area is on the database of this table.
	 * Otherwise there is one for each group of records.
	 */
	default List<String> generateSkippedRecordInclusionClauses(Connection conn) throws DBException {
		List<String> clauses = new ArrayList<>();
		String column;
		List<Long> ids;

		if (!this.getRelatedEtlConf().isStageOnAnotherDatabase()) {
			clauses.add(this.generateSkippedRecordInclusionClause());

			return clauses;
		}

		if (!this.getPrimaryKey().isSimpleKey()) {
			throw new ForbiddenOperationException("Only simple pk is supported!");
		}

		column = this.getTableAlias() + "."
				+ SqlIdentifiers.quoteIfNeeded(this.getPrimaryKey().retrieveSimpleKeyColumnName());
		ids = RecordWithDefaultParentInfo.getAllPendingIds(this, conn);

		for (int i = 0; i < ids.size(); i += MAX_SKIPPED_RECORDS_BY_CLAUSE) {
			List<Long> group = ids.subList(i, Math.min(i + MAX_SKIPPED_RECORDS_BY_CLAUSE, ids.size()));

			clauses.add(column + " in (" + group.stream().map(String::valueOf).collect(Collectors.joining(", ")) + ")");
		}

		return clauses;
	}

	default String generateSkippedRecordInclusionClause() {

		EtlConfigurationTableConf recWithDefaultParents;
		String sql = "";

		if (!this.getPrimaryKey().isSimpleKey()) {
			throw new ForbiddenOperationException("Only simple pk is supported!");
		}

		recWithDefaultParents = this.getRelatedEtlConf().getRecordWithDefaultParentsInfoTabConf();

		sql += this.getTableAlias() + "."
				+ SqlIdentifiers.quoteIfNeeded(this.getPrimaryKey().retrieveSimpleKeyColumnName());
		sql += " in  (	select src_rec_id \n";
		sql += "		from " + recWithDefaultParents.getFullTableName() + "\n";
		sql += " 		where src_table_name = '" + this.getTableName() + "' \n";
		sql += " 			  and status 	 = 'PENDING')";

		return sql;
	}

	default EtlDatabaseObject getDefaultObject(Connection conn) throws DBException, ForbiddenOperationException {
		return DatabaseObjectDAO.getDefaultRecord(this, conn);
	}

	@JsonIgnore
	default void loadUniqueKeys() {
		OpenConnection conn = null;

		if (this.isUniqueKeyInfoLoaded()) {
			return;
		}

		try {
			conn = this.getRelatedEtlConf().openSrcConn(this);

			this.loadUniqueKeys(conn);
		} catch (DBException e) {
			throw new RuntimeException(e);
		} finally {
			this.finalizeConnection(conn, this);
		}

	}

	@JsonIgnore
	default void loadUniqueKeys(Connection conn) {

		if (this.isUniqueKeyInfoLoaded()) {
			return;
		}

		if (this.getUniqueKeys() == null) {
			this.loadUniqueKeys(this, conn);
		} else {

			for (UniqueKeyInfo uk : this.getUniqueKeys()) {
				uk.setTabConf(this);
			}
		}

		this.setUniqueKeyInfoLoaded(true);
	}

	@JsonIgnore
	default void loadUniqueKeys(TableConfiguration tableConfiguration, Connection conn) {

		if (tableConfiguration.getUniqueKeys() == null) {

			try {
				this.setUniqueKeys(UniqueKeyInfo.loadUniqueKeysInfo(this, conn));
			} catch (SQLException e) {
				throw new RuntimeException(e);
			}

		}
	}

	default Boolean checkIfisIgnorableParentByClassAttName(String parentAttName, Connection conn) {

		for (ParentTable parent : this.getParentRefInfo()) {
			RefMapping map = parent.getRefMappingByChildClassAttName(parentAttName);

			return map.isIgnorable();
		}

		throw new ForbiddenOperationException(
				"The att '" + parentAttName + "' doesn't represent any defined parent att");
	}

	default int countChildren(Connection conn) throws SQLException {
		String tableName = SQLUtilities.extractTableNameFromFullTableName(this.getTableName());

		return new DatabaseMetadataReader(conn).readExportedKeys(this.getSchema(), tableName).size();
	}

	default void logInfo(String msg) {

		if (!this.isFullLoadLogSuppressed()) {
			this.getRelatedEtlConf().info(msg);
		}
	}

	default void logInfo(String msg, Object... arguments) {

		if (!this.isFullLoadLogSuppressed()) {
			this.getRelatedEtlConf().info(msg, arguments);
		}
	}

	default void logDebug(String msg) {

		if (!this.isFullLoadLogSuppressed()) {
			this.getRelatedEtlConf().debug(msg);
		}
	}

	default void logDebug(String msg, Object... arguments) {

		if (!this.isFullLoadLogSuppressed()) {
			this.getRelatedEtlConf().debug(msg, arguments);
		}
	}

	default void logTrace(String msg) {

		if (!this.isFullLoadLogSuppressed()) {
			this.getRelatedEtlConf().trace(msg);
		}
	}

	default void logTrace(String msg, Object... arguments) {

		if (!this.isFullLoadLogSuppressed()) {
			this.getRelatedEtlConf().trace(msg, arguments);
		}
	}

	default void logWarn(String msg) {

		if (!this.isFullLoadLogSuppressed()) {
			this.getRelatedEtlConf().warn(msg);
		}
	}

	default void logWarn(String msg, Object... arguments) {

		if (!this.isFullLoadLogSuppressed()) {
			this.getRelatedEtlConf().warn(msg, arguments);
		}
	}

	default void logErr(String msg, Throwable throwable) {

		if (!this.isFullLoadLogSuppressed()) {
			this.getRelatedEtlConf().err(msg, throwable);
		}
	}

	default void logErr(String msg, Throwable throwable, Object... arguments) {

		if (!this.isFullLoadLogSuppressed()) {
			this.getRelatedEtlConf().err(msg, throwable, arguments);
		}
	}

	default int countParents(Connection conn) throws SQLException {
		return new DatabaseMetadataReader(conn).readImportedKeys(this.getSchema(), this.getTableName()).size();
	}

	default void loadParents(Connection conn) throws DBException {

		if (!this.getRelatedEtlConf().doNotResolveRelationship()) {

			synchronized (this) {

				try {
					List<ForeignKeyColumn> foreignKeys;

					if (this.isParentsLoaded()) {
						return;
					}

					this.logDebug("LOADING PARENTS FOR TABLE '" + this.getTableName() + "'");

					foreignKeys = new DatabaseMetadataReader(conn).readImportedKeys(this.getSchema(),
							this.getTableName());

					// First load all necessary info on configured parents

					if (utilities.listHasElement(this.getParents())) {

						for (ParentTable p : this.getParents()) {

							p.setChildTableConf(this);
							p.setParentConf(this.getParentConf());

							if (p.getRefMapping() != null) {

								for (RefMapping map : p.getRefMapping()) {
									Field field;

									map.setParentTabConf((ParentTableImpl) p);

									field = utilities.findOnArray(this.getFields(), new Field(map.getChildFieldName()));
									map.getChildField().setDataType(field.getDataType());
								}
							}
						}
					}

					if (foreignKeys.isEmpty()) {
						this.logDebug("NO PARENT FOUND FOR TABLE '" + this.getTableName() + "'");
					} else {

						this.logDebug("DISCOVERED '" + foreignKeys.size() + "' PARENTS FOR TABLE '"
								+ this.getTableName() + "'");

						for (ForeignKeyColumn foreignKey : foreignKeys) {

							String refCode;
							String childFieldName;

							this.logDebug("CONFIGURING PARENT [" + foreignKey.getParentTable().getName()
									+ "] FOR TABLE '" + this.getTableName() + "'");

							refCode = foreignKey.getKeyName();

							childFieldName = foreignKey.getChildColumn();

							if (!utilities.containsAll(this.getIgnorableFields(), childFieldName)) {
								String parentFieldName = foreignKey.getParentColumn();
								String parentTableName = foreignKey.getParentTable().getName();

								ParentTableImpl parentTabConf = ParentTableImpl.init(parentTableName, refCode, this);

								if (childFieldName.equals(this.getPrimaryKey().asSimpleKey().getName())) {
									this.setSharePkWith(parentTableName);

									if (this instanceof JdbcTableDestinationConfiguration) {
										JdbcTableDestinationConfiguration dstConf = (JdbcTableDestinationConfiguration) this;

										if (dstConf.hasParentDstConf()) {
											// Try to retrieve parent from the parent etlItemConf

											if (dstConf.getMainDestination().getParentDstConf().getName()
													.equals(this.getSharePkWith())) {
												parentTabConf.setIgnorableFields(dstConf.getMainDestination()
														.getParentDstConf().getIgnorableFields());
											}
										}
									}
								}

								parentTabConf.setParentConf(this.getParentConf());
								parentTabConf.setSchema(foreignKey.getParentTable().getSchema());

								this.addParentMappingInfo(refCode, childFieldName, parentTabConf, parentFieldName,
										conn);

								this.logDebug("PARENT [" + foreignKey.getParentTable().getName() + "] FOR TABLE '"
										+ this.getTableName() + "' CONFIGURED");
							}

							// Copy additional configured Info
							if (this.hasParentRefInfo() && this.hasParents()) {

								for (ParentTable autoLoadedRefInfo : this.getParentRefInfo()) {

									for (ParentTable manualConfiguredRefInfo : this.getParents()) {

										ParentTable mixedConfiguredRef = manualConfiguredRefInfo;

										if (autoLoadedRefInfo.getTableName()
												.equals(manualConfiguredRefInfo.getTableName())) {

											if (!manualConfiguredRefInfo.hasMapping()) {

												if (autoLoadedRefInfo.isCompositeMapping()) {
													throw new ForbiddenOperationException(
															"You must manual configure the ref info for parent "
																	+ manualConfiguredRefInfo.getTableName()
																	+ " on table " + this.getTableName()
																	+ ". Optionaly you can remove the manual parent specification");
												}

												// create default refInfo to force the copy of shared ref info

												mixedConfiguredRef = ParentTableImpl
														.init(manualConfiguredRefInfo.getTableName(), "", this);

												mixedConfiguredRef.setConditionalFields(
														manualConfiguredRefInfo.getConditionalFields());

												mixedConfiguredRef.setChildTableConf(this);

												mixedConfiguredRef.setRefMapping(autoLoadedRefInfo.cloneAllMapping());

												mixedConfiguredRef.getSimpleRefMapping()
														.setDefaultValueDueInconsistency(manualConfiguredRefInfo
																.getDefaultValueDueInconsistency());
												mixedConfiguredRef.getSimpleRefMapping().setSetNullDueInconsistency(
														manualConfiguredRefInfo.isSetNullDueInconsistency());

												mixedConfiguredRef.setDefaultValueDueInconsistency(
														manualConfiguredRefInfo.getDefaultValueDueInconsistency());
												mixedConfiguredRef.setSetNullDueInconsistency(
														manualConfiguredRefInfo.isSetNullDueInconsistency());
												mixedConfiguredRef.setIgnorableFields(
														manualConfiguredRefInfo.getIgnorableFields());
											}

											if (autoLoadedRefInfo.equals(mixedConfiguredRef)) {
												autoLoadedRefInfo.setConditionalFields(
														mixedConfiguredRef.getConditionalFields());

												autoLoadedRefInfo.setDefaultValueDueInconsistency(
														manualConfiguredRefInfo.getDefaultValueDueInconsistency());
												autoLoadedRefInfo.setSetNullDueInconsistency(
														manualConfiguredRefInfo.isSetNullDueInconsistency());

												autoLoadedRefInfo.setIgnorableFields(
														manualConfiguredRefInfo.getIgnorableFields());

												for (RefMapping map : autoLoadedRefInfo.getRefMapping()) {
													RefMapping configuredMap = mixedConfiguredRef.findRefMapping(
															map.getChildFieldName(), map.getParentFieldName());

													if (configuredMap == null) {
														throw new ForbiddenOperationException(
																"The mapping [" + map.getChildFieldName() + " : "
																		+ map.getParentFieldName()
																		+ "] was not found on configured mapping!");
													}

													map.setIgnorable(map.isIgnorable() ? configuredMap.isIgnorable()
															: map.isIgnorable());
													map.setDefaultValueDueInconsistency(
															configuredMap.getDefaultValueDueInconsistency());
													map.setSetNullDueInconsistency(
															configuredMap.isSetNullDueInconsistency());
												}
											}
										}
									}
								}
							}
						}
						// Check if there is a configured parent but not defined on the db schema

						if (utilities.listHasElement(this.getParents())) {

							for (ParentTable configuredParent : this.getParents()) {

								if (configuredParent.hasMapping()) {

									if (!this.getParentRefInfo().contains(configuredParent)) {
										configuredParent.setManualyConfigured(true);

										this.getParentRefInfo().add(configuredParent);
									}
								}
							}
						}

						if (this.hasParentRefInfo()) {
							// Find and exclude duplicated ref

							List<ParentTable> cleanList = new ArrayList<>();

							for (ParentTable ref : this.getParentRefInfo()) {

								if (!cleanList.contains(ref)) {
									cleanList.add(ref);
								}
							}

							this.setParentRefInfo(cleanList);
						}

						this.logDebug("LOADED PARENTS FOR TABLE '" + this.getTableName() + "'");
					}

					this.setParentsLoaded(true);
				} catch (SQLException e) {
					throw new DBException(e);
				}
			}
		}
	}

	default Boolean hasParents() {
		return utilities.listHasElement(this.getParents());
	}

	default void loadChildren(Connection conn) throws SQLException {

		synchronized (this) {

			List<ChildTable> childRefInfo;
			List<ForeignKeyColumn> foreignKeys;

			if (!this.isMustLoadChildrenInfo()) {
				return;
			}

			this.logDebug("LOADING CHILDREN FOR TABLE '" + this.getTableName() + "'");

			childRefInfo = new ArrayList<ChildTable>();

			this.setChildRefInfo(childRefInfo);

			foreignKeys = new DatabaseMetadataReader(conn).readExportedKeys(this.getSchema(),
					SQLUtilities.extractTableNameFromFullTableName(this.getTableName()));

			if (foreignKeys.isEmpty()) {
				this.logDebug("NO CHILDREN FOUND FOR TABLE '" + this.getTableName() + "'");
			} else {
				int i = 0;

				this.logDebug(
						"DISCOVERED '" + foreignKeys.size() + "' CHILDREN FOR TABLE '" + this.getTableName() + "'");

				for (ForeignKeyColumn foreignKey : foreignKeys) {
					String refCode = foreignKey.getKeyName();
					String childTableName = foreignKey.getChildTable().getName();
					ChildTable childTabConf;

					this.logDebug("CONFIGURING CHILD " + ++i + " [" + childTableName + "] FOR TABLE '"
							+ this.getTableName() + "'");

					childTabConf = ChildTable.init(childTableName, refCode, this);

					childTabConf.setParentTableConf(this);
					childTabConf.setParentConf(this.getParentConf());
					childTabConf.setSchema(foreignKey.getChildTable().getSchema());

					this.addChildMappingInfo(refCode, childTabConf, foreignKey.getChildColumn(),
							foreignKey.getParentColumn(), conn);

					this.logDebug("CHILDREN " + i + " [" + childTableName + "] FOR TABLE '" + this.getTableName()
							+ "' CONFIGURED");
				}

				this.logDebug("LOADED CHILDREN FOR TABLE '" + this.getTableName() + "'");
			}
		}

	}

	default void addChildMappingInfo(String refCode, ChildTable childTabConf, String childFieldName,
			String parentFieldName, Connection conn) throws DBException {

		TableConfiguration parentTabConf = this;

		this.initRefInfo(RefType.EXPORTED, refCode, childTabConf, childFieldName, parentTabConf, parentFieldName, conn);
	}

	default void addParentMappingInfo(String refCode, String childFieldName, ParentTableImpl parentTabConf,
			String parentFieldName, Connection conn) throws DBException {

		TableConfiguration childTabConf = this;

		this.initRefInfo(RefType.IMPORTED, refCode, childTabConf, childFieldName, parentTabConf, parentFieldName, conn);
	}

	default void initRefInfo(RefType refType, String refCode, TableConfiguration childTabConf, String childFieldname,
			TableConfiguration parentTabConf, String parentFieldName, Connection conn) throws DBException {

		String fieldName = null;
		Field field;
		Boolean ignorable;
		RefMapping map;
		RelatedTable ref = null;
		RelatedTable existingRef = null;

		if (refType.isImported()) {
			fieldName = childFieldname;
		} else {
			fieldName = parentFieldName;
		}

		field = utilities.findOnArray(this.getFields(), new Field(fieldName));

		if (field == null) {
			throw new ForbiddenOperationException(
					"The field '" + fieldName + "' was not found on '" + this.getTableName() + "' fields!!!");
		}

		ignorable = DBUtilities.isTableColumnAllowNull(this.getTableName(), this.getSchema(), fieldName, conn);

		map = RefMapping.fastCreate(childFieldname, parentFieldName);

		map.getChildField().setDataType(field.getDataType());
		map.getParentField().setDataType(field.getDataType());
		map.setIgnorable(ignorable);

		if (this.getParentRefInfo() == null) {
			this.setParentRefInfo(new ArrayList<>());
		}

		if (this.isMustLoadChildrenInfo() && this.getChildRefInfo() == null) {
			this.setChildRefInfo(new ArrayList<>());
		}

		if (refType.isImported()) {
			existingRef = utilities.findOnList(this.getParentRefInfo(), refCode);

			if (existingRef == null) {
				ref = (AbstractRelatedTable) parentTabConf;
				ref.setParentConf(this.getParentConf());
				ref.setMetadata(!ref.isConfigured());
				this.getParentRefInfo().add((ParentTable) ref);
			}

		} else {
			existingRef = utilities.findOnList(this.getChildRefInfo(), refCode);

			if (existingRef == null) {
				ref = (AbstractRelatedTable) childTabConf;

				ref.setRelatedTabConf(parentTabConf);
				ref.setParentConf(this.getParentConf());
				ref.setMetadata(!ref.isConfigured());

				this.getChildRefInfo().add((ChildTable) ref);
			}
		}

		try {

			if (ref != null) {
				ref.addMapping(map);
			}
		} catch (DuplicateMappingException e) {
		}
	}

	@JsonIgnore
	default Boolean existsSyncRecordClass(EtlSide side) {

		try {
			return this.generateEtlRecordClass(side) != null;
		} catch (ForbiddenOperationException e) {

			return false;
		}
	}

	default void generateRelatedPojoClass(EtlSide side, Boolean fullClass) {

		try {

			if (fullClass) {
				this.setEtlRecordClass(DatabaseEntityPOJOGenerator.generate(this, side));
			} else {
				this.setEtlRecordClass(DatabaseEntityPOJOGenerator.generateSkeleton(this, side));
			}
		} catch (ClassNotFoundException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		} catch (IOException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		} catch (SQLException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		}
	}

	default void generateSkeletonRecordClass(EtlSide side) {

		try {
			this.setEtlRecordClass(DatabaseEntityPOJOGenerator.generateSkeleton(this, side));
		} catch (ClassNotFoundException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		} catch (IOException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		} catch (SQLException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		}
	}

	@JsonIgnore
	@Override
	default String generateClassName() {
		return this.generateClassName(this.getTableName());
	}

	default String generateClassName(String tableName) {
		String[] nameParts = this.getTableName().split("\\.");
		String className;

		// Ignore the schema
		if (nameParts.length > 1) {
			tableName = nameParts[1];
		}

		nameParts = this.getTableName().split("_");

		className = utilities.capitalize(nameParts[0]);

		for (int i = 1; i < nameParts.length; i++) {
			className += utilities.capitalize(nameParts[i]);
		}

		return className + "VO";
	}

	@JsonIgnore
	default String generateRelatedSrcStageTableName() {
		return SqlIdentifiers.shorten(this.getTableName(), STAGE_TABLE_SRC_SUFIX);
	}

	@JsonIgnore
	default String generateRelatedProcessedRecordStageTableName() {
		return SqlIdentifiers.shorten(this.getTableName(), STAGE_TABLE_PROCESSED_SUFIX);
	}

	@JsonIgnore
	default String generateRelatedDstStageTableName() {
		return SqlIdentifiers.shorten(this.getTableName(), STAGE_TABLE_DST_SUFIX);
	}

	@JsonIgnore
	default String generateRelatedStageSrcUniqueKeysTableName() {
		return SqlIdentifiers.shorten(this.getTableName(), STAGE_TABLE_SRC_SUFIX + STAGE_TABLE_SRC_UNIQUE_KEYS_SUFIX);
	}

	@JsonIgnore
	default String generateRelatedStageDstUniqueKeysTableName() {
		return SqlIdentifiers.shorten(this.getTableName(), STAGE_TABLE_DST_SUFIX + STAGE_TABLE_DST_UNIQUE_KEYS);
	}

	@JsonIgnore
	default String generateFullSrcStageTableName() {
		return SqlIdentifiers.qualify(this.getSyncStageSchema(), this.generateRelatedSrcStageTableName());
	}

	@JsonIgnore
	default String generateFullProcessedRecordStageTableName() {
		return SqlIdentifiers.qualify(this.getSyncStageSchema(), this.generateRelatedProcessedRecordStageTableName());
	}

	@JsonIgnore
	default String generateFullDstStageTableName() {
		return SqlIdentifiers.qualify(this.getSyncStageSchema(), this.generateRelatedDstStageTableName());
	}

	default String generateFullTableName(Connection conn) throws DBException {
		return this.getSchema() + "." + this.getTableName();
	}

	default String generateFullTableNameWithAlias(Connection conn) throws DBException, ForbiddenOperationException {

		if (!this.hasAlias()) {
			throw new ForbiddenOperationException("No alias is defined for table " + this.getTableName());
		}

		return SqlIdentifiers.qualify(this.getSchema(), this.getTableName()) + " " + this.getTableAlias();
	}

	default String generateFullTableNameWithAlias() {

		if (!this.hasAlias()) {
			throw new ForbiddenOperationException("No alias is defined for table " + this.getTableName());
		}

		if (!this.hasSchema()) {
			throw new ForbiddenOperationException("No schema is defined for table" + this.getTableName());
		}

		return SqlIdentifiers.quoteIfNeeded(this.getSchema()) + "." + this.generateTableNameWithAlias();
	}

	default String generateTableNameWithAlias() {

		if (!this.hasAlias()) {
			throw new ForbiddenOperationException("No alias is defined for table " + this.getTableName());
		}

		return SqlIdentifiers.quoteIfNeeded(this.getTableName()) + " " + this.getTableAlias();
	}

	@JsonIgnore
	default String generateFullStageSrcUniqueKeysTableName() {
		return SqlIdentifiers.qualify(this.getSyncStageSchema(), this.generateRelatedStageSrcUniqueKeysTableName());
	}

	@JsonIgnore
	default String generateFullStageDstUniqueKeysTableName() {
		return SqlIdentifiers.qualify(this.getSyncStageSchema(), this.generateRelatedStageDstUniqueKeysTableName());
	}

	@JsonIgnore
	default Boolean existRelatedExportStageTable(Connection conn) {
		return this.existStageTable(this.generateRelatedSrcStageTableName(), conn);
	}

	default Boolean existRelatedDstStageTable(Connection conn) {
		return this.existStageTable(this.generateRelatedDstStageTableName(), conn);
	}

	default Boolean existRelatedProcessedRecordStageTable(Connection conn) {
		return this.existStageTable(this.generateRelatedProcessedRecordStageTableName(), conn);
	}

	default Boolean existRelatedStageSrcUniqueKeysTable(Connection conn) {
		return this.existStageTable(this.generateRelatedStageSrcUniqueKeysTableName(), conn);
	}

	default Boolean existRelatedStageDstUniqueKeysTable(Connection conn) {
		return this.existStageTable(this.generateRelatedStageDstUniqueKeysTableName(), conn);
	}

	default Boolean existStageTable(String stageTable, Connection conn) {
		String schema = this.getSyncStageSchema();
		String resourceType = DBUtilities.RESOURCE_TYPE_TABLE;

		try {

			return DBUtilities.isResourceExist(schema, null, resourceType, stageTable,
					this.getRelatedEtlConf().toStageConnection(conn));
		} catch (SQLException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		}
	}

	@JsonIgnore
	default Boolean isConfigured() {

		if (this.getRelatedEtlConf() == null) {
			throw new EtlConfException("The relatedEtlConf was not set!");
		}

		for (TableConfiguration tabConf : this.getRelatedEtlConf().getConfiguredTables()) {

			if (tabConf.getTableName().equals(this.getTableName())) {
				return true;
			}
		}

		return false;
	}

	@Override
	default void fullLoad(Connection conn) throws DBException {
		this.logDebug("Starting full load of table {}", this);

		if (this.getParentConf() == null) {
			throw new EtlConfException("The parentConf is not set for " + this);
		}

		this.tryToGenerateTableAlias(this.getRelatedEtlConf());

		synchronized (this) {

			try {

				if (this.isFullLoaded()) {
					return;
				}

				this.tryToLoadSchemaInfo(null, conn);

				if (!utilities.stringHasValue(this.getSchema())) {
					throw new EtlConfException("The schema for table could not be resolved " + this);
				}

				this.loadFields(conn);

				this.loadPrimaryKeyInfo(conn);

				this.loadParents(conn);
				this.loadChildren(conn);

				this.loadUniqueKeys(conn);

				this.loadAttDefinition(conn);

				if (this.getParentConf() instanceof EtlItemConfiguration) {
					EtlItemConfiguration parent = (EtlItemConfiguration) this.getParentConf();

					if (this.getAutoIncrementHandlingType() == null) {
						this.setAutoIncrementHandlingType(parent.getAutoIncrementHandlingType());
					}

					if (this.getPrimaryKeyInitialIncrementValue() == null) {
						this.setPrimaryKeyInitialIncrementValue(parent.getPrimaryKeyInitialIncrementValue());
					}
				}

				if (this.useConfiguredNativeAutoIncrement(conn)) {
					DBUtilities.setAutoIncrementValue(this.getSchema(), this.getTableName(),
							this.getPrimaryKey().retrieveSimpleKeyColumnName(),
							this.getPrimaryKeyInitialIncrementValue(), conn);
					this.setAutoIncrementId(true);
					this.setIncludePrimaryKeyOnInsert(false);
				} else if (this.overrideAutoIncrement()) {
					this.setAutoIncrementId(false);
					this.setIncludePrimaryKeyOnInsert(true);
				} else {
					this.setAutoIncrementId(this.useAutoIncrementId(conn));
				}

				if (!this.includePrimaryKeyOnInsert()) {

					// Force the inclusion of primaryKey if the table is not autoincrement or if it
					// uses shared pk
					if ((!this.isAutoIncrementId() || this.useSharedPKKey()
							|| this.getRelatedEtlConf().isDoNotTransformsPrimaryKeys())
							&& !(this instanceof EtlConfigurationTableConf)) {
						this.setIncludePrimaryKeyOnInsert(true);
					} else if (!this.isAutoIncrementId() && this.hasPK() && !this.getPrimaryKey().isCompositeKey()) {
						// A table of processed records keeps the key of the source
						this.setIncludePrimaryKeyOnInsert(true);
					}
				}

				if (this.hasExtraConditionForExtract()) {
					this.setExtraConditionForExtract(SQLUtilities
							.qualifyUnqualifiedSqlFields(this.getExtraConditionForExtract(), this.getTableName()));
				}

				if (this.hasExtraConditionForExtract()) {
					String tableName = Pattern.quote(this.getTableName());
					String tableAlias = this.getTableAlias();

					this.setExtraConditionForExtract(this.getExtraConditionForExtract().replaceAll(
							"(?<![\\w$.`\"])" + tableName + "\\.", Matcher.quoteReplacement(tableAlias + ".")));
				}

				this.loadOwnElements(null, conn);

				if (this.getQueryOrderingInfo() == null) {
					this.createDefaultOrderingInfo();
				}

				this.getRelatedEtlConf().addToFullLoadedTables(this);

				this.logDebug("Table full loaded: {}", this);

				this.setFullLoaded(true);
			} catch (SQLException e) {
				e.printStackTrace();

				throw new RuntimeException(e);
			}
		}
	}

	default void createDefaultOrderingInfo() {
		List<String> fields;
		EtlQueryOrderingInfo oInfo;

		if (!this.hasAlias()) {
			throw new EtlConfException("You cannot generate orderingInfo before alias is generated!");
		}

		if (this.getPrimaryKey() == null) {
			// Tables without primary key (e.g. tables only written to) have no default
			// ordering
			return;
		}

		fields = new ArrayList<>();

		for (Key f : this.getPrimaryKey().getFields()) {
			fields.add(SqlIdentifiers.quoteIfNeeded(f.generateAliasedColumn(this)));
		}

		oInfo = new EtlQueryOrderingInfo(fields, SqlOrderingType.ASC);

		this.setQueryOrderingInfo(oInfo);
	}

	default Boolean overrideAutoIncrement() {
		return this.getAutoIncrementHandlingType() != null
				&& this.getAutoIncrementHandlingType().isIgnoreSchemaDefinition();
	}

	/**
	 * A configured initial value takes precedence over manual ID generation when
	 * the empty destination table already generates its own IDs. Existing tables
	 * with records keep their current schema-defined sequence.
	 */
	default Boolean useConfiguredNativeAutoIncrement(Connection conn) throws DBException {
		return this.getPrimaryKeyInitialIncrementValue() != null && this.getPrimaryKeyInitialIncrementValue() > 0
				&& this.useAutoIncrementId(conn) && DBUtilities.isTableEmpty(this.generateSqlTableName(), conn);
	}

	default void addParent(ParentTable p) {

		if (!this.hasParents()) {
			this.setParents(new ArrayList<>());
		}

		if (!this.getParents().contains(p)) {
			this.getParents().add(p);
		}
	}

	default EtlItemConfiguration retrieveRelatedItemConf() {
		EtlItemConfiguration item = null;

		EtlDataConfiguration parent = this.getParentConf();

		while (parent != null && !(parent instanceof EtlItemConfiguration)) {
			parent = parent.getParentConf();
		}

		return item;
	}

	default String getParamValue(EtlDatabaseObject schemaInfoSrc, String paramName) {

		Object paramValue = null;

		if (schemaInfoSrc != null) {

			try {
				paramValue = schemaInfoSrc.getFieldValue(paramName);
			} catch (ForbiddenOperationException e) {
			}
		}

		if (paramValue == null && this.getRelatedEtlConf() != null) {
			paramValue = this.getRelatedEtlConf().getParamValue(paramName);
		}

		return paramValue != null ? paramValue.toString() : null;
	}

	/**
	 * @throws ForbiddenOperationException
	 */
	@Override
	default void tryToLoadSchemaInfo(EtlDatabaseObject schemaInfoSrc, Connection conn)
			throws DBException, ForbiddenOperationException, DatabaseResourceDoesNotExists {

		String[] tableNameParts;

		if (this.isTableNameInfoLoaded()) {
			return;
		}

		if (this.hasDynamicAlias() && schemaInfoSrc != null) {
			this.setTableAlias(SQLUtilities.tryToReplaceParamsInQuery(this.getAlias(), schemaInfoSrc));
		}

		tableNameParts = this.getTableName().split("\\.");

		if (tableNameParts.length == 1) {
		} else if (tableNameParts.length == 2) {
			this.setTableName(tableNameParts[1]);
			this.setSchema(tableNameParts[0]);
		} else {
			throw new ForbiddenOperationException("The table name " + this.getTableName() + " is malformed!");
		}

		if (this.hasSchema() && this.getSchema().startsWith("@")) {
			String normalizedSchema = SQLUtilities.normalizeQuery(this.getSchema());

			String param = utilities.removeFirsChar(normalizedSchema);

			Object paramValue = this.getParamValue(schemaInfoSrc, param);

			if (paramValue == null && !this.ignoreMissingParameters()) {
				throw new ForbiddenOperationException("You should configure the parameter '" + param + "'");
			}

			if (paramValue != null) {
				this.setSchema(paramValue.toString());
			}
		}

		if (this.getTableName().startsWith("@")) {
			String normalizedTableName = SQLUtilities.normalizeQuery(this.getTableName());

			String param = utilities.removeFirsChar(normalizedTableName);

			Object paramValue = this.getParamValue(schemaInfoSrc, param);

			if (paramValue == null && !this.ignoreMissingParameters()) {
				throw new ForbiddenOperationException("You should configure the parameter '" + param + "'");
			}

			if (paramValue != null) {
				this.setTableName(paramValue.toString());
			}
		}

	}

	/**
	 * @param conn
	 * @throws DBException
	 */
	default void loadFields(Connection conn) throws DBException {
		List<Field> flds = null;

		this.logDebug("Loading field for table " + this.getFullTableDescription());

		if (this.isFieldsLoaded()) {
			return;
		}

		try {
			flds = DBUtilities.getTableFields(this.getTableName(), this.getSchema(), conn);
		} catch (Exception e) {
			throw e;
		}

		this.setFields(new ArrayList<>());

		for (Field f : flds) {

			if (!this.isIgnorableField(f)) {
				this.getFields().add(f);
			}
		}

		this.logTrace("Fields for table " + this.getFullTableDescription() + " Loaded!");
	}

	default void loadAttDefinition(Connection conn) {
		int qtyAttrs = this.getFields().size();

		for (int i = 0; i < qtyAttrs - 1; i++) {
			Field field = this.getFields().get(i);

			field.setAttDefinedElements(AttDefinedElements.define(field.getName(), field.getDataType(), false, this));
		}

		Field field = this.getFields().get(qtyAttrs - 1);

		field.setAttDefinedElements(AttDefinedElements.define(field.getName(), field.getDataType(), true, this));

		this.generateSQLElemenets();
	}

	@Override
	default void fullLoad() throws DBException {

		synchronized (this) {
			OpenConnection connection = this.openConnection(this);

			try {
				this.fullLoad(connection);
				connection.markAsSuccessifullyTerminated();
			} finally {
				connection.finalizeConnection(this);
			}
		}
	}

	default ParentTable getSharedTableConf(Connection conn) {

		if (this.getSharedKeyRefInfo(conn) != null) {
			return this.getSharedKeyRefInfo(conn);
		}

		return null;
	}

	default ParentTable getSharedKeyRefInfo(Connection conn) {

		if (this.getSharePkWith() == null) {
			return null;
		} else if (this.hasParentRefInfo()) {

			for (ParentTable parent : this.getParentRefInfo()) {
				parent.setParentConf(this.getParentConf());

				if (parent.getTableName().equalsIgnoreCase(this.getSharePkWith())) {

					PrimaryKey pk;
					PrimaryKey refInfoKey;

					if (!parent.isFullLoaded()) {
						OpenConnection localConn = null;

						try {

							if (conn == null) {
								parent.fullLoad();
							} else {
								parent.fullLoad(conn);
							}

						} catch (DBException e) {
							throw new EtlExceptionImpl(e);
						} finally {
							this.finalizeConnection(localConn);
						}
					}

					pk = (PrimaryKey) parent.getPrimaryKey();

					refInfoKey = new PrimaryKey(parent);
					refInfoKey.setFields(parent.extractParentFieldsFromRefMapping());

					if (pk.hasSameFields(refInfoKey)) {
						return parent;
					}
				}
			}
		}

		throw new ForbiddenOperationException("The related table of shared pk " + this.getSharePkWith() + " of table "
				+ this.getTableName() + " is not listed in parents!");
	}

	default TableConfiguration findParentOnChildRefInfo(String parentTableName) {

		for (ChildTable ref : this.getChildRefInfo()) {

			if (parentTableName.equals(ref.getParentTableConf().getTableName())) {
				return ref.getParentTableConf();
			}
		}

		return null;
	}

	default EtlDatabaseObject find(String condition, Object[] params, Connection conn)
			throws DBException, ForbiddenOperationException {
		String sql = this.generateSelectFromQuery();

		sql += "WHERE " + condition;

		return DatabaseObjectDAO.find(this.getLoadHealper(), this.getEtlRecordClass(), sql, params, conn);
	}

	default ParentTable findParentRefInfoByField(String fieldName) {

		if (!this.hasParentRefInfo()) {
			return null;
		}

		for (ParentTable ref : this.getParentRefInfo()) {

			try {

				if (ref.getChildColumnOnSimpleMapping().equals(fieldName)) {
					return ref;
				}
			} catch (ForbiddenOperationException e) {
			}
		}

		return null;
	}

	default String generateFullTableNameOnSchema(String schema) {
		return schema + "." + this.getTableName();
	}

	default List<ParentTable> findAllRefToParent(String parentTableName) {

		List<ParentTable> references;

		if (!this.hasParentRefInfo()) {
			return null;
		}

		references = new ArrayList<>();

		for (ParentTable parent : this.getParentRefInfo()) {

			if (parentTableName.equals(parent.getTableName())) {
				references.add(parent);
			}
		}

		return references;
	}

	default List<ParentTable> findAllRefToParent(String parentTableName, String schema) {

		List<ParentTable> references;

		if (!this.hasParentRefInfo()) {
			return null;
		}

		references = new ArrayList<>();

		for (ParentTable parent : this.getParentRefInfo()) {

			if (parentTableName.equals(parent.getTableName()) && schema.equals(parent.getSchema())) {
				references.add(parent);
			}
		}

		return references;
	}

	@JsonIgnore
	default Boolean hasNoDateVoidedField() {
		return utilities.isStringIn(this.getTableName(), "note");
	}

	@JsonIgnore
	default Boolean hasNotDateChangedField() {
		return utilities.isStringIn(this.getTableName(), "obs");
	}

	/**
	 * Generates SQL condition using the {@link #uniqueKeys} fulfilled with related
	 * values from especific object
	 * 
	 * @param dbObject the object from where the condition values will be retrieved
	 *                 from
	 * @return a SQL condition
	 */
	@JsonIgnore
	default String generateUniqueKeysParametrizedCondition(EtlDatabaseObject dbObject) {
		String joinCondition = "";

		if (this.getUniqueKeys() == null) {
			return null;
		}

		for (int i = 0; i < this.getUniqueKeys().size(); i++) {

			String uniqueKeyJoinField = this.generateUniqueKeyConditionsFields(this.getUniqueKeys().get(i), dbObject);

			if (i > 0) {
				joinCondition += " OR ";
			}

			joinCondition += "(" + uniqueKeyJoinField + ")";
		}

		return joinCondition;
	}

	/**
	 * Generates SQL parametrized condition for {@link #uniqueKeys}
	 * 
	 * @return a parametrized SQL condition
	 */
	@JsonIgnore
	default String generateUniqueKeysParametrizedCondition() {
		String joinCondition = "";

		for (int i = 0; i < this.getUniqueKeys().size(); i++) {

			String uniqueKeyJoinField = this.generateUniqueKeyConditionsFields(this.getUniqueKeys().get(i));

			if (i > 0) {
				joinCondition += " OR ";
			}

			joinCondition += "(" + uniqueKeyJoinField + ")";
		}

		return joinCondition;
	}

	default String generateUniqueKeyConditionsFields(UniqueKeyInfo uniqueKey) {
		String joinFields = "";

		List<Key> uniqueKeyFields = uniqueKey.getFields();

		for (int i = 0; i < uniqueKeyFields.size(); i++) {

			if (i > 0) {
				joinFields += " AND ";
			}

			joinFields += SqlIdentifiers.quoteIfNeeded(uniqueKeyFields.get(i).getName()) + " = ? ";
		}

		return joinFields;
	}

	default String generateUniqueKeyConditionsFields(UniqueKeyInfo uniqueKey, EtlDatabaseObject dbObject) {
		String conditionFields = "";

		List<Key> uniqueKeyFields = uniqueKey.getFields();

		uniqueKey.loadValuesToFields(dbObject);

		for (int i = 0; i < uniqueKeyFields.size(); i++) {
			Field field;

			if (i > 0) {
				conditionFields += " AND ";
			}

			field = uniqueKeyFields.get(i);

			conditionFields += AttDefinedElements
					.defineSqlAtribuitionString(SqlIdentifiers.quoteIfNeeded(field.getName()), field.getValue());
		}

		return conditionFields;
	}

	default Boolean hasUniqueKeys() {
		return utilities.listHasElement(this.getUniqueKeys());
	}

	default Boolean useSimpleNumericPk() {
		return this.getPrimaryKey() != null && ((PrimaryKey) this.getPrimaryKey()).isSimpleNumericKey();
	}

	default Boolean useSimplePk() {
		return this.getPrimaryKey() != null && ((PrimaryKey) this.getPrimaryKey()).isSimpleNumericKey();
	}

	default Boolean useAutoIncrementId(Connection conn) throws DBException {

		if (this.getPrimaryKey() == null || this.getPrimaryKey().isCompositeKey()) {
			return false;
		}

		return DBUtilities.checkIfTableUseAutoIcrement(this.getSchema(), this.getTableName(), conn);
	}

	default List<ParentTable> getConditionalParents() {
		List<ParentTable> conditionalParents = null;

		if (this.hasParents()) {

			conditionalParents = new ArrayList<>();

			for (ParentTable p : this.getParents()) {

				if (p.hasConditionalFields()) {
					conditionalParents.add(p);
				}
			}
		}

		return conditionalParents;
	}

	default void generateSQLElemenets() {
		this.generateInsertSQLWithObjectId();
		this.generateInsertSQLWithoutObjectId();
		this.setUpdateSql(this.generateUpdateSQL());
	}

	default String generateFullFilledUpdateSql(EtlDatabaseObject obj) {

		String updateSQL;

		if (this.getPrimaryKey() == null) {

			if (this.getUniqueKeys() == null) {
				throw new ForbiddenOperationException("Impossible to generate update params, there is no primary key");
			}
		}

		updateSQL = "UPDATE " + this.getObjectName() + " SET ";

		for (Field field : this.getFields()) {
			AttDefinedElements attElements = field.getAttDefinedElements();

			updateSQL = utilities.concatStrings(updateSQL, attElements.getSqlUpdateDefinition(obj));
		}

		if (this.getPrimaryKey() != null) {
			obj.loadObjectIdData(this);

			updateSQL += " WHERE " + obj.getObjectId().parseToFilledStringConditionWithoutAlias();
		} else {
			List<UniqueKeyInfo> cloned = UniqueKeyInfo.cloneAllAndLoadValues(this.getUniqueKeys(), obj);

			updateSQL += " WHERE " + UniqueKeyInfo.parseToFilledStringConditionToAllWithoutAlias(cloned);
		}

		return updateSQL;
	}

	default Object[] generateInsertParamsWithObjectId(EtlDatabaseObject obj) {
		int qtyAttrs = this.getFields().size();

		Object[] params = new Object[qtyAttrs];

		for (int i = 0; i < this.getFields().size(); i++) {
			Field field = this.getFields().get(i);

			params[i] = obj.getFieldValue(field.getName());
		}

		return params;
	}

	default Object[] generateInsertParamsWithoutObjectId(EtlDatabaseObject obj) {
		int qtyAttrs = this.getFields().size() - this.getPrimaryKey().getFields().size();

		Object[] params = new Object[qtyAttrs];

		AttDefinedElements attElements;

		int i = 0;

		for (Field field : this.getFields()) {
			attElements = field.getAttDefinedElements();

			if (!attElements.isPartOfObjectId()) {
				params[i++] = obj.getFieldValue(field.getName());
			}
		}

		return params;
	}

	default void generateInsertSQLWithoutObjectId() {
		String insertSQLFieldsWithoutObjectId = "";
		String insertSQLQuestionMarksWithoutObjectId = "";

		for (Field field : this.getFields()) {
			AttDefinedElements attElements = field.getAttDefinedElements();

			if (!attElements.isPartOfObjectId()) {
				insertSQLFieldsWithoutObjectId = utilities.concatStrings(insertSQLFieldsWithoutObjectId,
						attElements.getSqlInsertFirstPartDefinition());

				insertSQLQuestionMarksWithoutObjectId = utilities.concatStrings(insertSQLQuestionMarksWithoutObjectId,
						attElements.getSqlInsertLastEndPartDefinition());
			}
		}

		this.setInsertSQLWithoutObjectId("INSERT INTO " + this.generateSqlTableName() + "("
				+ insertSQLFieldsWithoutObjectId + ") VALUES( " + insertSQLQuestionMarksWithoutObjectId + ");");

		this.setInsertSQLQuestionMarksWithoutObjectId(insertSQLQuestionMarksWithoutObjectId);
	}

	default void generateInsertSQLWithObjectId() {
		String insertSQLFieldsWithObjectId = "";
		String insertSQLQuestionMarksWithObjectId = "";

		for (Field field : this.getFields()) {
			AttDefinedElements attElements = field.getAttDefinedElements();

			insertSQLFieldsWithObjectId = utilities.concatStrings(insertSQLFieldsWithObjectId,
					attElements.getSqlInsertFirstPartDefinition());

			insertSQLQuestionMarksWithObjectId = utilities.concatStrings(insertSQLQuestionMarksWithObjectId,
					attElements.getSqlInsertLastEndPartDefinition());
		}

		this.setInsertSQLWithObjectId("INSERT INTO " + this.generateSqlTableName() + "(" + insertSQLFieldsWithObjectId
				+ ") VALUES( " + insertSQLQuestionMarksWithObjectId + ");");

		this.setInsertSQLQuestionMarksWithObjectId(insertSQLQuestionMarksWithObjectId);
	}

	@JsonIgnore
	default String generateUpdateSQL() {

		String updateSQL;

		if (this.getPrimaryKey() == null) {

			if (this.getUniqueKeys() == null) {
				throw new ForbiddenOperationException("Impossible to generate update params, there is no primary key");
			}
		}

		updateSQL = "UPDATE " + this.generateSqlTableName() + " SET ";

		for (Field field : this.getFields()) {
			AttDefinedElements attElements = field.getAttDefinedElements();

			updateSQL = utilities.concatStrings(updateSQL, attElements.getSqlUpdateDefinition());

		}

		if (this.getPrimaryKey() != null) {
			updateSQL += " WHERE " + this.getPrimaryKey().parseToParametrizedStringConditionWithoutAlias();
		} else {
			updateSQL += " WHERE "
					+ UniqueKeyInfo.parseToParametrizedStringConditionToAllWithoutAlias(this.getUniqueKeys());
		}

		return updateSQL;
	}

	@JsonIgnore
	default Object[] generateUpdateParams(EtlDatabaseObject obj) {
		int qtyAttrs;
		List<Key> keys = null;
		Object[] params;
		int i = 0;

		if (this.getPrimaryKey() == null && (this.getUniqueKeys() == null || this.getUniqueKeys().isEmpty())) {
			throw new ForbiddenOperationException("Impossible to generate update params, there is unique key defied");
		}

		qtyAttrs = this.getFields().size();

		if (this.getPrimaryKey() != null) {
			keys = this.getPrimaryKey().getFields();
		} else {
			keys = new ArrayList<>();

			for (UniqueKeyInfo key : this.getUniqueKeys()) {
				keys.addAll(key.getFields());
			}
		}

		params = new Object[qtyAttrs + keys.size()];

		for (i = 0; i < this.getFields().size(); i++) {
			Field field = this.getFields().get(i);

			params[i] = obj.getFieldValue(field.getName());
		}

		for (Key key : keys) {
			params[i++] = obj.getFieldValue(key.getName());
		}

		return params;

	}

	default String generateInsertValuesWithoutObjectId(EtlDatabaseObject obj) {
		String insertValuesWithObjectIdDefinition = "";

		AttDefinedElements attElements;

		for (Field field : this.getFields()) {
			attElements = field.getAttDefinedElements();

			if (!attElements.isPartOfObjectId()) {
				insertValuesWithObjectIdDefinition = utilities.concatStrings(insertValuesWithObjectIdDefinition,
						attElements.defineSqlInsertValue(obj));
			}
		}

		return insertValuesWithObjectIdDefinition;
	}

	default String generateInsertValuesWithObjectId(EtlDatabaseObject obj) {
		String insertValuesWithObjectIdDefinition = "";

		AttDefinedElements attElements;

		for (Field field : this.getFields()) {
			attElements = field.getAttDefinedElements();

			insertValuesWithObjectIdDefinition = utilities.concatStrings(insertValuesWithObjectIdDefinition,
					attElements.defineSqlInsertValue(obj));
		}

		return insertValuesWithObjectIdDefinition;
	}

	/**
	 * Generate a select columns content using the alias {@link #tableAlias}
	 * 
	 * @return
	 * @throws ForbiddenOperationException if the table does not have alias
	 */
	@JsonIgnore
	default String generateFullAliasedSelectColumns() throws ForbiddenOperationException {

		String fullSelectColumns = "";

		if (!this.hasAlias()) {
			throw new ForbiddenOperationException("No alias is defined for table " + this.getTableName());
		}

		if (this.getFields() == null) {
			throw new ForbiddenOperationException("Null Fields not allowed");
		}

		for (Field f : this.getFields()) {
			fullSelectColumns = utilities.concatStringsWithSeparator(fullSelectColumns,
					f.generateAliasedSelectColumn(this), ",\n");
		}

		if (this.useSharedPKKey()) {
			fullSelectColumns += "," + this.getSharedTableConf(null).generateFullAliasedSelectColumns();
		}

		return fullSelectColumns;
	}

	/**
	 * Generates the content for SELECT FROM clause content.
	 * 
	 * @return
	 */
	default String generateSelectFromClauseContent() {
		String fromClause = this.generateFullTableNameWithAlias();

		if (this.useSharedPKKey()) {
			fromClause += "\n INNER JOIN " + this.getSharedTableConf(null).generateFullTableNameWithAlias() + " ON "
					+ this.getSharedKeyRefInfo(null).generateJoinCondition();
		}

		return fromClause;
	}

	default Boolean hasSchema() {
		return utilities.stringHasValue(this.getSchema());
	}

	default List<FieldsMapping> tryToLoadJoinFields(TableConfiguration relatedTabConf, DataSourceSide dsSide,
			Connection conn) throws FieldAvaliableInMultipleDataSources, DBException {

		String dsName = this.determineDataSourceNameByDsSide(relatedTabConf, dsSide);

		EtlTransformTarget target = FastEtlTransformingTarget.fastCreate(this.getRelatedEtlConf(),
				this.retrieveAvaliableDataSources(conn));

		List<FieldsMapping> joinFields = new ArrayList<>();

		ParentTable ref = null;

		// Assuming that this data source is parent
		List<ParentTable> pInfo = relatedTabConf.findAllRefToParent(this.getTableName());
		boolean thisIsParent = utilities.listHasElement(pInfo);

		if (!thisIsParent) {
			// Assuming that this data source is child
			pInfo = this.findAllRefToParent(relatedTabConf.getTableName());
		}

		if (utilities.listHasElement(pInfo)) {

			if (utilities.listHasExactlyOneElement(pInfo)) {
				ref = pInfo.get(0);
			} else {
				throw new ForbiddenOperationException(
						"The mapping joinFields cannot be auto generated! Multiple references were found between "
								+ this.getTableName() + " And " + relatedTabConf.getTableName()
								+ ". Please define joinFields manually ");

			}
		} else {
			throw new MissingJoiningElementsException(this, relatedTabConf);
		}

		for (RefMapping map : ref.getRefMapping()) {
			String fieldOfThis = thisIsParent ? map.getParentField().getName() : map.getChildField().getName();
			String fieldOfRelated = thisIsParent ? map.getChildField().getName() : map.getParentField().getName();

			// When the related table is the data source, the srcField belongs to it
			String srcField = dsSide.otherIsDataSource() ? fieldOfRelated : fieldOfThis;
			String dstField = dsSide.otherIsDataSource() ? fieldOfThis : fieldOfRelated;

			joinFields.add(generateJoinMapping(srcField, dstField, target, dsName, conn));
		}

		return joinFields;
	}

	default String determineDataSourceNameByDsSide(TableConfiguration relatedTabConf, DataSourceSide dsSide) {

		String dsName = null;

		switch (dsSide) {
		case THIS_IS_DATA_SOURCE:
			dsName = this.getTableAlias();
			break;

		case OTHER_IS_DATA_SOURCE:
			dsName = relatedTabConf.getTableAlias();
			break;

		default:
			break;
		}
		return dsName;
	}

	default List<EtlDataSource> retrieveAvaliableDataSources(Connection conn) {
		return TableConfigurationUtils.retrieveAvaliableDataSourcesWithTable(this, conn);
	}

	default TableConfiguration retrieveConfiguredParentWithinTheSameEtl(TableConfiguration table) {
		TableConfiguration found = null;

		if (this instanceof TableDataSourceConfig) {
			JdbcTablePrimaryDataSourceConfiguration srcConf = ((TableDataSourceConfig) this)
					.getRelatedPrimaryDataSource().requireJdbc();

			found = retrieveConfiguredParentWithinTheSameSrcConf(table, srcConf);

			if (found == null && srcConf.hasParentItemConf()) {
				found = retrieveConfiguredParentWithinTheSameSrcConf(table, srcConf.getParentJdbcPrimaryDataSource());
			}
		} else if (this instanceof JdbcTablePrimaryDataSourceConfiguration) {

			if (((JdbcTablePrimaryDataSourceConfiguration) this).hasParentItemConf()) {
				found = retrieveConfiguredParentWithinTheSameSrcConf(table,
						((JdbcTablePrimaryDataSourceConfiguration) this).getParentJdbcPrimaryDataSource());
			}
		}

		return found;

	}

	default String generateConditionsFields(EtlDatabaseObject parentObject, List<FieldsMapping> joinFields,
			String joinExtraCondition) {
		String conditionFields = "";

		if (utilities.listHasElement(joinFields)) {

			for (int i = 0; i < joinFields.size(); i++) {

				FieldsMapping field;
				String dataSourceName = null;
				String dataSourceFieldName = null;
				String fullDataSourceFieldName = null;
				String fullTargetFieldName = null;
				String[] dataSourceFieldNameParts;

				if (i > 0) {
					conditionFields += " AND ";
				}

				field = joinFields.get(i);

				if (!field.hasSrcField()) {
					field.setSrcField(field.getDstField().split("\\.")[0]);
				}

				if (field.isManuallyConfigured()) {
					// Notice that on manual configured joining fields the dstField is the source of
					// data to be used to query the
					// related record and the srcField is the target

					fullTargetFieldName = this.tryToConvertFieldToAlias(field.getSrcField());

					fullDataSourceFieldName = field.getDstField();

				} else {
					fullDataSourceFieldName = field.getFullSrcField();
					fullTargetFieldName = field.getDstField();
				}

				dataSourceFieldNameParts = fullDataSourceFieldName.split("\\.");

				dataSourceName = dataSourceFieldNameParts.length > 1 ? dataSourceFieldNameParts[0] : null;

				dataSourceFieldName = dataSourceFieldNameParts[dataSourceFieldNameParts.length > 1 ? 1 : 0];

				if (parentObject != null) {
					Object value = dataSourceFieldName;

					try {

						if (dataSourceName != null
								&& !dataSourceName.equals(parentObject.getRelatedConfiguration().getAlias())) {
							throw new EtlExceptionImpl(
									"The declared field source within dstField " + field.getDstField()
											+ " differ from provided parent object name: " + parentObject);
						}

						value = parentObject.getFieldValue(dataSourceFieldName);
					} catch (ForbiddenOperationException e) {
						value = parentObject.getFieldValue(field.getDstFieldAsClassField());
					}

					conditionFields += AttDefinedElements.defineSqlAtribuitionString(fullTargetFieldName, value);
				} else {
					conditionFields += utilities.concatCondition(fullDataSourceFieldName, fullTargetFieldName, " = ");
				}

			}
		}

		if (utilities.stringHasValue(joinExtraCondition)) {
			conditionFields += " AND (" + joinExtraCondition + ")";
		}

		return utilities.stringHasValue(conditionFields) ? conditionFields : "1=1";
	}

	default String tryToConvertFieldToAlias(String fieldName) {
		String[] fieldParts = fieldName.split("\\.");

		if (fieldParts.length > 1) {
			return fieldName;
		} else if (this.containsField(fieldName)) {
			return this.getTableAlias() + "." + SqlIdentifiers.quoteIfNeeded(fieldName);
		}

		return fieldName;
	}

	default String generateJoinCondition(TableConfiguration joiningTable, List<FieldsMapping> joinFields,
			String joinExtraCondition) {
		String conditionFields = "";

		for (int i = 0; i < joinFields.size(); i++) {
			FieldsMapping field;

			if (i > 0) {
				conditionFields += " AND ";
			}

			field = joinFields.get(i);

			conditionFields += this.tryToConvertFieldToAlias(field.getSrcField()) + " = "
					+ joiningTable.tryToConvertFieldToAlias(field.getDstField());
		}

		if (utilities.stringHasValue(joinExtraCondition)) {
			conditionFields += " AND (" + joinExtraCondition + ")";
		}

		return conditionFields;
	}

	default TableConfiguration findFullConfiguredConfInAllRelatedTable(String fullTableName,
			List<Integer> alreadyCheckedObjects) {

		Integer identity;

		if (alreadyCheckedObjects == null) {
			throw new ForbiddenOperationException("The 'alreadyCheckedObjects' list should be not null!!!");
		}

		identity = System.identityHashCode(this);

		if (alreadyCheckedObjects.contains(identity)) {
			this.logTrace("Skipping verification of table '" + fullTableName + "' on table " + this.getFullTableName()
					+ "(" + System.identityHashCode(this) + ")");

			return null;
		}

		if (this.getFullTableName().equals(fullTableName) && this.isFullLoaded()) {
			return this;
		}

		this.logTrace("Finding Configured table '" + fullTableName + "' on Table '" + this.getFullTableName() + "("
				+ System.identityHashCode(this) + ")"
				+ (utilities.listHasElement(this.getParentRefInfoAsString())
						? " with Parents: [" + this.getParentRefInfoAsString() + "]"
						: ""));

		alreadyCheckedObjects.add(identity);

		if (this.hasParentRefInfo()) {

			for (ParentTable p : this.getParentRefInfo()) {
				TableConfiguration fullLoadedTable = p.findFullConfiguredConfInAllRelatedTable(fullTableName,
						alreadyCheckedObjects);

				if (fullLoadedTable != null) {
					return fullLoadedTable;
				}
			}
		}

		if (this.hasChildRefInfo()) {

			for (ChildTable p : this.getChildRefInfo()) {
				TableConfiguration fullLoadedTable = p.findFullConfiguredConfInAllRelatedTable(fullTableName,
						alreadyCheckedObjects);

				if (fullLoadedTable != null) {
					return fullLoadedTable;
				}
			}
		}

		return null;
	}

	default String getCatalog(Connection conn) throws DBException {

		try {
			return DatabaseDialects.of(conn).isMysql() ? this.getSchema() : conn.getCatalog();
		} catch (SQLException e) {
			throw new DBException(e);
		}
	}

	default void fullLoadAllRelatedTables(TableAliasesGenerator aliasGenerator, TableConfiguration related,
			Connection conn) throws DBException {

		if (this.isAllRelatedTablesFullLoaded()) {
			return;
		}

		if (this.hasParentRefInfo()) {

			for (ParentTable ref : this.getParentRefInfo()) {

				TableConfiguration existingConf = null;

				if (related != null) {
					existingConf = related.findFullConfiguredConfInAllRelatedTable(ref.getFullTableName(),
							new ArrayList<>());
				}

				if (existingConf == null) {
					existingConf = this.findFullConfiguredConfInAllRelatedTable(ref.getFullTableName(),
							new ArrayList<>());
				}

				ref.tryToGenerateTableAlias(aliasGenerator);

				if (existingConf != null) {
					ref.clone(existingConf, this, null, conn);

				} else {
					ref.fullLoad(conn);
				}
			}

			this.setAllRelatedTablesFullLoaded(true);
		}
	}

	default Boolean containsField(String fieldName) {

		if (!this.hasFields()) {
			return false;
		}

		for (Field f : this.getFields()) {

			if (f.getName().equals(fieldName) || f.generateAliasedColumn(this).equals(fieldName)) {
				return true;
			}
		}

		return false;
	}

	default Boolean isIgnorableField(Field field) {

		if (!this.hasIgnorableField()) {
			return false;
		}

		for (String ignorable : this.getIgnorableFields()) {

			if (field.getName().equals(ignorable)) {
				return true;
			}
		}

		return false;
	}

	default Boolean hasIgnorableField() {
		return utilities.listHasElement(this.getIgnorableFields());
	}

	/**
	 * Usually called after a call to {@link #fullLoad()}, allow the loading of own
	 * elements. Eg. the join fields,etc
	 */
	void loadOwnElements(EtlDatabaseObject schemaInfo, Connection conn) throws DBException;

	/**
	 * Generates a full dump select from query.
	 * 
	 * @return the generated select dump query
	 */
	default String generateSelectFromQuery() {
		String sql = " SELECT " + this.generateFullAliasedSelectColumns() + "\n";

		sql += " FROM " + this.generateSelectFromClauseContent() + "\n";

		return sql;
	}

	default Boolean checkIfFieldIsForeignKey(Field field) {

		if (!this.hasParentRefInfo()) {
			return false;
		}

		for (ParentTable p : this.getParentRefInfo()) {

			if (p.checkIfContainsRefMappingByChildName(field.getName())) {
				return true;
			}
		}

		return false;
	}

	default ParentTable getFieldIsRelatedParent(Field field) {

		if (!this.hasParentRefInfo()) {
			return null;
		}

		for (ParentTable p : this.getParentRefInfo()) {

			if (p.checkIfContainsRefMappingByChildName(field.getName())) {
				return p;
			}
		}

		return null;
	}

	default ParentTable findParentRefInfoByParentTable(String parentTable) {
		List<ParentTable> parents = this.findAllRefToParent(parentTable);

		if (utilities.listHasElement(parents)) {

			if (utilities.listHasExactlyOneElement(parents)) {
				return parents.get(0);
			}

			throw new EtlExceptionImpl("Multiple references to parent '" + parentTable + "' found within table '"
					+ this.getTableName() + "'");
		}

		return null;
	}

	default void tryToGenerateTableAlias(TableAliasesGenerator aliasGenerator) {

		synchronized (this) {

			if (this.hasAlias()) {
				return;
			}

			if (!this.useDynamicTableName()) {
				aliasGenerator.generateAliasForTable(this);
			}
		}
	}

	@Override
	default EtlDatabaseObject createRecordInstance() {
		EtlDatabaseObject record = EtlDataSource.super.createRecordInstance();

		if (this.useSharedPKKey()) {
			record.getSharedPkObj().setRelatedConfiguration(this.getSharedTableConf(null));
		}

		return record;
	}

	default Boolean hasObservationDateFields() {
		return utilities.listHasElement(this.getObservationDateFields());
	}

	default void addUniqueKey(UniqueKeyInfo uk) {

		if (!this.hasUniqueKeys()) {
			this.setUniqueKeys(new ArrayList<>());
		}

		if (!uk.isContained(this.getUniqueKeys())) {
			uk.setTabConf(this);

			this.getUniqueKeys().add(uk);
		} else {
			throw new ForbiddenOperationException(
					"The uk you are trying to add is already in the uk list for this table " + this.getTableName());
		}

	}

	default List<ParentTable> tryToCloneAllParentsForOtherTable(TableConfiguration tableToCloneTo, Connection conn)
			throws DBException {

		List<ParentTable> parents;

		if (!this.hasParents()) {
			return null;
		}

		parents = new ArrayList<>();

		for (ParentTable parentToCloneFrom : this.getParents()) {

			if (DBUtilities.isTableExists(tableToCloneTo.getSchema(), parentToCloneFrom.getTableName(), conn)) {
				ParentTable clonedParent = new ParentTableImpl();

				clonedParent.setParentConf(tableToCloneTo.getParentConf());
				clonedParent.setChildTableConf(tableToCloneTo);
				clonedParent.setTableName(parentToCloneFrom.getTableName());
				clonedParent.setSchema(tableToCloneTo.getSchema());
				clonedParent.setEtlSide(tableToCloneTo.requireEtlSide());
				clonedParent.setResolvedResource(tableToCloneTo.getResolvedResource());
				clonedParent.loadFields(conn);
				clonedParent.setConditionalFields(parentToCloneFrom.getConditionalFields());
				clonedParent.setDefaultValueDueInconsistency(parentToCloneFrom.getDefaultValueDueInconsistency());
				clonedParent.setSetNullDueInconsistency(parentToCloneFrom.isSetNullDueInconsistency());

				if (clonedParent.containsAllFields(parentToCloneFrom.parseMappingToParentFields())) {

					for (RefMapping map : parentToCloneFrom.getRefMapping()) {
						RefMapping clonedMap = map.clone();

						clonedMap.setParentTabConf((ParentTableImpl) clonedParent);

						clonedParent.addRefMapping(clonedMap);
					}
				}

				parents.add(clonedParent);
			}
		}

		return parents;
	}

	/**
	 * Checks if this table configuration has its own unique keys rather that the
	 * keys from the shared key parent
	 * 
	 * @return true if this table configuration has its own unique keys rather that
	 *         the keys from the shared key parent or false in contrary
	 */
	default Boolean hasItsOwnKeys() {

		if (!this.hasUniqueKeys()) {
			return false;
		}

		if (!this.useSharedPKKey()) {
			return true;
		}

		for (UniqueKeyInfo keyInfo : this.getUniqueKeys()) {

			if (this.containsAllFields(utilities.parseList(keyInfo.getFields(), Field.class))) {
				return true;
			}
		}

		return false;
	}

	default void generateStagingTables(Connection conn) throws DBException {

		synchronized (this.getTableName()) {
			this.logDebug("UPGRATING TABLE INFO [" + this.getTableName() + "]");

			if (!this.existRelatedExportStageTable(conn)) {
				this.logDebug("GENERATING RELATED STAGE TABLE FOR [" + this.getTableName() + "]");

				this.createRelatedSrcStageAreaTable(conn);

				this.logDebug("RELATED STAGE TABLE FOR [" + this.getTableName() + "] GENERATED");
			}

			if (!this.existRelatedDstStageTable(conn)) {
				this.logDebug("GENERATING RELATED DST STAGE TABLE FOR [" + this.getTableName() + "]");

				this.createRelatedDstSyncStage(conn);

				this.logDebug("RELATED DST STAGE TABLE FOR [" + this.getTableName() + "] GENERATED");
			}

			if (!this.existRelatedStageSrcUniqueKeysTable(conn)) {
				this.logDebug("GENERATING RELATED STAGE ORIGIN UNIQUE KEYS TABLE FOR [" + this.getTableName() + "]");

				this.createRelatedStageAreaSrcUniqueKeysTable(conn);

				this.logDebug("RELATED STAGE SRC UNIQUE KEYS TABLE FOR [" + this.getTableName() + "] GENERATED");
			}

			if (!this.existRelatedStageDstUniqueKeysTable(conn)) {
				this.logDebug("GENERATING RELATED STAGE DST UNIQUE KEYS TABLE FOR [" + this.getTableName() + "]");

				this.createRelatedSyncStageAreaDstUniqueKeysTable(conn);

				this.logDebug("RELATED STAGE DST UNIQUE KEYS TABLE FOR [" + this.getTableName() + "] GENERATED");
			}

			this.logDebug("THE PREPARATION OF TABLE '" + this.getTableName() + "' IS FINISHED!");

		}

	}

	default EtlConfigurationTableConf generateRelatedSrcStageTableConf(Connection conn) throws DBException {

		if (!this.existRelatedExportStageTable(conn)) {
			throw new ForbiddenOperationException("The table " + this.generateRelatedSrcStageTableName()
					+ " does not exists! Ensure that the DB_PREPARATION operation was executed!");
		}

		return this.generateRelatedStageTabConf(this.generateRelatedSrcStageTableName(), this.getSyncStageSchema(),
				conn);
	}

	default EtlConfigurationTableConf generateRelatedProcessedRecordStageTableConf(Connection conn) throws DBException {

		if (!this.existRelatedProcessedRecordStageTable(conn)) {
			throw new ForbiddenOperationException("The table " + this.generateRelatedProcessedRecordStageTableName()
					+ " does not exists! Ensure that the DB_PREPARATION operation was full executed!");
		}

		return this.generateRelatedStageTabConf(this.generateRelatedProcessedRecordStageTableName(),
				this.getSyncStageSchema(), conn);
	}

	default EtlConfigurationTableConf generateRelatedDstStageTableConf(Connection conn) throws DBException {

		if (!this.existRelatedDstStageTable(conn)) {
			throw new ForbiddenOperationException("The table " + this.generateRelatedDstStageTableName()
					+ " does not exists! Ensure that the DB_PREPARATION operation was full executed!");
		}

		return this.generateRelatedStageTabConf(this.generateRelatedDstStageTableName(), this.getSyncStageSchema(),
				conn);
	}

	default EtlConfigurationTableConf generateRelatedStageDstUniqueKeysTableConf(Connection conn) throws DBException {

		if (!this.existRelatedStageDstUniqueKeysTable(conn)) {
			throw new ForbiddenOperationException("The table " + this.generateRelatedStageDstUniqueKeysTableName()
					+ " does not exists! Ensure that the DB_PREPARATION operation was executed!");

		}

		return this.generateRelatedStageTabConf(this.generateRelatedStageDstUniqueKeysTableName(),
				this.getSyncStageSchema(), conn);
	}

	default EtlConfigurationTableConf generateRelatedStageSrcUniqueKeysTableConf(Connection conn) throws DBException {

		if (!this.existRelatedStageSrcUniqueKeysTable(conn)) {
			throw new ForbiddenOperationException("The table " + this.generateRelatedStageSrcUniqueKeysTableName()
					+ " does not exists! Ensure that the DB_PREPARATION operation was executed!");

		}

		return this.generateRelatedStageTabConf(this.generateRelatedStageSrcUniqueKeysTableName(),
				this.getSyncStageSchema(), conn);
	}

	default EtlConfigurationTableConf generateRelatedStageTabConf(String tableName, String schema, Connection conn)
			throws DBException {

		synchronized (tableName) {
			TableConfiguration tabConf = this.getRelatedEtlConf().findOnFullLoadedTables(tableName, schema);

			if (tabConf == null) {
				tabConf = new EtlConfigurationTableConf(tableName, this.getRelatedEtlConf());
			}

			if (!tabConf.isFullLoaded()) {
				tabConf.setParentConf(this.getParentConf());

				tabConf.fullLoad(conn);
			}

			return (EtlConfigurationTableConf) tabConf;
		}

	}

	default void createRelatedDstSyncStage(Connection conn) throws DBException {
		conn = this.getRelatedEtlConf().toStageConnection(conn);

		synchronized (lock) {

			if (!DBUtilities.isTableExists(this.getSyncStageSchema(), this.generateRelatedDstStageTableName(), conn)) {

				String sql = "";
				String notNullConstraint = "NOT NULL";
				String nullConstraint = "NULL";
				String endLineMarker = ",\n";

				String tableName = this.generateRelatedDstStageTableName();

				String fullTableName = SqlIdentifiers.qualify(this.getSyncStageSchema(), tableName);
				String checkCondition = "migration_status IN (-1,0,1,2,3,4)";
				String keyName;
				String indexName1;
				String indexFields1 = "stage_record_id, src_stage_table_name";
				String idxDefinition1;
				String indexName2;
				String indexFields2 = "stage_record_id, dst_table_name";
				String idxDefinition2;

				sql += "CREATE TABLE " + fullTableName + "(\n";
				sql += DBUtilities.generateTableAutoIncrementField("id", conn) + endLineMarker;
				sql += DBUtilities.generateTableBigIntField("stage_record_id", notNullConstraint, conn) + endLineMarker;
				sql += DBUtilities.generateTableVarcharField("dst_table_name", 250, notNullConstraint, conn)
						+ endLineMarker;
				sql += DBUtilities.generateTableVarcharField("dst_compacted_object_uk", 190, nullConstraint, conn)
						+ endLineMarker;
				sql += DBUtilities.generateTableVarcharField("src_stage_table_name", 100, notNullConstraint, conn)
						+ endLineMarker;
				sql += DBUtilities.generateTableVarcharField("etl_confing_id", 250, nullConstraint, conn)
						+ endLineMarker;
				sql += DBUtilities.generateTableVarcharField("conflict_resolution_type", 30, notNullConstraint, conn)
						+ endLineMarker;

				sql += DBUtilities.generateTableDateTimeField("last_sync_date", nullConstraint, conn) + endLineMarker;
				sql += DBUtilities.generateTableVarcharField("last_sync_try_err", 500, nullConstraint, conn)
						+ endLineMarker;
				sql += DBUtilities.generateTableNumericField("consistent", 1, nullConstraint, -1, conn) + endLineMarker;
				sql += DBUtilities.generateTableNumericField("migration_status", 1, nullConstraint, 1, conn)
						+ endLineMarker;

				sql += DBUtilities.generateTableDateTimeFieldWithDefaultValue("creation_date", conn) + endLineMarker;

				keyName = "CHK_" + tableName + "_MIG_STATUS".toUpperCase();

				sql += DBUtilities.generateTableCheckConstraintDefinition(keyName, checkCondition, conn)
						+ endLineMarker;

				sql += DBUtilities.generateTableUniqueKeyDefinition(tableName + "_unique_key_dst".toLowerCase(),
						"dst_compacted_object_uk", conn) + endLineMarker;

				sql += DBUtilities.generateTableUniqueKeyDefinition(tableName + "_unq_dst".toLowerCase(),
						"stage_record_id, src_stage_table_name, etl_confing_id, dst_table_name", conn) + endLineMarker;

				sql += DBUtilities.generateTablePrimaryKeyDefinition("id", tableName + "_pk", conn) + "\n";
				sql += ")";

				indexName1 = tableName + "_idx";
				idxDefinition1 = DBUtilities.generateIndexDefinition(fullTableName, indexName1, indexFields1, conn);

				indexName2 = tableName + "_src_rec_idx";
				idxDefinition2 = DBUtilities.generateIndexDefinition(fullTableName, indexName2, indexFields2, conn);

				BaseDAO.executeBatch(conn, sql, idxDefinition1, idxDefinition2);
			}

		}
	}

	default void createRelatedStageAreaSrcUniqueKeysTable(Connection conn) throws DBException {
		this.createRelatedSyncStageAreaUniqueKeysTable(this.generateRelatedStageSrcUniqueKeysTableName(),
				this.generateFullSrcStageTableName(), conn);
	}

	default void createRelatedSyncStageAreaDstUniqueKeysTable(Connection conn) throws DBException {
		this.createRelatedSyncStageAreaUniqueKeysTable(this.generateRelatedStageDstUniqueKeysTableName(),
				this.generateFullDstStageTableName(), conn);
	}

	default void createRelatedSyncStageAreaUniqueKeysTable(String tableName, String parentTableName, Connection conn)
			throws DBException {
		conn = this.getRelatedEtlConf().toStageConnection(conn);

		synchronized (lock) {

			if (!DBUtilities.isTableExists(this.getSyncStageSchema(), tableName, conn)) {

				String sql = "";
				String notNullConstraint = "NOT NULL";
				String nullConstraint = "NULL";
				String endLineMarker = ",\n";

				String uuid = utilities.removeCharactersOnString(UUID.randomUUID().toString(), "-");

				String fullTableName = SqlIdentifiers.qualify(this.getSyncStageSchema(), tableName);
				String indexName;
				String indexFields = "key_name, column_name, key_value";
				String idxDefinition;

				sql += "CREATE TABLE " + fullTableName + "(\n";
				sql += DBUtilities.generateTableAutoIncrementField("id", conn) + endLineMarker;
				sql += DBUtilities.generateTableBigIntField("stage_record_id", notNullConstraint, conn) + endLineMarker;
				sql += DBUtilities.generateTableVarcharField("key_name", 100, notNullConstraint, conn) + endLineMarker;
				sql += DBUtilities.generateTableVarcharField("column_name", 100, notNullConstraint, conn)
						+ endLineMarker;
				sql += DBUtilities.generateTableVarcharField("key_value", 100, nullConstraint, conn) + endLineMarker;
				sql += DBUtilities.generateTableDateTimeFieldWithDefaultValue("creation_date", conn) + endLineMarker;
				sql += DBUtilities.generateTableUniqueKeyDefinition(("unq_record_key_" + uuid).toLowerCase(),
						"stage_record_id, key_name, column_name", conn) + endLineMarker;
				sql += DBUtilities.generateTableForeignKeyDefinition(("parent_record_" + uuid).toLowerCase(),
						"stage_record_id", parentTableName, "id", conn) + endLineMarker;
				sql += DBUtilities.generateTablePrimaryKeyDefinition("id", tableName + "_pk", conn) + "\n";
				sql += ")";

				indexName = ("idx_" + uuid).toLowerCase();
				idxDefinition = DBUtilities.generateIndexDefinition(fullTableName, indexName, indexFields, conn);

				BaseDAO.executeBatch(conn, sql, idxDefinition);
			}
		}
	}

	default void createRelatedProcessedRecordStageAreaTable(Connection conn) throws DBException {

		synchronized (lock) {

			if (DBUtilities.isMySQLDB(conn) && !this.getRelatedEtlConf().isStageOnAnotherDatabase()) {
				String stageTableName = this.generateRelatedProcessedRecordStageTableName();
				String fullStageTableName;
				List<String> sql;

				if (DBUtilities.isTableExists(this.getSyncStageSchema(), stageTableName, conn)) {
					return;
				}

				fullStageTableName = this.generateFullProcessedRecordStageTableName();

				sql = new ArrayList<>();

				sql.add("CREATE TABLE " + fullStageTableName + " LIKE " + this.generateSqlTableName());

				if (!this.containsField("processing_status")) {
					sql.add("ALTER TABLE " + fullStageTableName + " ADD COLUMN processing_status "
							+ "ENUM('FULL_LOADED','PARTIALY_LOADED', 'NOT_LOADED_DUE_ERRORS', 'NOT_LOADED') "
							+ "NOT NULL");
				}

				if (!this.containsField("processing_status")) {
					sql.add("ALTER TABLE " + fullStageTableName + " ADD COLUMN processing_date DATETIME NOT NULL");
				}

				if (!this.containsField("processing_error")) {
					sql.add("ALTER TABLE " + fullStageTableName + " ADD COLUMN processing_error TEXT NULL");
				}

				if (!this.containsField("retry_count")) {
					sql.add("ALTER TABLE " + fullStageTableName + " ADD COLUMN retry_count INT NOT NULL DEFAULT 0");
				}

				if (!this.containsField("processing_status")) {
					sql.add("CREATE INDEX idx_" + stageTableName + "_processing_status " + "ON " + fullStageTableName
							+ "(processing_status)");
				}

				if (!this.containsField("retry_count")) {
					sql.add("CREATE INDEX idx_" + stageTableName + "_retry_count " + "ON " + fullStageTableName
							+ "(retry_count)");
				}

				BaseDAO.executeBatch(conn, sql.toArray(new String[0]));
			} else {

				if (!this.existRelatedProcessedRecordStageTable(conn)) {
					StageAreaStorageManager.createProcessedRecordStageTable(this, conn);
				}
			}
		}
	}

	default void createRelatedSrcStageAreaTable(Connection conn) throws DBException {
		conn = this.getRelatedEtlConf().toStageConnection(conn);

		synchronized (lock) {

			if (!DBUtilities.isTableExists(this.getSyncStageSchema(), this.generateRelatedSrcStageTableName(), conn)) {

				String tableName = this.generateRelatedSrcStageTableName();

				String sql = "";
				String notNullConstraint = "NOT NULL";
				String nullConstraint = "NULL";
				String endLineMarker = ",\n";
				String checkCondition = "migration_status IN (-1,0,1,2,3,4)";
				String keyName;
				String indexName;
				String indexFields = "record_origin_location_code";
				String idxDefinition;

				sql += "CREATE TABLE " + this.generateFullSrcStageTableName() + "(\n";
				sql += DBUtilities.generateTableAutoIncrementField("id", conn) + endLineMarker;
				sql += DBUtilities.generateTableVarcharField("record_origin_location_code", 100, notNullConstraint,
						conn) + endLineMarker;

				sql += DBUtilities.generateTableVarcharField("compacted_object_uk", 190, notNullConstraint, conn)
						+ endLineMarker;

				sql += DBUtilities.generateTableTextField("json", nullConstraint, conn) + endLineMarker;

				sql += DBUtilities.generateTableDateTimeField("last_sync_date", nullConstraint, conn) + endLineMarker;
				sql += DBUtilities.generateTableVarcharField("last_sync_try_err", 250, nullConstraint, conn)
						+ endLineMarker;
				sql += DBUtilities.generateTableDateTimeField("last_update_date", nullConstraint, conn) + endLineMarker;
				sql += DBUtilities.generateTableNumericField("consistent", 1, nullConstraint, -1, conn) + endLineMarker;
				sql += DBUtilities.generateTableNumericField("migration_status", 1, nullConstraint, 1, conn)
						+ endLineMarker;
				sql += DBUtilities.generateTableDateTimeFieldWithDefaultValue("creation_date", conn) + endLineMarker;

				sql += DBUtilities.generateTableDateTimeField("record_date_created", nullConstraint, conn)
						+ endLineMarker;
				sql += DBUtilities.generateTableDateTimeField("record_date_changed", nullConstraint, conn)
						+ endLineMarker;
				sql += DBUtilities.generateTableDateTimeField("record_date_voided", nullConstraint, conn)
						+ endLineMarker;

				keyName = ("CHK_" + this.generateRelatedSrcStageTableName() + "_MIG_STATUS").toLowerCase();

				sql += DBUtilities.generateTableCheckConstraintDefinition(keyName, checkCondition, conn)
						+ endLineMarker;

				sql += DBUtilities.generateTableUniqueKeyDefinition(tableName + "_unq_record_key".toLowerCase(),
						"compacted_object_uk, record_origin_location_code", conn) + endLineMarker;

				sql += DBUtilities.generateTablePrimaryKeyDefinition("id", tableName + "_pk", conn);
				sql += ")";

				indexName = tableName + "_location_idx";
				idxDefinition = DBUtilities.generateIndexDefinition(this.generateFullSrcStageTableName(), indexName,
						indexFields, conn);

				BaseDAO.executeBatch(conn, sql, idxDefinition);
			}
		}
	}

	default String generateLastUpdateDateInsertTriggerMonitor() {
		return this.getTableName() + "_date_changed_insert_monitor";
	}

	default String generateLastUpdateDateUpdateTriggerMonitor() {
		return this.getTableName() + "_date_changed_update_monitor";
	}

	default void createLastUpdateDateMonitorTrigger(Connection conn) throws SQLException {

		String insert;
		String update;

		if (!DBUtilities.isMySQLDB(conn)) {
			throw DatabaseDialects.of(conn).unsupported("the detection of changes with triggers");
		}

		insert = this.generateTriggerCode(this.generateLastUpdateDateInsertTriggerMonitor(), "INSERT");
		update = this.generateTriggerCode(this.generateLastUpdateDateUpdateTriggerMonitor(), "UPDATE");

		BaseDAO.executeBatch(conn, insert, update);
	}

	default String generateTriggerCode(String triggerName, String triggerEvent) {
		String sql = "";

		sql += "CREATE TRIGGER " + triggerName + " BEFORE " + triggerEvent + " ON " + this.getTableName() + "\n";
		sql += "FOR EACH ROW\n";
		sql += "	BEGIN\n";
		sql += "	UPDATE " + this.generateFullSrcStageTableName() + " SET last_update_date = CURRENT_TIMESTAMP();\n";
		sql += "	END;\n";

		return sql;
	}

	default Boolean isExistRelatedTriggers(Connection conn) throws SQLException {
		return DBUtilities.isResourceExist(this.getSchema(), this.getTableName(), DBUtilities.RESOURCE_TYPE_TRIGGER,
				this.generateLastUpdateDateInsertTriggerMonitor(), conn);
	}

	default long getExtremeRecord(Engine<? extends EtlDatabaseObject> engine, SqlFunctionType function, Connection conn)
			throws DBException {

		JdbcTablePrimaryDataSourceConfiguration srcConf = null;
		EtlDatabaseObjectSearchParams searchParams;

		if (this instanceof JdbcTablePrimaryDataSourceConfiguration) {
			srcConf = (JdbcTablePrimaryDataSourceConfiguration) this;
		} else {
			srcConf = this.cloneToSrcConf(engine.getEtlItemConfiguration(), conn);
		}

		searchParams = new EtlDatabaseObjectSearchParams(srcConf, null);

		return searchParams.retrieveExtremeRecord(function, conn);

	}

	default JdbcTablePrimaryDataSourceConfiguration cloneToSrcConf(EtlItemConfiguration relatedItemConf,
			Connection conn) throws DBException {
		JdbcTablePrimaryDataSourceConfiguration srcConf = new JdbcTablePrimaryDataSourceConfiguration();

		srcConf.copyFromOther(this, null, relatedItemConf, conn);

		return srcConf;
	}

	default long getMinRecordId(Engine<? extends EtlDatabaseObject> engine, Connection conn) throws DBException {
		return this.getExtremeRecord(engine, SqlFunctionType.MIN, conn);
	}

	default long getMaxRecordId(Engine<? extends EtlDatabaseObject> engine, Connection conn) throws DBException {
		return this.getExtremeRecord(engine, SqlFunctionType.MAX, conn);
	}

	ActionOnEtlIssue inconsistencyBehavior();

	default boolean autoGenerateDataModelForParents() {
		return this.getRelatedEtlConf().autoGenerateDataModelForParents();
	}

	@Override
	default TableConfiguration retrieveRelatedTableConf() {
		return this;
	}

	static FieldsMapping generateJoinMapping(String srcField, String dstField, EtlTransformTarget target, String dsName,
			Connection conn)
			throws InvalidDataSourceOnFieldDefifitionException, FieldAvaliableInMultipleDataSources, DBException {

		FieldsMapping fm;

		if (utilities.stringHasValue(dsName)) {
			fm = FieldsMapping.fastCreate(target, srcField, dsName, dstField, conn);
		} else {
			fm = FieldsMapping.fastCreate(target, srcField, dstField, conn);
		}

		return fm;
	}

	public static TableConfiguration retrieveConfiguredParentWithinTheSameSrcConf(TableConfiguration table,
			JdbcTablePrimaryDataSourceConfiguration srcConf) {

		if (srcConf != null) {

			if (srcConf.getTableName().equals(table.getTableName())) {
				return srcConf;
			} else {

				if (srcConf.hasAuxExtractTable()) {

					for (AuxExtractTable aux : srcConf.getAuxExtractTable()) {

						if (aux.getTableName().equals(table.getTableName())) {
							return aux;
						}
					}
				}
			}
		}

		return null;
	}

	static String generateInsertDump(List<EtlDatabaseObject> objects) throws DBException {
		String sql;
		String values = "";

		if (utilities.listHasNoElement(objects)) {
			return null;
		}

		sql = objects.get(0).getInsertSQLWithObjectId().split("VALUES")[0];

		sql += " VALUES";

		sql = sql.toLowerCase();

		for (int i = 0; i < objects.size(); i++) {

			values += "(" + objects.get(i).generateInsertValuesWithObjectId() + "),";
		}

		return utilities.removeLastChar(values);
	}
}
