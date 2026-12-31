package org.openmrs.module.epts.etl.engine;

import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseDialects;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration;
import java.sql.SQLException;
import java.io.File;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;

import org.openmrs.module.epts.etl.conf.AbstractBaseConfiguration;
import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.EtlItemConfiguration;
import org.openmrs.module.epts.etl.conf.EtlOperationConfig;
import org.openmrs.module.epts.etl.conf.datasource.JdbcTablePrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.PrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.BaseConfiguration;
import org.openmrs.module.epts.etl.conf.types.EtlOperationStatus;
import org.openmrs.module.epts.etl.conf.types.EtlOperationType;
import org.openmrs.module.epts.etl.conf.types.EtlTotalRecordsCountStrategy;
import org.openmrs.module.epts.etl.conf.types.ExtraDataSourcesCountMode;
import org.openmrs.module.epts.etl.conf.types.ParallelProcessingStrategyType;
import org.openmrs.module.epts.etl.connector.ConnectorReadRequest;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.capability.ConnectorCapabilityProvider;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordWriter;
import org.openmrs.module.epts.etl.connector.capability.reader.ConnectorRecordReadersAggregator;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorRecordWritersAggregator;
import org.openmrs.module.epts.etl.connector.messaging.ConnectorMessageReader;
import org.openmrs.module.epts.etl.connector.messaging.MessageStreamRecordReader;
import org.openmrs.module.epts.etl.connector.messaging.MessageStreamSession;
import org.openmrs.module.epts.etl.connector.spi.ConnectorProviders;
import org.openmrs.module.epts.etl.connector.spi.ConnectorReaderContext;
import org.openmrs.module.epts.etl.controller.OperationController;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.FinishedProgressSnapshot;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.ThreadRecordIntervalsManager;
import org.openmrs.module.epts.etl.etl.model.parent.DefaultParentPersistenceRequest;
import org.openmrs.module.epts.etl.etl.model.persistence.EnginePersistenceCoordinator;
import org.openmrs.module.epts.etl.etl.model.persistence.PersistenceType;
import org.openmrs.module.epts.etl.etl.model.stage.StageAreaPersistenceRequest;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.EtlInfo;
import org.openmrs.module.epts.etl.model.TableOperationProgressInfo;
import org.openmrs.module.epts.etl.model.pojo.generic.EtlOperationResultHeader;
import org.openmrs.module.epts.etl.model.pojo.generic.RecordWithDefaultParentInfo;
import org.openmrs.module.epts.etl.processor.TaskProcessor;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.EtlLogger;
import org.openmrs.module.epts.etl.utilities.concurrent.MonitoredOperation;
import org.openmrs.module.epts.etl.utilities.concurrent.TimeController;
import org.openmrs.module.epts.etl.utilities.concurrent.TimeCountDown;
import org.openmrs.module.epts.etl.utilities.db.DBUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;
import org.openmrs.module.epts.etl.utilities.io.FileUtilities;

/**
 * This class monitor all {@link TaskProcessor}s of an
 * {@link OperationController}
 *
 * @author jpboane
 */
public class Engine<T extends EtlDatabaseObject> extends AbstractBaseConfiguration implements MonitoredOperation {

	private static final EtlLogger LOG = EtlLogger.getLogger(Engine.class);

	private static final int MAX_TRANSACTION_ATTEMPTS = 5;

	private static CommonUtilities utilities = CommonUtilities.getInstance();

	private volatile boolean recordsWithDefaultParentsFound;

	private volatile boolean resumedFromSavedIntervals;

	private final Object LOCK = new Object();

	private OperationController<T> controller;

	private EtlItemConfiguration etlItemConfiguration;

	private String engineId;

	private volatile EtlOperationStatus operationStatus;

	private volatile boolean stopRequested;

	/**
	 * True while {@link #run()} still owns the Engine lifecycle. A stop request may
	 * prevent new work, but must not publish STOPPED while a processing strategy is
	 * committing its current work or flushing auxiliary persistence.
	 */
	private volatile boolean executionActive;

	protected TableOperationProgressInfo tableOperationProgressInfo;

	protected List<IntervalExtremeRecord> excludedRecordsLimits;

	private AbstractEtlSearchParams<T> searchParams;

	private MigrationFinalCheckStatus finalCheckStatus;

	private List<TaskProcessor<T>> currentTaskProcessor;

	/**
	 * Cache of the SQL filter generated for ExtraDataSourcesCountMode.SQL
	 */
	private ExtraDataSourcesCountSqlFilter extraDataSourcesCountSqlFilter;

	/**
	 * Cache of the verification of support for ExtraDataSourcesCountMode.EVALUATE
	 */
	private Boolean extraDataSourcesCountEvaluationSupported;

	private int currentIteration;

	/**
	 * True when this engine starts on an item already finished and
	 * resumeFinishedOnNewRecords is enabled: the source must be checked for new
	 * records before deciding to process or to keep the item finished.
	 */
	private boolean checkFinishedOperationForNewRecords;

	/**
	 * When greater than zero, the intervals manager starts at this record instead
	 * of minRecordId (only the new records of a reopened finished operation).
	 */
	private long resumeFromRecordId;

	/**
	 * The new records interval of a reopened finished operation whose count must be
	 * added to the previous total. Null when there is nothing to add.
	 */
	private FinishedOperationResumeDecision pendingTotalIncrement;

	/**
	 * True when this engine finished its item because the intro mode percentage was
	 * reached (records may remain)
	 */
	private boolean finishedByIntroMode;

	private boolean fileBatchPolicyLogged;

	private final EnginePersistenceCoordinator persistenceCoordinator;

	public Engine(OperationController<T> controller, EtlItemConfiguration etlItemConfiguration,
			TableOperationProgressInfo tableOperationProgressInfo) {
		this.controller = controller;
		this.etlItemConfiguration = etlItemConfiguration;

		this.operationStatus = EtlOperationStatus.NOT_INITIALIZED;
		this.tableOperationProgressInfo = tableOperationProgressInfo;

		this.engineId = this.getTableOperationProgressInfo().getOperationId();

		this.finalCheckStatus = MigrationFinalCheckStatus.NOT_INITIALIZED;
		this.persistenceCoordinator = new EnginePersistenceCoordinator();
	}

	public OperationController<T> getController() {
		return this.controller;
	}

	public EtlItemConfiguration getEtlItemConfiguration() {
		return this.etlItemConfiguration;
	}

	public String getEngineId() {
		return this.engineId;
	}

	@Override
	public EtlOperationStatus getOperationStatus() {
		return this.operationStatus;
	}

	@Override
	public void setOperationStatus(EtlOperationStatus status) {
		this.operationStatus = status;
	}

	public TableOperationProgressInfo getTableOperationProgressInfo() {
		return this.tableOperationProgressInfo;
	}

	public void setExcludedRecordsLimits(List<IntervalExtremeRecord> excludedRecordsLimits) {
		this.excludedRecordsLimits = excludedRecordsLimits;
	}

	public AbstractEtlSearchParams<T> getSearchParams() {
		return this.searchParams;
	}

	public void setSearchParams(AbstractEtlSearchParams<T> searchParams) {
		this.searchParams = searchParams;
	}

	public MigrationFinalCheckStatus getFinalCheckStatus() {
		return this.finalCheckStatus;
	}

	public List<TaskProcessor<T>> getCurrentTaskProcessor() {
		return this.currentTaskProcessor;
	}

	public int getCurrentIteration() {
		return this.currentIteration;
	}

	public EnginePersistenceCoordinator getPersistenceCoordinator() {
		return this.persistenceCoordinator;
	}

	public ThreadRecordIntervalsManager<T> getThreadRecordIntervalsManager() {
		return this.getSearchParams().getThreadRecordIntervalsManager();
	}

	public List<IntervalExtremeRecord> getExcludedRecordsIntervals() {
		return this.excludedRecordsLimits;
	}

	public long getMinRecordId() {
		return this.getProgressMeter().getMinRecordId();
	}

	public long getMaxRecordId() {
		return this.getProgressMeter().getMaxRecordId();
	}

	public JdbcTablePrimaryDataSourceConfiguration getJdbcPrimaryDataSource() {
		return this.getEtlItemConfiguration().requireJdbcPrimaryDataSource();
	}

	public PrimaryDataSourceConfiguration getPrimaryDataSource() {
		return this.getEtlItemConfiguration().getPrimaryDataSource();
	}

	@Override
	public String getOperationId() {
		return this.getEngineId();
	}

	public String getEtlConfigCode() {
		return this.getEtlItemConfiguration().getConfigCode();
	}

	public EtlProgressMeter getProgressMeter() {
		return this.tableOperationProgressInfo != null ? this.tableOperationProgressInfo.getProgressMeter() : null;
	}

	@Override
	public EtlConfiguration getRelatedEtlConf() {
		return this.getEtlItemConfiguration().getRelatedEtlConf();
	}

	public DBConnectionInfo getDefaultDstConnInfo() {
		return this.getRelatedOperationController().getDefaultDstConnInfo();
	}

	public DBConnectionInfo getDefaultSrcConnInfo() {
		return this.getRelatedOperationController().getDefaultSrcConnInfo();
	}

	public int getMaxSupportedProcessors() {
		return this.getController().getOperationConfig().getMaxSupportedProcessors();
	}

	public void setMaxSupportedProcessors(int maxSupportedProcessors) {
		this.getController().getOperationConfig().setMaxSupportedProcessors(maxSupportedProcessors);
	}

	public void setMaxRecordsPerProcessing(int maxRecordsPerProcessing) {
		this.getController().getOperationConfig().setProcessingBatch(maxRecordsPerProcessing);
	}

	public OperationController<T> getRelatedOperationController() {
		return this.controller;
	}

	public EtlOperationConfig getRelatedEtlOperationConfig() {
		return this.getRelatedOperationController().getOperationConfig();
	}

	@Override
	public TimeController getTotalTimer() {
		return this.getProgressMeter() != null ? this.getProgressMeter().getTotalTimer() : null;
	}

	@Override
	public TimeController getProcessingTimer() {
		return this.getProgressMeter() != null ? this.getProgressMeter().getProcessingTimer() : null;
	}

	@Override
	public TimeController getPauseTimer() {
		return this.getProgressMeter() != null ? this.getProgressMeter().getPauseTimer() : null;
	}

	@Override
	public int getWaitTimeToCheckStatus() {
		return 5;
	}

	/**
	 * @return true if the intro mode applies to this engine: intro mode on, ETL
	 *         operation and not restarting in the end
	 */
	public boolean isIntroModeActive() {
		return this.getRelatedEtlConf().introMode()
				&& this.getRelatedEtlOperationConfig().getOperationType() == EtlOperationType.ETL
				&& !this.mustRestartInTheEnd();
	}

