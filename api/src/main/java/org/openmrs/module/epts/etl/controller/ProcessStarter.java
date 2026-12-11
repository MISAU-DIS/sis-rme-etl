package org.openmrs.module.epts.etl.controller;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;

import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.external.ExternalDataSourceRunRegistry;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.EtlLogger;
import org.openmrs.module.epts.etl.utilities.concurrent.ThreadPoolService;
import org.openmrs.module.epts.etl.utilities.concurrent.TimeCountDown;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.slf4j.event.Level;

public class ProcessStarter implements ControllerStarter {

	public static CommonUtilities utilities = CommonUtilities.getInstance();

	private volatile boolean stopRequested;

	private volatile boolean started;

	protected final List<ProcessController> currentControllers;

	protected final List<ProcessController> completedControllers;

	protected final List<EtlConfiguration> configs;

	private final EtlLogger logger;

	protected ProcessStarter(List<EtlConfiguration> configs, EtlLogger logger) {
		this.configs = Collections.unmodifiableList(new ArrayList<>(configs));
		this.currentControllers = new CopyOnWriteArrayList<>();
		this.completedControllers = new CopyOnWriteArrayList<>();

		if (logger == null) {

			this.logger = EtlLogger.getLogger(ProcessStarter.class);
		} else {
			this.logger = logger;
		}
	}

	public boolean isStopRequested() {
		return this.stopRequested;
	}

	public boolean isStarted() {
		return this.started;
	}

	public List<ProcessController> getCurrentControllers() {
		return Collections.unmodifiableList(new ArrayList<>(this.currentControllers));
	}

	public List<ProcessController> getCompletedControllers() {
		return Collections.unmodifiableList(new ArrayList<>(this.completedControllers));
	}

	public EtlLogger getLogger() {
		return this.logger;
	}

	public List<EtlConfiguration> getConfigurations() {
		return this.configs;
	}

	public boolean isFinalized() {

		if (this.started && this.currentControllers.isEmpty()) {
			return true;
		} else if (this.started) {

			for (ProcessController c : this.currentControllers) {

				if (!c.isFinalized()) {
					return false;
				}
			}

			return false;
		} else {
			return false;
		}
	}

	public synchronized List<ProcessController> getAllControllers() {
		List<ProcessController> controllers = new ArrayList<>(this.currentControllers);

		controllers.addAll(this.completedControllers);
		return Collections.unmodifiableList(controllers);
	}

	protected synchronized boolean markStarted() {

		if (this.started) {
			return false;
		}
		this.started = true;
		return true;
	}

	public ProcessController getCurrentController(EtlConfiguration config) {

		for (ProcessController controller : this.currentControllers) {

			if (controller.getRelatedEtlConf().equals(config)) {
				return controller;
			}
		}

		return null;
	}

	public EtlConfiguration getEtlConfig(ProcessController controller) {
		return controller.getRelatedEtlConf();
	}

	public ProcessStarter recreate() throws ForbiddenOperationException, DBException {
		return ProcessStarter.init(this.configs, this.logger);
	}

	@Override
	public void run() {

		try {

			if (!this.markStarted()) {
				this.logger.warn("ProcessStarter has already been started");
				return;
			}
			this.applyStartupDebugDelayIfConfigured();

			for (ProcessController controller : new ArrayList<>(this.currentControllers)) {

				if (controller.getRelatedEtlConf().isDisabled()) {
					this.logger.info("Operation " + controller.getControllerId() + " is disabled. Skipping...");
					controller.markAsFinished();
					this.handleControllerFinalization(controller);
					continue;
				}

				this.startController(controller);
			}

			this.waitUntilFinalized();
			this.logFinalStatus();
		} catch (Exception e) {
			this.logger.err("ProcessStarter failed", e);

			this.requestStop();
		} finally {
			this.endExternalDataSourcesRun();
		}
	}

	/**
	 * Ends the run of the external data sources: drops the local tables marked with
	 * dropOnFinish and allows the next run to refresh them again.
	 */
	protected void endExternalDataSourcesRun() {
		ExternalDataSourceRunRegistry.endRun(new ExternalDataSourceRunRegistry.RunEndListener() {

			@Override
			public void info(String msg) {
				ProcessStarter.this.logger.info(msg);
			}

			@Override
			public void error(String msg, Exception e) {
				ProcessStarter.this.logger.err(msg, e);
			}
		});
	}

	public synchronized void requestStop() {

		if (this.stopRequested) {
			return;
		}

		this.stopRequested = true;

		for (ProcessController controller : new ArrayList<>(this.currentControllers)) {
			controller.requestStop();
		}
	}

