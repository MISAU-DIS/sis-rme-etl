package org.openmrs.module.epts.etl.merge.model;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;

import org.openmrs.module.epts.etl.common.model.SyncImportInfoDAO;
import org.openmrs.module.epts.etl.common.model.EtlStageRecordVO;
import org.openmrs.module.epts.etl.conf.interfaces.ParentTable;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.exceptions.MissingParentException;
import org.openmrs.module.epts.etl.exceptions.ParentNotYetMigratedException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.pojo.generic.DatabaseObjectDAO;
import org.openmrs.module.epts.etl.model.pojo.generic.Oid;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

public class MergingRecord {

	private static CommonUtilities utilities = CommonUtilities.getInstance();

	private EtlDatabaseObject record;

	private TableConfiguration config;

	private EtlStageRecordVO stageInfo;

	private List<ParentInfo> parentsWithDefaultValues;

	private DBConnectionInfo srcApp;

	private DBConnectionInfo destApp;

	public MergingRecord(EtlStageRecordVO stageInfo, TableConfiguration config, DBConnectionInfo srcApp,
			DBConnectionInfo destApp) {
		this.srcApp = srcApp;
		this.destApp = destApp;
		this.stageInfo = stageInfo;
		this.config = config;
		this.parentsWithDefaultValues = new ArrayList<ParentInfo>();
	}

	public void merge(Connection conn) throws DBException {
		this.record = DatabaseObjectDAO.getByOid(this.config, Oid.fastCreate("", this.stageInfo.getRecordOriginId()),
				conn);
		this.record.setRelatedSyncInfo(this.stageInfo);

		this.consolidateAndSaveData(conn);
	}

	private void consolidateAndSaveData(Connection conn) throws DBException {

		if (!this.config.isFullLoaded()) {
			this.config.fullLoad();
		}

		MergingRecord.loadDestParentInfo(this, conn);

		this.record.save(this.config, conn);

		if (!this.parentsWithDefaultValues.isEmpty()) {
			this.reloadParentsWithDefaultValues(conn);
		}
	}

	private void reloadParentsWithDefaultValues(Connection conn) throws ParentNotYetMigratedException, DBException {

		for (ParentInfo parentInfo : this.parentsWithDefaultValues) {

			ParentTable refInfo = parentInfo.getRefInfo();

			EtlStageRecordVO parentStageInfo = parentInfo.getParentStageInfo();

			MergingRecord parentData = new MergingRecord(parentStageInfo, refInfo, this.srcApp, this.destApp);
			EtlDatabaseObject parent;

			parentData.record = DatabaseObjectDAO.getByOid(refInfo, parentStageInfo.getRecordOriginIdAsOid(), conn);
			parentData.merge(conn);

			parent = DatabaseObjectDAO.getByUniqueKeys(parentData.record, conn);

			this.record.changeParentValue(refInfo, parent);
		}
	}

	private static void loadDestParentInfo(MergingRecord mergingRecord, Connection conn)
			throws ParentNotYetMigratedException, DBException {
		TableConfiguration config = mergingRecord.config;
		EtlDatabaseObject record;
		EtlStageRecordVO stageInfo;

		if (!utilities.listHasElement(config.getParents())) {
			return;
		}

		record = mergingRecord.record;
		stageInfo = record.getRelatedSyncInfo();

		for (ParentTable refInfo : config.getParentRefInfo()) {
			Object parentIdInOrigin;

			if (refInfo.isMetadata()) {
				continue;
			}

			parentIdInOrigin = record.getParentValue(refInfo.getChildFieldName());

			if (parentIdInOrigin != null) {
				EtlDatabaseObject parent = record.retrieveParentInDestination(
						Integer.parseInt(parentIdInOrigin.toString()), stageInfo.getRecordOriginLocationCode(), refInfo,
						true, conn);

				if (parent == null) {
					EtlStageRecordVO parentStageInfo = SyncImportInfoDAO.getByOriginIdAndLocation(refInfo,
							Integer.parseInt(parentIdInOrigin.toString()), stageInfo.getRecordOriginLocationCode(),
							conn);

					if (parentStageInfo != null) {
						mergingRecord.parentsWithDefaultValues.add(new ParentInfo(refInfo, parentStageInfo));
					} else {
						throw new MissingParentException("Missing parent " + refInfo + " with value ["
								+ parentIdInOrigin + "] from [" + stageInfo.getRecordOriginLocationCode() + "]", null);
					}

					parent = DatabaseObjectDAO.getDefaultRecord(refInfo, conn);
				}

				record.changeParentValue(refInfo, parent);
			}
		}
	}

}
