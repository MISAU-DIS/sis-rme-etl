package org.openmrs.module.epts.etl.changedrecordsdetector.model;

import java.sql.Connection;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.openmrs.module.epts.etl.common.model.EtlStageRecordVO;
import org.openmrs.module.epts.etl.conf.Key;
import org.openmrs.module.epts.etl.conf.ParentTableImpl;
import org.openmrs.module.epts.etl.conf.interfaces.ParentTable;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.types.ConflictResolutionType;
import org.openmrs.module.epts.etl.etl.model.stage.EtlStageObjectInfo;
import org.openmrs.module.epts.etl.exceptions.ParentNotYetMigratedException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.EtlDatabaseObjectUniqueKeyInfo;
import org.openmrs.module.epts.etl.model.EtlInfo;
import org.openmrs.module.epts.etl.model.base.BaseVO;
import org.openmrs.module.epts.etl.model.pojo.generic.Oid;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.InconsistentStateException;

import fgh.spi.changedrecordsdetector.ChangedRecord;

public class DetectedRecordInfo extends BaseVO implements ChangedRecord {

	public static final char OPERATION_TYPE_INSERT = 'I';

	public static final char OPERATION_TYPE_UPDATE = 'U';

	public static final char OPERATION_TYPE_DELETE = 'D';

	private Integer id;

	private Oid objectId;

	private String uuid;

	private String tableName;

	private Date operationDate;

	private char operationType;

	/**
	 * The application which performed the dstRecord detection
	 */
	private String appCode;

	private String recordOriginLocationCode;

	public DetectedRecordInfo() {
	}

	private DetectedRecordInfo(String tableName, Oid objectId, String uuid, String appCode,
			String recordOriginLocationCode) {
		this.tableName = tableName;
		this.objectId = objectId;
		this.uuid = uuid;
		this.appCode = appCode;
		this.recordOriginLocationCode = recordOriginLocationCode;
	}

	public Integer getId() {
		return this.id;
	}

	public void setId(Integer id) {
		this.id = id;
	}

	public Oid getObjectId() {
		return this.objectId;
	}

	public void setObjectId(Oid objectId) {
		this.objectId = objectId;
	}

	public String getUuid() {
		return this.uuid;
	}

	public void setUuid(String uuid) {
		this.uuid = uuid;
	}

	public String getTableName() {
		return this.tableName;
	}

	public void setTableName(String tableName) {
		this.tableName = tableName;
	}

	public Date getOperationDate() {
		return this.operationDate;
	}

	public void setOperationDate(Date operationDate) {
		this.operationDate = operationDate;
	}

	public char getOperationType() {
		return this.operationType;
	}

	public void setOperationType(char operationType) {
		this.operationType = operationType;
	}

	public String getAppCode() {
		return this.appCode;
	}

	public void setAppCode(String appCode) {
		this.appCode = appCode;
	}

	public String getRecordOriginLocationCode() {
		return this.recordOriginLocationCode;
	}

	public void setRecordOriginLocationCode(String recordOriginLocationCode) {
		this.recordOriginLocationCode = recordOriginLocationCode;
	}

	@Override
	public String getOriginLocation() {
		return this.recordOriginLocationCode;
	}

	@Override
	public Object[] getInsertParamsWithoutObjectId() {
		return null;
	}

