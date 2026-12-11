
package org.openmrs.module.epts.etl.common.model;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.openmrs.module.epts.etl.conf.Key;
import org.openmrs.module.epts.etl.conf.ParentTableImpl;
import org.openmrs.module.epts.etl.conf.interfaces.ParentTable;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.types.ConflictResolutionType;
import org.openmrs.module.epts.etl.etl.model.stage.EtlStageObjectInfo;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.exceptions.ParentNotYetMigratedException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.EtlDatabaseObjectUniqueKeyInfo;
import org.openmrs.module.epts.etl.model.EtlInfo;
import org.openmrs.module.epts.etl.model.base.BaseVO;
import org.openmrs.module.epts.etl.model.pojo.generic.Oid;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.DateAndTimeUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.InconsistentStateException;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * Represent the information to be imported from the source to destination data
 * base. This information are first saved on sync stage area
 * 
 * @author jpboane
 */
public class EtlStageRecordVO extends BaseVO implements EtlDatabaseObject {

	public static final int MIGRATION_STATUS_PENDING = 1;

	public static final int MIGRATION_STATUS_INCOMPLETE = 0;

	public static final int MIGRATION_STATUS_FAILED = -1;

	private static CommonUtilities utilities = CommonUtilities.getInstance();

	private Integer id;

	private Integer recordOriginId;

	private String recordOriginLocationCode;

	private String json;

	private Date lastSyncDate;

	private String lastSyncTryErr;

	private Date lastUpdateDate;

	private Integer consistent;

	private Integer migrationStatus;

	private EtlDatabaseObject srcObject;

	private List<EtlDatabaseObject> dstObject;

	public EtlStageRecordVO() {
		this.migrationStatus = MIGRATION_STATUS_PENDING;
		this.id = Integer.valueOf(0);
	}

	@JsonIgnore
	public Integer getId() {
		return this.id;
	}

	public void setId(Integer id) {
		this.id = id;
	}

	public Integer getRecordOriginId() {
		return this.recordOriginId;
	}

	public void setRecordOriginId(Integer recordOriginId) {
		this.recordOriginId = recordOriginId;
	}

	public String getRecordOriginLocationCode() {
		return this.recordOriginLocationCode;
	}

	public void setRecordOriginLocationCode(String recordOriginLocationCode) {
		this.recordOriginLocationCode = recordOriginLocationCode;
	}

	public String getJson() {
		return this.json;
	}

	public void setJson(String json) {
		this.json = json;
	}

	@JsonIgnore
	public Date getLastSyncDate() {
		return this.lastSyncDate;
	}

	public void setLastSyncDate(Date lastSyncDate) {
		this.lastSyncDate = lastSyncDate;
	}

	@JsonIgnore
	public String getLastSyncTryErr() {
		return this.lastSyncTryErr;
	}

	public void setLastSyncTryErr(String lastSyncTryErr) {
		this.lastSyncTryErr = lastSyncTryErr;
	}

	@JsonIgnore
	public Date getLastUpdateDate() {
		return this.lastUpdateDate;
	}

	public void setLastUpdateDate(Date lastUpdateDate) {
		this.lastUpdateDate = lastUpdateDate;
	}

	@JsonIgnore
	public Integer getConsistent() {
		return this.consistent;
	}

	public void setConsistent(Integer consistent) {
		this.consistent = consistent;
	}

	@JsonIgnore
	public Integer getMigrationStatus() {
		return this.migrationStatus;
	}

	public void setMigrationStatus(Integer migrationStatus) {
		this.migrationStatus = migrationStatus;
	}

	public EtlDatabaseObject getSrcObject() {
		return this.srcObject;
	}

	public void setSrcObject(EtlDatabaseObject srcObject) {
		this.srcObject = srcObject;
	}

	public List<EtlDatabaseObject> getDstObject() {
		return this.dstObject;
	}

	public void setDstObject(List<EtlDatabaseObject> dstObject) {
		this.dstObject = dstObject;
	}

	@JsonIgnore
	public Oid getRecordOriginIdAsOid() {
		return Oid.fastCreate("", this.recordOriginId);
	}

