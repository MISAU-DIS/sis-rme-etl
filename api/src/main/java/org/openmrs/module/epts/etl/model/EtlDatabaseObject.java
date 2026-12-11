package org.openmrs.module.epts.etl.model;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.openmrs.module.epts.etl.common.model.EtlStageRecordVO;
import org.openmrs.module.epts.etl.conf.GenericTableConfiguration;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.conf.Key;
import org.openmrs.module.epts.etl.conf.ParentTableImpl;
import org.openmrs.module.epts.etl.conf.PrimaryKey;
import org.openmrs.module.epts.etl.conf.RefMapping;
import org.openmrs.module.epts.etl.conf.UniqueKeyInfo;
import org.openmrs.module.epts.etl.conf.datasource.JdbcTablePrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.PrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlSrcConf;
import org.openmrs.module.epts.etl.conf.interfaces.MainJoiningEntity;
import org.openmrs.module.epts.etl.conf.interfaces.ParentTable;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.types.ConflictResolutionType;
import org.openmrs.module.epts.etl.etl.model.EtlLoadStatus;
import org.openmrs.module.epts.etl.etl.model.EtlStatus;
import org.openmrs.module.epts.etl.etl.model.stage.EtlStageAreaObject;
import org.openmrs.module.epts.etl.etl.model.stage.EtlStageObjectInfo;
import org.openmrs.module.epts.etl.exceptions.ConflictWithRecordAlreadyLoadedRecordException;
import org.openmrs.module.epts.etl.exceptions.ConflictWithRecordNotYetAvaliableException;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.EtlException;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.exceptions.MissingFieldException;
import org.openmrs.module.epts.etl.exceptions.ParentNotYetMigratedException;
import org.openmrs.module.epts.etl.exceptions.RecordNotFoundException;
import org.openmrs.module.epts.etl.model.base.BaseDAO;
import org.openmrs.module.epts.etl.model.base.EtlObject;
import org.openmrs.module.epts.etl.model.pojo.generic.DatabaseObjectDAO;
import org.openmrs.module.epts.etl.model.pojo.generic.EtlObjectConfiguration;
import org.openmrs.module.epts.etl.model.pojo.generic.Oid;
import org.openmrs.module.epts.etl.utilities.AttDefinedElements;
import org.openmrs.module.epts.etl.utilities.DateAndTimeUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.InconsistentStateException;

/**
 * This interface represent any Database Entity class subject of synchronization
 * records.
 *
 * @author jpboane
 */
public interface EtlDatabaseObject extends EtlObject {

	public static final int CONSISTENCE_STATUS = 1;
	public static final int INCONSISTENCE_STATUS = -1;

	List<EtlDatabaseObject> getChildObjects();

	void setChildObjects(List<EtlDatabaseObject> childObjs);

	List<EtlDatabaseObject> getDestinationObjects();

	void setDestinationObjects(List<EtlDatabaseObject> destinationObjects);

	EtlStageObjectInfo getEtlStageObjectInfo();

	void setEtlStageObjectInfo(EtlStageObjectInfo etlStageObjectInfo);

	Oid getObjectId();

	void setObjectId(Oid objectId);

	List<EtlDatabaseObjectUniqueKeyInfo> getUniqueKeysInfo();

	void setUniqueKeysInfo(List<EtlDatabaseObjectUniqueKeyInfo> uniqueKeysInfo);

	/**
	 * If the {@link #getRelatedConfiguration()} is instance of
	 * {@link MainJoiningEntity} then the objects related to tables presents on
	 * {@link MainJoiningEntity#getJoiningTable()} will be placed on this field.
	 */
	List<EtlDatabaseObject> getAuxLoadObject();

	void setAuxLoadObject(List<EtlDatabaseObject> auxLoadObjects);

	Object[] getInsertParamsWithoutObjectId();

	String getInsertSQLWithoutObjectId();

	Object[] getInsertParamsWithObjectId();

	String getInsertSQLWithObjectId();

	String getUpdateSQL();

	Object[] getUpdateParams();

	String getInsertSQLQuestionMarksWithObjectId();

	void setInsertSQLQuestionMarksWithObjectId(String insertQuestionMarks);

	String getInsertSQLQuestionMarksWithoutObjectId();

	void setInsertSQLQuestionMarksWithoutObjectId(String insertQuestionMarks);

	String getUuid();

	void setUuid(String uuid);

	EtlDatabaseObject getSharedPkObj();

	void setSharedPkObj(EtlDatabaseObject sharedPkObj);

	EtlInfo getEtlInfo();

	void setEtlInfo(EtlInfo info);

	EtlStageRecordVO getRelatedSyncInfo();

	void setRelatedSyncInfo(EtlStageRecordVO relatedSyncInfo);

	void setParentToNull(ParentTableImpl refInfo);

	Date getDateChanged();

	Date getDateVoided();

	Date getDateCreated();

	boolean isLoadedFromDb();

	void setLoadedFromDb(boolean loadedFromDb);

	default EtlObjectConfiguration getRelatedConfiguration() {
		return null;
	}

