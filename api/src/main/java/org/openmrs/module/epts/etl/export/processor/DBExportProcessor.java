package org.openmrs.module.epts.etl.export.processor;

import java.io.File;
import java.io.IOException;
import java.sql.Connection;
import java.util.List;

import org.openmrs.module.epts.etl.conf.EtlItemConfiguration;
import org.openmrs.module.epts.etl.engine.Engine;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord;
import org.openmrs.module.epts.etl.etl.model.LoadingType;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.export.controller.DBExportController;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.SyncJSONInfo;
import org.openmrs.module.epts.etl.model.pojo.generic.DatabaseObjectDAO;
import org.openmrs.module.epts.etl.processor.TaskProcessor;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.io.FileUtilities;

public class DBExportProcessor extends org.openmrs.module.epts.etl.processor.JdbcTaskProcessor<EtlDatabaseObject> {

	public DBExportProcessor(Engine<EtlDatabaseObject> monitor, IntervalExtremeRecord limits,
			boolean runningInConcurrency) {
		super(monitor, limits, runningInConcurrency);
	}

	@Override
	public DBExportController getRelatedOperationController() {
		return (DBExportController) super.getRelatedOperationController();
	}

	@Override
	public void transformAndLoad(List<EtlDatabaseObject> records, Connection srcConn, Connection dstConn)
			throws DBException {

		try {
			List<EtlDatabaseObject> syncRecordsAsOpenMRSObjects = utilities.parseList(records, EtlDatabaseObject.class);
			SyncJSONInfo jsonInfo;
			File jsonFIle;

			super.logDebug("GENERATING '" + records.size() + "' " + super.getMainSrcTableName() + " TO JSON FILE");

			jsonInfo = SyncJSONInfo.generate(super.getMainSrcTableName(), syncRecordsAsOpenMRSObjects,
					super.getEtlItemConfiguration().getOriginAppLocationCode(), true);

			jsonFIle = this.generateJSONTempFile(jsonInfo,
					syncRecordsAsOpenMRSObjects.get(0).getObjectId().getSimpleValueAsInt(),
					syncRecordsAsOpenMRSObjects.get(records.size() - 1).getObjectId().getSimpleValueAsInt());

			super.logInfo("WRITING '" + records.size() + "' " + super.getMainSrcTableName() + " TO JSON FILE ["
					+ jsonFIle.getAbsolutePath() + ".json]");

			// Try to remove not terminate files
			{
				FileUtilities.removeFile(jsonFIle.getAbsolutePath());
				FileUtilities.removeFile(this.generateTmpMinimalJSONInfoFileName(jsonFIle, srcConn));
				FileUtilities.removeFile(jsonFIle.getAbsolutePath() + ".json");
				FileUtilities.removeFile(this.generateTmpMinimalJSONInfoFileName(jsonFIle, srcConn) + ".json");
			}

			FileUtilities.write(jsonFIle.getAbsolutePath(), jsonInfo.parseToJSON());

			FileUtilities.write(this.generateTmpMinimalJSONInfoFileName(jsonFIle, srcConn),
					jsonInfo.generateMinimalInfo().parseToJSON());

			this.getEngine().logInfo("JSON [" + jsonFIle + ".json] CREATED!");

			super.logDebug("MARKING '" + records.size() + "' " + super.getMainSrcTableName() + " AS SYNCHRONIZED");

			super.logDebug(
					"MARKING '" + records.size() + "' " + super.getMainSrcTableName() + " AS SYNCHRONIZED FINISHED");

			super.logDebug("MAKING FILES AVALIABLE");

			FileUtilities.renameTo(this.generateTmpMinimalJSONInfoFileName(jsonFIle, srcConn),
					this.generateTmpMinimalJSONInfoFileName(jsonFIle, srcConn) + ".json");
			FileUtilities.renameTo(jsonFIle.getAbsolutePath(), jsonFIle.getAbsolutePath() + ".json");

			super.logInfo("WRITEN FILE " + jsonFIle.getPath() + ".json" + " WITH SIZE "
					+ new File(jsonFIle.getAbsolutePath() + ".json").length());

			if (new File(jsonFIle.getAbsolutePath() + ".json").length() == 0) {
				new File(jsonFIle.getAbsolutePath() + ".json").delete();
				new File(this.generateTmpMinimalJSONInfoFileName(jsonFIle, srcConn) + ".json").delete();

				throw new ForbiddenOperationException("EMPTY FILE WAS WROTE!!!!!");
			}

			this.markAllAsSynchronized(utilities.parseList(records, EtlDatabaseObject.class), srcConn);

			super.getTaskResultInfo().addSuccessfulRecords(records);
		} catch (IOException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		} catch (DBException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		}
	}

	private String generateTmpMinimalJSONInfoFileName(File mainTempJSONInfoFile, Connection srcConn) {
		return mainTempJSONInfoFile.getAbsolutePath() + "_minimal";
	}

	private void markAllAsSynchronized(List<EtlDatabaseObject> syncRecords, Connection srcConn) throws DBException {

		DatabaseObjectDAO.refreshLastSyncDateOnOrigin(syncRecords, super.getJdbcPrimaryDataSource(),
				super.getEtlItemConfiguration().getOriginAppLocationCode(), srcConn);

	}

	private File generateJSONTempFile(SyncJSONInfo jsonInfo, Integer startRecord, Integer lastRecord)
			throws IOException {
		return this.getRelatedOperationController().generateJSONTempFile(jsonInfo, super.getJdbcPrimaryDataSource(),
				startRecord, lastRecord);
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