	public void registerDefaultParentPersistence(TaskProcessor<?> owner, EtlInfo etlInfo) {
		this.recordsWithDefaultParentsFound = true;

		this.getPersistenceCoordinator().register(owner, new DefaultParentPersistenceRequest(etlInfo));
	}

	public void registerStageAreaPersistence(TaskProcessor<?> owner, List<EtlDatabaseObject> sourceObjects,
			ConnectorRecordReadersAggregator readers, ConnectorRecordWritersAggregator writers) throws DBException {
		this.getPersistenceCoordinator().register(owner, new StageAreaPersistenceRequest(owner, sourceObjects));

		if (this.canFlushStageAreaImmediately(owner)) {
			this.flushStageArea(readers, writers);
		}
	}

	private boolean canFlushStageAreaImmediately(TaskProcessor<?> owner) {
		return !this.getRelatedEtlConf().hasTestingItem() && (!owner.isRunningInConcurrency()
				|| this.determineProcessingStrategy().usesSinglePersistenceWorker());
	}

	public OpenConnection tryToOpenDstConn(BaseConfiguration opendFrom) throws DBException {
		return this.getController().tryToOpenDstConn(opendFrom);
	}

	public List<OpenConnection> tryToOpenDstConn(int qtyConnections, BaseConfiguration opendFrom) throws DBException {
		List<OpenConnection> conns = new ArrayList<>(qtyConnections);

		for (int i = 0; i < qtyConnections; i++) {
			conns.add(this.tryToOpenDstConn(opendFrom));
		}

		return conns;
	}

	protected boolean mustDoFinalCheck() {

		if (this.getRelatedOperationController().getOperationConfig().skipFinalDataVerification()) {
			return false;
		} else {
			OpenConnection srcConn = null;
			OpenConnection dstConn = null;

			try {
				srcConn = this.getRelatedEtlConf().openSrcConn(this);
				dstConn = this.tryToOpenDstConn(this);

				if (dstConn != null && DBUtilities.isSameDatabaseServer(srcConn, dstConn)) {
					return utilities.stringHasValue(
							this.getSearchParams().generateDestinationExclusionClause(srcConn, dstConn));
				} else {
					return false;
				}
			} catch (DBException e) {
				throw new RuntimeException(e);
			} finally {
				this.finalizeConnection(dstConn, this);
				this.finalizeConnection(srcConn, this);
			}
		}
	}

	@Override
	public void changeStatusToRunning() {
		MonitoredOperation.super.changeStatusToRunning();

		this.updateProgressInfo(EtlOperationStatus.RUNNING);
	}

	@Override
	public void changeStatusToStopping() {
		MonitoredOperation.super.changeStatusToStopping();

		this.updateProgressInfo(EtlOperationStatus.STOPPING);
	}

	@Override
	public void changeStatusToStopped() {
		MonitoredOperation.super.changeStatusToStopped();

		this.updateProgressInfo(EtlOperationStatus.STOPPED);
	}

	@Override
	public void changeStatusToFinished() {
		MonitoredOperation.super.changeStatusToFinished();

		this.updateProgressInfo(EtlOperationStatus.FINISHED);
	}

	@Override
	public void changeStatusToPaused() {
		MonitoredOperation.super.changeStatusToPaused();

		this.updateProgressInfo(EtlOperationStatus.PAUSED);
	}

	private void updateProgressInfo(EtlOperationStatus status) {
		OpenConnection conn = null;

		this.getTableOperationProgressInfo().getProgressMeter().changeStatus(status);

		try {
			conn = this.getRelatedEtlConf().openSrcConn(this);

			this.getTableOperationProgressInfo().save(conn);

			conn.markAsSuccessifullyTerminated();
		} catch (DBException e) {
			throw new EtlExceptionImpl(e);
		} finally {
			this.finalizeConnection(conn, this);
		}
	}

	@Override
	public void run() {
		this.beginExecutionLifecycle();

		// Must be determined before the status changes to RUNNING
		this.checkFinishedOperationForNewRecords = this.mustCheckFinishedOperationForNewRecords();

		try {
			boolean restart;

			if (this.usesStreamSource()) {
				this.runStream();

				return;
			}

			if (this.checkFinishedOperationForNewRecords) {
				this.checkFinishedOperationForNewRecords = false;

				if (!this.reopenFinishedOperationIfThereAreNewRecords()) {
					this.keepFinishedOperationUntouched();

					return;
				}
			}

			do {
				this.changeStatusToRunning();

				if (this.stopRequested() || this.isStopped()) {
					this.logWarn("Aborting engine as stop requested!", 10, true);

					return;
				}

				restart = this.runIteration();

				if (restart) {
					this.prepareAndInitializeRerun();
				}
			} while (restart && !this.stopRequested());
		} catch (Exception e) {
			this.stopOperationDueError(e);

			this.logErr(e.getLocalizedMessage(), e);
		} finally {
			this.completeExecutionLifecycle();
		}
	}

	void beginExecutionLifecycle() {
		this.executionActive = true;
	}

	void completeExecutionLifecycle() {
		this.executionActive = false;

		if (this.stopRequested() && !this.isFinished()) {
			// Reaching this point means the active strategy has returned. Its workers,
			// transaction and final auxiliary-persistence flush are no longer in flight.
			this.changeStatusToStopped();
		}
	}

	private boolean runIteration() throws DBException, Exception {
		EtlTotalRecordsCountStrategy countStrategy;

		this.ensureIterationIsInitialized();

		// Currently this mean that the operation was finalized within the
		// #ensureIterationIsInitialized
		if (this.getOperationStatus().stopped()) {
			return this.mustRestartInTheEnd() && !this.stopRequested();
		}

		this.ensureSearchParamInitialized();

		this.addNewRecordsToPreviousTotal();

		countStrategy = this.getRelatedEtlOperationConfig().getTotalCountStrategy();

		this.calculateStatistics(this.getProgressMeter().getTotal() > 0 && countStrategy.isCountAlways()
				? EtlTotalRecordsCountStrategy.COUNT_ONCE
				: null);

		this.logDebug("Saving ThreadRecordIntervalsManager...");

		this.getSearchParams().getThreadRecordIntervalsManager().save();

		this.logTrace("ThreadRecordIntervalsManager saved!");

		if (this.getRelatedEtlOperationConfig().usesDefaultRecords()) {

			this.logDebug("CREATING DEFAULT PARENT OBJECTS");

			this.getEtlItemConfiguration().tryToCreateDefaultRecordsForAllTables();

			this.logTrace("DEFAULT PARENT OBJECTS CREATED");
		}

		this.process(this.determineProcessingStrategy());

		this.performEngineFinalization();

		return this.mustRestartInTheEnd() && !this.stopRequested();
	}

	public ParallelProcessingStrategyType determineProcessingStrategy() {
		ParallelProcessingStrategyType configuredStrategy = this.getParallelProcessingStrategy();

		if (configuredStrategy.isMultiThreaded() && this.getMaxSupportedProcessors() <= 1) {
			return ParallelProcessingStrategyType.SINGLE_THREAD;
		}

		return configuredStrategy;
	}

	private void ensureIterationIsInitialized() throws DBException {
		long minRecId;
		long maxRecId = 0;

		this.logWarn("INITIALIZING ENGINE FOR ETL CONFIG ["
				+ this.getEtlItemConfiguration().getConfigCode().toUpperCase() + "]");

		minRecId = this.tableOperationProgressInfo.getProgressMeter().getMinRecordId();

		if (minRecId == 0) {
			this.logInfo("DETERMINING MIN RECORD FOR " + this.getPrimaryDataSource().getObjectName());

			minRecId = this.getController().getMinRecordId(this);

			this.logDebug("FOUND MIN RECORD " + this.getEtlItemConfiguration() + " = " + minRecId);

			this.tableOperationProgressInfo.getProgressMeter().setMinRecordId(minRecId);

		} else {
			this.logDebug("USING SAVED MIN RECORD " + this.getEtlItemConfiguration() + " = " + minRecId);
		}

		if (minRecId != 0) {
			maxRecId = this.tableOperationProgressInfo.getProgressMeter().getMaxRecordId();

			if (maxRecId == 0) {
				this.logInfo(
						"DETERMINING MAX RECORD FOR CONFIG '" + this.getEtlItemConfiguration().getConfigCode() + "'");

				maxRecId = this.getController().getMaxRecordId(this);

				this.tableOperationProgressInfo.getProgressMeter().setMaxRecordId(maxRecId);

				this.logDebug("FOUND MAX RECORD " + this.getEtlItemConfiguration() + " = " + maxRecId);
			} else {
				this.logDebug("USING SAVED MAX RECORD " + this.getEtlItemConfiguration() + " = " + maxRecId);
			}
		} else {
			this.logWarn("MIN RECORD IS ZERO! SKIPING MAX RECORD VERIFICATION...");
		}

		if (maxRecId == 0 && minRecId == 0) {
			String msg = "NO RECORD TO PROCESS FOR ETL CONFIG '"
					+ this.getPrimaryDataSource().getObjectName().toUpperCase() + "' NO ENGINE WILL BE CRIETED BY NOW!";

			if (this.mustRestartInTheEnd()) {
				msg += " GOING SLEEP....";
			} else {
				msg += " FINISHING....";

				this.changeStatusToFinished();

				this.getRelatedOperationController().markTableOperationAsFinished(this.getEtlItemConfiguration());
			}

			this.logWarn(msg);

			return;
		}

		if (this.getController().getOperationConfig().getParallelProcessingStrategy().isMultiThreaded() && this
				.getController().getOperationConfig().getMaxSupportedProcessors() > this.getMaxRecordsPerProcessing()) {
			this.setMaxRecordsPerProcessing(this.getController().getOperationConfig().getMaxSupportedProcessors());
		}

		this.changeStatusToRunning();
	}