	default void setRelatedConfiguration(EtlObjectConfiguration config) {
	}

	default boolean isInEtlProcess() {
		return this.getEtlInfo() != null;
	}

	default boolean isSrcObject() {
		return this.getRelatedConfiguration() instanceof EtlSrcConf;
	}

	default boolean isDstObject() {
		return this.getRelatedConfiguration() instanceof EtlDestinationConfiguration;
	}

	void refreshLastSyncDateOnOrigin(TableConfiguration tableConfiguration, String recordOriginLocationCode,
			Connection conn);

	void refreshLastSyncDateOnDestination(TableConfiguration tableConfiguration, String recordOriginLocationCode,
			Connection conn);

	EtlDatabaseObject createACopy();

	default EtlException getEtlDefaultEtlException() {

		if (this.isInEtlProcess()) {

			if (this.getEtlInfo().hasExceptionOnEtl()) {
				return this.getEtlInfo().getExceptionOnEtl();
			}
		} else if (this.hasDestinationRecordsRecursively()) {

			for (EtlDatabaseObject dst : this.getDestinationObjectsRecursively()) {

				if (dst.isInEtlProcess()) {

					if (dst.getEtlInfo().hasExceptionOnEtl()) {
						return dst.getEtlInfo().getExceptionOnEtl();
					}
				}
			}
		}

		return null;
	}

	/**
	 * Load the destination parents id to this object
	 *
	 * @param conn
	 * @throws DBException
	 */
	void loadDestParentInfo(TableConfiguration tableInfo, String recordOriginLocationCode, Connection conn)
			throws ParentNotYetMigratedException, DBException;

	String generateInsertValuesWithoutObjectId();

	String generateInsertValuesWithObjectId();

	void save(TableConfiguration syncTableInfo, ConflictResolutionType onConflict, Connection conn) throws DBException;

	void save(TableConfiguration syncTableInfo, Connection conn) throws DBException;

	void update(TableConfiguration syncTableInfo, Connection conn) throws DBException;

	boolean hasParents();

	Object getParentValue(String parentFieldName);

	@Override
	String generateTableName();

	String generateFullFilledUpdateSql();

	/**
	 * Consolidate data for database consistency
	 * <p>
	 * The consolidation consist on re-arranging foreign keys between records from
	 * different tables
	 * <p>
	 * Because the consolidation process would be in cascade mode, each
	 * consolidation is imediatily commited to t@Override he dadabase
	 *
	 * @param tableInfo
	 * @param conn
	 * @throws InconsistentStateException
	 * @throws DBException
	 */
	void consolidateData(TableConfiguration tableInfo, Connection conn) throws InconsistentStateException, DBException;

	/**
	 * Resolve the inconsistency of a dstRecord
	 * <p>
	 * The resolution consists on checking if all parent of this records are present
	 * in data base. If not then this dstRecord will be moved to staging area and
	 * all its children will be moved in cascade
	 *
	 * @param tableInfo
	 * @param conn
	 * @throws InconsistentStateException
	 * @throws DBException
	 */
	void resolveInconsistence(TableConfiguration tableInfo, Connection conn)
			throws InconsistentStateException, DBException;

	EtlStageRecordVO retrieveRelatedSyncInfo(TableConfiguration tableInfo, String recordOriginLocationCode,
			Connection conn) throws DBException;

	EtlDatabaseObject retrieveParentInDestination(Integer parentId, String recordOriginLocationCode,
			TableConfiguration parentTableConfiguration, boolean ignorable, Connection conn)
			throws ParentNotYetMigratedException, DBException;

	String generateMissingInfo(Map<ParentTableImpl, Integer> missingParents);

	void remove(Connection conn) throws DBException;

	Map<ParentTableImpl, Integer> loadMissingParents(TableConfiguration tableInfo, Connection conn) throws DBException;

	void removeDueInconsistency(TableConfiguration syncTableInfo, Map<ParentTableImpl, Integer> missingParents,
			Connection conn) throws DBException;

	void changeParentValue(ParentTable refInfo, EtlDatabaseObject newParent);

	void changeObjectId(TableConfiguration abstractTableConfiguration, Connection conn) throws DBException;

	void changeParentForAllChildren(EtlDatabaseObject newParent, TableConfiguration syncTableInfo, Connection conn)
			throws DBException;

	default boolean hasValuedObjectId() {
		return this.getObjectId() != null && this.getObjectId().hasFildsFilled();
	}

	/**
	 * Check if this dstRecord has exactily the same values in all fields with a
	 * given object
	 *
	 * @param srcObj
	 * @return true if this dstRecord has exactily the same values in all fields
	 *         with the given object
	 */
	boolean hasExactilyTheSameDataWith(EtlDatabaseObject srcObj);

	void fastCreateSimpleNumericKey(long i);

	void loadWithDefaultValues(Connection srcConn, Connection dstConn) throws DBException;

