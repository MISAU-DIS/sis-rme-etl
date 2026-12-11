package org.openmrs.module.epts.etl.controller;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;

import org.openmrs.module.epts.etl.conf.AbstractBaseConfiguration;
import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.EtlOperationConfig;
import org.openmrs.module.epts.etl.conf.interfaces.BaseConfiguration;
import org.openmrs.module.epts.etl.conf.types.EtlOperationStatus;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.OperationProgressInfo;
import org.openmrs.module.epts.etl.model.ProcessProgressInfo;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.EtlLogger;
import org.openmrs.module.epts.etl.utilities.concurrent.ThreadPoolService;
import org.openmrs.module.epts.etl.utilities.concurrent.TimeController;
import org.openmrs.module.epts.etl.utilities.concurrent.TimeCountDown;
import org.openmrs.module.epts.etl.utilities.db.DBUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;
import org.openmrs.module.epts.etl.utilities.io.FileUtilities;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * The controller of the whole synchronization process. This class uses
 * {@link OperationController} to do the steps of sync process
 * 
 * @author jpboane
 */
public class ProcessController extends AbstractBaseConfiguration implements Controller, ControllerStarter {

	private static final EtlLogger LOG = EtlLogger.getLogger(ProcessController.class);

	private static final Object LOCK = new Object();

	private static CommonUtilities utilities = CommonUtilities.getInstance();

	private EtlConfiguration relatedEtlConf;

	private EtlOperationStatus operationStatus;

	private List<OperationController<? extends EtlDatabaseObject>> runningOperationControllers;

	private String controllerId;

	private ProcessProgressInfo progressInfo;

	private boolean progressInfoLoaded;

	/**
	 * True when quickStatusCheck found, on the process status file, that this
	 * process was already finished. In this case no operation controller is built.
	 */
	private boolean finishedOnQuickStatusCheck;

	private ProcessStarter starter;

	private boolean finalized;

	protected boolean selfTreadKilled;

	private ProcessInfo processInfo;

	private EtlDatabaseObject schemaInfoSrc;

	private boolean stopRequested;

	public ProcessController() {
		this.progressInfo = new ProcessProgressInfo(this);
	}

	public ProcessController(ProcessStarter starter, EtlConfiguration configuration) throws DBException {
		this();

		this.starter = starter;

		this.init(configuration);
	}

	@Override
	public EtlConfiguration getRelatedEtlConf() {
		return this.relatedEtlConf;
	}

	@Override
	public EtlOperationStatus getOperationStatus() {
		return this.operationStatus;
	}

	@Override
	public void setOperationStatus(EtlOperationStatus status) {
		this.operationStatus = status;
	}

	@JsonIgnore
	public String getControllerId() {
		return this.controllerId;
	}

	public ProcessProgressInfo getProgressInfo() {
		return this.progressInfo;
	}

	public boolean isProgressInfoLoaded() {
		return this.progressInfoLoaded;
	}

	@JsonIgnore
	public boolean isFinishedOnQuickStatusCheck() {
		return this.finishedOnQuickStatusCheck;
	}

	public boolean isFinalized() {
		return this.finalized;
	}

	public void setFinalized(boolean finalized) {
		this.finalized = finalized;
	}

	public ProcessInfo getProcessInfo() {
		return this.processInfo;
	}

	@JsonIgnore
	public EtlDatabaseObject getSchemaInfoSrc() {
		return this.schemaInfoSrc;
	}

	public void setSchemaInfoSrc(EtlDatabaseObject schemaInfoSrc) {
		this.schemaInfoSrc = schemaInfoSrc;
	}

	public boolean isStopRequested() {
		return this.stopRequested;
	}

	public void setStopRequested(boolean stopRequested) {
		this.stopRequested = stopRequested;
	}

	@JsonIgnore
	public List<OperationController<? extends EtlDatabaseObject>> getOperationsControllers() {
		return this.runningOperationControllers;
	}