	private void ensureSearchParamInitialized() {
		ThreadRecordIntervalsManager<T> t = null;

		this.logDebug("Initializing search Params");

		if (this.getRelatedOperationController().isResumable() && this.resumeFromRecordId <= 0) {
			t = ThreadRecordIntervalsManager.tryToLoadFromFile(this.getEngineId(), this);

			if (t != null) {
				this.resumedFromSavedIntervals = true;

				this.prepareLoadedIntervalsToResume(t);
			}
		}

		if (this.getRelatedEtlConf().hasTestingItem()) {
			this.getRelatedEtlOperationConfig().setProcessingBatch((int) Math.min(Integer.MAX_VALUE,
					this.tableOperationProgressInfo.getProgressMeter().getMaxRecordId()));
		}

		if (t == null) {
			ParallelProcessingStrategyType threadingMode = this.getRelatedEtlOperationConfig()
					.getParallelProcessingStrategy();
			int processors = 1;

			if (this.getEtlItemConfiguration().hasParallelProcessingStrategyType()) {
				threadingMode = this.getEtlItemConfiguration().getParallelProcessingStrategyType();
			}

			if (threadingMode.isMultiThreaded() && this.getMaxSupportedProcessors() > 1) {
				processors = this.getMaxSupportedProcessors();
			} else {
				processors = 1;
			}

			if (this.resumeFromRecordId > 0) {
				t = new ThreadRecordIntervalsManager<>(this, this.resumeFromRecordId, processors);

				this.resumeFromRecordId = 0;

				if (this.getRelatedOperationController().isResumable()) {
					// Persist right away: an interruption from now on resumes the delta
					t.save();
				}
			} else {
				t = new ThreadRecordIntervalsManager<>(this, processors);
			}
		}

		this.setSearchParams(this.controller.initMainSearchParams(t, this));
		this.getSearchParams().setThreadRecordIntervalsManager(t);

		this.logTrace("Search Params Initialized!");

	}

	/**
	 * Intervals saved by an item finished by the intro mode: extends them to the
	 * current max record (new records may exist) and clears the intro mark when the
	 * intro mode is off.
	 */
	private void prepareLoadedIntervalsToResume(ThreadRecordIntervalsManager<T> t) {

		if (!t.isIntroModeFinished()) {
			return;
		}

		if (t.getMaxRecordId() < this.getMaxRecordId()) {
			this.logDebug("Extending the saved intervals from max {} to {}", t.getMaxRecordId(), this.getMaxRecordId());

			t.setMaxRecordId(this.getMaxRecordId());
		}

		if (!this.isIntroModeActive()) {
			t.setIntroModeFinished(false);
		}
	}

	private boolean mustCheckFinishedOperationForNewRecords() {

		if (this.getController() == null || this.getProgressMeter() == null || !this.getProgressMeter().isFinished()) {
			return false;
		}

		return this.getController().resumeFinishedOnNewRecords(this.getEtlItemConfiguration());
	}

	/**
	 * Checks the source of a finished item for records beyond the saved
	 * maxRecordId. If found, the progress meter is extended to the new max and the
	 * next intervals manager will start right after the old max.
	 * 
	 * @return true if the operation was reopened
	 */
	private boolean reopenFinishedOperationIfThereAreNewRecords() {
		EtlProgressMeter pm = this.getProgressMeter();
		FinishedOperationResumeDecision decision;
		boolean introModeFinished;
		String oldIntervalsFile;

		this.logInfo(
				"CHECKING NEW RECORDS FOR THE FINISHED ETL CONFIG '" + this.getEtlItemConfiguration().getConfigCode()
						+ "'. SAVED LIMITS [" + pm.getMinRecordId() + " - " + pm.getMaxRecordId() + "]");

		decision = FinishedOperationResumeDecision.decide(pm.getMinRecordId(), pm.getMaxRecordId(),
				() -> this.getController().getMinRecordId(this), () -> this.getController().getMaxRecordId(this));

		// An item finished by the intro mode keeps its intervals file: it is resumed
		// from where the intro mode stopped (extended to the new max if needed)
		introModeFinished = ThreadRecordIntervalsManager.isIntroModeFinished(this.getController(), this.getEngineId());

		if (introModeFinished && (decision != null || !this.isIntroModeActive())) {
			this.logWarn("ETL CONFIG '" + this.getEtlItemConfiguration().getConfigCode().toUpperCase()
					+ "' WAS FINISHED BY THE INTRO MODE. RESUMING FROM WHERE IT STOPPED"
					+ (decision != null ? " AND INCLUDING THE NEW RECORDS " + decision : ""));

			if (decision != null) {
				pm.setMinRecordId(decision.getMinRecordId());
				pm.setMaxRecordId(decision.getMaxRecordId());

				this.pendingTotalIncrement = decision;
			}

			return true;
		}

		if (decision == null) {
			return false;
		}

		this.logWarn("NEW RECORDS FOUND FOR ETL CONFIG '" + this.getEtlItemConfiguration().getConfigCode().toUpperCase()
				+ "'. REOPENING THE OPERATION TO PROCESS " + decision);

		// Remove the old intervals file before the new limits are saved: if the process
		// is interrupted in between, it either re-checks (still finished) or
		// reprocesses the whole range, but never skips the new records.
		oldIntervalsFile = ThreadRecordIntervalsManager.generateFilePath(this.getEngineId(), this);

		if (new File(oldIntervalsFile).exists()) {
			FileUtilities.removeFile(oldIntervalsFile);
		}

		pm.setMinRecordId(decision.getMinRecordId());
		pm.setMaxRecordId(decision.getMaxRecordId());

		// The total is kept: the count of the new records is added to it once the
		// search params are initialized (see #addNewRecordsToPreviousTotal)
		this.pendingTotalIncrement = decision;

		this.resumeFromRecordId = decision.getResumeFromRecordId();

		return true;
	}

	/**
	 * A finished item without new records keeps its saved progress untouched: no
	 * status change is saved, so neither the finish time nor the processing and
	 * pause times are changed.
	 */
	private void keepFinishedOperationUntouched() {
		this.logWarn("NO NEW RECORDS FOUND FOR THE FINISHED ETL CONFIG '"
				+ this.getEtlItemConfiguration().getConfigCode().toUpperCase() + "'. KEEPING IT AS FINISHED...");

		MonitoredOperation.super.changeStatusToFinished();

		// Items finished before quickStatusCheck existed have no finished progress on
		// file yet: write it so that the next start does not query the database
		if (this.getController().quickStatusCheck()
				&& !ThreadRecordIntervalsManager.isIntroModeFinished(this.getController(), this.getEngineId())
				&& ThreadRecordIntervalsManager.tryToLoadFinishedProgress(this.getController(),
						this.getEngineId()) == null) {
			ThreadRecordIntervalsManager.writeFinishedProgress(this.getController(), this.getEngineId(),
					FinishedProgressSnapshot.fromProgressMeter(this.getProgressMeter()));
		}

		this.getRelatedOperationController().finalize(this);
	}

	/**
	 * Adds the quantity of new records of a reopened finished operation to the
	 * previous total, so that remain = new records and processed is kept.
	 */
	private void addNewRecordsToPreviousTotal() throws DBException {
		FinishedOperationResumeDecision increment;
		long qtyNewRecords;
		boolean countByMaxRecordId;
		int previousTotal;

		if (this.pendingTotalIncrement == null) {
			return;
		}

		increment = this.pendingTotalIncrement;

		this.pendingTotalIncrement = null;

		countByMaxRecordId = this.getEtlItemConfiguration().getResolvedSrcResource().getEndpoint()
				.getType() != ConnectorType.JDBC
				|| this.getRelatedEtlOperationConfig().getTotalCountStrategy().isUseMaxRecordIdAsCount();

		if (countByMaxRecordId) {
			qtyNewRecords = increment.getMaxRecordId() - increment.getResumeFromRecordId() + 1;
		} else if (this.prepareExtraDataSourcesCountMode()) {
			qtyNewRecords = new ExtraDataSourcesCountEvaluator(this.asEtlEngine())
					.count(increment.getResumeFromRecordId(), increment.getMaxRecordId());
		} else {
			OpenConnection conn = this.getController().openSrcConnection(this);

			try {
				qtyNewRecords = this.getSearchParams().countAllRecords(increment.getResumeFromRecordId(),
						increment.getMaxRecordId(), conn);

				conn.markAsSuccessifullyTerminated();
			} finally {
				conn.finalizeConnection(this);
			}

			// The count above only covers the new records and must not be reused as the
			// count of the whole interval
			this.getSearchParams().clearSavedCount();
		}

		previousTotal = this.getProgressMeter().getTotal();

		this.getProgressMeter().refresh(this.getProgressMeter().getStatusMsg(), previousTotal + (int) qtyNewRecords,
				this.getProgressMeter().getProcessed(), this.getProgressMeter().getLastAnalyzedRecordId());

		this.logInfo("ADDED " + qtyNewRecords + " NEW RECORDS TO THE PREVIOUS TOTAL " + previousTotal
				+ " FOR ETL CONFIG '" + this.getEtlItemConfiguration().getConfigCode() + "'");
	}

	private void prepareAndInitializeRerun() throws DBException {

		TimeCountDown tcd;
		ThreadRecordIntervalsManager<T> oldLImitsManagers;

		if (!this.mustRestartInTheEnd()) {
			throw new ForbiddenOperationException("The operation is not set to mustRestartInTheEnd");
		}

		tcd = TimeCountDown.wait(15,
				"Current Operation Iteration is Finished! Preparing to start the nex iteration...");

		while (tcd.isInExecution()) {
			TimeCountDown.sleep(5);
		}

		this.logWarn("Restarting the Operation...");

		oldLImitsManagers = ThreadRecordIntervalsManager.tryToLoadFromFile(this.getEngineId(), this);

		if (oldLImitsManagers != null) {
			oldLImitsManagers.remove(this);
		}

		this.logDebug("Reseting minRecordId");
		this.getProgressMeter().setMinRecordId(this.getController().getMinRecordId(this));

		this.logDebug("Reseting maxRecordId");
		this.getProgressMeter().setMaxRecordId(this.getController().getMaxRecordId(this));

		this.logTrace("Extreme records set!");

		this.getProgressMeter().resetTotal();
	}

