package org.openmrs.module.epts.etl.reconciliation.processor;

import java.sql.Connection;
import java.util.List;

import org.openmrs.module.epts.etl.conf.EtlItemConfiguration;
import org.openmrs.module.epts.etl.engine.Engine;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord;
import org.openmrs.module.epts.etl.etl.model.LoadingType;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.processor.TaskProcessor;
import org.openmrs.module.epts.etl.reconciliation.controller.CentralAndRemoteDataReconciliationController;
import org.openmrs.module.epts.etl.reconciliation.model.ConciliationReasonType;
import org.openmrs.module.epts.etl.reconciliation.model.DataReconciliationRecord;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

public class CentralAndRemoteDataReconciliationProcessor
		extends org.openmrs.module.epts.etl.processor.JdbcTaskProcessor<EtlDatabaseObject> {

	public CentralAndRemoteDataReconciliationProcessor(Engine<EtlDatabaseObject> monitor, IntervalExtremeRecord limits,
			boolean runningInConcurrency) {
		super(monitor, limits, runningInConcurrency);
	}

	@Override
	public CentralAndRemoteDataReconciliationController getRelatedOperationController() {
		return (CentralAndRemoteDataReconciliationController) super.getRelatedOperationController();
	}

	@Override
	public void transformAndLoad(List<EtlDatabaseObject> etlObjects, Connection srcConn, Connection dstConn)
			throws DBException {

		try {
			this.getEngine().logInfo(
					"PERFORMING DATA RECONCILIATION ON " + etlObjects.size() + "' " + this.getMainSrcTableName());

			if (super.getMainSrcTableName().equalsIgnoreCase("users")) {
				super.getTaskResultInfo().addSuccessfulRecords(etlObjects);
			} else if (this.getRelatedOperationController().isMissingRecordsDetector()) {
				this.performeMissingRecordsCreation(etlObjects, srcConn, dstConn);
			} else if (this.getRelatedOperationController().isOutdateRecordsDetector()) {
				this.performeOutdatedRecordsUpdate(etlObjects, srcConn, dstConn);
			} else if (this.getRelatedOperationController().isPhantomRecordsDetector()) {
				this.performePhantomRecordsRemotion(etlObjects, srcConn, dstConn);
			}
		} finally {
			this.getEngine()
					.logInfo("RECONCILIATION DONE ON " + etlObjects.size() + " " + super.getMainSrcTableName() + "!");
		}
	}

	private void performeMissingRecordsCreation(List<EtlDatabaseObject> etlObjects, Connection srcConn,
			Connection dstConn) throws DBException {

		int i = 1;

		for (EtlDatabaseObject record : etlObjects) {
			String startingStrLog = utilities.garantirXCaracterOnNumber(i,
					("" + super.getSearchParams().getQtdRecordPerSelected()).length()) + "/" + etlObjects.size();
			DataReconciliationRecord data;

			super.logInfo(startingStrLog + ": Restoring dstRecord: [" + record + "]");

			data = new DataReconciliationRecord((EtlDatabaseObject) record, super.getJdbcPrimaryDataSource(),
					ConciliationReasonType.MISSING);

			data.reloadRelatedRecordDataFromRemote(srcConn);

			data.consolidateAndSaveData(srcConn);

			data.save(srcConn);

			super.getTaskResultInfo().addToRecordsWithNoError(record);

			i++;
		}

	}

	private void performeOutdatedRecordsUpdate(List<EtlDatabaseObject> etlObjects, Connection srcConn,
			Connection dstConn) throws DBException {

		int i = 1;

		for (EtlDatabaseObject record : etlObjects) {
			String startingStrLog = utilities.garantirXCaracterOnNumber(i,
					("" + super.getSearchParams().getQtdRecordPerSelected()).length()) + "/" + etlObjects.size();

			super.logInfo(startingStrLog + ": Updating dstRecord: [" + record + "]");

			DataReconciliationRecord.tryToReconciliate((EtlDatabaseObject) record, super.getJdbcPrimaryDataSource(),
					srcConn);

			super.getTaskResultInfo().addToRecordsWithNoError(record);
			i++;
		}

	}

	private void performePhantomRecordsRemotion(List<EtlDatabaseObject> etlObjects, Connection srcConn,
			Connection dstConn) throws DBException {

		int i = 1;

		for (EtlDatabaseObject record : etlObjects) {
			String startingStrLog = utilities.garantirXCaracterOnNumber(i,
					("" + super.getSearchParams().getQtdRecordPerSelected()).length()) + "/" + etlObjects.size();
			DataReconciliationRecord data;

			super.logInfo(startingStrLog + ": Removing dstRecord: [" + record + "]");

			data = new DataReconciliationRecord(((EtlDatabaseObject) record).getUuid(),
					super.getJdbcPrimaryDataSource(), ConciliationReasonType.PHANTOM);
			data.reloadRelatedRecordDataFromDestination(srcConn);
			data.removeRelatedRecord(srcConn);
			data.save(srcConn);

			super.getTaskResultInfo().addToRecordsWithNoError(record);
			i++;
		}
	}

	@Override
	public TaskProcessor<EtlDatabaseObject> initReloadRecordsWithDefaultParentsTaskProcessor(
			IntervalExtremeRecord limits) {
		throw new ForbiddenOperationException("Forbiden Method");
	}

	@Override
	public void transform(EtlItemConfiguration etlItemConf, List<EtlDatabaseObject> etlObjects,
			EtlDatabaseObject parentMigratedRec, LoadingType loadingType, Connection srcConn, Connection dstConn)
			throws DBException {

		throw new ForbiddenOperationException("Unsupported method!");
	}
}