	public void setOperationsControllers(
			List<OperationController<? extends EtlDatabaseObject>> operationsControllers_) {
		this.runningOperationControllers = operationsControllers_;
	}

	@JsonIgnore
	public DBConnectionInfo getDstConnInfo() {
		return this.getRelatedEtlConf().getDstConnInfo();
	}

	@Override
	@JsonIgnore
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

	@Override
	public boolean isDisabled() {
		return this.getRelatedEtlConf().isDisabled();
	}

	@Override
	public boolean isFinished() {
		return this.operationStatus.finished();
	}

	@Override
	public int getWaitTimeToCheckStatus() {
		return this.getRelatedEtlConf().getWaitTimeToCheckStatus();
	}

	@Override
	public String getOperationId() {
		return this.getControllerId();
	}

	public OperationController<? extends EtlDatabaseObject> findOperationControllerByIdentifier(String identifier) {

		if (!utilities.stringHasValue(identifier) || !utilities.listHasElement(this.runningOperationControllers)) {
			return null;
		}

		for (OperationController<? extends EtlDatabaseObject> controller : this.runningOperationControllers) {
			OperationController<? extends EtlDatabaseObject> matchedController = this
					.findOperationControllerByIdentifier(controller, identifier.trim());

			if (matchedController != null) {
				return matchedController;
			}
		}

		return null;
	}

	private OperationController<? extends EtlDatabaseObject> findOperationControllerByIdentifier(
			OperationController<? extends EtlDatabaseObject> controller, String identifier) {

		String controllerIdentifier;

		if (controller == null) {
			return null;
		}

		controllerIdentifier = controller.getOperationIdentifier();

		if (controllerIdentifier != null && controllerIdentifier.equalsIgnoreCase(identifier)) {
			return controller;
		}

		return this.findOperationControllerByIdentifier(controller.getChild(), identifier);
	}

	public OperationProgressInfo initOperationProgressMeter(
			OperationController<? extends EtlDatabaseObject> operationController, Connection conn) throws DBException {
		return this.progressInfo.initAndAddProgressMeterToList(operationController, conn);
	}