	private synchronized void removeFinalizedController(ProcessController controller) {
		this.currentControllers.remove(controller);

		if (!this.completedControllers.contains(controller)) {
			this.completedControllers.add(controller);
		}
	}

	@Override
	public void handleControllerFinalization(Controller controllerToFinalize) {
		ProcessController controller;

		controllerToFinalize.killSelfCreatedThreads();

		controller = (ProcessController) controllerToFinalize;

		if (controllerToFinalize.isFinished()) {

			if (controller.getRelatedEtlConf().getChildConfigFilePath() != null) {

				try {
					EtlConfiguration childConfig;

					this.logger.warn(
							"Loading next child conf file " + controller.getRelatedEtlConf().getChildConfigFilePath());

					childConfig = EtlConfiguration
							.loadFromFile(new File(controller.getRelatedEtlConf().getChildConfigFilePath()));

					while (childConfig != null && childConfig.isDisabled()) {
						String nextChildPath;

						this.logger.warn("Disabled config was found on the tree", childConfig.getConfigFilePath());

						nextChildPath = childConfig.getChildConfigFilePath();

						if (nextChildPath == null || nextChildPath.trim().isEmpty()) {
							childConfig = null;
							break;
						}

						childConfig = EtlConfiguration.loadFromFile(new File(nextChildPath));
					}

					if (childConfig != null) {
						ProcessController childController = new ProcessController(this, childConfig);
						ExecutorService executor;

						this.currentControllers.add(childController);
						this.finalizeController(controller, true);

						executor = ThreadPoolService.getInstance()
								.createNewThreadPoolExecutor(childController.getControllerId());

						executor.execute(childController);

						if (!controllerToFinalize.isDisabled()) {
							ThreadPoolService.getInstance().terminateTread(this.logger,
									controllerToFinalize.getControllerId(), controllerToFinalize);
						}
					} else {
						this.finalizeController(controller, false);
					}
				} catch (DBException e) {
					throw new RuntimeException(e);
				} catch (IOException e) {
					throw new RuntimeException(e);
				}
			} else {
				this.finalizeController(controller, false);
			}
		} else if (controllerToFinalize.isStopped()) {
			this.finalizeController(controller, false);
		}
	}

	protected void finalizeController(ProcessController controller, boolean removeController) {
		controller.handleFinalization();

		if (removeController) {
			this.removeFinalizedController(controller);
		}
	}

	public void applyStartupDebugDelayIfConfigured() {

		if (EtlLogger.determineLogLevel().equals(Level.DEBUG)) {
			TimeCountDown.sleep(10);
		}
	}

	protected void startController(ProcessController controller) {
		ExecutorService executor = ThreadPoolService.getInstance()
				.createNewThreadPoolExecutor(controller.getControllerId());

		executor.execute(controller);
	}

	public void waitUntilFinalized() {

		while (!this.isFinalized()) {
			TimeCountDown.sleep(15);

			this.logger.warn("THE APPLICATION IS STILL RUNNING...", 60 * 15, true);
		}
	}

	private void logFinalStatus() {

		if (this.stopRequested) {
			this.logger.warn("ALL JOBS ARE STOPPED");
		} else {
			this.logger.warn("ALL JOBS ARE FINISHED");
		}
	}

	public synchronized void runExternalController(ProcessController controller) {

		if (this.getCurrentController(controller.getRelatedEtlConf()) != null) {
			throw new ForbiddenOperationException(
					"The controller youu tried to start is already started within this starter!!");
		}

		this.currentControllers.add(controller);

		this.startController(controller);
	}

	/**
	 * Initialize this starter. The initialization include the initialization of
	 * related controllers. Not that initialization doesn't start any process
	 *
	 * @throws ForbiddenOperationException
	 * @throws IOException
	 * @throws DBException
	 */
	public static ProcessStarter init(List<EtlConfiguration> configs, EtlLogger logger)
			throws ForbiddenOperationException, DBException {

		ProcessStarter starter;

		if (configs == null || configs.isEmpty()) {
			throw new ForbiddenOperationException("At least one static ETL configuration is required");
		}

		starter = new ProcessStarter(configs, logger);

		starter.logger.debug("Initializing the ProcessStarter...");

		for (EtlConfiguration config : configs) {

			if (config.isDynamic()) {
				throw new ForbiddenOperationException(
						"Dynamic configuration must be initialized by DynamicProcessStarter: "
								+ config.getConfigFilePath());
			}
			starter.logger.debug("Initializing ProcessController for configuration {} ", config.getConfigFilePath());

			starter.currentControllers.add(new ProcessController(starter, config));

			starter.logger.debug("ProcessController Initialized");
		}

		starter.logger.debug("Starter Initialization Finished");

		return starter;
	}
}