	void processRangePartition(TaskProcessor<T> processor, boolean useSharedConnection,
			ConnectorRecordReadersAggregator sharedReaders, ConnectorRecordWritersAggregator sharedWriters) {

		if (useSharedConnection) {
			this.performExtractTransformationAndLoading(processor, false, false, sharedReaders, sharedWriters);

			return;
		}

		for (int attempt = 1; attempt <= MAX_TRANSACTION_ATTEMPTS; attempt++) {
			ConnectorRecordWritersAggregator writers = null;
			ConnectorRecordReadersAggregator readers = null;

			boolean flushWorkerPersistence = false;
			boolean retryTransaction = false;

			try {
				Exception failure;

				writers = this.getEtlItemConfiguration().createDestinationWriters(this);
				readers = this.getEtlItemConfiguration().createSourceReaders(this.getSearchParams(), this, writers);

				this.performExtractTransformationAndLoading(processor, false, false, readers, writers);

				failure = processor.getTaskResultInfo().getFatalException();

				retryTransaction = failure != null && this.isRetryableTransactionFailure(failure)
						&& attempt < MAX_TRANSACTION_ATTEMPTS;

				if (!retryTransaction && !this.getRelatedEtlConf().hasTestingItem()
						&& !processor.getTaskResultInfo().hasFatalError()) {
					this.flushDefaultParentsUsingDedicatedConnection(processor);
					this.markConnectionsAsSuccessfullyTerminated(readers, writers);
					flushWorkerPersistence = true;
				}
			} catch (DBException e) {
				retryTransaction = attempt < MAX_TRANSACTION_ATTEMPTS && this.isRetryableTransactionFailure(e);

				if (!retryTransaction) {
					this.failRangeProcessor(processor, e, true);
				}
			} finally {

				try {

					if (readers != null || writers != null) {
						this.finalizeConnections(readers, writers);
					}
				} catch (RuntimeException e) {
					retryTransaction = false;
					flushWorkerPersistence = false;
					this.failRangeProcessor(processor, e, true);
				}
			}

			if (retryTransaction) {
				this.discardPendingPersistence(processor);

				this.logWarn(
						"Retrying complete transaction for processor {} on interval {} after temporary database error. "
								+ "Attempt {} of {}",
						processor.getProcessorId(), processor.getLimits(), attempt + 1, MAX_TRANSACTION_ATTEMPTS);

				processor.resetForTransactionRetry();

				if (!this.waitBeforeTransactionRetry(attempt, processor)) {
					return;
				}
				continue;
			}

			if (flushWorkerPersistence) {

				try {
					this.flushStageAreaUsingDedicatedConnection(processor);
				} catch (Exception e) {
					this.failRangeProcessor(processor, e, false);
				}
			}
			return;
		}
	}

	private boolean isRetryableTransactionFailure(Throwable failure) {
		Throwable current = failure;

		while (current != null) {

			if (current instanceof DBException) {

				try {
					return ((DBException) current).isTemporaryDBErrr();
				} catch (DBException classificationFailure) {
					this.logWarn("Unable to classify database error for transaction retry: {}",
							classificationFailure.getMessage());
					return false;
				}
			}

			if (current.getCause() == current) {
				break;
			}
			current = current.getCause();
		}
		return false;
	}

	private boolean waitBeforeTransactionRetry(int failedAttempt, TaskProcessor<T> processor) {

		try {
			TimeUnit.MILLISECONDS.sleep(500L * failedAttempt);
			return true;
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			this.failRangeProcessor(processor, e, true);
			return false;
		}
	}

	ConnectorRecordReader<T> primaryReader(ConnectorRecordReadersAggregator readers) {
		return readers.getPrimary();
	}

	void finalizeConnections(ConnectorRecordReadersAggregator readers, ConnectorRecordWritersAggregator writers) {
		// Persist destinations before committing source processing state. A failed
		// capability must still close the remaining resources and must not allow
		// their JDBC transactions to commit.
		List<ConnectorCapabilityProvider<?>> capabilities = new ArrayList<>();
		RuntimeException failure = null;

		if (writers != null) {
			capabilities.addAll(writers.collectAvaliableCapabilities());
		}

		if (readers != null) {
			capabilities.addAll(readers.collectAvaliableCapabilities());
		}

		for (ConnectorCapabilityProvider<?> capability : capabilities) {

			try {

				if (failure != null) {

					try {
						OpenConnection connection = capability instanceof ConnectorRecordReader
								? ((ConnectorRecordReader<?>) capability).unwrap(OpenConnection.class)
								: capability instanceof ConnectorRecordWriter
										? ((ConnectorRecordWriter<?>) capability).unwrap(OpenConnection.class)
										: null;

						if (connection != null) {
							connection.setOperationTerminatedSuccessifully(false);
						}
					} catch (IllegalArgumentException ignored) {
						// Non-JDBC capabilities still need their normal finalization.
					}
				}
				capability.finalizeCapability(this);
			} catch (RuntimeException exception) {

				if (failure == null) {
					failure = exception;
				} else if (failure != exception) {
					failure.addSuppressed(exception);
				}
			}
		}

		if (readers != null && readers.getEtlSrcConn() instanceof OpenConnection) {
			OpenConnection stateConnection = (OpenConnection) readers.getEtlSrcConn();

			try {

				if (failure != null) {
					stateConnection.setOperationTerminatedSuccessifully(false);
				}
				stateConnection.finalizeConnection(this);
			} catch (RuntimeException exception) {

				if (failure == null) {
					failure = exception;
				} else if (failure != exception) {
					failure.addSuppressed(exception);
				}
			}
		}

		if (failure != null) {
			throw failure;
		}
	}

	void markConnectionsAsSuccessfullyTerminated(ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers) {

		readers.markAvaliableCapabilitiesAsSuccessifullyTerminected();
		writers.markAvaliableCapabilitiesAsSuccessifullyTerminected();
	}

	void markConnectionsAsSuccessfullyTerminated(OpenConnection srcConn, List<OpenConnection> dstConnections) {
		List<OpenConnection> connections = new ArrayList<>(dstConnections);

		connections.add(srcConn);
		OpenConnection.markAllAsSuccessifullyTerminected(connections);
	}

	private void failRangeProcessor(TaskProcessor<T> processor, Exception failure, boolean discardPersistence) {

		if (discardPersistence) {
			this.discardPendingPersistence(processor);
		}

		processor.changeStatusToStopped();
		processor.getTaskResultInfo().setFatalException(failure);
	}

	private void process(ParallelProcessingStrategyType strategy) throws Exception {

		ThreadRecordIntervalsManager<T> intervalManager = this.getThreadRecordIntervalsManager();

		while (intervalManager.canGoNext() || !intervalManager.getCurrentLimits().isFullProcessed()) {

			List<IntervalExtremeRecord> availableIntervals;

			if (this.getCurrentIteration() > 1 && this.getRelatedEtlOperationConfig().finishAfterOneExecution()) {
				return;
			}

			if (this.stopRequested() || this.isStopped()) {
				this.logWarn("Stopping the Task as Stop Requested!");
				this.changeStatusToStopped();
				return;
			}

			if (this.introModeLimitReached()) {
				this.finishByIntroMode(intervalManager);

				return;
			}

			this.increaseIteration();

			this.moveToNextCurrentLimitsWhenCompleted(intervalManager);

			if (this.shouldFinishBecauseNoRecordsRemain()) {
				this.tryToProcessSkippedrecords();

				return;
			}

			availableIntervals = intervalManager.getCurrentLimits().getAllNotProcessed();

			if (availableIntervals.isEmpty()) {
				this.tryToProcessSkippedrecords();

				continue;
			}

			this.logDebug("The current interval still has {} internal intervals to process", availableIntervals.size());

			strategy.process(this, availableIntervals);

			this.logWarn("Current iteration finished {}", intervalManager.getCurrentLimits());
		}
	}

	private synchronized void increaseIteration() {
		this.currentIteration++;
	}

	public void tryToProcessSkippedrecords() throws DBException, Exception {

		ThreadRecordIntervalsManager<T> iManager;

		if (this.stopRequested()) {
			return;
		}

		iManager = this.getThreadRecordIntervalsManager();

		if (!this.getRelatedEtlOperationConfig().doNotProcessSkippedRecords()) {

			JdbcTablePrimaryDataSourceConfiguration jdbcPrimaryDataSource;
			TaskProcessor<T> taskProcessor;

			if (!this.getPrimaryDataSource().isJdbc()) {
				this.logDebug(
						"Skipping JDBC-specific default-parent record reload for non-JDBC primary data source '{}'",
						this.getPrimaryDataSource().getObjectName());
				iManager.getCurrentLimits().markSkippedRecordsAsProcessed();
				iManager.save();
				return;
			}

			jdbcPrimaryDataSource = (JdbcTablePrimaryDataSourceConfiguration) this.getPrimaryDataSource();

			// The reload query reads this auxiliary table, so it must only start after
			// every successful worker registration is durable.
			this.flushDefaultParentsUsingDedicatedConnection();

			this.logDebug("TRY TO PROCESS SKIPPED RECORDS ON INTERVAL " + iManager.getCurrentLimits());

			taskProcessor = this.getController()
					.initRelatedTaskProcessor(this, this.getThreadRecordIntervalsManager().getCurrentLimits(), false)
					.initReloadRecordsWithDefaultParentsTaskProcessor(iManager);

			if (taskProcessor != null) {
				String originalExtraCondition = this.getSearchParams().getExtraCondition();
				String originalExtraConditionForExtract = jdbcPrimaryDataSource.getExtraConditionForExtract();

				try {
					boolean persistTheWork = !this.getRelatedEtlConf().hasTestingItem();
					boolean useMultiThreadSearch = true;
					List<String> conditions = this.generateSkippedRecordConditions(jdbcPrimaryDataSource);

					jdbcPrimaryDataSource.setExtraConditionForExtract(null);

					for (int i = 0; i < conditions.size(); i++) {
						ConnectorRecordWritersAggregator writers;
						ConnectorRecordReadersAggregator readers;

						if (i > 0) {
							taskProcessor = this.getController()
									.initRelatedTaskProcessor(this, iManager.getCurrentLimits(), false)
									.initReloadRecordsWithDefaultParentsTaskProcessor(iManager);
						}

						this.getSearchParams().setExtraCondition(conditions.get(i));

						taskProcessor.setProcessorId(this.getEngineId());

						writers = this.getEtlItemConfiguration().createDestinationWriters(this);
						readers = this.getEtlItemConfiguration().createSourceReaders(this.getSearchParams(), this,
								writers);

						this.performExtractTransformationAndLoading(taskProcessor, useMultiThreadSearch, persistTheWork,
								readers, writers);

						if (taskProcessor.getTaskResultInfo().hasFatalError()) {
							break;
						}
					}

					jdbcPrimaryDataSource.setExtraConditionForExtract(originalExtraConditionForExtract);
					this.getSearchParams().setExtraCondition(originalExtraCondition);

					if (taskProcessor.getTaskResultInfo().hasFatalError()) {
						this.stopOperationDueError(taskProcessor.getTaskResultInfo().getFatalException());
					} else {
						OpenConnection cleanupSrcConn = this.getRelatedEtlConf().openSrcConn(this);

						try {
							RecordWithDefaultParentInfo.deleteAllSuccessifulyProcessed(jdbcPrimaryDataSource,
									cleanupSrcConn);

							cleanupSrcConn.markAsSuccessifullyTerminated();
						} finally {
							cleanupSrcConn.finalizeConnection(this);
						}

						iManager.getCurrentLimits().markSkippedRecordsAsProcessed();
						iManager.save();
					}
				} finally {
					jdbcPrimaryDataSource.setExtraConditionForExtract(originalExtraConditionForExtract);
					this.getSearchParams().setExtraCondition(originalExtraCondition);
				}
			} else {
				iManager.getCurrentLimits().markSkippedRecordsAsProcessed();
				iManager.save();
			}
		} else {
			super.warn("Skipping record with default parents reload as 'doNotProcessSkippedRecords' is set to true");
		}
	}