	/**
	 * Checks if there are recursive relashioship between the
	 * {@link #getRelatedConfiguration()} and the one passed by parameter
	 *
	 * @param otherTabConf the related configuration against what the recursive
	 *                     relationship will be checked
	 * @param conn
	 * @return true if the recursive relationship can be resolved
	 * @throws ForbiddenOperationException
	 * @throws DBException
	 */
	default boolean checkIfAllRelationshipCanBeresolved(TableConfiguration otherTabConf, Connection conn)
			throws DBException, ForbiddenOperationException {

		TableConfiguration thisTabConf;

		if (otherTabConf.getDefaultObject(conn) != null) {
			return true;
		}

		if (this.getRelatedConfiguration() == null) {
			throw new ForbiddenOperationException("The related table configuration is not set");
		}

		thisTabConf = this.getRelatedConfiguration().requireRelatedTableConf();

		if (!thisTabConf.isFullLoaded()) {
			thisTabConf.fullLoad(conn);
		}

		if (utils.listHasElement(thisTabConf.getParentRefInfo())) {

			for (ParentTable ref : thisTabConf.getParentRefInfo()) {

				// Recursive relashionship
				if (ref.getTableName().equals(otherTabConf.getTableName())) {
					return false;
				}
			}
		}

		return true;
	}

	default EtlDatabaseObject findOnDB(TableConfiguration tabConf, Connection conn)
			throws DBException, ForbiddenOperationException {
		Oid pk = this.getObjectId();
		String sql;

		pk.setTabConf(tabConf);

		sql = tabConf.generateSelectFromQuery();

		sql += " WHERE " + pk.parseToParametrizedStringConditionWithAlias();

		return BaseDAO.find(tabConf.getLoadHealper(), tabConf.getEtlRecordClass(), sql, pk.parseValuesToArray(), conn);
	}

	/**
	 * Load the objectId info
	 *
	 * @param tabConf the table configuration
	 */
	default void loadObjectIdData(EtlObjectConfiguration configuration) {

		if (configuration.getPrimaryKey() != null) {

			if (!(configuration.getPrimaryKey() instanceof PrimaryKey)) {
				throw new ForbiddenOperationException(
						"The primary key of '" + configuration.getObjectName() + "' is not a PrimaryKey");
			}

			this.setObjectId(((PrimaryKey) configuration.getPrimaryKey()).generateOid(this));

			this.getObjectId().setFullLoaded(true);
		}
	}

	default void loadObjectIdData(TableConfiguration tabConf) {
		this.loadObjectIdData((EtlObjectConfiguration) tabConf);
	}

	default void loadObjectIdData(EtlObjectConfiguration configuration, Object keyValue) {

		if (configuration.getPrimaryKey() instanceof PrimaryKey
				&& ((PrimaryKey) configuration.getPrimaryKey()).isSimpleKey()) {
			this.loadObjectIdData(configuration);

			this.getObjectId().asSimpleKey().setValue(keyValue);
			this.tryToReplaceFieldValueWithKeyValue(this.getObjectId().asSimpleKey());

		} else {
			throw new ForbiddenOperationException("Method not allowed for complex PK!");
		}
	}

	default void loadObjectIdData(TableConfiguration tabConf, Object keyValue) {
		this.loadObjectIdData((EtlObjectConfiguration) tabConf, keyValue);
	}

	default void loadObjectIdData() throws ForbiddenOperationException {
		EtlObjectConfiguration configuration = this.getRelatedConfiguration();

		if (configuration == null) {
			throw new ForbiddenOperationException("The related object configuration is not specified!");
		}

		this.loadObjectIdData(configuration);
	}

	/**
	 * Check if all fields from a given parent has value or not
	 *
	 * @param refInfo the parent info to check
	 * @return true if all the field from a given parent are not empty or false in
	 *         there is at least one empty field
	 */
	default boolean hasAllPerentFieldsFilled(ParentTable refInfo) {

		for (RefMapping map : refInfo.getRefMapping()) {

			if (this.getFieldValue(map.getChildFieldName()) == null) {
				return false;
			}
		}

		return true;
	}

	default boolean hasAuxLoadObject() {
		return utils.listHasElement(this.getAuxLoadObject());
	}

	/**
	 * Check this dstRecord has at least one uniqueKey with all fields filled
	 *
	 * @param refInfo the parent info to check
	 * @return true if has at least one uniqueKey with all fields filled or false in
	 *         all the unikeKeys has at least one empty field
	 */
	default boolean hasAtLeastOnUniqueKeyWIthAllFieldsFilled() {

		TableConfiguration tabConf;

		if (!this.hasRelatedConfiguration()) {
			throw new ForbiddenOperationException("The related configuration is not defined!");
		}

		tabConf = this.getRelatedConfiguration().requireRelatedTableConf();

		if (!tabConf.hasUniqueKeys()) {
			throw new ForbiddenOperationException(
					"The related configuration " + tabConf.getTableName() + " has no uniqueKey");
		}

		for (UniqueKeyInfo uk : tabConf.getUniqueKeys()) {
			boolean allFiled = true;

			for (Key key : uk.getFields()) {

				if (this.getFieldValue(key.getName()) == null) {
					allFiled = false;

					break;
				}
			}

			if (allFiled) {
				return true;
			}
		}

		return false;
	}