	@Override
	public String getInsertSQLWithoutObjectId() {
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
	public EtlStageRecordVO getRelatedSyncInfo() {
		return null;
	}

	@Override
	public void setRelatedSyncInfo(EtlStageRecordVO relatedSyncInfo) {
	}

	@Override
	public EtlDatabaseObject getSharedPkObj() {
		return null;
	}

	@Override
	public void setSharedPkObj(EtlDatabaseObject sharedPkObj) {
	}

	@Override
	public void setParentToNull(ParentTableImpl refInfo) {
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
		// TODO Auto-generated method stub

	}

	@Override
	public List<EtlDatabaseObject> getDestinationObjects() {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public void setDestinationObjects(List<EtlDatabaseObject> destinationObjects) {
		// TODO Auto-generated method stub

	}

	@Override
	public EtlInfo getEtlInfo() {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public void setEtlInfo(EtlInfo info) {
		// TODO Auto-generated method stub

	}

	@Override
	public EtlStageObjectInfo getEtlStageObjectInfo() {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public void setEtlStageObjectInfo(EtlStageObjectInfo etlStageObjectInfo) {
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

	public void save(TableConfiguration tableConfiguration, Connection conn) throws DBException {
		DetectedRecordInfoDAO.insert(this, tableConfiguration, conn);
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
	public void remove(Connection conn) throws DBException {
	}

	@Override
	public void changeObjectId(TableConfiguration abstractTableConfiguration, Connection conn) throws DBException {
	}

	@Override
	public void changeParentForAllChildren(EtlDatabaseObject newParent, TableConfiguration syncTableInfo,
			Connection conn) throws DBException {
	}

	@Override
	public EtlDatabaseObject retrieveParentInDestination(Integer parentId, String a,
			TableConfiguration parentTableConfiguration, boolean ignorable, Connection conn)
			throws ParentNotYetMigratedException, DBException {
		return null;
	}

	@Override
	public boolean hasExactilyTheSameDataWith(EtlDatabaseObject srcObj) {
		return false;
	}

	@Override
	public Object getFieldValue(String fieldName) {
		return null;
	}

	@Override
	public void setFieldValue(String fieldName, Object value) {
	}

	@Override
	public void loadObjectIdData(TableConfiguration tabConf) {
		this.objectId = tabConf.getPrimaryKey().generateOid(this);
	}

	@Override
	public void fastCreateSimpleNumericKey(long i) {
		Oid oid = new Oid();

		Key k = new Key("");

		k.setValue(i);

		oid.addKey(k);
	}

	@Override
	public String generateInsertValuesWithoutObjectId() {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public String generateInsertValuesWithObjectId() {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public String generateMissingInfo(Map<ParentTableImpl, Integer> missingParents) {
		return null;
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
	public void update(TableConfiguration syncTableInfo, Connection conn) throws DBException {
	}

	@Override
	public void loadWithDefaultValues(Connection srcConn, Connection dstConn) throws DBException {
	}

	@Override
	public String generateFullFilledUpdateSql() {
		return null;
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

	public static DetectedRecordInfo generate(EtlDatabaseObject record, String appCode,
			String recordOriginLocationCode) {
		DetectedRecordInfo info = new DetectedRecordInfo();
		OperationInfo operationInfo;

		info.setTableName(record.generateTableName());
		info.setObjectId(record.getObjectId());
		info.setUuid(record.getUuid());
		info.setAppCode(appCode);
		info.setRecordOriginLocationCode(recordOriginLocationCode);

		operationInfo = determineOperationType(record);

		info.setOperationType(operationInfo.getOperationType());
		info.setOperationDate(operationInfo.getOperationDate());
		info.setDateCreated(record.getDateCreated());
		info.setDateChanged(record.getDateChanged());

		return info;
	}

	private static OperationInfo determineOperationType(EtlDatabaseObject record) {

		if (record.getDateVoided() != null) {
			return OperationInfo.fastCreateVoidOperation(record.getDateVoided());
		}

		if (record.getDateChanged() != null) {
			return OperationInfo.fastCreateChangeOperation(record.getDateChanged());
		}

		return OperationInfo.fastCreateInsertOperation(record.getDateCreated());
	}

	public static DetectedRecordInfo generate(String tableName, Oid recordId, String recordUuid, String appCode,
			String recordOriginLocationCode) {
		DetectedRecordInfo info = new DetectedRecordInfo(tableName, recordId, recordUuid, appCode,
				recordOriginLocationCode);

		return info;
	}
}
