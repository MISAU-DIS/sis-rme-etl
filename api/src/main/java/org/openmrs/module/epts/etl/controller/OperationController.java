package org.openmrs.module.epts.etl.controller;

import java.io.File;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;

import org.openmrs.module.epts.etl.conf.AbstractBaseConfiguration;
import org.openmrs.module.epts.etl.conf.AbstractTableConfiguration;
import org.openmrs.module.epts.etl.conf.DestinationConnectorConnections;
import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.EtlItemConfiguration;
import org.openmrs.module.epts.etl.conf.EtlOperationConfig;
import org.openmrs.module.epts.etl.conf.interfaces.BaseConfiguration;
import org.openmrs.module.epts.etl.conf.types.EtlOperationStatus;
import org.openmrs.module.epts.etl.conf.types.EtlOperationType;
import org.openmrs.module.epts.etl.connector.capability.reader.ConnectorRecordReadersAggregator;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorRecordWritersAggregator;
import org.openmrs.module.epts.etl.engine.AbstractEtlSearchParams;
import org.openmrs.module.epts.etl.engine.Engine;
import org.openmrs.module.epts.etl.engine.EtlProgressMeter;
import org.openmrs.module.epts.etl.engine.FinishedOperationResumeDecision;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.FinishedProgressSnapshot;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.ThreadRecordIntervalsManager;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.OperationProgressInfo;
import org.openmrs.module.epts.etl.model.TableOperationProgressInfo;
import org.openmrs.module.epts.etl.processor.TaskProcessor;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.DateAndTimeUtilities;
import org.openmrs.module.epts.etl.utilities.EtlLogger;
import org.openmrs.module.epts.etl.utilities.concurrent.ThreadPoolService;
import org.openmrs.module.epts.etl.utilities.concurrent.TimeController;
import org.openmrs.module.epts.etl.utilities.concurrent.TimeCountDown;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;
import org.openmrs.module.epts.etl.utilities.io.FileUtilities;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * This class represent a controller of an synchronization operation. Eg. Export
 * data from tables to JSON files.
 * 
 * @author jpboane
 */
