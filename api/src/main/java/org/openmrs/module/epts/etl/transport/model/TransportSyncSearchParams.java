package org.openmrs.module.epts.etl.transport.model;

import java.io.File;
import java.io.FilenameFilter;
import java.io.IOException;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;

import org.openmrs.module.epts.etl.controller.OperationController;
import org.openmrs.module.epts.etl.engine.AbstractEtlSearchParams;
import org.openmrs.module.epts.etl.engine.Engine;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.ThreadRecordIntervalsManager;
import org.openmrs.module.epts.etl.model.SearchClauses;
import org.openmrs.module.epts.etl.model.base.VOLoaderHelper;
import org.openmrs.module.epts.etl.transport.controller.TransportController;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

public class TransportSyncSearchParams extends AbstractEtlSearchParams<TransportRecord> implements FilenameFilter {

	private String firstFileName;

	private String lastFileName;

	private String fileNamePathern;

	private Engine<TransportRecord> relatedEngine;

	public TransportSyncSearchParams(Engine<TransportRecord> engine,
			ThreadRecordIntervalsManager<TransportRecord> limits) {
		super(engine.getJdbcPrimaryDataSource(), limits);

		if (limits != null) {
			this.firstFileName = this.getJdbcPrimaryDataSource().getTableName() + "_"
					+ utilities.garantirXCaracterOnNumber(limits.getCurrentFirstRecordId(), 10) + "_"
					+ utilities.garantirXCaracterOnNumber(limits.getCurrentFirstRecordId(), 10) + ".json";
			this.lastFileName = this.getJdbcPrimaryDataSource().getTableName() + "_"
					+ utilities.garantirXCaracterOnNumber(limits.getCurrentLastRecordId(), 10) + "_"
					+ utilities.garantirXCaracterOnNumber(limits.getCurrentLastRecordId(), 10) + ".json";
		}

		this.relatedEngine = engine;
	}

	public String getFileNamePathern() {
		return this.fileNamePathern;
	}

	public void setFileNamePathern(String fileNamePathern) {
		this.fileNamePathern = fileNamePathern;
	}

	private File getSyncBkpDirectory() throws IOException {
		return this.getRelatedController().getSyncBkpDirectory(this.getJdbcPrimaryDataSource());
	}

	private File getSyncDestinationDirectory() throws IOException {
		return this.getRelatedController().getSyncDestinationDirectory(this.getJdbcPrimaryDataSource());
	}

	public TransportController getRelatedController() {
		return (TransportController) this.relatedEngine.getController();
	}

	private File getSyncDirectory() {
		return this.getRelatedController().getSyncDirectory(this.getJdbcPrimaryDataSource());
	}

	@Override
	protected VOLoaderHelper getLoaderHealper() {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public List<TransportRecord> search(IntervalExtremeRecord intervalExtremeRecord, TransportRecord parentObject,
			List<TransportRecord> auxDataSourceObjects, Connection srcConn, Connection dstCOnn) throws DBException {

		try {
			File[] files = this.getSyncDirectory().listFiles(this);

			List<TransportRecord> etlObjects = new ArrayList<>();

			if (files != null && files.length > 0) {
				etlObjects.add(
						new TransportRecord(files[0], this.getSyncDestinationDirectory(), this.getSyncBkpDirectory()));
			}

			return etlObjects;
		} catch (IOException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		}
	}

	@Override
	public SearchClauses<TransportRecord> generateSearchClauses(IntervalExtremeRecord recordLimits,
			TransportRecord parentObject, List<TransportRecord> auxDataSourceObjects, Connection srcConn,
			Connection dstConn) throws DBException {
		return null;
	}

	@Override
	public boolean accept(File dir, String name) {
		boolean isJSON = name.toLowerCase().endsWith("json");
		boolean isNotMinimal = !name.toLowerCase().contains("minimal");

		boolean isInInterval = true;
		boolean pathernOk = true;

		if (super.hasLimits()) {
			isInInterval = isInInterval && name.compareTo(this.firstFileName) >= 0;
			isInInterval = isInInterval && name.compareTo(this.lastFileName) <= 0;
		}

		if (utilities.stringHasValue(this.fileNamePathern)) {
			pathernOk = name.contains(this.fileNamePathern);
		}

		return isJSON && isNotMinimal && isInInterval && pathernOk;
	}

	@Override
	public int countAllRecords(OperationController<TransportRecord> controller, Connection conn) throws DBException {
		return this.countNotProcessedRecords(controller, conn);
	}

	@Override
	public int countNotProcessedRecords(OperationController<TransportRecord> controller, Connection conn)
			throws DBException {
		File[] files = this.getSyncDirectory().listFiles(this);

		if (files != null) {
			return files.length;
		}

		return 0;
	}

	@Override
	public AbstractEtlSearchParams<TransportRecord> cloneMe() {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public String generateDestinationExclusionClause(Connection srcConn, Connection dstConn) throws DBException {
		// TODO Auto-generated method stub
		return null;
	}
}