	default boolean hasSrcRelatedObject() {
		return this.getEtlInfo() != null;
	}

	void copyFrom(EtlDatabaseObject parentRecordInOrigin);

	/**
	 * Retrive values for all {@link TableConfiguration#getUniqueKeys()} fields. The
	 * values follow the very same sequence defined with
	 * {@link TableConfiguration#getUniqueKeys()}
	 *
	 * @param tableConfiguration the {@link TableConfiguration} from where the
	 *                           {@link TableConfiguration#getUniqueKeys()} will be
	 *                           retrieved from
	 * @return values for all {@link TableConfiguration#getUniqueKeys()} field.
	 * @throws ForbiddenOperationException if one or more fields in any key have
	 *                                     null value
	 */
	default Object[] getUniqueKeysFieldValues(TableConfiguration tableConfiguration)
			throws ForbiddenOperationException {

		List<Object> values;

		if (!tableConfiguration.isFullLoaded()) {

			try {
				tableConfiguration.fullLoad();
			} catch (DBException e) {
				throw new EtlExceptionImpl(e) {

					private static final long serialVersionUID = 6237531946353999983L;
				};
			}
		}

		values = new ArrayList<>();

		for (UniqueKeyInfo uniqueKey : tableConfiguration.getUniqueKeys()) {
			Object[] fieldValues = new Object[uniqueKey.getFields().size()];

			for (int i = 0; i < uniqueKey.getFields().size(); i++) {
				Field f = uniqueKey.getFields().get(i);

				Object fv = null;

				try {
					fv = this.getFieldValue(f.getName());
				} catch (ForbiddenOperationException e) {
					fv = this.getFieldValue(f.getNameAsClassAtt());
				}

				if (fv == null) {
					throw new ForbiddenOperationException("On or more fields of key [" + uniqueKey + "] has no value.");
				}

				fieldValues[i] = fv;
			}

			values.addAll(utils.parseArrayToList(fieldValues));
		}

		return utils.parseListToArray(values);
	}

	default boolean hasSharedPkObj() {
		return this.getSharedPkObj() != null;
	}

	default UniqueKeyInfo getUniqueKeyInfo(UniqueKeyInfo keyToFind) {

		if (this.hasUniqueKeys()) {

			for (UniqueKeyInfo key : this.getUniqueKeysInfo()) {

				if (keyToFind.equals(key)) {
					return key;
				}
			}
		}

		return null;
	}

	default boolean hasUniqueKeys() {
		return utils.listHasElement(this.getUniqueKeysInfo());
	}

	default boolean hasRelatedConfiguration() {
		return this.getRelatedConfiguration() != null;
	}

	/**
	 * Retrive values for all fields in any unique key.
	 *
	 * @param uniqueKeyFields the list of fields in a unique key
	 * @return values for all fields in a unique key.
	 * @throws ForbiddenOperationException if one or more fields in any key have
	 *                                     null value
	 */
	default Object[] getUniqueKeysFieldValues(UniqueKeyInfo uniqueKey) throws ForbiddenOperationException {
		Object[] fieldValues = new Object[uniqueKey.getFields().size()];

		for (int i = 0; i < uniqueKey.getFields().size(); i++) {
			Field f = uniqueKey.getFields().get(i);

			Object fv = null;

			try {
				fv = this.getFieldValue(f.getName());
			} catch (ForbiddenOperationException e) {
				fv = this.getFieldValue(f.getNameAsClassAtt());
			}

			if (fv == null) {
				throw new ForbiddenOperationException("On or more fields of key [" + uniqueKey + "] has no value.");
			}

			fieldValues[i] = fv;
		}

		return fieldValues;
	}

	default void loadUniqueKeyValues(EtlObjectConfiguration configuration) {
		this.setUniqueKeysInfo(EtlDatabaseObjectUniqueKeyInfo.generate(configuration, this));
	}

	default void loadUniqueKeyValues(TableConfiguration tabConf) {
		this.loadUniqueKeyValues((EtlObjectConfiguration) tabConf);
	}

	default void loadUniqueKeyValues() {
		this.loadUniqueKeyValues(this.getRelatedConfiguration());
	}

	default void loadSharedKeyParentRelatedObject(Connection conn) throws DBException {
		TableConfiguration tabConf = this.getRelatedConfiguration().requireRelatedTableConf();
		ParentTable sharedKeyConf;
		Oid key;
		EtlDatabaseObject obj;

		if (!tabConf.useSharedPKKey()) {
			throw new ForbiddenOperationException(
					"The table '" + tabConf.getFullTableDescription() + " does not use shared key");
		}

		sharedKeyConf = tabConf.getSharedKeyRefInfo(conn);

		key = sharedKeyConf.generateParentOidFromChild(this);

		obj = DatabaseObjectDAO.getByOid(sharedKeyConf, key, conn);

		this.setSharedPkObj(obj);
	}

