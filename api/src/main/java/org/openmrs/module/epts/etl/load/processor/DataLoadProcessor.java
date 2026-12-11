package org.openmrs.module.epts.etl.load.processor;

import java.io.File;
import java.io.IOException;
import java.sql.Connection;
import java.util.List;

import org.openmrs.module.epts.etl.common.model.EtlStageRecordVO;
import org.openmrs.module.epts.etl.common.model.SyncImportInfoDAO;
import org.openmrs.module.epts.etl.conf.EtlItemConfiguration;
import org.openmrs.module.epts.etl.engine.Engine;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord;
import org.openmrs.module.epts.etl.etl.model.LoadingType;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.load.controller.DataLoadController;
import org.openmrs.module.epts.etl.load.model.LoadSyncDataSearchParams;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.processor.TaskProcessor;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.io.FileUtilities;

public class DataLoadProcessor extends org.openmrs.module.epts.etl.processor.JdbcTaskProcessor<EtlDatabaseObject> {

	boolean printed;

	public DataLoadProcessor(Engine<EtlDatabaseObject> monitor, IntervalExtremeRecord limits,
			boolean runningInConcurrency) {
		super(monitor, limits, runningInConcurrency);
	}

	@Override
	public LoadSyncDataSearchParams getSearchParams() {
		return (LoadSyncDataSearchParams) super.getSearchParams();
	}

	@Override
	public DataLoadController getRelatedOperationController() {
		return (DataLoadController) super.getRelatedOperationController();
	}

	@Override
	public void transformAndLoad(List<EtlDatabaseObject> records, Connection srcConn, Connection dstConn)
			throws DBException {
		List<EtlStageRecordVO> migrationRecordAsSyncInfo = utilities.parseList(records, EtlStageRecordVO.class);

		super.logInfo("WRITING  '" + records.size() + "' " + super.getMainSrcTableName() + " TO STAGING TABLE");

		SyncImportInfoDAO.insertAll(migrationRecordAsSyncInfo, super.getJdbcPrimaryDataSource(), srcConn);

		super.logInfo("'" + records.size() + "' " + super.getMainSrcTableName() + " WROTE TO STAGING TABLE");

		super.logDebug("MOVING SOURCE JSON [" + this.getSearchParams().getCurrJSONSourceFile().getAbsolutePath()
				+ "] TO BACKUP AREA.");

		this.moveSoureJSONFileToBackup();

		super.logDebug("SOURCE JSON [" + this.getSearchParams().getCurrJSONSourceFile().getAbsolutePath()
				+ "] MOVED TO BACKUP AREA.");

		super.getTaskResultInfo().addSuccessfulRecords(records);

	}

	private void moveSoureJSONFileToBackup() {

		try {

			String pathToBkpFile = "";
			String[] parts;
			String minimalFile;
			String pathToBkpMinimalFile = "";

			pathToBkpFile += this.getSyncBkpDirectory().getAbsolutePath();
			pathToBkpFile += FileUtilities.getPathSeparator();
			pathToBkpFile += FileUtilities
					.generateFileNameFromRealPath(this.getSearchParams().getCurrJSONSourceFile().getAbsolutePath());

			FileUtilities.renameTo(this.getSearchParams().getCurrJSONSourceFile().getAbsolutePath(), pathToBkpFile);

			// NOW, MOVE MINIMAL FILE

			parts = this.getSearchParams().getCurrJSONSourceFile().getAbsolutePath().split(".json");
			minimalFile = parts[0] + "_minimal.json";

			pathToBkpMinimalFile += this.getSyncBkpDirectory().getAbsolutePath();
			pathToBkpMinimalFile += FileUtilities.getPathSeparator();
			pathToBkpMinimalFile += FileUtilities.generateFileNameFromRealPath(minimalFile);

			FileUtilities.renameTo(minimalFile, pathToBkpMinimalFile);
		} catch (IOException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		}
	}

	private File getSyncBkpDirectory() throws IOException {
		String baseDirectory = this.getRelatedOperationController()
				.getSyncBkpDirectory(super.getJdbcPrimaryDataSource()).getAbsolutePath();

		return new File(baseDirectory);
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