	private List<String> generateSkippedRecordConditions(TableConfiguration table) throws DBException {
		OpenConnection conn = this.getRelatedEtlConf().openSrcConn(this);

		try {
			return table.generateSkippedRecordInclusionClauses(conn);
		} finally {
			conn.finalizeConnection(this);
		}
	}

	private void moveToNextCurrentLimitsWhenCompleted(ThreadRecordIntervalsManager<T> intervalManager) {

		String previousLimits;

		if (!intervalManager.getCurrentLimits().isFullProcessed()) {
			return;
		}

		previousLimits = intervalManager.getCurrentLimits().toString();
		intervalManager.moveNext();
		this.logWarn("Moving from current limits {} to {}", previousLimits, intervalManager.getCurrentLimits());
	}

	private boolean shouldFinishBecauseNoRecordsRemain() {

		if (this.getProgressMeter().getRemain() != 0) {
			return false;
		}

		if (this.resumedFromSavedIntervals) {
			// The records of the interrupted interval are processed again and counted
			// twice,
			// so only the intervals tell if there are more records
			return false;
		}

		if (this.getRelatedEtlOperationConfig().finishOnNoRemainRecordsToProcess()) {
			this.logInfo("Finishing operation as there is no more record to process");
			return true;
		}

		this.logDebug(
				"No remain records to process but still checking... consider setting finishOnNoRemainRecordsToProcess to true");
		return false;
	}

	public ParallelProcessingStrategyType getParallelProcessingStrategy() {
		ParallelProcessingStrategyType configured;

		if (this.getEtlItemConfiguration().hasParallelProcessingStrategyType()) {
			configured = this.getEtlItemConfiguration().getParallelProcessingStrategyType();
		} else {
			configured = this.getRelatedEtlOperationConfig().getParallelProcessingStrategy();
		}

		if (this.usesFileSource() && configured.isRangePartitioning()) {
			this.logFileBatchPolicy(
					"RANGE_PARTITIONING is not applicable to FILE sources; using RESULT_PARTITIONING to "
							+ "read the file once and process its records in parallel");
			return ParallelProcessingStrategyType.RESULT_PARTITIONING;
		}

		return configured;
	}

	TaskProcessor<T> initConcurrentTaskProcessor(IntervalExtremeRecord interval, int index) {
		TaskProcessor<T> processor = this.getController().initRelatedTaskProcessor(this, interval, true);

		processor.setProcessorId(this.getEngineId() + "_" + utilities.garantirXCaracterOnNumber(index, 2));

		return processor;
	}

	TaskProcessor<T> initTaskProcessor(IntervalExtremeRecord interval, boolean runningInConcurrency,
			String processorId) {
		TaskProcessor<T> processor = this.getController().initRelatedTaskProcessor(this, interval,
				runningInConcurrency);

		processor.setProcessorId(processorId);
		return processor;
	}

	@SuppressWarnings("unchecked")
	void consumeTransformAndLoadQueue(TaskProcessor<T> processor, Queue<T> transformationQueue,
			boolean sharedConnections, ConnectorRecordReadersAggregator sharedReaders,
			ConnectorRecordWritersAggregator sharedWriters) {

		if (!sharedConnections) {
			this.consumeTransformAndLoadQueueWithWorkerTransactionRetry(processor, transformationQueue);

			return;
		}

		try {
			T record;

			processor.changeStatusToRunning();

			while (!processor.getTaskResultInfo().hasFatalError() && (record = transformationQueue.poll()) != null) {
				processor.transformAndLoadExtractedRecords(utilities.parseToList(record), sharedReaders, sharedWriters);
			}

			this.completeExtractedTask(processor, sharedReaders, sharedWriters, true);

		} catch (Exception e) {
			processor.changeStatusToStopped();
			processor.getTaskResultInfo().setFatalException(e);
		}
	}

	@SuppressWarnings("unchecked")
	private void consumeTransformAndLoadQueueWithWorkerTransactionRetry(TaskProcessor<T> processor,
			Queue<T> transformationQueue) {
		List<T> claimedRecords = new ArrayList<>();

		for (int attempt = 1; attempt <= MAX_TRANSACTION_ATTEMPTS; attempt++) {
			ConnectorRecordWritersAggregator writers = null;
			ConnectorRecordReadersAggregator readers = null;

			boolean retryTransaction = false;

			try {
				Exception failure;

				writers = this.getEtlItemConfiguration().createDestinationWriters(this);
				readers = this.getEtlItemConfiguration().createSourceReaders(this.getSearchParams(), this, writers);

				processor.changeStatusToRunning();

				if (attempt == 1) {
					T sourceRecord;

					while ((sourceRecord = transformationQueue.poll()) != null) {
						T attemptRecord;

						claimedRecords.add(sourceRecord);
						attemptRecord = (T) sourceRecord.createACopy();
						processor.transformAndLoadExtractedRecords(utilities.parseToList(attemptRecord), readers,
								writers);

						if (processor.getTaskResultInfo().hasFatalError()) {
							break;
						}
					}
				} else {

					for (T sourceRecord : claimedRecords) {
						T attemptRecord = (T) sourceRecord.createACopy();

						processor.transformAndLoadExtractedRecords(utilities.parseToList(attemptRecord), readers,
								writers);

						if (processor.getTaskResultInfo().hasFatalError()) {
							break;
						}
					}
				}

				this.completeExtractedTask(processor, readers, writers, true);

				failure = processor.getTaskResultInfo().getFatalException();
				retryTransaction = failure != null && attempt < MAX_TRANSACTION_ATTEMPTS
						&& this.isRetryableTransactionFailure(failure);

				if (!retryTransaction && !this.getRelatedEtlConf().hasTestingItem()
						&& !processor.getTaskResultInfo().hasFatalError()) {
					this.flushDefaultParentsUsingDedicatedConnection(processor);
					this.markConnectionsAsSuccessfullyTerminated(readers, writers);
				}
			} catch (Exception e) {
				retryTransaction = attempt < MAX_TRANSACTION_ATTEMPTS && this.isRetryableTransactionFailure(e);

				if (!retryTransaction) {
					processor.changeStatusToStopped();
					processor.getTaskResultInfo().setFatalException(e);
				}
			} finally {

				if (readers != null || writers != null) {
					this.finalizeConnections(readers, writers);
				}
			}

			if (!retryTransaction) {
				return;
			}

			this.discardPendingPersistence(processor);
			this.logWarn(
					"Retrying complete RESULT_PARTITIONING worker transaction for processor {} after temporary "
							+ "database error. Attempt {} of {}",
					processor.getProcessorId(), attempt + 1, MAX_TRANSACTION_ATTEMPTS);
			processor.resetForTransactionRetry();

			if (!this.waitBeforeTransactionRetry(attempt, processor)) {
				return;
			}
		}
	}

	@SuppressWarnings("unchecked")
	void consumeTransformationQueue(TaskProcessor<T> processor, Queue<T> transformationQueue, boolean sharedConnections,
			ConnectorRecordReadersAggregator sharedReaders, ConnectorRecordWritersAggregator sharedWriters) {

		ConnectorRecordWritersAggregator writers = sharedWriters;
		ConnectorRecordReadersAggregator readers = sharedReaders;

		try {

			T record;

			if (!sharedConnections) {
				writers = this.getEtlItemConfiguration().createDestinationWriters(this);
				readers = this.getEtlItemConfiguration().createSourceReaders(this.getSearchParams(), this, writers);
			}

			processor.changeStatusToRunning();

			while ((record = transformationQueue.poll()) != null) {
				processor.transformExtractedRecords(utilities.parseToList(record), readers, writers);
			}

			processor.changeStatusToFinished();

			if (!sharedConnections && !this.getRelatedEtlConf().hasTestingItem()) {
				this.markConnectionsAsSuccessfullyTerminated(readers, writers);
			}
		} catch (Exception e) {
			processor.changeStatusToStopped();
			processor.getTaskResultInfo().setFatalException(e);
		} finally {

			if (!sharedConnections) {
				this.finalizeConnections(readers, writers);
			}
		}
	}

	void completeExtractedTask(TaskProcessor<T> processor, ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers, boolean refreshProgress) throws DBException {

		if (processor.getTaskResultInfo().hasFatalError()) {
			this.discardPendingPersistence(processor);
			processor.changeStatusToStopped();
			return;
		}

		this.getController().afterEtl(processor.getTaskResultInfo().getAllSuccessfulyProcessedRecords(), readers,
				writers);

		if (processor.getTaskResultInfo().hasRecordsWithErrors()) {
			processor.getTaskResultInfo().documentErrors(readers, writers);
		}

		if (refreshProgress) {
			this.refreshProgressMeter(processor, readers.getEtlSrcConn());
		}

		processor.changeStatusToFinished();
	}

	void assertNoProcessorFailed(List<TaskProcessor<T>> processors) throws Exception {
		List<EtlOperationResultHeader<T>> results = new ArrayList<>(processors.size());

		for (TaskProcessor<T> processor : processors) {
			results.add(processor.getTaskResultInfo());
		}

		if (EtlOperationResultHeader.hasAtLeastOneFatalError(results)) {
			throw EtlOperationResultHeader.getDefaultResultWithFatalError(results).getFatalException();
		}
	}

	void flushStageArea(ConnectorRecordReadersAggregator readers, ConnectorRecordWritersAggregator writers)
			throws DBException {
		int pending = this.getPersistenceCoordinator().pendingCount(PersistenceType.STAGE_AREA);

		if (pending == 0) {
			return;
		}

		this.logInfo("Persisting {} pending StageArea records", pending);

		this.getPersistenceCoordinator().flush(PersistenceType.STAGE_AREA, readers, writers);

		this.logDebug("Pending StageArea records persisted");
	}

	void resetRecordsWithDefaultParents() {
		this.recordsWithDefaultParentsFound = false;
	}

	/**
	 * An interrupted execution may have registered records which were not reloaded,
	 * so a resumed operation always looks for them
	 */
	boolean mustReloadRecordsWithDefaultParents() {
		return this.recordsWithDefaultParentsFound || this.resumedFromSavedIntervals;
	}

	void flushDefaultParents(ConnectorRecordReadersAggregator readers, ConnectorRecordWritersAggregator writers)
			throws DBException {
		int pending = this.getPersistenceCoordinator().pendingCount(PersistenceType.DEFAULT_PARENT);

		if (pending == 0) {
			return;
		}

		this.logInfo("Persisting {} pending records with default parents", pending);
		this.getPersistenceCoordinator().flush(PersistenceType.DEFAULT_PARENT, readers, writers);
		this.logDebug("Pending records with default parents persisted");
	}