	default EtlDatabaseObject getSharedKeyChildRelatedObject(TableConfiguration childTabConf, Connection conn)
			throws DBException {
		TableConfiguration tabConf = this.getRelatedConfiguration().requireRelatedTableConf();
		Oid key;
		EtlDatabaseObject child;

		if (!childTabConf.useSharedPKKey()) {
			throw new ForbiddenOperationException(
					"The table '" + childTabConf.getFullTableDescription() + " does not use shared key");
		}

		if (!childTabConf.getSharedKeyRefInfo(conn).equals(tabConf)) {
			throw new ForbiddenOperationException("The table '" + childTabConf.getFullTableDescription()
					+ " does not share primary key with " + tabConf.getFullTableDescription());
		}

		key = childTabConf.getSharedKeyRefInfo(conn).generateChildOidFromParent(this);

		child = DatabaseObjectDAO.getByOid(childTabConf, key, conn);

		if (child != null) {
			child.setSharedPkObj(this);
		}

		return child;
	}

	default EtlDatabaseObject retrieveParentInSrcUsingDstParentInfo(ParentTable refInfo,
			PrimaryDataSourceConfiguration primarySource, Connection srcConn) throws DBException {
		JdbcTablePrimaryDataSourceConfiguration src = primarySource.requireJdbc();

		Oid prentOid = refInfo.generateParentOidFromChild(this);

		TableConfiguration tabConfInSrc = src.findFullConfiguredConfInAllRelatedTable(
				refInfo.generateFullTableNameOnSchema(src.getSchema()), new ArrayList<>());

		boolean needsSourceTable = tabConfInSrc == null || tabConfInSrc.getEtlSide() == EtlSide.DST;

		if (needsSourceTable) {
			tabConfInSrc = new GenericTableConfiguration(refInfo.getTableName(), src);
		}

		if (tabConfInSrc.getEtlSide() == null) {
			tabConfInSrc.setEtlSide(EtlSide.SRC);
		}

		if (tabConfInSrc.getParentConf() == null) {
			tabConfInSrc.setParentConf(src.getParentConf());
		}

		if (needsSourceTable) {
			tabConfInSrc.fullLoad(srcConn);
		}

		return DatabaseObjectDAO.getByOid(tabConfInSrc, prentOid, srcConn);
	}

	default void delete(Connection conn) throws DBException {
		DatabaseObjectDAO.remove(this, conn);
	}

	default EtlDatabaseObject findDstDb(Connection dstConn) throws DBException {
		return DatabaseObjectDAO.getByUniqueKeys(this, dstConn);
	}

	default boolean checkIfExistsOnDstDb(Connection dstConn) throws DBException {
		return this.findDstDb(dstConn) != null;
	}

	default boolean checkIfExistsOnSrc(Connection srcConn) throws DBException {
		EtlDatabaseObject recOnDb = this.findOnDB(this.getRelatedConfiguration().requireRelatedTableConf(), srcConn);

		return recOnDb != null;
	}

	default EtlDatabaseObject retrieveParentByOid(ParentTable refInfo, Connection conn) throws DBException {
		return this.retrieveParentByOid(refInfo, refInfo.generateParentOidFromChild(this), conn);
	}

	default EtlDatabaseObject retrieveParentByOid(ParentTable refInfo, Oid parentId, Connection conn)
			throws DBException {
		return DatabaseObjectDAO.getByOid(refInfo, parentId, conn);
	}

	default EtlDatabaseObject retrieveParentInDestination(ParentTable refInfo, EtlDatabaseObject parentInOrigin,
			Connection dstConn) throws DBException {

		EtlDatabaseObject recInDst = refInfo.createRecordInstance();

		recInDst.copyFrom(parentInOrigin);
		recInDst.loadUniqueKeyValues(refInfo);
		recInDst.loadObjectIdData(refInfo);

		return DatabaseObjectDAO.getByUniqueKeys(recInDst, dstConn);
	}

	default boolean hasResolvedConflict() {

		if (this.isInEtlProcess()) {
			throw new ForbiddenOperationException("The object " + this + " is not in an etl process");
		}

		return this.getEtlInfo().getConflictResolutionType() != null;
	}

