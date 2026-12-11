package org.openmrs.module.epts.etl.export.controller;

import java.io.File;
import java.io.IOException;
import java.util.List;

import org.openmrs.module.epts.etl.conf.AbstractTableConfiguration;
import org.openmrs.module.epts.etl.conf.EtlOperationConfig;
import org.openmrs.module.epts.etl.connector.capability.reader.ConnectorRecordReadersAggregator;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorRecordWritersAggregator;
import org.openmrs.module.epts.etl.controller.OperationController;
import org.openmrs.module.epts.etl.controller.ProcessController;
import org.openmrs.module.epts.etl.engine.AbstractEtlSearchParams;
import org.openmrs.module.epts.etl.engine.Engine;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.ThreadRecordIntervalsManager;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.export.model.ExportSearchParams;
import org.openmrs.module.epts.etl.export.processor.DBExportProcessor;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.SyncJSONInfo;
import org.openmrs.module.epts.etl.model.pojo.generic.DatabaseObjectDAO;
import org.openmrs.module.epts.etl.processor.TaskProcessor;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;
import org.openmrs.module.epts.etl.utilities.io.FileUtilities;

/**
 * This class is responsible for control the data export in the synchronization
 * processs
 * 
 * @author jpboane
 */
public class DBExportController extends OperationController<EtlDatabaseObject> {

	public DBExportController(ProcessController processController, EtlOperationConfig operationConfig) {
		super(processController, operationConfig);
	}

	@Override
	public TaskProcessor<EtlDatabaseObject> initRelatedTaskProcessor(Engine<EtlDatabaseObject> monitor,
			IntervalExtremeRecord limits, boolean runningInConcurrency) {
		return new DBExportProcessor(monitor, limits, runningInConcurrency);
	}

	@Override
	public AbstractEtlSearchParams<EtlDatabaseObject> initMainSearchParams(
			ThreadRecordIntervalsManager<EtlDatabaseObject> intervalsMgt, Engine<EtlDatabaseObject> engine) {

		AbstractEtlSearchParams<EtlDatabaseObject> searchParams = new ExportSearchParams(engine, intervalsMgt);

		searchParams.setQtdRecordPerSelected(super.getQtyRecordsPerProcessing());
		searchParams.setSyncStartDate(this.getProgressInfo().getStartTime());

		return searchParams;
	}

	@Override
	public long getMinRecordId(Engine<? extends EtlDatabaseObject> engine) {

		OpenConnection conn = null;

		if (!engine.getJdbcPrimaryDataSource().getPrimaryKey().isSimpleNumericKey()) {
			throw new ForbiddenOperationException("Not supported composite primary key");
		}

		try {
			EtlDatabaseObject obj;

			conn = super.openSrcConnection(this);

			obj = DatabaseObjectDAO.getFirstConsistentRecordInOrigin(engine.getJdbcPrimaryDataSource(), conn);

			if (obj != null) {
				return obj.getObjectId().getSimpleValueAsInt();
			}

			return 0;
		} catch (DBException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		} finally {
			this.finalizeConnection(conn);
		}
	}

	@Override
	public long getMaxRecordId(Engine<? extends EtlDatabaseObject> engine) {

		OpenConnection conn = null;

		if (!engine.getJdbcPrimaryDataSource().getPrimaryKey().isSimpleNumericKey()) {
			throw new ForbiddenOperationException("Not supported composite primary key");
		}

		try {
			EtlDatabaseObject obj;

			conn = super.openSrcConnection(this);

			obj = DatabaseObjectDAO.getLastConsistentRecordOnOrigin(engine.getJdbcPrimaryDataSource(), conn);

			if (obj != null) {
				return obj.getObjectId().getSimpleValueAsInt();
			}

			return 0;
		} catch (DBException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		} finally {
			this.finalizeConnection(conn);
		}
	}

	public synchronized File generateJSONTempFile(SyncJSONInfo jsonInfo, AbstractTableConfiguration tableInfo,
			Integer startRecord, Integer lastRecord) throws IOException {
		String fileName = "";
		File file;

		fileName += tableInfo.getRelatedEtlConf().getEtlRootDirectory();
		fileName += FileUtilities.getPathSeparator();
		fileName += tableInfo.getRelatedEtlConf().getOriginAppLocationCode().toLowerCase();
		fileName += FileUtilities.getPathSeparator();
		fileName += "export";
		fileName += FileUtilities.getPathSeparator();
		fileName += tableInfo.getRelatedEtlConf().getOriginAppLocationCode() + "_";
		fileName += tableInfo.getTableName();
		fileName += FileUtilities.getPathSeparator();
		fileName += tableInfo.getTableName();

		fileName += "_" + super.utilities().garantirXCaracterOnNumber(startRecord, 10);
		fileName += "_" + super.utilities().garantirXCaracterOnNumber(lastRecord, 10);

		if (new File(fileName).exists()) {
			super.logInfo("The file '" + fileName + "' is already exists!!! Removing it...");
			new File(fileName).delete();
		}

		if (new File(fileName + ".json").exists()) {
			super.logInfo("The file '" + fileName + ".json' is already exists!!! Removing it...");
			new File(fileName + ".json").delete();
		}

		FileUtilities.tryToCreateDirectoryStructureForFile(fileName);

		file = new File(fileName);
		file.createNewFile();

		return file;
	}

	@Override
	public boolean mustRestartInTheEnd() {
		return false;
	}

	@Override
	public boolean canBeRunInMultipleEngines() {
		return true;
	}

	@Override
	public void afterEtl(List<EtlDatabaseObject> objs, ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers) throws DBException {
	}
}