	void flushPendingPersistence(ConnectorRecordReadersAggregator readers, ConnectorRecordWritersAggregator writers)
			throws DBException {
		int pending = this.getPersistenceCoordinator().pendingCount();

		if (pending == 0) {
			return;
		}

		this.logInfo("Persisting {} pending auxiliary records", pending);

		this.getPersistenceCoordinator().flush(readers, writers);

		this.logDebug("Pending auxiliary records persisted");
	}

	void flushPendingPersistenceUsingDedicatedConnection(ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers) throws DBException {

		if (this.getPersistenceCoordinator().pendingCount() == 0) {
			return;
		}

		this.flushPendingPersistence(readers, writers);
	}

	private void flushDefaultParentsUsingDedicatedConnection() throws DBException {

		ConnectorRecordWritersAggregator writers;
		ConnectorRecordReadersAggregator readers;

		if (this.getPersistenceCoordinator().pendingCount(PersistenceType.DEFAULT_PARENT) == 0) {
			return;
		}

		writers = this.getEtlItemConfiguration().createDestinationWriters(this);

		readers = this.getEtlItemConfiguration().createSourceReaders(this.getSearchParams(), this, writers);

		try {
			this.flushDefaultParents(readers, writers);
			this.markConnectionsAsSuccessfullyTerminated(readers, writers);
		} finally {
			this.finalizeConnections(readers, writers);
		}

	}

	private void flushStageAreaUsingDedicatedConnection(TaskProcessor<?> owner) throws DBException {
		this.flushUsingDedicatedConnection(owner, PersistenceType.STAGE_AREA);
	}

	/**
	 * Must be called before the records are committed. If the process is
	 * interrupted afterwards, their parents can still be loaded.
	 */
	private void flushDefaultParentsUsingDedicatedConnection(TaskProcessor<?> owner) throws DBException {
		this.flushUsingDedicatedConnection(owner, PersistenceType.DEFAULT_PARENT);
	}

	private void flushUsingDedicatedConnection(TaskProcessor<?> owner, PersistenceType type) throws DBException {
		int pending = this.getPersistenceCoordinator().pendingCount(owner, type);
		OpenConnection connection;

		if (pending == 0) {
			return;
		}

		this.logInfo("Persisting {} pending {} records for processor {}", pending, type, owner.getProcessorId());

		connection = this.getRelatedEtlConf().openSrcConn(this);

		try {
			ConnectorRecordReadersAggregator stageReaders = new ConnectorRecordReadersAggregator(connection,
					java.util.Collections.emptyMap(), java.util.Collections.emptyMap());

			this.getPersistenceCoordinator().flush(owner, type, stageReaders, null);
			connection.markAsSuccessifullyTerminated();
		} finally {
			connection.finalizeConnection(this);
		}

		this.logDebug("Pending {} records persisted for processor {}", type, owner.getProcessorId());
	}

	void discardPendingPersistence(Object owner) {
		this.getPersistenceCoordinator().discard(owner);
	}

	void discardPendingPersistence() {
		this.getPersistenceCoordinator().discardPending();
	}

	void shutdownExecutor(ExecutorService executor) {

		if (executor == null) {
			return;
		}

		executor.shutdown();

		try {

			if (!executor.awaitTermination(30, TimeUnit.SECONDS)) {
				executor.shutdownNow();
			}
		} catch (InterruptedException e) {
			executor.shutdownNow();
			Thread.currentThread().interrupt();
		}
	}

	public List<T> extract(IntervalExtremeRecord interval, ConnectorRecordReader<T> reader) throws DBException {
		boolean useMultiThreadSearch;
		String threads;
		List<T> records;

		if (this.getRelatedEtlOperationConfig().isDisableMultithreadingSearch()) {
			useMultiThreadSearch = false;
		} else {
			useMultiThreadSearch = true;
		}

		threads = useMultiThreadSearch ? "MULTI-THREAD" : "SINGLE THREAD";

		if (interval != null) {
			this.logDebug("SERCHING NEXT RECORDS WITHIN INTERVAL {} USING {}", interval, threads);
		} else {
			this.logDebug("SERCHING NEXT RECORDS USING {}", threads);
		}

		records = reader.read(new ConnectorReadRequest<>(interval, null, null, useMultiThreadSearch));

		this.logDebug("SERCH RECORDS FOR NEXT ITERATION ON ETL '{}' ON TABLE '{}' WAS FINISHED! FOUND '{}' RECORDS",
				this.getEtlItemConfiguration().getConfigCode(), this.getPrimaryDataSource().getObjectName(),
				utilities.arraySize(records));

		return records;
	}

	/**
	 * @param persistTheWork
	 * @param sharedSrcConn
	 * @param sharedDstConn
	 * @param interval
	 * @param taskProcessor
	 * @return
	 */
	void performExtractTransformationAndLoading(TaskProcessor<T> taskProcessor, boolean useMultiTreadSearch,
			boolean persistTheWork, ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers) {

		try {
			taskProcessor.changeStatusToRunning();

			this.logTrace("INITIALIZING TASK FOR INTERVAL " + taskProcessor.getLimits());

			taskProcessor.extractTransformAndLoad(useMultiTreadSearch, readers, writers);

			this.completeExtractedTask(taskProcessor, readers, writers, true);

			if (!taskProcessor.getTaskResultInfo().hasFatalError()) {

				if (persistTheWork) {
					this.flushPendingPersistence(readers, writers);
				} else if (this.getRelatedEtlConf().hasTestingItem()) {
					this.discardPendingPersistence();
				}

				if (persistTheWork) {
					this.logTrace("PERSISTING WORK OF TASK ON INTERVAL " + taskProcessor.getLimits());

					this.markConnectionsAsSuccessfullyTerminated(readers, writers);
					this.finalizeConnections(readers, writers);

					taskProcessor.getLimits().markAsProcessed();

					// The broker keeps the position of a stream: there are no intervals to resume
					if (!this.usesStreamSource()) {
						this.getThreadRecordIntervalsManager().save();
					}

					this.logTrace("WORK OF TASK PERSISTED ON INTERVAL " + taskProcessor.getLimits());
				} else if (this.getRelatedEtlConf().hasTestingItem()) {
					taskProcessor.getLimits().markAsProcessed();
				}

				taskProcessor.changeStatusToFinished();
			} else {
				this.discardPendingPersistence(taskProcessor);
				taskProcessor.changeStatusToStopped();
			}
		} catch (Exception e) {
			this.discardPendingPersistence(taskProcessor);
			taskProcessor.changeStatusToStopped();

			if (!this.canDeferFailureToWorkerTransactionRetry(taskProcessor, e)) {
				this.stopOperationDueError(e);
			}

			taskProcessor.getTaskResultInfo().setFatalException(e);
		} finally {

			if (persistTheWork) {
				this.finalizeConnections(readers, writers);
			}
		}
	}

	private boolean canDeferFailureToWorkerTransactionRetry(TaskProcessor<T> processor, Exception failure) {
		ParallelProcessingStrategyType strategy = this.getParallelProcessingStrategy();
		boolean hasWorkerTransactionRetry = strategy.isRangePartitioning() || strategy.isResultPartitioning();

		return processor.isRunningInConcurrency() && hasWorkerTransactionRetry
				&& !this.getRelatedEtlOperationConfig().isUseSharedConnectionPerThread()
				&& this.isRetryableTransactionFailure(failure);
	}

	void resetCurrentTaskProcessor(int qtyProcessors) {
		this.currentTaskProcessor = new ArrayList<>(qtyProcessors);
	}

	private void calculateStatistics(EtlTotalRecordsCountStrategy overrideCountStrategy) throws DBException {
		OpenConnection conn = this.getController().openSrcConnection(this);

		EtlTotalRecordsCountStrategy countStrategy = overrideCountStrategy != null ? overrideCountStrategy
				: this.getRelatedEtlOperationConfig().getTotalCountStrategy();

		try {
			int remaining;
			int total;
			int processed;

			this.logWarn("CALCULATING STATISTICS! Using '"
					+ this.getRelatedEtlOperationConfig().getTotalCountStrategy().toString() + "' strategy...");

			remaining = this.getProgressMeter().getRemain();
			total = this.getProgressMeter().getTotal();
			processed = total - remaining;

			if (countStrategy.isCountAlways()) {

				if (total > 0) {
					this.logDebug(
							"Recorded statistic found! But the statistics will be recalculated as per configuration totalCountStrategy set to COUNT_ALWAYS");

					total = 0;
				}

				total = 0;
				processed = 0;
			}

			if (total == 0) {

				if (this.getEtlItemConfiguration().getResolvedSrcResource().getEndpoint()
						.getType() != org.openmrs.module.epts.etl.connector.ConnectorType.JDBC) {
					total = (int) Math.min(Integer.MAX_VALUE, this.getProgressMeter().getMaxRecordId());
					remaining = total;
				} else if (countStrategy.isUseMaxRecordIdAsCount()) {
					total = (int) Math.min(Integer.MAX_VALUE, this.getProgressMeter().getMaxRecordId());
					remaining = total;
				} else if (countStrategy.isUseProvided()) {
					total = this.getRelatedEtlOperationConfig().getTotalAvaliableRecordsToProcess();
					remaining = total;
				} else {
					this.logDebug("Loading from Database...");

					if (this.prepareExtraDataSourcesCountMode()) {
						total = (int) new ExtraDataSourcesCountEvaluator(this.asEtlEngine()).count(
								this.getProgressMeter().getMinRecordId(), this.getProgressMeter().getMaxRecordId());
						remaining = total;
					} else {
						total = this.getSearchParams().countAllRecords(this.getController(), conn);
						remaining = this.getSearchParams().countNotProcessedRecords(this.getController(), conn);
					}
				}

				processed = total - remaining;
			}

			this.getProgressMeter().refresh(this.getProgressMeter().getStatusMsg(), total, processed,
					this.getThreadRecordIntervalsManager().getCurrentLastRecordId());

			if (this.getRelatedOperationController().isResumable()) {
				this.getTableOperationProgressInfo().save(conn);
			}

			this.logInfo("CALCULATION DONE. TOTAL RECORDS " + total + "! PROCESSED RECORDS " + processed);

			conn.markAsSuccessifullyTerminated();

			this.reportProgress(null);
		} catch (DBException e) {
			this.stopOperationDueError(e);
		} finally {
			conn.finalizeConnection(this);
		}
	}

	@SuppressWarnings("unchecked")
	private Engine<EtlDatabaseObject> asEtlEngine() {
		return (Engine<EtlDatabaseObject>) (Engine<?>) this;
	}