	default void resolveConflictWithExistingRecord(TableConfiguration tableConfiguration,
			ConflictResolutionType onConflict, DBException exception, Connection conn)
			throws DBException, ForbiddenOperationException {

		EtlDatabaseObject recordOnDB = null;
		boolean existingRecordIsOutdated = false;

		if (tableConfiguration.getRelatedEtlConf().isDoNotTransformsPrimaryKeys()) {
			recordOnDB = DatabaseObjectDAO.getByOid(tableConfiguration, this.getObjectId(), conn);
		}

		if (recordOnDB == null) {
			TableConfiguration refInfo = this.getRelatedConfiguration().requireRelatedTableConf();

			if (refInfo.useSharedPKKey() && !refInfo.hasItsOwnKeys()) {
				// Ignore duplication if it uses shared key
				// TODO resolve conflict
				return;
			}

			recordOnDB = DatabaseObjectDAO.getByUniqueKeys(this, conn);
		}

		// Quickly abort the conflict resolution if the resolution type is
		// ConflictResolutionType.KEEP_EXISTING
		if (onConflict.keepExisting()) {

			if (recordOnDB != null) {
				this.setObjectId(recordOnDB.getObjectId());
			}

			// Nothing to do
		} else if (onConflict.isReject()) {
			throw new ConflictWithRecordAlreadyLoadedRecordException(this, recordOnDB, exception);
		} else {

			if (recordOnDB == null) {
				throw new ConflictWithRecordNotYetAvaliableException(this, exception);
			} else if (onConflict.updateExisting()) {
				existingRecordIsOutdated = true;
			} else if (onConflict.patchExisting()) {

				if (!tableConfiguration.hasPatchFields()) {
					throw new EtlExceptionImpl(
							"Conflict resolution is set to PATCH_EXISTING but no patchFields is empty!");
				}

				for (Field field : tableConfiguration.getFields()) {

					if (!tableConfiguration.getPatchFields().contains(field.getName())) {
						this.setFieldValue(field.getName(), recordOnDB.getFieldValue(field.getName()));
					}
				}

				existingRecordIsOutdated = true;

			} else if (utils.listHasElement(tableConfiguration.getWinningRecordFieldsInfo())) {

				for (List<org.openmrs.module.epts.etl.model.Field> fields : tableConfiguration
						.getWinningRecordFieldsInfo()) {

					// Start assuming that this dstRecord is updated
					boolean thisRecordIsUpdated = true;

					for (org.openmrs.module.epts.etl.model.Field field : fields) {
						Object thisRecordFieldValue;

						try {
							thisRecordFieldValue = this.getFieldValue(field.getName());
						} catch (ForbiddenOperationException e) {
							thisRecordFieldValue = this.getFieldValue(field.getNameAsClassAtt());
						}

						// If at least one of field value is different from the winning value, assume
						// that this dstRecord is not updated
						if (!thisRecordFieldValue.toString().equals(field.getValue().toString())) {
							thisRecordIsUpdated = false;

							// Check the next list of fields
							break;
						}
					}

					if (thisRecordIsUpdated) {
						existingRecordIsOutdated = true;

						break;
					}
				}
			} else if (tableConfiguration.hasObservationDateFields()) {

				for (String dateField : tableConfiguration.getObservationDateFields()) {

					Date thisRecordDate;
					Date recordOnDBDate;

					try {
						thisRecordDate = (Date) this.getFieldValue(dateField);
					} catch (ForbiddenOperationException e) {
						thisRecordDate = (Date) this
								.getFieldValue(AttDefinedElements.convertTableAttNameToClassAttName(dateField));
					}

					try {
						recordOnDBDate = (Date) recordOnDB.getFieldValue(dateField);
					} catch (NullPointerException e) {
						recordOnDBDate = null;
					} catch (ForbiddenOperationException e) {
						recordOnDBDate = (Date) recordOnDB
								.getFieldValue(AttDefinedElements.convertTableAttNameToClassAttName(dateField));
					}

					if (thisRecordDate != null) {

						if (recordOnDBDate == null) {
							existingRecordIsOutdated = true;

							break;
						} else if (DateAndTimeUtilities.dateDiff(thisRecordDate, recordOnDBDate) > 0) {
							existingRecordIsOutdated = true;

							break;
						}
					}
				}
			}

			if (existingRecordIsOutdated) {

				if (this.getEtlInfo() != null) {
					this.getEtlInfo().setConflictResolutionType(
							onConflict.patchExisting() ? ConflictResolutionType.PATCHED_EXISTING
									: ConflictResolutionType.UPDATED_EXISTING);
				}

				this.setObjectId(recordOnDB.getObjectId());
				this.update(tableConfiguration, conn);
			} else {

				if (this.getEtlInfo() != null) {
					this.getEtlInfo().setConflictResolutionType(ConflictResolutionType.KEPT_EXISTING);
				}

				this.setObjectId(recordOnDB.getObjectId());
			}
		}
	}

	default Field getField(String fieldName) {

		for (Field field : this.getFields()) {

			if (utils.equalsFieldsName(field.getName().trim(), fieldName.trim())) {
				return field;
			}
		}

		throw new MissingFieldException(fieldName, this.getRelatedConfiguration());
	}

	default boolean contaisField(String fieldName) {

		try {
			return this.getField(fieldName) != null;
		} catch (MissingFieldException e) {
			return false;
		}
	}

	default Class<?> getFieldType(String fieldName) {

		if (this.hasFields()) {
			Field field = this.getField(fieldName);

			return field.getTypeClass();
		}

		return utils.getFieldType(this, fieldName);
	}

	default boolean hasFields() {
		return utils.listHasElement(this.getFields());
	}

	/**
	 * If this {@link EtlDatabaseObject} uses the dynamic fields based on map or
	 * list of {@link Field}, then this method should replace the correspondent
	 * field with the given key
	 *
	 * @param key the correspondent key to replace the field
	 */
	void tryToReplaceFieldValueWithKeyValue(Key k);