public abstract class OperationController<T extends EtlDatabaseObject> extends AbstractBaseConfiguration
		implements Controller {

	public static final Object LOCK = new Object();

	private static final EtlLogger LOG = EtlLogger.getLogger(OperationController.class);

	protected ProcessController processController;

	protected List<Engine<T>> enginesActivititieMonitor;

	protected volatile Engine<T> currentActivititieMonitor;

	protected OperationController<? extends EtlDatabaseObject> child;

	protected String controllerId;

	protected EtlOperationStatus operationStatus;

	protected volatile boolean stopRequested;

	protected EtlOperationConfig operationConfig;

	protected OperationController<? extends EtlDatabaseObject> parent;

	protected boolean selfTreadKilled;

	protected Exception lastException;

	protected OperationProgressInfo progressInfo;

	private List<EtlItemConfiguration> finalizedItems;

	public OperationController(ProcessController processController, EtlOperationConfig operationConfig) {
		OpenConnection conn = null;

		this.processController = processController;
		this.operationConfig = operationConfig;

		this.operationStatus = EtlOperationStatus.NOT_INITIALIZED;

		this.controllerId = operationConfig.generateOperationId();

		try {
			conn = this.openSrcConnection(this);

			this.progressInfo = this.processController.initOperationProgressMeter(this, conn);

			conn.markAsSuccessifullyTerminated();
		} catch (DBException e) {
			throw new RuntimeException(e);
		} finally {
			this.finalizeConnection(conn, this);
		}

	}

	public ProcessController getProcessController() {
		return this.processController;
	}

	public List<Engine<T>> getEnginesActivititieMonitor() {
		return this.enginesActivititieMonitor;
	}

	public Engine<T> getCurrentActivititieMonitor() {
		return this.currentActivititieMonitor;
	}

	public OperationController<? extends EtlDatabaseObject> getChild() {
		return this.child;
	}

	public void setChild(OperationController<? extends EtlDatabaseObject> child) {
		this.child = child;

		if (this.child != null) {
			this.child.setParent(this);
		}
	}

	public String getControllerId() {
		return this.controllerId;
	}

	@Override
	public EtlOperationStatus getOperationStatus() {
		return this.operationStatus;
	}

	@Override
	public void setOperationStatus(EtlOperationStatus status) {
		this.operationStatus = status;
	}

	public EtlOperationConfig getOperationConfig() {
		return this.operationConfig;
	}

	public void setParent(OperationController<? extends EtlDatabaseObject> parent) {
		this.parent = parent;
	}

	public OperationProgressInfo getProgressInfo() {
		return this.progressInfo;
	}

	private List<EtlItemConfiguration> getFinalizedItems() {
		return this.finalizedItems;
	}

	private void setFinalizedItems(List<EtlItemConfiguration> finalizedItems) {
		this.finalizedItems = finalizedItems;
	}

	@Override
	public EtlConfiguration getRelatedEtlConf() {
		return this.processController.getRelatedEtlConf();
	}

	public DBConnectionInfo getDefaultSrcConnInfo() {
		return this.getEtlConfiguration().getDefaultSrcConnInfo();
	}

	public DBConnectionInfo getDefaultDstConnInfo() {
		return this.getEtlConfiguration().getDefaultDstConnInfo();
	}

	public EtlLogger getLogger() {
		return LOG;
	}

	public OperationController<? extends EtlDatabaseObject> getParentController() {
		return this.parent;
	}

	public String getOperationIdentifier() {
		return this.operationConfig.getIdentifier();
	}

	public boolean isParallelModeProcessing() {
		return this.getOperationConfig().isParallelModeProcessing();
	}

	@Override
	public String getOperationId() {
		return this.getOperationId();
	}

	@Override
	public TimeController getTotalTimer() {
		return null;
	}

	@Override
	public TimeController getPauseTimer() {
		return null;
	}

	@Override
	public TimeController getProcessingTimer() {
		return null;
	}

	public EtlConfiguration getEtlConfiguration() {
		return this.getProcessController().getRelatedEtlConf();
	}

	public List<EtlItemConfiguration> getEtlItemConfiguration() {
		return this.getEtlConfiguration().resolveEtlItems(this.getOperationConfig());
	}

	@Override
	public int getWaitTimeToCheckStatus() {
		return this.getEtlConfiguration().getWaitTimeToCheckStatus();
	}

	@JsonIgnore
	public EtlOperationType getOperationType() {
		return this.operationConfig.getOperationType();
	}

	public boolean isResumable() {
		return !this.getOperationConfig().isDoNotSaveOperationProgress();
	}

	public int getQtyRecordsPerProcessing() {
		return this.getOperationConfig().getProcessingBatch();
	}

	@Override
	public boolean isDisabled() {
		return this.getOperationConfig().isDisabled();
	}

	public void resetProgressInfo(Connection conn) throws DBException {

		if (this.progressInfo != null) {
			this.progressInfo.reset(conn);
		}

		this.progressInfo = this.processController.initOperationProgressMeter(this, conn);
	}

	public boolean hasParent() {
		return this.parent != null;
	}

	public boolean hasChild() {
		return this.child != null;
	}

	public boolean hasNestedController() {
		return this.hasChild() || this.hasParent();
	}

	void basicInitAllConfElements() throws DBException {

		if (this.getEtlConfiguration().hasEtlItemsConf() || this.getEtlConfiguration().hasTestingItem()) {

			OpenConnection srcConn = this.openSrcConnection(this);

			try {

				if (this.getEtlConfiguration().hasEtlItemsConf()) {

					for (EtlItemConfiguration config : this.getEtlItemConfiguration()) {

						try (DestinationConnectorConnections connections = config.createDestinationConnections(this)) {
							config.doMinimalTableInitialization(srcConn, connections);
						}
					}
				}

				if (this.getEtlConfiguration().hasTestingItem()) {
					EtlItemConfiguration testingItem = this.getEtlConfiguration().getTestingEtlItemConfiguration();

					try (DestinationConnectorConnections connections = testingItem.createDestinationConnections(this)) {
						testingItem.doMinimalTableInitialization(srcConn, connections);
					}
				}
			} finally {
				this.finalizeConnection(srcConn, this);
			}
		}
	}

	protected synchronized void runInSequencialMode() throws DBException {
		List<EtlItemConfiguration> allSync = null;

		this.changeStatusToRunning();

		if (this.getEtlConfiguration().hasTestingItem()) {
			allSync = this.utilities().parseToList(this.getEtlConfiguration().getTestingEtlItemConfiguration());

			this.logInfo("Working on testing item");
		} else {
			allSync = this.getEtlItemConfiguration();
		}

		this.enginesActivititieMonitor = new ArrayList<Engine<T>>();

		this.logTrace("Running the Process in Sequencial mode!");

		for (EtlItemConfiguration config : allSync) {

			if (config.isDisabled()) {
				this.logDebug(
						("The operation '" + this.getOperationType().name().toLowerCase() + "' On Etl Confinguration '"
								+ config.getConfigCode() + "' is disabled! Skipping...").toUpperCase());

				continue;
			} else if (this.operationTableIsAlreadyFinished(config)) {
				this.logDebug(
						("The operation '" + this.getOperationType().name().toLowerCase() + "' On Etl Confinguration '"
								+ config.getConfigCode() + "' was already finished!").toUpperCase());
			} else if (this.stopRequested()) {
				this.logWarn("ABORTING THE ENGINE PROCESS DUE STOP REQUESTED!");
				break;
			} else {

				TableOperationProgressInfo progressInfo = null;
				Engine<T> engine;
				OpenConnection conn;

				this.logInfo(("Starting operation '" + this.getOperationType().name().toLowerCase()
						+ "' On Etl Confinguration '" + config.getConfigCode() + "'").toUpperCase());

				if (!config.isFullLoaded()) {

					try {
						this.logDebug("Performing the full load of etl item configuration");

						config.fullLoad(this.getOperationConfig());
					} catch (DBException e) {
						e.printStackTrace();

						throw new RuntimeException(e);
					}
				}

				try {
					progressInfo = this.progressInfo.retrieveProgressInfo(config);

					if (progressInfo == null) {

					}

				} catch (NullPointerException e) {
					this.logErr("Error on thread " + this.getControllerId()
							+ ": Progress meter not found for Etl Confinguration [" + config.getConfigCode() + "].", e);

					e.printStackTrace();

					throw e;
				}

				engine = Engine.init(this, config, progressInfo);

				this.logTrace("Opening connection for saving Progress Info");

				conn = this.openDefaultConn(this);

				try {

					if (this.isResumable()) {
						this.logTrace("Saving Progress Info....");

						if (progressInfo != null && !this.mustSkipSavingFinishedProgressInfo(progressInfo)) {
							progressInfo.save(conn);
						}

						this.logTrace("Progress Info Saved!");

					} else {
						this.logTrace("Skiping the saving as the operation  is not resumable");
					}
					conn.markAsSuccessifullyTerminated();
				} catch (DBException e) {
					e.printStackTrace();
					throw new RuntimeException(e);
				} finally {
					this.finalizeConnection(conn, this);
				}

				this.enginesActivititieMonitor.add(engine);
				this.currentActivititieMonitor = engine;

				try {
					engine.run();
				} catch (Exception e) {
					new EtlExceptionImpl("Error occured on etl " + engine.getEngineId(), e);
				}

				if (this.stopRequested() && engine.isStopped()) {
					this.logInfo(("The operation '" + this.getOperationType().name().toLowerCase()
							+ "' On Etl Configuration '" + config.getConfigCode() + "' is stopped successifuly!")
							.toUpperCase());
					break;
				} else {
					this.logInfo(("The operation '" + this.getOperationType().name().toLowerCase()
							+ "' On Etl Configuration '" + config.getConfigCode() + "' is finished!").toUpperCase());

					if (this.getOperationConfig().isRunOnce()) {
						break;
					}
				}
			}
		}

		if (!this.stopRequested()) {
			this.markAsFinished();
		} else {
			this.changeStatusToStopped();
		}
	}

	protected synchronized void runInParallelMode() throws DBException {

		List<EtlItemConfiguration> avaliableItems;

		this.enginesActivititieMonitor = new ArrayList<>();

		this.logInfo("Starting operations in parallel");

		avaliableItems = this.determineAvaliableItems();

		this.getOperationConfig().recalculateThreads(avaliableItems);

		for (EtlItemConfiguration config : avaliableItems) {

			if (this.operationTableIsAlreadyFinished(config)) {
				this.logDebug(
						("The operation '" + this.getOperationType().name().toLowerCase() + "' On Etl Configuration '"
								+ config.getConfigCode() + "' was already finished!").toUpperCase());
			} else if (this.stopRequested()) {
				this.logWarn("ABORTING THE ENGINE INITIALIZER DUE STOP REQUESTED!");

				break;
			} else {
				TableOperationProgressInfo progressInfo = null;
				Engine<T> engine;
				OpenConnection conn;

				this.logInfo("INITIALIZING '" + this.getOperationType().name().toLowerCase()
						+ "' ENGINE FOR ETL CONFIGURATION '" + config.getConfigCode().toUpperCase() + "'");

				if (!config.isFullLoaded()) {

					try {
						this.logDebug("Performing the full load of etl item configuration");

						config.fullLoad(this.getOperationConfig());
					} catch (DBException e) {
						throw new RuntimeException(e);
					}
				}

				try {
					progressInfo = this.progressInfo.retrieveProgressInfo(config);
				} catch (NullPointerException e) {
					this.logErr("Error on thread " + this.getControllerId()
							+ ": Progress meter not found for Etl Confinguration [" + config.getConfigCode() + "].", e);

					e.printStackTrace();

					throw e;
				}

				if (this.progressInfo.getItemsProgressInfo() == null) {
					progressInfo = this.progressInfo.retrieveProgressInfo(config);
				}

				engine = Engine.init(this, config, progressInfo);

				conn = this.openDefaultConn(this);

				try {

					if (this.isResumable()) {
						this.logTrace("Saving Progress Info....");

						if (!this.mustSkipSavingFinishedProgressInfo(progressInfo)) {
							progressInfo.save(conn);
						}

						this.logTrace("Progress Info Saved!");

					}
					conn.markAsSuccessifullyTerminated();
				} catch (DBException e) {
					throw new RuntimeException(e);
				} finally {
					conn.finalizeConnection(this);
				}

				this.startAndAddToEnginesActivititieMonitor(engine);
			}
		}

		this.changeStatusToRunning();
	}

	private List<EtlItemConfiguration> determineAvaliableItems() {
		List<EtlItemConfiguration> avaliableItems = new ArrayList<>();

		if (this.getEtlConfiguration().hasTestingItem()) {
			avaliableItems = this.utilities().parseToList(this.getEtlConfiguration().getTestingEtlItemConfiguration());

			this.logInfo("Working on testing item");
		} else {
			List<EtlItemConfiguration> allSync = this.getEtlItemConfiguration();

			this.logDebug("Determine finalized operations...");

			for (EtlItemConfiguration config : allSync) {

				if (this.operationTableIsAlreadyFinished(config)) {
					this.logDebug(("The operation '" + this.getOperationType().name().toLowerCase()
							+ "' On Etl Configuration '" + config.getConfigCode() + "' was already finished!")
							.toUpperCase());

					this.addItemToFinalized(config);
				} else {
					avaliableItems.add(config);
				}
			}
		}
		return avaliableItems;
	}

	public boolean operationTableIsAlreadyFinished(EtlItemConfiguration etlConfig) {

		// A stream never finishes for good: each run consumes the messages that arrived
		// since the last one
		if (this.supportsStreamSources() && etlConfig.usesStreamSource()) {
			return false;
		}

		try {
			TableOperationProgressInfo tableOpPm = this.retrieveProgressInfo(etlConfig);

			if (tableOpPm == null) {
				this.logWarn("No Table Operation Info found for [" + etlConfig.getConfigCode() + "]");
			} else {
				EtlProgressMeter sPm = tableOpPm.getProgressMeter();

				if (sPm == null) {
					this.logWarn("The progress meter for etl configuration is not exists [" + etlConfig.getConfigCode()
							+ "]");
				} else {
					// With resumeFinishedOnNewRecords the item is handed to the Engine, which
					// reopens it only if there are new records on the source
					return sPm.isFinished() && !this.mustRestartInTheEnd()
							&& !this.resumeFinishedOnNewRecords(etlConfig);
				}
			}
		} catch (Exception e) {
		}

		return false;
	}

	public boolean operationIsAlreadyFinished() {

		if (this.getEtlConfiguration().hasEtlItemsConf()) {

			for (EtlItemConfiguration config : this.getEtlItemConfiguration()) {

				if (!this.operationTableIsAlreadyFinished(config)) {
					return false;
				}
			}
		}

		if (this.hasChild()) {

			if (!this.getChild().operationIsAlreadyFinished()) {
				return false;
			}
		}

		return !this.getEtlConfiguration().hasTestingItem();
	}

	public boolean childOperationsAreAlreadyFinished() {

		if (this.hasChild()) {

			if (!this.getChild().operationIsAlreadyFinished()) {
				return false;
			}
		}

		return true;

	}

	@JsonIgnore
	public CommonUtilities utilities() {
		return CommonUtilities.getInstance();
	}

	private void startAndAddToEnginesActivititieMonitor(Engine<T> activitityMonitor) {
		this.getEnginesActivititieMonitor().add(activitityMonitor);
		this.currentActivititieMonitor = activitityMonitor;

		ThreadPoolService.getInstance().createNewThreadPoolExecutor(activitityMonitor.getEngineId())
				.execute(activitityMonitor);
	}

	@Override
	public String toString() {
		return this.controllerId;
	}

	@Override
	public void run() {

		try {

			boolean running = true;

			this.logDebug("Starting Processs...");

			this.onStart();

			if (this.stopRequested()) {
				this.logWarn(
						"THE OPERATION " + this.getControllerId() + " COULD NOT BE INITIALIZED DUE STOP REQUESTED!!!!");

				this.changeStatusToStopped();

				if (this.hasChild()) {
					this.getChild().requestStop();
				}
			} else if (this.operationIsAlreadyFinished()) {
				this.logWarn("THE OPERATION " + this.getControllerId() + " WAS ALREADY FINISHED!");

				this.changeStatusToFinished();
			} else {
				this.basicInitAllConfElements();

				if (this.isParallelModeProcessing()) {
					this.runInParallelMode();
				} else {
					this.runInSequencialMode();
				}
			}

			while (running) {
				TimeCountDown.sleep(this.getWaitTimeToCheckStatus());

				if (this.isFinished()) {
					this.markAsFinished();
					this.onFinish();

					running = false;
				} else if (this.isStopped()) {
					running = false;

					this.onStop();
				}

				if (this.getOperationConfig().isParallelModeProcessing()) {

					if (this.getEnginesActivititieMonitor() != null) {

						int qty = 0;

						String msg = "\nRUNNING ITEMS...\n";

						msg += "----------------------------------------\n";

						for (Engine<T> engine : this.getEnginesActivititieMonitor()) {

							if (engine.isRunning()) {
								qty++;

								msg += qty + "." + engine.getEtlConfigCode() + "\n";
							}
						}

						msg += "----------------------------------------";

						this.logWarn(msg, 60, false);
					}
				}

			}
		} catch (Exception e) {
			e.printStackTrace();
			this.requestStopDueError(null, e);
		}

		super.warn("RUN IS FINISHED FOR OPERATION {}", this);
	}

	@Override
	public boolean stopRequested() {
		return this.stopRequested;
	}

	@Override
	public boolean isStopped() {

		if (this.isNotInitialized()) {
			return false;
		}

		if (this.isParallelModeProcessing() && this.getEnginesActivititieMonitor() != null) {

			for (Engine<T> monitor : this.getEnginesActivititieMonitor()) {

				if (!monitor.isStopped()) {
					return false;
				}
			}

			return true;
		}

		return this.operationStatus == EtlOperationStatus.STOPPED;
	}

	@Override
	public boolean isFinished() {

		if (this.isNotInitialized()) {
			return false;
		}

		if (this.isParallelModeProcessing() && this.getEnginesActivititieMonitor() != null) {

			for (Engine<T> monitor : this.getEnginesActivititieMonitor()) {

				if (!monitor.isFinished()) {
					return false;
				}
			}

			return true;
		} else {
			return this.operationStatus == EtlOperationStatus.FINISHED;
		}
	}

	public synchronized void markTableOperationAsFinished(EtlItemConfiguration conf) throws DBException {
		this.markTableOperationAsFinished(conf, false);
	}

	/**
	 * @param finishedByIntroMode true for an item finished by the intro mode: its
	 *                            finished snapshot is marked as such, so
	 *                            quickStatusCheck only trusts it while the intro
	 *                            mode is on
	 */
	public synchronized void markTableOperationAsFinished(EtlItemConfiguration conf, boolean finishedByIntroMode)
			throws DBException {

		TableOperationProgressInfo progressInfo;

		this.logDebug("FINISHING OPERATION ON TABLE " + conf.getConfigCode().toUpperCase());

		progressInfo = this.retrieveProgressInfo(conf);

		progressInfo.getProgressMeter().changeStatusToFinished();

		if (this.isResumable()) {
			OpenConnection conn = this.openDefaultConn(this);
			FinishedProgressSnapshot snapshot;

			try {
				progressInfo.save(conn);
				conn.markAsSuccessifullyTerminated();
			} catch (DBException e) {
				throw new RuntimeException(e);
			} finally {
				conn.finalizeConnection(this);
			}

			// Written only after the database is updated: the file never says finished
			// when the database does not
			snapshot = FinishedProgressSnapshot.fromProgressMeter(progressInfo.getProgressMeter());

			snapshot.setIntroMode(finishedByIntroMode);

			ThreadRecordIntervalsManager.writeFinishedProgress(this, progressInfo.getOperationId(), snapshot);
		}
	}

	public File generateTableProcessStatusFile_(AbstractTableConfiguration conf) {
		String operationId = this.getControllerId() + "_" + conf.getTableName();

		String fileName = this.generateOperationStatusFolder() + FileUtilities.getPathSeparator() + operationId;

		return new File(fileName);
	}

	public File generateOperationStatusFile() {
		return new File(
				this.generateOperationStatusFolder() + FileUtilities.getPathSeparator() + this.getControllerId());
	}

	public String generateOperationStatusFolder() {
		String rootFolder = this.getProcessController().getProcessInfo().generateProcessStatusFolder();

		String subFolder = "";

		subFolder = this.getOperationType().name().toLowerCase() + FileUtilities.getPathSeparator()
				+ this.getEtlConfiguration().getOriginAppLocationCode();

		subFolder += FileUtilities.getPathSeparator() + this.getEtlConfiguration().getConfigFileName();

		return rootFolder + FileUtilities.getPathSeparator() + subFolder;
	}

	public void markAsFinished() {
		this.logDebug("FINISHING OPERATION " + this.getControllerId());

		this.logDebug(
				"WRITING OPERATION STATUS ON FILE [" + this.generateOperationStatusFile().getAbsolutePath() + "]");

		if (!this.progressInfo.isFinished()) {
			this.progressInfo.changeStatusToFinished();
		}

		this.changeStatusToFinished();

		this.logInfo("OPERATION FINISHED!");
	}

	@Override
	public void onStart() {

		if (!this.generateOperationStatusFile().exists()) {

			if (this.progressInfo.getStartTime() == null) {
				this.progressInfo.setStartTime(DateAndTimeUtilities.getCurrentDate());
			}

			this.progressInfo.changeStatusToRunning();
		}

		if (this.progressInfo.getStartTime() == null) {
			this.progressInfo.setStartTime(DateAndTimeUtilities.getCurrentDate());
		}

		this.changeStatusToRunning();
	}

	@Override
	public void onSleep() {
	}

	@Override
	public void onStop() {

		if (this.lastException == null) {
			this.logWarn("THE PROCESS " + this.getControllerId().toUpperCase() + " WAS STOPPED!!!");
		} else {
			this.logErr("THE PROCESS " + this.getControllerId().toUpperCase() + " WAS STOPPED DUE ERROR!!!",
					this.lastException);

			this.lastException.printStackTrace();
		}

		this.processController.handleControllerFinalization(this);
	}

	@Override
	public void onFinish() {
		this.logDebug("FINISHING OPERATION " + this.getControllerId());

		this.processController.handleControllerFinalization(this);
	}

	@Override
	public void killSelfCreatedThreads() {

		if (this.selfTreadKilled) {
			return;
		}

		if (this.enginesActivititieMonitor != null) {

			for (Engine<T> monitor : this.getEnginesActivititieMonitor()) {
				ThreadPoolService.getInstance().terminateTread(LOG, monitor.getEngineId(), monitor);
			}
		}

		this.selfTreadKilled = true;
	}

	public boolean mustRestartInTheEnd() {
		return this.getOperationConfig().mustRestartInTheEnd();
	}

	public abstract TaskProcessor<T> initRelatedTaskProcessor(Engine<T> monitor, IntervalExtremeRecord limits,
			boolean runningInConcurrency);

	public abstract long getMinRecordId(Engine<? extends EtlDatabaseObject> engine);

	public abstract long getMaxRecordId(Engine<? extends EtlDatabaseObject> engine);

	public void refresh() {
	}

	public void requestStopDueError(Engine<T> monitor, Exception e) {

		if (e == null) {
			throw new EtlExceptionImpl("The exception error is empty");
		}

		this.logErr("Requesting stop due error", e);

		this.getProcessController().requestStop();
	}

	@Override
	public boolean isNotInitialized() {

		if (Controller.super.isInitialized()) {
			return false;
		}

		this.child = this.getChild();

		if (this.child != null) {
			return this.child.isNotInitialized();
		}

		return true;
	}

	@Override
	public void requestStop() {

		if (this.stopRequested()) {
			return;
		}

		synchronized (LOCK) {

			boolean atLeastOneEngineIsRunning = false;

			if (this.stopRequested()) {
				return;
			}

			this.logTrace("Requesting stop of the operation...");

			if (this.isNotInitialized()) {
				this.logDebug("The operation was not initialized! Stopping now!");
				this.changeStatusToStopped();
				return;
			}

			this.stopRequested = true;

			if (this.getEnginesActivititieMonitor() != null) {

				for (Engine<T> engine : this.getEnginesActivititieMonitor()) {
					engine.requestStop();
				}
			}

			if (this.getChild() != null) {
				this.logWarn("Requesting child to stop...");

				this.getChild().requestStop();
			}

			if (this.getEnginesActivititieMonitor() != null) {

				for (Engine<T> engine : this.getEnginesActivititieMonitor()) {

					if (engine.isRunning()) {
						atLeastOneEngineIsRunning = true;
					}
				}
			}

			if (!atLeastOneEngineIsRunning) {
				this.logDebug("No engine is running! Stopping now as requested!");

				this.changeStatusToStopped();
			}
		}
	}

	public TableOperationProgressInfo retrieveProgressInfo(EtlItemConfiguration config) {

		if (this.progressInfo != null && this.utilities().listHasElement(this.progressInfo.getItemsProgressInfo())) {

			for (TableOperationProgressInfo item : this.progressInfo.getItemsProgressInfo()) {

				if (item.getEtlConfiguration().equals(config)) {
					return item;
				}
			}
		}

		return null;
	}

	@JsonIgnore
	public OpenConnection openDefaultConn(BaseConfiguration opendFrom) {
		return this.getProcessController().openDefaultConn(opendFrom);
	}

	public OpenConnection openSrcConnection(BaseConfiguration opendFrom) throws DBException {
		return this.getProcessController().openConnection(opendFrom);
	}

	public OpenConnection tryToOpenDstConn(BaseConfiguration opendFrom) throws DBException {
		return this.getProcessController().tryToOpenDstConn(opendFrom);
	}

	public void logWarn(String msg) {
		this.processController.logWarn(msg);
	}

	public void logWarn(String msg, Object... arguments) {
		this.processController.logWarn(msg, arguments);
	}

	public void logTrace(String msg) {
		this.processController.logTrace(msg);
	}

	public void logTrace(String msg, Object... arguments) {
		this.processController.logTrace(msg, arguments);
	}

	@Override
	public void logWarn(String msg, long interval, boolean suppressIfAnyRecentLog) {
		this.processController.logWarn(msg, interval, suppressIfAnyRecentLog);
	}

	public void logErr(String msg, Exception e, Object... arguments) {
		this.processController.logErr(msg, e, arguments);
	}

	@Override
	public void logErr(String msg, Throwable e) {
		this.processController.logErr(msg, e);
	}

	public void logErr(String msg, Exception e) {
		this.processController.logErr(msg, e);
	}

	public void logInfo(String msg, Object... arguments) {
		this.processController.logInfo(msg, arguments);
	}

	public void logInfo(String msg) {
		this.processController.logInfo(msg);
	}

	public void logDebug(String msg) {
		this.processController.logDebug(msg);
	}

	public void logDebug(String msg, Object... arguments) {
		this.processController.logDebug(msg, arguments);
	}

	/**
	 * @return true if the finished status of the etl items must be read from their
	 *         files under the "threads" folder instead of the database
	 */
	public boolean quickStatusCheck() {
		return this.isResumable() && this.getOperationConfig().quickStatusCheck();
	}

	/**
	 * With quickStatusCheck a finished item handed to an Engine (see
	 * resumeFinishedOnNewRecords) is not saved before running: nothing changed and
	 * saving would query the database.
	 */
	private boolean mustSkipSavingFinishedProgressInfo(TableOperationProgressInfo progressInfo) {
		return this.quickStatusCheck() && progressInfo.getProgressMeter() != null
				&& progressInfo.getProgressMeter().isFinished();
	}

	/**
	 * @return true if a finished operation on the given item must be reopened when
	 *         new records appear on the source. The item value overrides the
	 *         operation value.
	 */
	public boolean resumeFinishedOnNewRecords(EtlItemConfiguration item) {
		return FinishedOperationResumeDecision.isEnabled(item != null ? item.getResumeFinishedOnNewRecords() : null,
				this.getOperationConfig().resumeFinishedOnNewRecords(), this.isResumable(), this.mustRestartInTheEnd());
	}

	public abstract boolean canBeRunInMultipleEngines();

	/**
	 * @return true when the operation reads the records of a STREAM source (Kafka,
	 *         JMS, ...) from a message session. The other operations treat such
	 *         items as usual.
	 */
	public boolean supportsStreamSources() {
		return false;
	}

	public abstract void afterEtl(List<T> objs, ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers) throws DBException;

	public abstract AbstractEtlSearchParams<T> initMainSearchParams(ThreadRecordIntervalsManager<T> intervalsMgt,
			Engine<T> engine);

	public synchronized void finalize(Engine<T> engine) {
		this.addItemToFinalized(engine.getEtlItemConfiguration());
	}

	private synchronized void addItemToFinalized(EtlItemConfiguration item) {

		if (this.getFinalizedItems() == null) {
			this.setFinalizedItems(new ArrayList<>());
		}

		this.getFinalizedItems().add(item);

	}
}