	/**
	 * Applies the {@link ExtraDataSourcesCountMode} of the current item to the
	 * count of records. For the SQL mode the translated extra data sources are set
	 * as counting condition on the search params.
	 * 
	 * @return true if the records must be counted by evaluation
	 *         (ExtraDataSourcesCountMode.EVALUATE)
	 */
	boolean prepareExtraDataSourcesCountMode() {
		ExtraDataSourcesCountMode mode = this.getEtlItemConfiguration()
				.resolveExtraDataSourcesCountMode(this.getRelatedEtlOperationConfig());

		if (mode.isEvaluate()) {

			if (this.extraDataSourcesCountEvaluationSupported == null) {
				this.extraDataSourcesCountEvaluationSupported = ExtraDataSourcesCountEvaluator
						.isSupported(this.asEtlEngine());
			}

			if (this.extraDataSourcesCountEvaluationSupported) {
				this.getSearchParams().setCountingExtraCondition(null);

				return true;
			}

			this.logWarn("extraDataSourcesCountMode EVALUATE is not supported by the operation {}. Using SQL instead.",
					this.getRelatedEtlOperationConfig().getOperationType());

			mode = ExtraDataSourcesCountMode.SQL;
		}

		if (mode.isSql()) {

			if (this.extraDataSourcesCountSqlFilter == null) {
				this.extraDataSourcesCountSqlFilter = ExtraDataSourcesCountSqlFilter
						.generate(this.getEtlItemConfiguration());

				if (!this.extraDataSourcesCountSqlFilter.getTranslated().isEmpty()) {
					this.logInfo("Extra data sources included on the count of {}: {}",
							this.getEtlItemConfiguration().getConfigCode(),
							this.extraDataSourcesCountSqlFilter.getTranslated());
				}

				if (!this.extraDataSourcesCountSqlFilter.getNotConsidered().isEmpty()) {
					this.logWarn("Required extra data sources NOT considered on the count of {}: {}",
							this.getEtlItemConfiguration().getConfigCode(),
							this.extraDataSourcesCountSqlFilter.getNotConsidered());
				}
			}

			this.getSearchParams().setCountingExtraCondition(this.extraDataSourcesCountSqlFilter.getCondition());
		} else {
			this.getSearchParams().setCountingExtraCondition(null);
		}

		return false;
	}

	void stopOperationDueError(Exception e) {

		this.getProgressMeter().setLastException(e);

		this.getRelatedOperationController().requestStopDueError(this, e);
	}

	public void logErr(String msg, Exception e) {
		LOG.err(msg, e);
	}

	public void logErr(String msg, Exception e, Object... arguments) {
		LOG.err(msg, e, arguments);
	}

	@Override
	public void requestStop() {

		if (this.isStopped() || this.isFinished() || this.stopRequested()) {
			return;
		}

		synchronized (this.LOCK) {

			if (this.isStopped() || this.isFinished() || this.stopRequested()) {
				return;
			}

			this.stopRequested = true;

			this.changeStatusToStopping();

			if (!this.executionActive) {
				this.logWarn("Engine execution is not active, stopping now: " + this.getEngineId());
				this.changeStatusToStopped();
			} else {
				this.logWarn("Engine will stop after the active strategy commits and flushes pending persistence: {}",
						this.getEngineId());
			}
		}
	}

	public File getThreadsDir() {
		String subFolder = this.getRelatedOperationController().generateOperationStatusFolder();

		subFolder += FileUtilities.getPathSeparator() + "threads";

		return new File(subFolder);
	}

	public File getDataDir() {
		String subFolder = this.getRelatedEtlConf().getEtlRootDirectory();

		subFolder += FileUtilities.getPathSeparator() + "data";

		subFolder += FileUtilities.getPathSeparator() + this.getRelatedEtlConf().getOriginAppLocationCode();

		return new File(subFolder);
	}

	public int getMaxRecordsPerProcessing() {

		if (this.usesFileSource()) {
			long recordCount = this.getMaxRecordId() >= this.getMinRecordId()
					? this.getMaxRecordId() - this.getMinRecordId() + 1
					: 0;

			if (recordCount > 0) {
				this.logFileBatchPolicy("processingBatch is ignored for FILE sources; all " + recordCount
						+ " records will be read in one pass");
				return (int) Math.min(Integer.MAX_VALUE, recordCount);
			}
		}

		return this.getController().getOperationConfig().getProcessingBatch();
	}

	private boolean usesFileSource() {
		return this.getEtlItemConfiguration() != null && this.getEtlItemConfiguration().getResolvedSrcResource() != null
				&& this.getEtlItemConfiguration().getResolvedSrcResource().getEndpoint()
						.getType() == ConnectorType.FILE;
	}

	/**
	 * @return true when the primary source is a message STREAM (Kafka, JMS, ...)
	 *         read by this operation
	 */
	public boolean usesStreamSource() {
		return this.getController() != null && this.getController().supportsStreamSources()
				&& this.getEtlItemConfiguration() != null && this.getEtlItemConfiguration().usesStreamSource();
	}

	/**
	 * Processes a STREAM source: polls one batch at a time, transforms and loads
	 * it, and acknowledges it to the source only after the destinations committed
	 * it. A failed batch is rejected and the operation stops; the source delivers
	 * the batch again on the next run. The stream finishes after
	 * streamIdleTimeoutSeconds without messages when
	 * finishOnNoRemainRecordsToProcess is true; otherwise it keeps polling until a
	 * stop is requested.
	 */
	private void runStream() throws Exception {
		MessageStreamSession<T> session;
		long lastMessageAt;

		this.logWarn("INITIALIZING STREAM ENGINE FOR ETL CONFIG ["
				+ this.getEtlItemConfiguration().getConfigCode().toUpperCase() + "]");

		if (this.getParallelProcessingStrategy().isMultiThreaded()) {
			this.logInfo("A STREAM source is processed by one thread; {} is not applied",
					this.getParallelProcessingStrategy());
		}

		this.changeStatusToRunning();
		this.initializeStreamSearchParams();

		if (this.getRelatedEtlOperationConfig().usesDefaultRecords()) {
			this.getEtlItemConfiguration().tryToCreateDefaultRecordsForAllTables();
		}

		session = this.openMessageStreamSession();

		this.getSearchParams().setMessageStreamSession(session);

		try {
			lastMessageAt = System.currentTimeMillis();

			while (true) {
				int received;

				if (this.stopRequested() || this.isStopped()) {
					this.logWarn("Stopping the stream as stop requested!");
					this.changeStatusToStopped();

					return;
				}

				received = this.processStreamBatch();

				if (received < 0) {
					return;
				}

				if (received > 0) {
					lastMessageAt = System.currentTimeMillis();
				} else if (this.streamIsDrained(lastMessageAt)) {
					this.finishStream();

					return;
				}

				if (this.getRelatedEtlConf().hasTestingItem()) {
					// Testing items are not confirmed: polling again would receive the same batch
					this.finishStream();

					return;
				}
			}
		} finally {
			this.getSearchParams().setMessageStreamSession(null);

			try {
				session.close();
			} catch (Exception e) {
				this.logWarn("Failed to close the message session of {}: {}",
						this.getEtlItemConfiguration().getConfigCode(), e.getMessage());
			}
		}
	}

	private void initializeStreamSearchParams() {
		ThreadRecordIntervalsManager<T> intervals;
		int batch = this.getMaxRecordsPerProcessing();

		intervals = new ThreadRecordIntervalsManager<>(this, 1, Long.MAX_VALUE, batch, 1);
		intervals.setThreadCode(this.getEngineId());

		this.setSearchParams(this.controller.initMainSearchParams(intervals, this));
		this.getSearchParams().setThreadRecordIntervalsManager(intervals);
	}

	private MessageStreamSession<T> openMessageStreamSession() {
		ConnectorResource resource = this.getEtlItemConfiguration().getResolvedSrcResource();
		ConnectorMessageReader<T> reader;

		reader = ConnectorProviders.require(resource.getEndpoint().getType())
				.openMessageReader(new ConnectorReaderContext<>(resource, this.getSearchParams(), null));

		return new MessageStreamSession<>(resource, reader, this.getMaxRecordsPerProcessing());
	}

	/**
	 * Processes one batch of the stream.
	 *
	 * @return the number of messages received, or -1 when the batch failed and the
	 *         operation was stopped
	 */
	private int processStreamBatch() throws DBException {
		TaskProcessor<T> processor;
		IntervalExtremeRecord interval;
		ConnectorRecordWritersAggregator writers;
		ConnectorRecordReadersAggregator readers;
		boolean persistWork;
		long first;
		ConnectorRecordReader<T> primary;

		this.increaseIteration();

		first = this.getProgressMeter().getProcessed() + 1;
		interval = new IntervalExtremeRecord(first, first + this.getMaxRecordsPerProcessing() - 1);
		processor = this.initTaskProcessor(interval, false, this.getEngineId());
		persistWork = !this.getRelatedEtlConf().hasTestingItem();

		writers = this.getEtlItemConfiguration().createDestinationWriters(this);
		readers = this.getEtlItemConfiguration().createSourceReaders(this.getSearchParams(), this, writers);

		try {
			this.performExtractTransformationAndLoading(processor, false, persistWork, readers, writers);
		} finally {
			this.finalizeConnections(readers, writers);
		}

		if (processor.getTaskResultInfo().hasFatalError()) {
			this.stopOperationDueError(processor.getTaskResultInfo().getFatalException());

			return -1;
		}

		primary = readers.getPrimary();

		if (primary instanceof MessageStreamRecordReader
				&& ((MessageStreamRecordReader<T>) primary).getBatch() != null) {
			return ((MessageStreamRecordReader<T>) primary).getBatch().getRecords().size();
		}

		return 0;
	}

	private boolean streamIsDrained(long lastMessageAt) {
		long idleMillis = System.currentTimeMillis() - lastMessageAt;

		if (!this.getRelatedEtlOperationConfig().finishOnNoRemainRecordsToProcess() || this.mustRestartInTheEnd()) {
			return false;
		}

		return idleMillis >= this.getRelatedEtlOperationConfig().streamIdleTimeoutSeconds() * 1000L;
	}

	private void finishStream() throws DBException {
		this.logInfo("FINISHING STREAM OF ETL CONFIG '{}' AFTER {} RECORDS",
				this.getEtlItemConfiguration().getConfigCode(), this.getProgressMeter().getProcessed());

		this.changeStatusToFinished();

		if (this.getRelatedOperationController().isResumable()) {
			this.getRelatedOperationController().markTableOperationAsFinished(this.getEtlItemConfiguration());
		}

		this.getRelatedOperationController().finalize(this);
	}