	default Field getField(ParentTable refInfo) {
		return refInfo.getChildInstanceField(this);
	}

	default void addDestinationRecord(EtlDatabaseObject dstObject) {

		if (this.getDestinationObjects() == null) {
			this.setDestinationObjects(new ArrayList<>());
		}

		this.getDestinationObjects().add(dstObject);
	}

	default EtlDatabaseObject retriveDestinationRecord(EtlDestinationConfiguration dstConf) {

		if (this.hasDestinationRecords()) {

			for (EtlDatabaseObject obj : this.getDestinationObjects()) {

				if (obj.getRelatedConfiguration() == dstConf) {
					return obj;
				}
			}
		}

		return null;
	}

	default boolean hasChildObjects() {
		return utils.listHasElement(this.getChildObjects());
	}

	default boolean hasDestinationRecords() {
		return utils.listHasElement(this.getDestinationObjects());
	}

	default boolean hasDestinationRecordsRecursively() {

		if (this.hasDestinationRecords()) {
			return true;
		}

		if (this.hasChildObjects()) {

			for (EtlDatabaseObject obj : this.getChildObjects()) {

				if (obj.hasDestinationRecordsRecursively()) {
					return true;
				}
			}
		}

		return false;
	}

	default List<EtlDatabaseObject> getDestinationObjectsRecursively() {
		List<EtlDatabaseObject> destinationRecords = new ArrayList<>();

		if (this.hasDestinationRecords()) {

			for (EtlDatabaseObject obj : this.getDestinationObjects()) {
				destinationRecords.add(obj);
			}
		}

		if (this.hasChildObjects()) {

			for (EtlDatabaseObject obj : this.getChildObjects()) {
				List<EtlDatabaseObject> childs = obj.getDestinationObjectsRecursively();

				if (utils.listHasElement(childs)) {
					destinationRecords.addAll(childs);
				}
			}
		}

		return destinationRecords;
	}

	default EtlLoadStatus getLoadStatus() {

		List<EtlDatabaseObject> succed;
		List<EtlDatabaseObject> faild;

		if (!this.hasDestinationRecordsRecursively()) {
			throw new EtlExceptionImpl("No destination found for this object " + this);
		}

		succed = this.filterDestinationRecords(EtlStatus.SUCCESS);
		faild = this.filterDestinationRecords(EtlStatus.FAIL);

		if (succed.size() == this.getDestinationObjectsRecursively().size()) {
			return EtlLoadStatus.FULL_LOADED;
		}

		if (faild.size() == this.getDestinationObjectsRecursively().size()) {
			return EtlLoadStatus.NOT_LOADED_DUE_ERRORS;
		}

		return EtlLoadStatus.PARTIALY_LOADED;
	}

	default boolean hasLoadStatus() {
		return this.getLoadStatus() != null;
	}

	default List<EtlDatabaseObject> filterDestinationRecords(EtlStatus status) {

		List<EtlDatabaseObject> dstOfStatus;

		if (!this.hasDestinationRecordsRecursively()) {
			throw new EtlExceptionImpl("No destination found for this object " + this);
		}

		dstOfStatus = new ArrayList<>();

		if (this.hasDestinationRecords()) {

			for (EtlDatabaseObject obj : this.getDestinationObjects()) {

				if (obj.getEtlInfo().getStatus().equals(status)) {
					dstOfStatus.add(obj);
				}
			}
		}

		if (this.hasChildObjects()) {

			for (EtlDatabaseObject obj : this.getChildObjects()) {
				List<EtlDatabaseObject> childs = obj.filterDestinationRecords(status);

				if (utils.listHasElement(childs)) {
					dstOfStatus.addAll(childs);
				}
			}
		}

		return dstOfStatus;
	}

	default void loadValuesToUniqueKeyFields(EtlDatabaseObject srcRecord) {

		for (EtlDatabaseObjectUniqueKeyInfo o : srcRecord.getUniqueKeysInfo()) {

			try {
				UniqueKeyInfo uk = this.getUniqueKeyInfo(o);

				if (uk != null) {
					uk.loadValuesToFields(srcRecord);
				}
			} catch (ForbiddenOperationException e) {
			}
		}
	}