	public void init(File syncCongigurationFile) throws DBException {

		try {
			this.init(EtlConfiguration.loadFromFile(syncCongigurationFile));
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}

	public void init(EtlConfiguration configuration) throws DBException {
		OpenConnection conn;

		this.relatedEtlConf = configuration;
		this.relatedEtlConf.setRelatedController(this);
		this.processInfo = new ProcessInfo(this.getRelatedEtlConf());

		this.controllerId = configuration.generateProcessId();

		this.operationStatus = EtlOperationStatus.NOT_INITIALIZED;

		this.setOperationsControllers(new ArrayList<>());

		if (this.isAlreadyFinishedOnQuickStatusCheck()) {
			this.finishedOnQuickStatusCheck = true;

			this.logWarn("THE PROCESS " + this.getControllerId().toUpperCase()
					+ " IS FINISHED ACCORDING TO ITS STATUS FILE (quickStatusCheck). SKIPPING ITS OPERATIONS...");

			return;
		}

		conn = this.openConnection(this);

		try {

			for (EtlOperationConfig operation : configuration.getOperations()) {
				List<OperationController<? extends EtlDatabaseObject>> controller = operation.generateRelatedController(
						this, operation.getRelatedEtlConf().getOriginAppLocationCode(), conn);

				this.getOperationsControllers().addAll(controller);

				/*
				 * while (operation.hasChild()) { operation = operation.getChild();
				 * 
				 * controller = operation.generateRelatedController(this,
				 * operation.getRelatedEtlConf().getOriginAppLocationCode(), conn);
				 * 
				 * this.getOperationsControllers().addAll(controller); }
				 */
			}

			this.progressInfoLoaded = true;

			conn.markAsSuccessifullyTerminated();
		} finally {
			conn.finalizeConnection(this);
		}
	}

	public void handleFinalization() {
		this.setFinalized(true);

		this.getRelatedEtlConf().finalizeAllApps();
	}

	@Override
	public void handleControllerFinalization(Controller c) {
		OperationController<? extends EtlDatabaseObject> nextOperation;

		c.killSelfCreatedThreads();

		nextOperation = ((OperationController<? extends EtlDatabaseObject>) c).getChild();

		this.logDebug("TRY TO INIT NEXT OPERATION");

		while (nextOperation != null && nextOperation.getOperationConfig().isDisabled()) {
			nextOperation = nextOperation.getChild();
		}

		if (nextOperation != null) {

			if (!this.stopRequested()) {
				ExecutorService executor;

				this.logDebug("STARTING NEXT OPERATION " + nextOperation.getControllerId());

				this.replaceParentOperation(nextOperation);

				executor = ThreadPoolService.getInstance().createNewThreadPoolExecutor(nextOperation.getControllerId());
				executor.execute(nextOperation);

			} else {
				this.logWarn("THE OPERATION [" + nextOperation.getControllerId().toUpperCase() + "]"
						+ "NESTED COULD NOT BE INITIALIZED BECAUSE THERE WAS A STOP REQUEST!!!");
			}
		} else {
			this.logWarn("THERE IS NO MORE OPERATION TO EXECUTE... FINALIZING PROCESS... " + this.getControllerId());

			this.changeStatusToFinished();
		}

		this.getRelatedEtlConf().finalizeAllApps();
	}

	private synchronized void replaceParentOperation(OperationController<? extends EtlDatabaseObject> operation) {
		OperationController<? extends EtlDatabaseObject> parent = operation.getParentController();
		int i;

		if (parent == null) {
			throw new EtlConfException("No parent is defined for operation " + operation);
		}

		i = utilities.getPosOfElementOnList(this.runningOperationControllers, parent);

		while (i < 0 && parent.getParentController() != null) {
			parent = parent.getParentController();

			i = utilities.getPosOfElementOnList(this.runningOperationControllers, parent);
		}

		if (i < 0) {
			throw new EtlConfException("No parent was found for operation " + operation);
		}

		this.runningOperationControllers.remove(parent);
		this.runningOperationControllers.add(operation);
	}

	public OpenConnection openDefaultConn(BaseConfiguration opendFrom) {

		try {
			return this.getRelatedEtlConf().getSrcConnInfo().openConnection(opendFrom);
		} catch (DBException e) {
			throw new EtlExceptionImpl(e);
		}
	}

	@Override
	public boolean stopRequested() {
		return this.isStopRequested() || this.generateStopRequestFile().exists();
	}

	public File generateStopRequestFile() {
		return new File(this.getRelatedEtlConf().getEtlRootDirectory() + "/process_status/stop_requested.info");
	}

	@Override
	public boolean isStopped() {

		if (this.operationStatus.stopped()) {
			return true;
		}

		if (!this.stopRequested() || !utilities.listHasElement(this.getOperationsControllers())) {
			return false;
		}

		for (OperationController<? extends EtlDatabaseObject> controller : this.getOperationsControllers()) {

			if (!controller.isStopped()) {
				return false;
			}
		}

		return true;
	}

	@Override
	public void requestStop() {

		if (this.isStopping()) {
			this.logWarn("Stop Already requested!!!");
			return;
		}

		this.logWarn("Requesting Stop");

		synchronized (LOCK) {

			if (this.isStopping()) {
				return;
			}

			this.changeStatusToStopping();

			this.setStopRequested(true);

			if (this.isNotInitialized()) {
				this.logWarn("Process not initialized, the stopping now!");

				this.changeStatusToStopped();
			} else if (utilities.listHasElement(this.getOperationsControllers())) {

				this.logWarn("Requesting stop of Operation Controllers...");

				for (OperationController<? extends EtlDatabaseObject> controller : this.getOperationsControllers()) {

					if (!controller.stopRequested()) {
						controller.requestStop();
					}
				}

				this.logWarn(
						"Stop was propagated. Waiting asynchronously for the Engines to commit and flush pending work.");
			}
		}
	}

	@Override
	public void run() {
		boolean wasPreviouslyFinished;

		this.tryToRemoveOldStopRequested();

		if (this.stopRequested()) {
			this.logWarn("THE PROCESS COULD NOT BE INITIALIZED DUE STOP REQUESTED!!!!");

			this.changeStatusToStopped();

			return;
		}

		if (this.finishedOnQuickStatusCheck) {
			this.logWarn("THE PROCESS " + this.getControllerId().toUpperCase()
					+ " WAS ALREADY FINISHED!!! (quickStatusCheck)");

			this.onFinish();

			return;
		}

		wasPreviouslyFinished = this.processIsAlreadyFinished();

		if (wasPreviouslyFinished && (!this.canBeReRun() || !this.reRunConditionsAreSatisfied())) {
			this.logWarn("THE PROCESS " + this.getControllerId().toUpperCase() + " WAS ALREADY FINISHED!!!");
			this.onFinish();
		} else {

			OpenConnection conn = null;

			boolean running;

			try {

				if (wasPreviouslyFinished) {
					this.performePreReRunActions();
				}

				conn = this.openDefaultConn(this);

				running = this.initOperationsControllers(conn);
				conn.markAsSuccessifullyTerminated();
			} catch (DBException e) {
				throw new RuntimeException(e);
			} finally {

				if (conn != null) {
					conn.finalizeConnection(this);
				}
			}

			if (running) {
				this.changeStatusToRunning();

				while (running) {
					TimeCountDown.sleep(this.getWaitTimeToCheckStatus());

					LOG.warn(("The process " + this.getControllerId() + " is still running...").toUpperCase(), 60 * 5,
							true);

					if (this.isFinished()) {
						this.markAsFinished();
						this.onFinish();

						running = false;
					} else if (this.isStopped()) {
						running = false;

						this.onStop();
					} else if (this.stopRequested() && !this.isStopping()) {
						this.requestStop();
					}
				}
			} else {
				super.warn("The process or its operations are disabled or already finalized!".toUpperCase());

				this.markAsFinished();
				this.onFinish();
			}
		}

	}

	private void performePreReRunActions() throws DBException {
		OpenConnection conn;

		FileUtilities.removeFile(this.getProcessInfo().generateProcessStatusFile());

		FileUtilities.removeFile(this.getProcessInfo().generateProcessStatusFolder());

		conn = this.openConnection(this);

		try {
			this.progressInfo = new ProcessProgressInfo(this);

			for (OperationController<? extends EtlDatabaseObject> controller : this.getOperationsControllers()) {
				controller.resetProgressInfo(conn);
			}

			FileUtilities.removeFile(this.getProcessInfo().generateProcessStatusFile());
			FileUtilities.removeFile(this.getProcessInfo().generateProcessStatusFolder());

			conn.markAsSuccessifullyTerminated();
		} catch (DBException e) {
			throw new RuntimeException(e);
		} finally {
			conn.finalizeConnection(this);
		}

	}

	/**
	 * Check if the conditions for this process to be re-run are satisfied.
	 * 
	 * @return true if the re-run conditions are satisfied
	 */
	public boolean reRunConditionsAreSatisfied() {
		ProcessInfo processInfoOnDB;

		if (!this.canBeReRun()) {
			return false;
		}

		processInfoOnDB = this.processInfo.tryToLoadFromFile();

		return !this.processInfo.equals(processInfoOnDB);
	}

	private boolean canBeReRun() {
		return this.getRelatedEtlConf().reRunable();
	}

	/**
	 * quickStatusCheck at process level: the process is finished if its status file
	 * has a finish time, which is only written when all its etl items finished.
	 * Processes with operations set to restart in the end or to resume finished
	 * items on new records never get a finish time. A re-runable process whose
	 * re-run conditions are satisfied is not considered finished.
	 */
	private boolean isAlreadyFinishedOnQuickStatusCheck() {

		if (!this.getRelatedEtlConf().quickStatusCheck() || this.getRelatedEtlConf().hasTestingItem()) {
			return false;
		}

		try {
			ProcessInfo saved = this.processInfo.tryToLoadFromFile();

			if (saved == null || !saved.isFinished()) {
				return false;
			}

			if (saved.isFinishedInIntroMode() && !this.getRelatedEtlConf().introMode()) {
				// Finished in intro mode: records may remain, so its items must be checked
				return false;
			}

			return !this.canBeReRun() || this.processInfo.equals(saved);
		} catch (Exception e) {
			this.logWarn("Could not read the process status file. The process status will be checked on its items");

			return false;
		}
	}

	private void tryToRemoveOldStopRequested() {
		File file = this.generateStopRequestFile();

		if (file.exists()) {
			file.delete();
		}
	}

	public boolean initOperationsControllers(Connection conn) throws DBException {
		boolean running = false;

		for (OperationController<? extends EtlDatabaseObject> controller : this.getOperationsControllers()) {
			boolean innerRunning = this.tryToInitController(controller);

			if (innerRunning) {
				running = innerRunning;
			}
		}

		return running;
	}

	private boolean tryToInitController(OperationController<? extends EtlDatabaseObject> controller) {

		if (!controller.getOperationConfig().isDisabled() && !controller.operationIsAlreadyFinished()) {
			ExecutorService executor = ThreadPoolService.getInstance()
					.createNewThreadPoolExecutor(controller.getControllerId());

			executor.execute(controller);

			return true;
		} else if (controller.hasChild()) {
			return this.tryToInitController(controller.getChild());
		}

		return false;
	}

	@Override
	public void onStart() {
		this.logInfo("STARTING PROCESS");
	}

	@Override
	public void onSleep() {
	}

	@Override
	public void onStop() {
		this.logWarn("THE PROCESS " + this.getControllerId().toUpperCase() + " WAS STOPPED!!!");

		FileUtilities.removeFile(this.generateStopRequestFile().getAbsolutePath());

		this.starter.handleControllerFinalization(this);
	}

	@SuppressWarnings("rawtypes")
	@Override
	public void onFinish() {
		this.markAsFinished();

		if (this.getRelatedEtlConf().hasFinalizer()) {
			Class[] parameterTypes = { ProcessController.class };

			try {
				Constructor<? extends ProcessFinalizer> a = this.getRelatedEtlConf().getFinalizer().getFinalizerClazz()
						.getConstructor(parameterTypes);

				ProcessFinalizer finalizer = a.newInstance(this);

				finalizer.performeFinalizationTasks();
			} catch (Exception e) {
				throw new ForbiddenOperationException(e);
			}
		}

		this.starter.handleControllerFinalization(this);
	}

	@Override
	public void killSelfCreatedThreads() {

		if (this.selfTreadKilled) {
			return;
		}

		if (this.getOperationsControllers() != null) {

			for (OperationController<? extends EtlDatabaseObject> operationController : this
					.getOperationsControllers()) {
				operationController.killSelfCreatedThreads();

				ThreadPoolService.getInstance().terminateTread(LOG, operationController.getControllerId(),
						operationController);
			}
		}

		this.selfTreadKilled = true;
	}

	@Override
	public void markAsFinished() {
		this.logDebug("FINISHING PROCESS...");

		if (!this.finishedOnQuickStatusCheck && utilities.listHasElement(this.getOperationsControllers())
				&& this.processIsAlreadyFinished()) {
			// All the etl items are finished (not only disabled, stopped or set to
			// restart):
			// the finish time marks the status file for quickStatusCheck. A process
			// finished
			// in intro mode is marked as such: it is only skipped while the intro mode is
			// on
			this.processInfo.setFinishTime(utilities.formatDateToDDMMYYYY_HHMISS(utilities.getCurrentDate()));
			this.processInfo.setIntroMode(this.getRelatedEtlConf().introMode() ? Boolean.TRUE : null);

			this.processInfo.save();
		} else if (!this.processInfo.generateProcessStatusFile().exists()) {
			this.logDebug("FINISHING PROCESS... WRITING PROCESS STATUS ON FILE ["
					+ this.processInfo.generateProcessStatusFile().getAbsolutePath() + "]");

			this.processInfo.save();

			this.logDebug("FILE WROTE");
		}

		this.changeStatusToFinished();

		this.logInfo("THE PROCESS IS FINISHED...");
	}

	@Override
	@JsonIgnore
	public String toString() {
		return this.controllerId;
	}

	@JsonIgnore
	public boolean processIsAlreadyFinished() {

		for (OperationController<? extends EtlDatabaseObject> controller : this.getOperationsControllers()) {

			if (!controller.operationIsAlreadyFinished() || !controller.childOperationsAreAlreadyFinished()) {
				return false;
			}
		}

		return true;

	}

	public void logDebug(String msg) {
		LOG.debug(msg);
	}

	public void logDebug(String msg, Object... argments) {
		LOG.debug(msg, argments);
	}

	public void logInfo(String msg) {
		LOG.info(msg);
	}

	public void logInfo(String msg, Object... argments) {
		LOG.info(msg, argments);
	}

	public void logWarn(String msg) {
		LOG.warn(msg);
	}

	public void logTrace(String msg) {
		LOG.trace(msg);
	}

	public void logTrace(String msg, Object... argments) {
		LOG.trace(msg, argments);
	}

	public void logWarn(String msg, long interval, boolean suppressIfAnyRecentLog) {
		LOG.warn(msg, interval, suppressIfAnyRecentLog);
	}

	public void logWarn(String msg, Object... argments) {
		LOG.warn(msg, argments);
	}

	public void logErr(String msg, Exception e) {
		LOG.err(msg, e);
	}

	public void logErr(String msg, Exception e, Object... arguments) {
		LOG.err(msg, e, arguments);
	}

	public OpenConnection openConnection(BaseConfiguration opendFrom) throws DBException {
		OpenConnection conn = this.openDefaultConn(opendFrom);

		if (this.getRelatedEtlConf().doNotResolveRelationship()) {
			DBUtilities.disableForegnKeyChecks(conn);
		}

		return conn;
	}

	public OpenConnection tryToOpenMainConnection(BaseConfiguration opendFrom) throws DBException {
		OpenConnection conn = this.getRelatedEtlConf().openMainConn(opendFrom);

		if (this.getRelatedEtlConf().doNotResolveRelationship()) {
			DBUtilities.disableForegnKeyChecks(conn);
		}

		return conn;
	}

	public OpenConnection tryToOpenDstConn(BaseConfiguration opendFrom) throws DBException {
		OpenConnection conn = null;

		if (this.getRelatedEtlConf().hasDstConnInfo()) {
			conn = this.getDstConnInfo().openConnection(opendFrom);

			if (this.getRelatedEtlConf().doNotResolveRelationship()) {
				DBUtilities.disableForegnKeyChecks(conn);
			}
		}

		return conn;
	}

	@Override
	public void logErr(String msg, Throwable throwable) {
		LOG.err(msg, throwable);
	}

	@Override
	public boolean equals(Object obj) {

		if (this == obj) {
			return true;
		}

		if (obj instanceof ProcessController) {
			ProcessController controller = (ProcessController) obj;

			return this.getControllerId().equals(controller.getControllerId());
		} else {
			return false;
		}

	}

	@Override
	public int hashCode() {
		return this.getControllerId() != null ? this.getControllerId().hashCode() : 0;
	}

	public static <T extends EtlDatabaseObject> ProcessController retrieveRunningThread(
			EtlConfiguration configuration) {
		String controllerId = configuration.generateProcessId();

		// Thread runningThread = null;

		for (Thread t : Thread.getAllStackTraces().keySet()) {

			if (t.getName().equals(controllerId)) {
				t.getState();
				t.getThreadGroup();
				t.isAlive();
			}
		}

		// runningThread.getState()

		return null;
	}

}
