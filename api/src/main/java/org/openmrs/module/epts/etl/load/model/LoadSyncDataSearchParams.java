package org.openmrs.module.epts.etl.load.model;

import java.io.File;
import java.io.FilenameFilter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Paths;
import java.sql.Connection;
import java.util.List;

import javax.ws.rs.ForbiddenException;

import org.openmrs.module.epts.etl.controller.OperationController;
import org.openmrs.module.epts.etl.engine.AbstractEtlSearchParams;
import org.openmrs.module.epts.etl.engine.Engine;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.ThreadRecordIntervalsManager;
import org.openmrs.module.epts.etl.load.controller.DataLoadController;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.SearchClauses;
import org.openmrs.module.epts.etl.model.SyncJSONInfo;
import org.openmrs.module.epts.etl.model.base.VOLoaderHelper;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

public class LoadSyncDataSearchParams extends AbstractEtlSearchParams<EtlDatabaseObject> implements FilenameFilter {

	private File currJSONSourceFile;

	/*
	 * The current json info which is being processed
	 */
	private SyncJSONInfo currJSONInfo;

	private String firstFileName;

	private String lastFileName;

	private String fileNamePathern;

	private Engine<EtlDatabaseObject> relatedEngine;

	public LoadSyncDataSearchParams(Engine<EtlDatabaseObject> engine,
			ThreadRecordIntervalsManager<EtlDatabaseObject> limits) {
		super(engine.getJdbcPrimaryDataSource(), limits);

		if (limits != null) {
			this.firstFileName = this.getJdbcPrimaryDataSource().getTableName() + "_"
					+ utilities.garantirXCaracterOnNumber(limits.getCurrentFirstRecordId(), 10) + ".json";
			this.lastFileName = this.getJdbcPrimaryDataSource().getTableName() + "_"
					+ utilities.garantirXCaracterOnNumber(limits.getCurrentLastRecordId(), 10) + ".json";
		}

		this.relatedEngine = engine;
	}

	public File getCurrJSONSourceFile() {
		return this.currJSONSourceFile;
	}

	public SyncJSONInfo getCurrJSONInfo() {
		return this.currJSONInfo;
	}

	public String getFileNamePathern() {
		return this.fileNamePathern;
	}

	public void setFileNamePathern(String fileNamePathern) {
		this.fileNamePathern = fileNamePathern;
	}

	public DataLoadController getRelatedController() {
		return (DataLoadController) this.relatedEngine.getController();
	}

	private File getSyncDirectory() {
		return this.getRelatedController().getSyncDirectory(this.getJdbcPrimaryDataSource());
	}

	@Override
	protected VOLoaderHelper getLoaderHealper() {
		// TODO Auto-generated method stub
		return null;
	}

	private File getNextJSONFileToLoad() {
		File[] files = this.getSyncDirectory().listFiles(this);

		if (files != null && files.length > 0) {
			return files[0];
		}

		return null;
	}

	@Override
	public List<EtlDatabaseObject> search(IntervalExtremeRecord intervalExtremeRecord, EtlDatabaseObject parentObject,
			List<EtlDatabaseObject> auxDataSourceObjects, Connection srcConn, Connection dstCOnn) throws DBException {

		this.currJSONSourceFile = this.getNextJSONFileToLoad();

		if (this.currJSONSourceFile == null) {
			return null;
		}

		this.getRelatedController()
				.logInfo("Loading content on JSON File " + this.currJSONSourceFile.getAbsolutePath());

		try {
			String json = new String(Files.readAllBytes(Paths.get(this.currJSONSourceFile.getAbsolutePath())));

			this.currJSONInfo = SyncJSONInfo.loadFromJSON(json);
			this.currJSONInfo.setFileName(this.currJSONSourceFile.getAbsolutePath());

			return utilities.parseList(this.currJSONInfo.getSyncInfo(), EtlDatabaseObject.class);

		} catch (Exception e) {
			this.getRelatedController().logInfo("Error performing " + this.currJSONSourceFile.getAbsolutePath());

			e.printStackTrace();

			throw new RuntimeException(e);
		}
	}

	@Override
	public SearchClauses<EtlDatabaseObject> generateSearchClauses(IntervalExtremeRecord recordLimits,
			EtlDatabaseObject parentObject, List<EtlDatabaseObject> auxDataSourceObjects, Connection srcConn,
			Connection dstConn) throws DBException {
		// TODO Auto-generated method stub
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
	public int countAllRecords(OperationController<EtlDatabaseObject> controller, Connection conn) throws DBException {

		throw new ForbiddenException();

		/*
		 * DataBaseMergeFromJSONSearchParams syncSearchParams = new
		 * DataBaseMergeFromJSONSearchParams(getRelatedEngine(), null,
		 * getRelatedController().getAppOriginLocationCode());
		 * 
		 * int processed = syncSearchParams.countAllRecords(conn); int notProcessed =
		 * countNotProcessedRecords(conn);
		 * 
		 * return processed + notProcessed;
		 */
	}

	@Override
	public int countNotProcessedRecords(OperationController<EtlDatabaseObject> controller, Connection conn)
			throws DBException {

		try {
			File[] files = this.getSyncDirectory().listFiles(new FilenameFilter() {

				@Override
				public boolean accept(File dir, String name) {
					boolean isJSON = name.toLowerCase().endsWith("json");
					boolean isMinimal = name.toLowerCase().contains("minimal");

					return isJSON && isMinimal;
				}
			});

			int notYetProcessed = 0;

			if (files == null) {
				return 0;
			}

			for (File file : files) {

				try {
					String json = new String(Files.readAllBytes(Paths.get(file.getAbsolutePath())));

					notYetProcessed += SyncJSONInfo.loadFromJSON(json).getQtyRecords();
				} catch (NoSuchFileException e) {
				}
			}

			return notYetProcessed;
		} catch (IOException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		}
	}

	@Override
	public AbstractEtlSearchParams<EtlDatabaseObject> cloneMe() {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public String generateDestinationExclusionClause(Connection srcConn, Connection dstConn) throws DBException {
		// TODO Auto-generated method stub
		return null;
	}
}