	@Override
	public String getObjectName() {
		return this.getClass().getName();
	}

	@Override
	public Oid getObjectId() {
		return null;
	}

	@Override
	public void setObjectId(Oid objectId) {
	}

	@Override
	public Object[] getInsertParamsWithoutObjectId() {
		return null;
	}

	@Override
	public String getInsertSQLWithoutObjectId() {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public Object[] getInsertParamsWithObjectId() {
		return null;
	}

	@Override
	public String getInsertSQLWithObjectId() {
		return null;
	}

	@Override
	public String getUpdateSQL() {
		return null;
	}

	@Override
	public Object[] getUpdateParams() {
		return null;
	}

	@Override
	public String getInsertSQLQuestionMarksWithObjectId() {
		return null;
	}

	@Override
	public void setInsertSQLQuestionMarksWithObjectId(String insertQuestionMarks) {

	}

	@Override
	public String getInsertSQLQuestionMarksWithoutObjectId() {
		return null;
	}

	@Override
	public void setInsertSQLQuestionMarksWithoutObjectId(String insertQuestionMarks) {
	}

	@Override
	public String getUuid() {
		return null;
	}

	@Override
	public void setUuid(String uuid) {

	}

	@Override
	public EtlDatabaseObject getSharedPkObj() {
		return null;
	}

	@Override
	public void setSharedPkObj(EtlDatabaseObject sharedPkObj) {
	}

	@Override
	public EtlStageRecordVO getRelatedSyncInfo() {
		return null;
	}

	@Override
	public void setRelatedSyncInfo(EtlStageRecordVO relatedSyncInfo) {
	}

	@Override
	public void setParentToNull(ParentTableImpl refInfo) {
	}

	@Override
	public List<EtlDatabaseObjectUniqueKeyInfo> getUniqueKeysInfo() {
		return null;
	}

	@Override
	public void setUniqueKeysInfo(List<EtlDatabaseObjectUniqueKeyInfo> uniqueKeysInfo) {
	}

	@Override
	public List<EtlDatabaseObject> getAuxLoadObject() {
		return null;
	}

	@Override
	public void setAuxLoadObject(List<EtlDatabaseObject> auxLoadObjects) {
	}

	@Override
	public List<EtlDatabaseObject> getDestinationObjects() {
		return null;
	}

	@Override
	public void setDestinationObjects(List<EtlDatabaseObject> destinationObjects) {
	}

	@Override
	public EtlInfo getEtlInfo() {
		return null;
	}

	@Override
	public void setEtlInfo(EtlInfo info) {
	}

	@Override
	public EtlStageObjectInfo getEtlStageObjectInfo() {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public void setEtlStageObjectInfo(EtlStageObjectInfo stageObjectInfo) {
		// TODO Auto-generated method stub

	}

	@Override
	public List<EtlDatabaseObject> getChildObjects() {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public void setChildObjects(List<EtlDatabaseObject> childObjs) {
		// TODO Auto-generated method stub

	}

	@Override
	public void load(ResultSet resultSet) throws SQLException {
		super.load(resultSet);

		try {
			this.dateCreated = resultSet.getDate("record_date_created");
		} catch (SQLException e) {
		}

		try {
			this.dateChanged = resultSet.getDate("record_date_changed");
		} catch (SQLException e) {
		}

		try {
			this.dateVoided = resultSet.getDate("record_date_voided");
		} catch (SQLException e) {
		}
	}

	@JsonIgnore
	public Integer isConsistent() {
		return this.consistent;
	}

	public void markAsPartialMigrated() {
		this.migrationStatus = MIGRATION_STATUS_INCOMPLETE;
	}

	public void markAsConsistent(TableConfiguration tableInfo, Connection conn) throws DBException {
		SyncImportInfoDAO.markAsConsistent(tableInfo, this, conn);
	}

	public void markAsInconsistent(TableConfiguration tableInfo, Connection conn) throws DBException {
		SyncImportInfoDAO.markAsInconsistent(tableInfo, this, conn);
	}

	public void markAsPartialMigrated(TableConfiguration tableInfo, String errMsg, Connection conn) throws DBException {
		this.migrationStatus = MIGRATION_STATUS_INCOMPLETE;
		this.lastSyncTryErr = errMsg;

		SyncImportInfoDAO.updateMigrationStatus(tableInfo, this, conn);
	}

	public void markAsSyncFailedToMigrate(TableConfiguration tableInfo, String errMsg, Connection conn)
			throws DBException {
		this.migrationStatus = MIGRATION_STATUS_FAILED;
		this.lastSyncTryErr = errMsg;

		SyncImportInfoDAO.updateMigrationStatus(tableInfo, this, conn);
	}

	public void markAsSyncFailedToMigrate() {
		this.migrationStatus = MIGRATION_STATUS_FAILED;
	}

	public void sync(TableConfiguration tableInfo, Class<EtlDatabaseObject> objectClass, Connection conn)
			throws DBException {
		/*
		 * EtlDatabaseObject source = utilities.loadObjectFormJSON(objectClass,
		 * this.json); source.setRelatedSyncInfo(this); try { if
		 * (tableInfo.isDoIntegrityCheckInTheEnd(EtlOperationType.DB_MERGE_FROM_JSON)) {
		 * if (source.hasParents()) { this.markAsConsistent(tableInfo, conn); }
		 * 
		 * if (tableInfo.useSharedPKKey()) { refrieveSharedPKKey(tableInfo, source, 0,
		 * conn); } else { source.setObjectId(new Oid()); }
		 * 
		 * SyncImportInfoDAO.refreshLastMigrationTrySyncDate(tableInfo, this, conn); }
		 * else { source.loadDestParentInfo(tableInfo, this.recordOriginLocationCode,
		 * conn);
		 * 
		 * if (source.hasIgnoredParent()) { markAsToBeCompletedInFuture(tableInfo,
		 * conn); } else { markAsMigrated(tableInfo, conn); }
		 * 
		 * if (!tableInfo.useSharedPKKey()) { source.setObjectId(new Oid()); } }
		 * 
		 * source.save(tableInfo, conn); } catch (ParentNotYetMigratedException e) {
		 * markAsFailedToMigrate(tableInfo, e.getLocalizedMessage(), conn); } catch
		 * (MetadataInconsistentException e) { markAsFailedToMigrate(tableInfo,
		 * e.getLocalizedMessage(), conn); } catch (Exception e) {
		 * markAsFailedToMigrate(tableInfo, e.getLocalizedMessage(), conn); }
		 */
	}

	public void markAsToBeCompletedInFuture(TableConfiguration tableInfo, Connection conn) throws DBException {
		SyncImportInfoDAO.markAsToBeCompletedInFuture(this, tableInfo, conn);
	}

	public void markAsFailedToMigrate(TableConfiguration tableInfo, String errMsg, Connection conn) throws DBException {
		SyncImportInfoDAO.markAsFailedToMigrate(this, tableInfo, errMsg, conn);
	}

	public void markAsMigrated(TableConfiguration tableInfo, Connection conn) throws DBException {
		SyncImportInfoDAO.remove(this, tableInfo, conn);
	}

	public EtlDatabaseObject convertToOpenMRSObject(TableConfiguration tableInfo, Connection conn) {
		String modifiedJSON = this.getJson();

		EtlDatabaseObject rec = null;

		try {
			rec = utilities.loadObjectFormJSON(tableInfo.generateEtlRecordClass(tableInfo.requireEtlSide()),
					modifiedJSON);
		} catch (Exception e) {
			// try to resolve pattern problems
			modifiedJSON = utilities.resolveScapeCharacter(modifiedJSON);
			rec = utilities.loadObjectFormJSON(tableInfo.generateEtlRecordClass(tableInfo.requireEtlSide()),

					modifiedJSON);
		}

		if (!tableInfo.isMetadata()) {
			rec.setObjectId(new Oid());
		}

		this.setConsistent(EtlDatabaseObject.INCONSISTENCE_STATUS);

		return rec;
	}

	@Override
	public boolean equals(Object obj) {
		EtlStageRecordVO otherObj;

		if (obj == null) {
			return false;
		}

		if (!(obj instanceof EtlStageRecordVO)) {
			return false;
		}

		otherObj = (EtlStageRecordVO) obj;

		return this.getRecordOriginLocationCode().equalsIgnoreCase(otherObj.getRecordOriginLocationCode())
				&& this.getRecordOriginId() == otherObj.getRecordOriginId();
	}

	public void delete(TableConfiguration tableInfo, Connection conn) throws DBException {
		SyncImportInfoDAO.remove(this, tableInfo, conn);
	}

	public void save(TableConfiguration tableConfiguration, Connection conn) throws DBException {

		if (this.getId() > 0) {
			SyncImportInfoDAO.update(this, tableConfiguration, conn);
		} else {
			SyncImportInfoDAO.insert(this, tableConfiguration, conn);
		}
	}

	@Override
	public String toString() {
		return " RecordOriginId: " + this.recordOriginId + ", recordOriginLocationCode: "
				+ this.recordOriginLocationCode;
	}

	@Override
	public void refreshLastSyncDateOnOrigin(TableConfiguration tableConfiguration, String recordOriginLocationCode,
			Connection conn) {

	}

	@Override
	public void refreshLastSyncDateOnDestination(TableConfiguration tableConfiguration, String recordOriginLocationCode,
			Connection conn) {

	}

	@Override
	public void loadDestParentInfo(TableConfiguration tableInfo, String recordOriginLocationCode, Connection conn)
			throws ParentNotYetMigratedException, DBException {
		// TODO Auto-generated method stub

	}

	@Override
	public String generateInsertValuesWithoutObjectId() {
		return null;
	}

	@Override
	public String generateInsertValuesWithObjectId() {
		return null;
	}

	@Override
	public void update(TableConfiguration syncTableInfo, Connection conn) throws DBException {
	}

	@Override
	public boolean hasParents() {
		return false;
	}

	@Override
	public Object getParentValue(String parentFieldName) {
		return null;
	}

	@Override
	public String generateFullFilledUpdateSql() {
		return null;
	}

	@Override
	public void loadObjectIdData(TableConfiguration tabConf) {
	}

	@Override
	public void consolidateData(TableConfiguration tableInfo, Connection conn)
			throws InconsistentStateException, DBException {
	}

	@Override
	public void resolveInconsistence(TableConfiguration tableInfo, Connection conn)
			throws InconsistentStateException, DBException {
	}

	@Override
	public EtlStageRecordVO retrieveRelatedSyncInfo(TableConfiguration tableInfo, String recordOriginLocationCode,
			Connection conn) throws DBException {
		return null;
	}

	@Override
	public EtlDatabaseObject retrieveParentInDestination(Integer parentId, String recordOriginLocationCode,
			TableConfiguration parentTableConfiguration, boolean ignorable, Connection conn)
			throws ParentNotYetMigratedException, DBException {
		return null;
	}

	@Override
	public String generateMissingInfo(Map<ParentTableImpl, Integer> missingParents) {
		return null;
	}

	@Override
	public void remove(Connection conn) throws DBException {
	}

	@Override
	public Map<ParentTableImpl, Integer> loadMissingParents(TableConfiguration tableInfo, Connection conn)
			throws DBException {
		return null;
	}

	@Override
	public void removeDueInconsistency(TableConfiguration syncTableInfo, Map<ParentTableImpl, Integer> missingParents,
			Connection conn) throws DBException {
	}

	@Override
	public void changeParentValue(ParentTable refInfo, EtlDatabaseObject newParent) {
	}

	@Override
	public void changeObjectId(TableConfiguration abstractTableConfiguration, Connection conn) throws DBException {
	}

	@Override
	public void changeParentForAllChildren(EtlDatabaseObject newParent, TableConfiguration syncTableInfo,
			Connection conn) throws DBException {
	}

	@Override
	public boolean hasExactilyTheSameDataWith(EtlDatabaseObject srcObj) {
		return false;
	}

	@Override
	public Object getFieldValue(String fieldName) throws ForbiddenOperationException {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public void setFieldValue(String fieldName, Object value) {
	}

	@Override
	public void fastCreateSimpleNumericKey(long i) {
	}

	@Override
	public void loadWithDefaultValues(Connection srcConn, Connection dstConn) throws DBException {
	}

	@Override
	public void copyFrom(EtlDatabaseObject parentRecordInOrigin) {
	}

	@Override
	public void save(TableConfiguration syncTableInfo, ConflictResolutionType onConflict, Connection conn)
			throws DBException {

	}

	@Override
	public void tryToReplaceFieldValueWithKeyValue(Key k) {
	}

	@Override
	public EtlDatabaseObject createACopy() {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public void markAsNotCollactable() {
		// TODO Auto-generated method stub

	}

	public static EtlStageRecordVO generateFromSyncRecord(EtlDatabaseObject srcRec, List<EtlDatabaseObject> dstRec,
			String recordOriginLocationCode, boolean generateRecordJSON) throws DBException {
		EtlStageRecordVO syncInfo = new EtlStageRecordVO();

		syncInfo.setRecordOriginId(srcRec.getObjectId().getSimpleValueAsInt());
		syncInfo.setRecordOriginLocationCode(recordOriginLocationCode);

		syncInfo.setDateChanged(srcRec.getDateChanged());
		syncInfo.setDateCreated(srcRec.getDateCreated());
		syncInfo.setDateVoided(srcRec.getDateVoided());
		syncInfo.setJson(generateRecordJSON ? utilities.parseToJSON(srcRec) : null);
		syncInfo.setLastUpdateDate(srcRec.getDateChanged());
		syncInfo.setSrcObject(srcRec);
		syncInfo.setDstObject(dstRec);

		return syncInfo;
	}

	public static EtlStageRecordVO retrieveFromSyncRecord(TableConfiguration tableConfiguration,
			EtlDatabaseObject syncRecord, String recordOriginLocationCode, Connection conn) throws DBException {
		EtlStageRecordVO syncInfo = SyncImportInfoDAO.retrieveFromOpenMRSObject(tableConfiguration, syncRecord,
				recordOriginLocationCode, conn);

		syncRecord.setRelatedSyncInfo(syncInfo);

		return syncInfo;
	}

	public static List<EtlDatabaseObject> convertAllToOpenMRSObject(TableConfiguration tableInfo,
			Class<EtlDatabaseObject> objectClass, List<EtlStageRecordVO> toParse, Connection conn) {
		List<EtlDatabaseObject> records = new ArrayList<EtlDatabaseObject>();

		for (EtlStageRecordVO imp : toParse) {
			String modifiedJSON = imp.getJson();

			// String modifiedJSON =
			// imp.getJson().replaceFirst(imp.retrieveSourcePackageName(tableInfo),
			// tableInfo.getClasspackage());

			EtlDatabaseObject rec = null;

			try {
				rec = utilities.loadObjectFormJSON(objectClass, modifiedJSON);
			} catch (Exception e) {

				// try to resolve pathern problems
				modifiedJSON = utilities.resolveScapeCharacter(modifiedJSON);
				rec = utilities.loadObjectFormJSON(objectClass, modifiedJSON);
			}

			if (!tableInfo.isMetadata()) {
				rec.setObjectId(new Oid());
			}

			rec.setRelatedSyncInfo(imp);

			imp.setConsistent(EtlDatabaseObject.INCONSISTENCE_STATUS);
			records.add(rec);
		}

		return records;
	}

	public static EtlStageRecordVO chooseMostRecent(List<EtlStageRecordVO> records) {
		EtlStageRecordVO mostRecent = records.get(0);

		for (EtlStageRecordVO rec : records) {

			if (rec.getDateChanged() != null) {

				if (mostRecent.getDateChanged() == null) {
					mostRecent = rec;
				} else if (DateAndTimeUtilities.compareTo(rec.getDateChanged(), mostRecent.getDateChanged()) > 0) {
					mostRecent = rec;
				}
			}

			if (rec.getDateVoided() != null) {

				if (mostRecent.getDateVoided() == null) {
					mostRecent = rec;
				} else if (DateAndTimeUtilities.compareTo(rec.getDateVoided(), mostRecent.getDateVoided()) > 0) {
					mostRecent = rec;
				}
			}
		}

		return mostRecent;
	}

}
