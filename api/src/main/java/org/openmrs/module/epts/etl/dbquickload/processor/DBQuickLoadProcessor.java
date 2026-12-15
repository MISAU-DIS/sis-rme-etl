package org.openmrs.module.epts.etl.dbquickload.processor;

import java.io.File;
import java.io.IOException;
import java.sql.Connection;
import java.util.List;

import org.openmrs.module.epts.etl.common.model.SyncImportInfoDAO;
import org.openmrs.module.epts.etl.common.model.EtlStageRecordVO;
import org.openmrs.module.epts.etl.dbquickload.controller.DBQuickLoadController;
import org.openmrs.module.epts.etl.dbquickload.model.DBQuickLoadSearchParams;
import org.openmrs.module.epts.etl.engine.Engine;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord;
import org.openmrs.module.epts.etl.etl.processor.EtlProcessor;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.io.FileUtilities;

public class DBQuickLoadProcessor extends org.openmrs.module.epts.etl.etl.processor.JdbcEtlProcessor {

	public DBQuickLoadProcessor(Engine<EtlDatabaseObject> monitor, IntervalExtremeRecord limits,
			boolean runningInConcurrency) {
		super(monitor, limits, runningInConcurrency);
	}

	@Override
	public DBQuickLoadSearchParams getSearchParams() {
		return (DBQuickLoadSearchParams) super.getSearchParams();
	}

	@Override
	public DBQuickLoadController getRelatedOperationController() {
		return (DBQuickLoadController) super.getRelatedOperationController();
	}

	@Override
	public void transformAndLoad(List<EtlDatabaseObject> etlObjects, Connection srcConn, Connection dstConn)
			throws DBException {
		List<EtlStageRecordVO> migrationRecordAsSyncInfo = utilities.parseList(etlObjects, EtlStageRecordVO.class);

		for (EtlStageRecordVO rec : migrationRecordAsSyncInfo)
			rec.setConsistent(1);

		this.logInfo("WRITING  '" + etlObjects.size() + "' " + super.getMainSrcTableName() + " TO STAGING TABLE");

		SyncImportInfoDAO.insertAll(migrationRecordAsSyncInfo, super.getJdbcPrimaryDataSource(), srcConn);

		this.logInfo("'" + etlObjects.size() + "' " + super.getMainSrcTableName() + " WROTE TO STAGING TABLE");

		this.logDebug("MOVING SOURCE JSON [" + this.getSearchParams().getCurrJSONSourceFile().getAbsolutePath()
				+ "] TO BACKUP AREA.");

		this.moveSoureJSONFileToBackup();

		super.logDebug("SOURCE JSON [" + this.getSearchParams().getCurrJSONSourceFile().getAbsolutePath()
				+ "] MOVED TO BACKUP AREA.");

		super.getTaskResultInfo().addSuccessfulRecords(etlObjects);
	}

	private void moveSoureJSONFileToBackup() {

		try {

			String pathToBkpFile = "";

			pathToBkpFile += this.getSyncBkpDirectory().getAbsolutePath();
			pathToBkpFile += FileUtilities.getPathSeparator();
			pathToBkpFile += FileUtilities
					.generateFileNameFromRealPath(this.getSearchParams().getCurrJSONSourceFile().getAbsolutePath());

			if (new File(pathToBkpFile).exists()) {
				FileUtilities.removeFile(pathToBkpFile);
			}

			FileUtilities.renameTo(this.getSearchParams().getCurrJSONSourceFile().getAbsolutePath(), pathToBkpFile);

			// FileUtilities.removeFile(this.currJSONSourceFile.getAbsolutePath());

			if (this.getSearchParams().getCurrJSONSourceFile().exists()) {
				throw new ForbiddenOperationException("The file "
						+ this.getSearchParams().getCurrJSONSourceFile().getAbsolutePath() + " Could not removed");
			}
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

}