	private void logFileBatchPolicy(String message) {

		if (!this.fileBatchPolicyLogged) {
			this.logInfo(message);
			this.fileBatchPolicyLogged = true;
		}
	}

	private boolean mustRestartInTheEnd() {
		return this.getController().mustRestartInTheEnd();
	}

	public void logErr(String msg, Throwable throwable) {
		LOG.err(msg, throwable);
	}

	public void logInfo(String msg) {
		LOG.info(msg);
	}

	public void logInfo(String msg, Object... arguments) {
		LOG.info(msg, arguments);
	}

	public void logDebug(String msg) {
		LOG.debug(msg);
	}

	public void logDebug(String msg, Object... arguments) {
		LOG.debug(msg, arguments);
	}

	public void logWarn(String msg, Object... arguments) {
		LOG.warn(msg, arguments);
	}

	@Override
	public void logWarn(String msg) {
		LOG.warn(msg);
	}

	public void logTrace(String msg, Object... arguments) {
		LOG.trace(msg, arguments);
	}

	public void logTrace(String msg) {
		LOG.trace(msg);
	}

	@Override
	public void logWarn(String msg, long interval, boolean suppressIfAnyRecentLog) {
		LOG.warn(msg, interval, suppressIfAnyRecentLog);
	}

	@Override
	public String toString() {
		return this.getEngineId();
	}

	@Override
	public void onStop() {
		this.getTotalTimer().stop();

		this.changeStatusToStopped();
	}

	@Override
	public void onFinish() {
		this.getTotalTimer().stop();

		this.changeStatusToFinished();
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

		return MonitoredOperation.super.isStopped();
	}

	@Override
	public boolean isFinished() {

		if (this.isNotInitialized()) {
			return false;
		}

		return MonitoredOperation.super.isFinished();
	}

	public synchronized void refreshProgressMeter(TaskProcessor<T> taskProcessor, Connection conn) throws DBException {
		int newlyProcessedRecords = taskProcessor.getTaskResultInfo().countAllSuccessfulyProcessedRecords();
		int total;

		// The total of a stream is unknown: it grows with the processed records
		total = this.usesStreamSource() ? this.getProgressMeter().getProcessed() + newlyProcessedRecords
				: this.getProgressMeter().getTotal();

		this.logDebug("REFRESHING PROGRESS METER FOR MORE " + newlyProcessedRecords + " RECORDS.");
		this.getProgressMeter().refresh("RUNNING", total,
				this.getProgressMeter().getProcessed() + newlyProcessedRecords,
				this.getThreadRecordIntervalsManager().getCurrentLastRecordId());

		if (this.getRelatedOperationController().isResumable()) {
			this.getTableOperationProgressInfo().save(conn);
		}

		this.logDebug("PROGRESS METER REFRESHED");

		this.reportProgress(taskProcessor);
	}

	public void reportProgress(TaskProcessor<T> taskProcessor) {
		EtlProgressMeter globalProgressMeter = this.getProgressMeter();

		StringBuilder log = new StringBuilder();

		int qtyThreads = this.getRelatedEtlOperationConfig().getParallelProcessingStrategy().isMultiThreaded()
				? this.getThreadRecordIntervalsManager().getMaxSupportedProcessors()
				: 1;
		long diff;

		log.append("\n");
		log.append("-----------\n");
		log.append("PROGRESS").append(":\n");

		log.append(
				"------------------------------------------------------------------------------------------------------\n");

		log.append(formatReportLine("OPERATION", this.getEngineId()));
		log.append("\n");

		diff = globalProgressMeter.getTotalToAnalyze() - globalProgressMeter.getTotal();

		if (!utilities.isBetween(diff, -10, 10)) {

			log.append(formatReportLine("TOTAL TO ANALYZE",
					utilities.generateCommaSeparetedNumber(globalProgressMeter.getTotalToAnalyze()) + ", PROCESSED: "
							+ globalProgressMeter.getDetailedProgressOfAnalyzedRecords() + ", REMAINING: "
							+ globalProgressMeter.getDetailedRemainingToAnalize()));
		}

		log.append(formatReportLine("TOTAL RECS TO PROCESS",
				utilities.generateCommaSeparetedNumber(globalProgressMeter.getTotal()) + ", PROCESSED: "
						+ globalProgressMeter.getDetailedProgress() + ", REMAINING: "
						+ globalProgressMeter.getDetailedRemaining()));

		log.append("\n");

		if (taskProcessor != null) {
			log.append(formatReportLine("REPORTING THREAD",
					taskProcessor.getOperationId() + "(" + taskProcessor.getLimits() + ")"));
		}

		log.append(formatReportLine("PROCESSING TIME", globalProgressMeter.getHumanReadbleProcessingTime()));

		log.append(formatReportLine("STOP TIME", globalProgressMeter.getHumanReadblePauseTime()));

		log.append(formatReportLine("TOTAL TIME", globalProgressMeter.getHumanReadbleTotalTime()));

		log.append(formatReportLine("REMAINING TIME", globalProgressMeter.getHumanReadbleEstimatedRemainingTime()));

		log.append("\n");

		log.append(formatReportLine("THREADING MODE",
				this.determineProcessingStrategy().toString() + "(" + qtyThreads + ")"));

		log.append(
				"------------------------------------------------------------------------------------------------------\n");

		this.logWarn(log.toString());
	}

	@Override
	public void onStart() {
		this.changeStatusToRunning();
	}

	@Override
	public void onSleep() {
		this.changeStatusToSleeping();
	}

	private void performEngineFinalization() throws DBException, Exception {

		if (!this.stopRequested()) {

			if (!this.finishedByIntroMode && this.mustDoFinalCheck()) {
				this.perfomeFinalization();
			}

			this.synchronizeGeneratedIds();

			if (!this.mustRestartInTheEnd()) {
				this.changeStatusToFinished();

				if (this.getRelatedOperationController().isResumable()) {
					// The finished snapshot of an item finished by the intro mode is only trusted
					// while the intro mode is on: then the database is the reference again
					this.getRelatedOperationController().markTableOperationAsFinished(this.getEtlItemConfiguration(),
							this.finishedByIntroMode);
				}

				this.getRelatedOperationController().finalize(this);
			}
		}
	}

	/**
	 * The engines other than MySQL do not consider the ids written by the ETL when
	 * they generate the next ones, so other applications could not insert records
	 * after the load
	 */
	private void synchronizeGeneratedIds() throws DBException {

		if (this.getRelatedEtlConf().hasTestingItem() || this.getEtlItemConfiguration().getDestinations() == null) {
			return;
		}

		for (EtlDestinationConfiguration destination : this.getEtlItemConfiguration().getDestinations()) {
			TableConfiguration table = destination.isJdbcDestination() ? destination.retrieveRelatedTableConf() : null;

			if (table != null && table.isFullLoaded() && table.includePrimaryKeyOnInsert()) {
				this.synchronizeGeneratedIds(destination, table);
			}
		}
	}

	private void synchronizeGeneratedIds(EtlDestinationConfiguration destination, TableConfiguration table)
			throws DBException {
		ConnectorRecordWritersAggregator writers = this.getEtlItemConfiguration().createDestinationWriters(this);

		try {
			Connection conn = writers.get(destination).unwrap(Connection.class);

			for (Field field : table.getFields()) {

				if (field.isAutoIncrement()) {
					DatabaseDialects.of(conn).synchronizeIdentity(table.getSchema(), table.getTableName(),
							field.getName(), conn);
				}
			}

			writers.markAvaliableCapabilitiesAsSuccessifullyTerminected();
		} catch (SQLException e) {
			this.logWarn(
					"The next generated id of the table {} could not be updated: {}. Update it before other"
							+ " applications insert records on the table",
					table.getFullTableName(), e.getLocalizedMessage());
		} finally {
			writers.finalizeAvaliableCapabilities(this);
		}
	}

	/**
	 * @return true if the intro mode percentage of the item records was processed.
	 *         Without a known total, the analyzed record id range is used instead.
	 */
	private boolean introModeLimitReached() {
		EtlProgressMeter pm;

		if (!this.isIntroModeActive()) {
			return false;
		}

		pm = this.getProgressMeter();

		return IntroModeLimit.isReached(this.getRelatedEtlConf().getEffectiveIntroModePercentage(), pm.getTotal(),
				pm.getProcessed(), pm.getMinRecordId(), pm.getMaxRecordId(),
				this.getCurrentIteration() > 0 ? this.getThreadRecordIntervalsManager().getCurrentLastRecordId() : 0);
	}

	private void finishByIntroMode(ThreadRecordIntervalsManager<T> intervalManager) {
		this.logWarn("INTRO MODE: FINISHING ETL CONFIG '" + this.getEtlItemConfiguration().getConfigCode().toUpperCase()
				+ "' AFTER " + this.getProgressMeter().getProcessed() + " OF " + this.getProgressMeter().getTotal()
				+ " RECORDS (" + this.getRelatedEtlConf().getEffectiveIntroModePercentage() + "%). STOPPED AT "
				+ intervalManager.getCurrentLimits());

		this.finishedByIntroMode = true;

		intervalManager.setIntroModeFinished(true);

		if (this.getRelatedOperationController().isResumable()) {
			// Keeps where the processing stopped, so it can be resumed later
			intervalManager.save();
		}
	}

	/**
	 * @throws DBException
	 */
	public void perfomeFinalization() throws DBException, Exception {
		this.finalCheckStatus = MigrationFinalCheckStatus.ONGOING;

		this.logDebug("INITIALIZING FINAL CHECK...");

		if (this.getThreadRecordIntervalsManager().getFinalCheckIntervalsManager() == null) {
			this.getThreadRecordIntervalsManager().initializeFinalCheckIntervalManager();
		}

		this.getSearchParams().setFinalCheckStatus(this.finalCheckStatus);

		this.getSearchParams().setThreadRecordIntervalsManager(
				this.getThreadRecordIntervalsManager().getFinalCheckIntervalsManager());

		this.process(ParallelProcessingStrategyType.SINGLE_THREAD);

		this.logDebug("FINAL CHECK FINISHED!");

		this.finalCheckStatus = MigrationFinalCheckStatus.DONE;
	}

	public static <T extends EtlDatabaseObject> Engine<T> init(OperationController<T> controller,
			EtlItemConfiguration etlItemConfiguration, TableOperationProgressInfo tableOperationProgressInfo) {

		Engine<T> monitor = new Engine<>(controller, etlItemConfiguration, tableOperationProgressInfo);

		return monitor;
	}

	private static String formatReportLine(String label, Object value) {
		return String.format("%-22s : %s%n", label, value);
	}
}