	default Set<EtlDatabaseObject> collectAllAvaliableSrcObjects() {
		Set<EtlDatabaseObject> avaliableSrcOjects = new LinkedHashSet<>();

		if (this.getEtlInfo() != null) {
			boolean isDataSourceDstObject = this.isDstObject()
					&& ((EtlDestinationConfiguration) this.getRelatedConfiguration()).useAsDataSource();

			boolean isParentDstConf = this.isDstObject()
					&& ((EtlDestinationConfiguration) this.getRelatedConfiguration()).hasChildDstConf();
			Set<EtlDatabaseObject> avaliable;

			if (isDataSourceDstObject || isParentDstConf) {
				avaliableSrcOjects.add(this);
			}

			avaliable = this.getEtlInfo().getAvaliableSrcObjects();

			if (utils.setHasElement(avaliable)) {
				avaliableSrcOjects.addAll(avaliable);
			}

			return avaliableSrcOjects;

		} else if (this.isSrcObject() || (this.isDstObject()
				&& ((EtlDestinationConfiguration) this.getRelatedConfiguration()).useAsDataSource())) {

			EtlObjectConfiguration conf = this.getRelatedConfiguration();

			if (conf instanceof PrimaryDataSourceConfiguration
					&& ((PrimaryDataSourceConfiguration) conf).doNotUseAsDatasource()) {
			} else {
				avaliableSrcOjects.add(this);
			}
		}

		if (this.hasDestinationRecords()) {

			for (EtlDatabaseObject obj : this.getDestinationObjects()) {

				if (utils.setHasElement(obj.collectAllAvaliableSrcObjects())) {
					avaliableSrcOjects.addAll(obj.collectAllAvaliableSrcObjects());
				}
			}
		}

		if (this.hasAuxLoadObject()) {

			for (EtlDatabaseObject a : this.getAuxLoadObject()) {

				Set<EtlDatabaseObject> colectedFromAux;

				if (this == a) {
					// Prevent recursion when the object is auxLoadObject to it self
					continue;
				}

				colectedFromAux = a.collectAllAvaliableSrcObjects();

				if (utils.setHasElement(colectedFromAux)) {
					avaliableSrcOjects.addAll(colectedFromAux);
				}
			}
		}

		return avaliableSrcOjects;
	}

	default EtlStageAreaObject generateProcessedRecord(Connection srcConn, Connection dstConn) throws DBException {
		return EtlStageAreaObject.generateProcessedRecord(this, srcConn);
	}

	default EtlStageAreaObject generateSrcStageRecord(Connection srcConn, Connection dstConn) throws DBException {
		return EtlStageAreaObject.generateSrcStageRecord(this, srcConn);
	}

	default void addChildObject(EtlDatabaseObject obj) {

		if (this.getChildObjects() == null) {
			this.setChildObjects(new ArrayList<>());
		}

		this.getChildObjects().add(obj);
	}

	void markAsNotCollactable();

	default boolean collactable() {
		return true;
	}

	default void trackProcessingState(EtlStageAreaObject processedRec, Connection srcConn)
			throws EtlConfException, DBException {
		PrimaryDataSourceConfiguration primarySource = (PrimaryDataSourceConfiguration) processedRec
				.getRelatedEtlObject().getRelatedConfiguration();
		JdbcTablePrimaryDataSourceConfiguration srcConf = primarySource.requireJdbc();

		if (!srcConf.isTrackabled()) {
			throw new EtlConfException("The table " + this + " is not trackable!!");
		}

		srcConf.fillTrackingFields(this, processedRec, srcConn);

		this.update(srcConf, srcConn);
	}

	default boolean isTrackable() {

		PrimaryDataSourceConfiguration primarySource;
		JdbcTablePrimaryDataSourceConfiguration srcConf;

		if (!(this.getRelatedConfiguration() instanceof PrimaryDataSourceConfiguration)) {
			return false;
		}

		primarySource = (PrimaryDataSourceConfiguration) this.getRelatedConfiguration();

		if (!primarySource.isJdbc()) {
			return false;
		}

		srcConf = primarySource.requireJdbc();

		return srcConf.isTrackabled();
	}

	default void changeStatusToProcessing(Connection srcConn) throws DBException {
		this.changeStatus(EtlLoadStatus.PROCESSING, srcConn);
	}

	default void changeStatus(EtlLoadStatus status, Connection srcConn) throws DBException {

		PrimaryDataSourceConfiguration primarySource;
		JdbcTablePrimaryDataSourceConfiguration srcConf;

		if (!this.isTrackable()) {
			throw new ForbiddenOperationException("Attempt to track not trackable object " + this);
		}

		primarySource = (PrimaryDataSourceConfiguration) this.getRelatedConfiguration();
		srcConf = primarySource.requireJdbc();

		srcConf.changeObjectStatus(this, status, srcConn);

		this.save(srcConf, srcConn);
	}

	default void validateIfRecordExistsOnDB(Connection conn) throws RecordNotFoundException, DBException {
		TableConfiguration conf = this.getRelatedConfiguration().requireRelatedTableConf();
		EtlDatabaseObject obj;

		this.loadObjectIdData();

		obj = DatabaseObjectDAO.getByOid(conf, this.getObjectId(), conn);

		if (obj == null) {
			throw new RecordNotFoundException(conf, this);
		}

		this.setLoadedFromDb(obj.isLoadedFromDb());
	}

	@SuppressWarnings("unchecked")
	static <T extends EtlDatabaseObject> List<T> collectAllSrcRelatedOBjects(List<EtlDatabaseObject> objs) {
		List<T> list = new ArrayList<>(objs.size());

		for (EtlDatabaseObject o : objs) {

			if (!o.hasSrcRelatedObject()) {
				throw new ForbiddenOperationException("The object " + o + " is not in an etl process");
			}

			list.add((T) o.getEtlInfo().getRelatedSrcObject());
		}

		return list;
	}

}
