package org.openmrs.module.epts.etl.conf;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;

import org.openmrs.module.epts.etl.changedrecordsdetector.controller.ChangedRecordsDetectorController;
import org.openmrs.module.epts.etl.conf.types.EtlActionType;
import org.openmrs.module.epts.etl.conf.types.EtlDstType;
import org.openmrs.module.epts.etl.conf.types.EtlOperationType;
import org.openmrs.module.epts.etl.conf.types.EtlProcessingModeType;
import org.openmrs.module.epts.etl.conf.types.EtlTotalRecordsCountStrategy;
import org.openmrs.module.epts.etl.conf.types.ExtraDataSourcesCountMode;
import org.openmrs.module.epts.etl.conf.types.ParallelProcessingStrategyType;
import org.openmrs.module.epts.etl.consolitation.controller.DatabaseIntegrityConsolidationController;
import org.openmrs.module.epts.etl.controller.OperationController;
import org.openmrs.module.epts.etl.controller.ProcessController;
import org.openmrs.module.epts.etl.controller.SiteOperationController;
import org.openmrs.module.epts.etl.data.validation.missingrecords.controller.DetectMissingRecordsController;
import org.openmrs.module.epts.etl.databasemodelgeneration.controller.DatabaseModelGenerationController;
import org.openmrs.module.epts.etl.databasepreparation.controller.DatabasePreparationController;
import org.openmrs.module.epts.etl.dbquickexport.controller.DBQuickExportController;
import org.openmrs.module.epts.etl.dbquickload.controller.DBQuickLoadController;
import org.openmrs.module.epts.etl.detectgapes.controller.DetectGapesController;
import org.openmrs.module.epts.etl.etl.controller.EtlController;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.export.controller.DBExportController;
import org.openmrs.module.epts.etl.inconsistenceresolver.controller.InconsistenceSolverController;
import org.openmrs.module.epts.etl.load.controller.DataLoadController;
import org.openmrs.module.epts.etl.merge.controller.DataBaseMergeFromSourceDBController;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.problems_solver.controller.GenericOperationController;
import org.openmrs.module.epts.etl.processor.TaskProcessor;
import org.openmrs.module.epts.etl.reconciliation.controller.CentralAndRemoteDataReconciliationController;
import org.openmrs.module.epts.etl.resolveconflictsinstagearea.controller.ResolveConflictsInStageAreaController;
import org.openmrs.module.epts.etl.synchronization.controller.DatabaseMergeFromJSONController;
import org.openmrs.module.epts.etl.transport.controller.TransportController;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;

import com.fasterxml.jackson.annotation.JsonIgnore;

public class EtlOperationConfig extends AbstractEtlDataConfiguration {

	private static final int DEFAULT_BATCH_PROCESSING = 1000;

	public static CommonUtilities utilities = CommonUtilities.getInstance();

	private Boolean doNotProcessSkippedRecords;

	private EtlOperationType operationType;

	private String identifier;

	private int processingBatch;

	private int maxSupportedProcessors;

	private EtlOperationConfig child;

	private EtlOperationConfig parent;

	private boolean disabled;

	private EtlProcessingModeType processingMode;

	private List<String> sourceFolders;

	/**
	 * Codes of root ETL items included in this operation. An empty list means that
	 * every root item is initially included.
	 */
	private List<String> etlItemConfigCodeWhiteList;

	/** Codes of root ETL items explicitly excluded from this operation. */
	private List<String> etlItemConfigCodeBlackList;

	private List<OperationController<? extends EtlDatabaseObject>> relatedControllers;

	private String processorFullClassName;

	private Class<TaskProcessor<? extends EtlDatabaseObject>> processorClazz;

	private boolean skipFinalDataVerification;

	private boolean doNotWriteOperationHistory;

	private boolean useSharedConnectionPerThread;

	private EtlActionType actionType;

	private EtlActionType afterEtlActionType;

	private boolean disableMultithreadingSearch;

	/**
	 * Indicates whether this operation will executed over all tables configured
	 * under {@link #relatedEtlConfig}. If true, the operation will be run only once
	 * (for the first table)
	 */
	private boolean runOnce;

	private boolean doNotSaveOperationProgress;

	private EtlDstType dstType;

	private boolean useMysqlInsertIgnore;

	private int fisicalCpuMultiplier;

	private ParallelProcessingStrategyType parallelProcessingStrategy;

	private boolean finishOnNoRemainRecordsToProcess;

	/**
	 * The strategy to be used to calculate the total of records to be processed.
	 */
	private EtlTotalRecordsCountStrategy totalCountStrategy;

	/**
	 * Defines whether the extra data sources (and the destinations applyCondition)
	 * are considered when the total of records is calculated. See
	 * {@link ExtraDataSourcesCountMode}. Can be overridden per etl item.
	 */
	private ExtraDataSourcesCountMode extraDataSourcesCountMode;

	private Integer totalAvaliableRecordsToProcess;

	private Boolean mustRestartInTheEnd;

	/**
	 * When true, an etl item whose operation was already finished is re-checked on
	 * each start: if the source has records beyond the saved maxRecordId, the item
	 * is reopened and only the new records ([savedMaxRecordId + 1, newMaxRecordId])
	 * are processed. Updates on already processed records and old records that only
	 * now satisfy the item filters are NOT detected. Can be overridden per etl
	 * item.
	 */
	private Boolean resumeFinishedOnNewRecords;

	/**
	 * When true, the finished status of each etl item is read from its file under
	 * the "threads" folder (written when the item finishes) instead of querying the
	 * table_operation_progress_info. Items without a finished status on file are
	 * still loaded from the database.
	 */
	private Boolean quickStatusCheck;

	private EtlConfiguration relatedEtlConf;

	private Boolean finishAfterOneExecution;

	public EtlOperationConfig() {

	}

	public Boolean getDoNotProcessSkippedRecords() {
		return this.doNotProcessSkippedRecords;
	}

	public void setDoNotProcessSkippedRecords(Boolean doNotProcessSkippedRecords) {
		this.doNotProcessSkippedRecords = doNotProcessSkippedRecords;
	}

	public EtlOperationType getOperationType() {
		return this.operationType;
	}

	public void setOperationType(EtlOperationType operationType) {

		if (operationType != null && !operationType.isSupportedOperation()) {
			throw new ForbiddenOperationException("Operation '" + operationType + "' nor supported!");
		}

		this.operationType = operationType;
	}

	public String getIdentifier() {
		return this.identifier;
	}

	public void setIdentifier(String identifier) {
		this.identifier = utilities.stringHasValue(identifier) ? identifier.trim() : null;
	}

	public int getProcessingBatch() {
		return this.processingBatch;
	}

	public void setProcessingBatch(int processingBatch) {
		this.processingBatch = processingBatch;
	}

	public int getMaxSupportedProcessors() {
		return this.maxSupportedProcessors;
	}

	public void setMaxSupportedProcessors(int maxSupportedEngines) {
		this.maxSupportedProcessors = maxSupportedEngines;
	}

	public EtlOperationConfig getChild() {
		return this.child;
	}

	public void setChild(EtlOperationConfig child) {
		this.child = child;

		if (this.child != null) {
			this.child.setParent(this);
		}
	}

	public void setParent(EtlOperationConfig parent) {
		this.parent = parent;
	}

	public boolean isDisabled() {
		return this.disabled;
	}

	public void setDisabled(boolean disabled) {
		this.disabled = disabled;
	}

	public EtlProcessingModeType getProcessingMode() {
		return this.processingMode;
	}

	public void setProcessingMode(EtlProcessingModeType processingMode) {
		this.processingMode = processingMode;
	}

	public List<String> getSourceFolders() {
		return this.sourceFolders;
	}

	public void setSourceFolders(List<String> sourceFolders) {
		this.sourceFolders = sourceFolders;
	}

	public List<String> getEtlItemConfigCodeWhiteList() {
		return this.etlItemConfigCodeWhiteList;
	}

	public void setEtlItemConfigCodeWhiteList(List<String> etlItemConfigCodeWhiteList) {
		this.etlItemConfigCodeWhiteList = this.normalizeConfigCodes(etlItemConfigCodeWhiteList);
	}

	public List<String> getEtlItemConfigCodeBlackList() {
		return this.etlItemConfigCodeBlackList;
	}

	public void setEtlItemConfigCodeBlackList(List<String> etlItemConfigCodeBlackList) {
		this.etlItemConfigCodeBlackList = this.normalizeConfigCodes(etlItemConfigCodeBlackList);
	}

	@JsonIgnore
	public List<OperationController<? extends EtlDatabaseObject>> getRelatedControllers() {
		return this.relatedControllers;
	}

	public String getProcessorFullClassName() {
		return this.processorFullClassName;
	}

	public void setProcessorFullClassName(String processorFullClassName) {
		this.processorFullClassName = processorFullClassName;
	}

	public Class<TaskProcessor<? extends EtlDatabaseObject>> getProcessorClazz() {
		return this.processorClazz;
	}

	public boolean isSkipFinalDataVerification() {
		return this.skipFinalDataVerification;
	}

	public void setSkipFinalDataVerification(boolean skipFinalDataVerification) {
		this.skipFinalDataVerification = skipFinalDataVerification;
	}

	public boolean isDoNotWriteOperationHistory() {
		return this.doNotWriteOperationHistory;
	}

	public void setDoNotWriteOperationHistory(boolean doNotWriteOperationHistory) {
		this.doNotWriteOperationHistory = doNotWriteOperationHistory;
	}

	public boolean isUseSharedConnectionPerThread() {
		return this.useSharedConnectionPerThread;
	}

	public void setUseSharedConnectionPerThread(boolean useSharedConnectionPerThread) {
		this.useSharedConnectionPerThread = useSharedConnectionPerThread;
	}

	public EtlActionType getActionType() {
		return this.actionType;
	}

	public void setActionType(EtlActionType actionType) {
		this.actionType = actionType;
	}

	public EtlActionType getAfterEtlActionType() {
		return this.afterEtlActionType;
	}

	public void setAfterEtlActionType(EtlActionType afterEtlActionType) {
		this.afterEtlActionType = afterEtlActionType;
	}

	public boolean isDisableMultithreadingSearch() {
		return this.disableMultithreadingSearch;
	}

	public void setDisableMultithreadingSearch(boolean disableMultithreadingSearch) {
		this.disableMultithreadingSearch = disableMultithreadingSearch;
	}

	public boolean isRunOnce() {
		return this.runOnce;
	}

	public void setRunOnce(boolean runOnce) {
		this.runOnce = runOnce;
	}

	public boolean isDoNotSaveOperationProgress() {
		return this.doNotSaveOperationProgress;
	}

	public void setDoNotSaveOperationProgress(boolean doNotSaveOperationProgress) {
		this.doNotSaveOperationProgress = doNotSaveOperationProgress;
	}

	public EtlDstType getDstType() {
		return this.dstType;
	}

	public void setDstType(EtlDstType dstType) {
		this.dstType = dstType;
	}

	public boolean isUseMysqlInsertIgnore() {
		return this.useMysqlInsertIgnore;
	}

	public void setUseMysqlInsertIgnore(boolean useMysqlInsertIgnore) {
		this.useMysqlInsertIgnore = useMysqlInsertIgnore;
	}

	public int getFisicalCpuMultiplier() {
		return this.fisicalCpuMultiplier;
	}

	public void setFisicalCpuMultiplier(int fisicalCpuMultiplier) {
		this.fisicalCpuMultiplier = fisicalCpuMultiplier;
	}

	public ParallelProcessingStrategyType getParallelProcessingStrategy() {
		return this.parallelProcessingStrategy;
	}

	public void setParallelProcessingStrategy(ParallelProcessingStrategyType parallelProcessingStrategy) {
		this.parallelProcessingStrategy = parallelProcessingStrategy;
	}

	public boolean isFinishOnNoRemainRecordsToProcess() {
		return this.finishOnNoRemainRecordsToProcess;
	}

	public void setFinishOnNoRemainRecordsToProcess(boolean finishOnNoRemainRecordsToProcess) {
		this.finishOnNoRemainRecordsToProcess = finishOnNoRemainRecordsToProcess;
	}

	public EtlTotalRecordsCountStrategy getTotalCountStrategy() {
		return this.totalCountStrategy;
	}

	public void setTotalCountStrategy(EtlTotalRecordsCountStrategy totalCountStrategy) {
		this.totalCountStrategy = totalCountStrategy;
	}

	public ExtraDataSourcesCountMode getExtraDataSourcesCountMode() {
		return this.extraDataSourcesCountMode;
	}

	public void setExtraDataSourcesCountMode(ExtraDataSourcesCountMode extraDataSourcesCountMode) {
		this.extraDataSourcesCountMode = extraDataSourcesCountMode;
	}

	public Integer getTotalAvaliableRecordsToProcess() {
		return this.totalAvaliableRecordsToProcess;
	}

	public void setTotalAvaliableRecordsToProcess(Integer totalAvaliableRecordsToProcess) {
		this.totalAvaliableRecordsToProcess = totalAvaliableRecordsToProcess;
	}

	public Boolean getMustRestartInTheEnd() {
		return this.mustRestartInTheEnd;
	}

	public void setMustRestartInTheEnd(Boolean mustRestartInTheEnd) {
		this.mustRestartInTheEnd = mustRestartInTheEnd;
	}

	public Boolean getResumeFinishedOnNewRecords() {
		return this.resumeFinishedOnNewRecords;
	}

	public void setResumeFinishedOnNewRecords(Boolean resumeFinishedOnNewRecords) {
		this.resumeFinishedOnNewRecords = resumeFinishedOnNewRecords;
	}

	public Boolean getQuickStatusCheck() {
		return this.quickStatusCheck;
	}

	public void setQuickStatusCheck(Boolean quickStatusCheck) {
		this.quickStatusCheck = quickStatusCheck;
	}

	@Override
	public EtlConfiguration getRelatedEtlConf() {
		return this.relatedEtlConf;
	}

	public void setRelatedEtlConf(EtlConfiguration relatedEtlConf) {
		this.relatedEtlConf = relatedEtlConf;
	}

	public Boolean getFinishAfterOneExecution() {
		return this.finishAfterOneExecution;
	}

	public void setFinishAfterOneExecution(Boolean finishAfterOneExecution) {
		this.finishAfterOneExecution = finishAfterOneExecution;
	}

	public boolean isConsoleDst() {
		return this.getDstType().isConsole();
	}

	public boolean isDbDst() {
		return this.getDstType().isDb();
	}

	public boolean isJsonDst() {
		return this.getDstType().isJson();
	}

	public boolean isDumpDst() {
		return this.getDstType().isDump();
	}

	public boolean isCsvDst() {
		return this.getDstType().isCsv();
	}

	public boolean isFileDst() {
		return this.getDstType().isFile();
	}

	@JsonIgnore
	public boolean isSourceFoldersRequired() {
		return this.isLoadOperation();
	}

	@JsonIgnore
	public String getDesignation() {
		return this.getRelatedEtlConf().getConfigFileName() + "_" + this.getOperationType();
	}

	@JsonIgnore
	public boolean isParallelModeProcessing() {
		return this.processingMode.isParallel();
	}

	@JsonIgnore
	public boolean isSerialModeProcessing() {
		return this.processingMode.isSerial();
	}

	@JsonIgnore
	public EtlOperationConfig getParentConf() {
		return this.parent;
	}

	@JsonIgnore
	public boolean isExportOperation() {
		return this.operationType.isExport();
	}

	@JsonIgnore
	public boolean isDataBaseMergeFromJSONOperation() {
		return this.operationType.isSynchronization();
	}

	@JsonIgnore
	public boolean isLoadOperation() {
		return this.operationType.isLoad();
	}

	@JsonIgnore
	public boolean isTransportOperation() {
		return this.operationType.isTransport();
	}

	@JsonIgnore
	public boolean isConsolidationOperation() {
		return this.operationType.isConsolidation();
	}

	@JsonIgnore
	public boolean isEtl() {
		return this.operationType.isEtl();
	}

	@JsonIgnore
	public boolean isPojoGeneration() {
		return this.isDatabaseModelGeneration();
	}

	public boolean isDatabaseModelGeneration() {
		return this.operationType.isDatabaseModelGeneration();
	}

	@JsonIgnore
	public boolean isInconsistenceSolver() {
		return this.operationType.isInconsistencySolver();
	}

	@JsonIgnore
	public boolean isChangedRecordsDetector() {
		return this.operationType.isChangedRecordsDetector();
	}

	public boolean isDBQuickExport() {
		return this.operationType.isDbQuickExport();
	}

	public boolean isDetectGapes() {
		return this.operationType.isDetectGapesOperation();
	}

	public boolean isDatabasePreparation() {
		return this.operationType.isDatabasePreparation();
	}

	@JsonIgnore
	public boolean isNewRecordsDetector() {
		return this.operationType.isNewRecordsDetector();
	}

	@JsonIgnore
	public boolean isDBQuickLoad() {
		return this.operationType.isDbQuickLoad();
	}

	@JsonIgnore
	public boolean isDetectMissingRecords() {
		return this.operationType.isDetectMIssingRecords();
	}

	@JsonIgnore
	public boolean isMissingRecordsDetector() {
		return this.operationType.isMissingRecordsDetector();
	}

	@JsonIgnore
	public boolean isOutdateRecordsDetector() {
		return this.operationType.isOutdatedRecordsDetector();
	}

	@JsonIgnore
	public boolean isPhantomRecordsDetector() {
		return this.operationType.isPhantomRecordsDetector();
	}

	@JsonIgnore
	public boolean isResolveConflictsInStageArea() {
		return this.operationType.isResolveConflicts();
	}

	@JsonIgnore
	public boolean isDBMergeFromSourceDB() {
		return this.operationType.isDbMergeFromSourceDB();
	}

	@JsonIgnore
	public boolean isResolveProblem() {
		return this.operationType.isGenericOperation();
	}

	@JsonIgnore
	public boolean isSupportedOperation() {
		return utilities.existOnArray(getSupportedOperations(), this.operationType);
	}

	private List<String> normalizeConfigCodes(List<String> configCodes) {
		List<String> normalized;

		if (configCodes == null) {
			return null;
		}

		normalized = new ArrayList<>(configCodes.size());

		for (String configCode : configCodes) {
			normalized.add(configCode == null ? null : configCode.trim());
		}
		return normalized;
	}

	@JsonIgnore
	public List<String> resolveEtlItemConfigCodeWhiteList() {

		if (utilities.listHasElement(this.etlItemConfigCodeWhiteList)) {
			return this.etlItemConfigCodeWhiteList;
		}

		return this.hasParent() ? this.getParentConf().resolveEtlItemConfigCodeWhiteList() : new ArrayList<>();
	}

	@JsonIgnore
	public List<String> resolveEtlItemConfigCodeBlackList() {

		if (utilities.listHasElement(this.etlItemConfigCodeBlackList)) {
			return this.etlItemConfigCodeBlackList;
		}

		return this.hasParent() ? this.getParentConf().resolveEtlItemConfigCodeBlackList() : new ArrayList<>();
	}

	public Boolean finishAfterOneExecution() {
		return isTrue(this.getFinishAfterOneExecution());
	}

	public void changeRelatedEtlConf(EtlConfiguration relatedEtlConf) {
		this.setRelatedEtlConf(relatedEtlConf);

		if (this.hasChild()) {
			this.getChild().changeRelatedEtlConf(relatedEtlConf);
		}
	}

	public boolean resumeFinishedOnNewRecords() {
		return isTrue(this.resumeFinishedOnNewRecords);
	}

	public boolean quickStatusCheck() {
		return isTrue(this.quickStatusCheck);
	}

	public String generateOperationId() {
		return this.getOperationType().name().toLowerCase() + "_using_" + this.getRelatedEtlConf().generateProcessId();
	}

	public EtlTotalRecordsCountStrategy totalCountStrategy() {
		return this.getTotalCountStrategy();
	}

	public boolean finishOnNoRemainRecordsToProcess() {
		return this.isFinishOnNoRemainRecordsToProcess();
	}

	public boolean useseMysqlInsertIgnore() {
		return this.isUseMysqlInsertIgnore();
	}

	public boolean doNotWriteOperationHistory() {
		return this.doNotWriteOperationHistory;
	}

	public boolean writeOperationHistory() {
		return !this.doNotWriteOperationHistory() && this.getDstType().isDb();
	}

	public boolean skipFinalDataVerification() {
		return this.skipFinalDataVerification;
	}

	public void setSourceFoldersAsString(String foldersStr) {
		String[] folders;

		this.sourceFolders = new ArrayList<String>();

		folders = utilities.stringHasValue(foldersStr) ? foldersStr.split(",") : null;

		if (folders != null) {

			for (String f : folders) {
				this.sourceFolders.add(f);
			}
		}
	}

	public OperationController<? extends EtlDatabaseObject> getRelatedController(String appOriginCode) {

		if (this.relatedControllers == null) {
			return null;
		}

		if (appOriginCode == null) {
			OperationController<? extends EtlDatabaseObject> activeController = this.relatedControllers.get(0);

			return activeController;
		}

		for (OperationController<? extends EtlDatabaseObject> controller : this.relatedControllers) {

			if (controller instanceof SiteOperationController
					&& ((SiteOperationController<? extends EtlDatabaseObject>) controller).getAppOriginLocationCode()
							.equalsIgnoreCase(appOriginCode)) {
				return controller;
			}
		}

		return null;
	}

	@JsonIgnore
	public String getSourceFoldersAsString() {
		String sourceFoldersAsString = "";

		if (utilities.listHasElement(this.getSourceFolders())) {

			for (int i = 0; i < this.getSourceFolders().size() - 1; i++) {
				sourceFoldersAsString += this.getSourceFolders().get(i) + ",";
			}

			sourceFoldersAsString += this.getSourceFolders().get(this.getSourceFolders().size() - 1);
		}

		return sourceFoldersAsString;
	}

	@Override
	public boolean equals(Object obj) {
		EtlOperationConfig otherObj;

		if (obj == null) {
			return false;
		}

		if (!(obj instanceof EtlOperationConfig)) {
			return false;
		}

		otherObj = (EtlOperationConfig) obj;

		return this.operationType.equals(otherObj.operationType);
	}

	public List<OperationController<? extends EtlDatabaseObject>> generateRelatedController(ProcessController parent,
			String appOriginCode_, Connection conn) {
		this.relatedControllers = new ArrayList<>();

		if (this.getSourceFolders() == null) {
			this.relatedControllers.add(this.generateSingle(parent, appOriginCode_, conn));
		} else {

			for (String appOriginCode : this.getSourceFolders()) {
				this.relatedControllers.add(this.generateSingle(parent, appOriginCode, conn));
			}
		}

		if (this.getChild() != null) {

			for (OperationController<? extends EtlDatabaseObject> controller : this.relatedControllers) {
				List<OperationController<? extends EtlDatabaseObject>> childControllers = this.getChild()
						.generateRelatedController(controller.getProcessController(),
								this.resolveChildAppOriginCode(controller, appOriginCode_), conn);

				controller.setChild(this.selectRelatedChildController(controller, childControllers));
			}
		}

		return this.relatedControllers;
	}

	private String resolveChildAppOriginCode(OperationController<? extends EtlDatabaseObject> parentController,
			String defaultAppOriginCode) {

		if (parentController instanceof SiteOperationController) {
			return ((SiteOperationController<? extends EtlDatabaseObject>) parentController).getAppOriginLocationCode();
		}

		return defaultAppOriginCode;
	}

	private OperationController<? extends EtlDatabaseObject> selectRelatedChildController(
			OperationController<? extends EtlDatabaseObject> parentController,
			List<OperationController<? extends EtlDatabaseObject>> childControllers) {

		if (!utilities.listHasElement(childControllers)) {
			return null;
		}

		if (childControllers.size() == 1) {
			return childControllers.get(0);
		}

		if (parentController instanceof SiteOperationController) {
			String appOriginCode = ((SiteOperationController<? extends EtlDatabaseObject>) parentController)
					.getAppOriginLocationCode();

			if (appOriginCode != null) {

				for (OperationController<? extends EtlDatabaseObject> childController : childControllers) {

					if (childController instanceof SiteOperationController) {
						String childAppOriginCode = ((SiteOperationController<? extends EtlDatabaseObject>) childController)
								.getAppOriginLocationCode();

						if (childAppOriginCode != null && childAppOriginCode.equalsIgnoreCase(appOriginCode)) {
							return childController;
						}
					}
				}
			}
		}

		return childControllers.get(0);
	}

	private OperationController<? extends EtlDatabaseObject> generateSingle(ProcessController parent,
			String appOriginCode, Connection conn) {

		if (this.isDetectMissingRecords()) {
			return new DetectMissingRecordsController(parent, this, appOriginCode);
		} else if (this.isEtl()) {
			return new EtlController(parent, this, appOriginCode);
		} else if (this.isDatabaseModelGeneration()) {
			return new DatabaseModelGenerationController(parent, this);
		} else if (this.isExportOperation()) {
			return new DBExportController(parent, this);
		} else if (this.isTransportOperation()) {
			return new TransportController(parent, this);
		} else if (this.isInconsistenceSolver()) {
			return new InconsistenceSolverController(parent, this);
		} else if (this.isLoadOperation()) {
			return new DataLoadController(parent, this, appOriginCode);
		} else if (this.isDataBaseMergeFromJSONOperation()) {
			return new DatabaseMergeFromJSONController(parent, this);
		} else if (this.isConsolidationOperation()) {
			return new DatabaseIntegrityConsolidationController(parent, this);
		} else if (this.isChangedRecordsDetector()) {
			return new ChangedRecordsDetectorController(parent, this);
		} else if (this.isNewRecordsDetector()) {
			return new ChangedRecordsDetectorController(parent, this);
		} else if (this.isDBQuickLoad()) {
			return new DBQuickLoadController(parent, this, appOriginCode);
		} else if (this.isDBQuickExport()) {
			return new DBQuickExportController(parent, this);
		} else if (this.isMissingRecordsDetector() || this.isOutdateRecordsDetector()
				|| this.isPhantomRecordsDetector()) {
			return new CentralAndRemoteDataReconciliationController(parent, this);
		} else if (this.isResolveConflictsInStageArea()) {
			return new ResolveConflictsInStageAreaController(parent, this);
		} else if (this.isDBMergeFromSourceDB()) {
			return new DataBaseMergeFromSourceDBController(parent, this);
		} else if (this.isResolveProblem()) {
			return new GenericOperationController(parent, this);
		} else if (this.isDetectGapes()) {
			return new DetectGapesController(parent, this);
		} else if (this.isDatabasePreparation()) {
			return new DatabasePreparationController(parent, this);
		} else {
			throw new ForbiddenOperationException("Operationtype [" + this.operationType + "]not supported!");
		}
	}

	public void validate() {
		String errorMsg = "";
		int errNum = 0;

		if (!this.isSupportedOperation()) {
			errorMsg += ++errNum + ". This operation [" + this.getOperationType() + "] Cannot be configured in ETL\n";
		}

		if (this.getTotalCountStrategy().isUseProvided() && this.getTotalAvaliableRecordsToProcess() == null) {
			errorMsg += ++errNum
					+ "'USE_PROVIDED_COUNT' count strategy is being used and no 'totalAvaliableRecordsToProcess' was specified! Please provide a total count using propertie 'totalAvaliableRecordsToProcess'";
		}

		if (this.getParallelProcessingStrategy().isMultiThreaded() && this.getProcessingBatch() == 1) {
			errorMsg += ++errNum + " 'parallelProcessingStrategy' is set to " + this.getParallelProcessingStrategy()
					+ " while processingBatch is set to 1! Please provide a processingBatch  greater than 1 or set the parallelProcessingStrategy to SINGLE_THREAD";
		}

		if (this.quickStatusCheck() && this.isDoNotSaveOperationProgress()) {
			errorMsg += ++errNum
					+ ". 'quickStatusCheck' requires the operation progress to be saved. Remove 'doNotSaveOperationProgress' or disable 'quickStatusCheck'\n";
		}

		if (this.resumeFinishedOnNewRecords() && this.isDoNotSaveOperationProgress()) {
			errorMsg += ++errNum
					+ ". 'resumeFinishedOnNewRecords' requires the operation progress to be saved. Remove 'doNotSaveOperationProgress' or disable 'resumeFinishedOnNewRecords'\n";
		}

		try {
			this.tryToLoadEngine();

		} catch (ForbiddenOperationException e) {
			errorMsg += ++errNum + "." + e.getLocalizedMessage() + "\n";
		}

		if (utilities.stringHasValue(errorMsg)) {
			errorMsg = "There are errors on dstConf operation configuration " + this.getOperationType() + "[File:  "
					+ this.getRelatedEtlConf().getRelatedConfFile().getAbsolutePath() + "]\n" + errorMsg;
			throw new ForbiddenOperationException(errorMsg);
		} else if (this.getChild() != null) {
			this.getChild().setRelatedEtlConf(this.getRelatedEtlConf());

			this.getChild().validate();
		}

	}

	public boolean requireEngine() {
		return false;
	}

	@Override
	@JsonIgnore
	public String toString() {
		return (this.getRelatedEtlConf().getConfigFileName() + "_" + this.operationType).toLowerCase();
	}

	@SuppressWarnings("unchecked")
	public synchronized void tryToLoadEngine() throws ForbiddenOperationException {

		try {

			if (this.processorClazz == null) {

				if (utilities.stringHasValue(this.getProcessorFullClassName())) {

					ClassLoader loader = TaskProcessor.class.getClassLoader();

					Class<TaskProcessor<? extends EtlDatabaseObject>> c = (Class<TaskProcessor<? extends EtlDatabaseObject>>) loader
							.loadClass(this.getProcessorFullClassName());

					this.processorClazz = (Class<TaskProcessor<? extends EtlDatabaseObject>>) c;

					if (this.processorClazz == null) {
						throw new ForbiddenOperationException(
								"The processor class [" + this.getProcessorFullClassName() + "] cannot be found");
					}
				} else if (this.requireEngine()) {
					throw new ForbiddenOperationException(
							"You should specifY the processor full class [processorFullClassName] on this type of operation "
									+ this.getOperationType());
				}
			}
		} catch (

		ClassNotFoundException e) {
		}
	}

	public void recalculateThreads(List<EtlItemConfiguration> avaliableItems) {
		this.getRelatedEtlConf().info("Determining optimal threads...");

		if (this.getParallelProcessingStrategy().isMultiThreaded()) {

			List<EtlItemConfiguration> allSync = this.getRelatedEtlConf().resolveEtlItems(this);

			double items = avaliableItems.size();

			double processors = utilities.getAvailableProcessors();
			double treadPerItem;
			String msg = "\n------------------------------------\n";

			processors = processors * this.getFisicalCpuMultiplier();

			treadPerItem = utilities.aprox(processors / items);

			if (treadPerItem == 0) {
				treadPerItem = 1;
			}

			msg += "All Configured Items            : " + allSync.size() + "\n";
			msg += "Avaliable fisical Processors    : " + utilities.getAvailableProcessors() + "\n";

			if (this.getFisicalCpuMultiplier() > 1) {
				msg += "Processors busted by            : " + this.getFisicalCpuMultiplier() + "\n";
				msg += "Amount of processors to use     : " + processors + "\n";
			}

			msg += "Currently Avaliable Items       : " + avaliableItems.size() + "\n";
			msg += "Thread to use per item          : " + treadPerItem + "\n";
			msg += "------------------------------------";

			this.getRelatedEtlConf().info(msg);

			this.setMaxSupportedProcessors((int) treadPerItem);
		} else {
			this.setMaxSupportedProcessors(1);
		}
	}

	public boolean hasChild() {
		return this.getChild() != null;
	}

	public boolean hasParent() {
		return this.getParentConf() != null;
	}

	public boolean mustRestartInTheEnd() {
		return isTrue(this.mustRestartInTheEnd);
	}

	public boolean moveProcessedRecordsToStageArea() {

		if (this.getAfterEtlActionType() != null && (this.getAfterEtlActionType().moveToStageArea()
				|| this.getAfterEtlActionType().moveToStageAreaOnSuccess()
				|| this.getAfterEtlActionType().moveToStageAreaOnNoError())) {
			return true;
		}

		if (this.hasChild()) {
			return this.getChild().moveProcessedRecordsToStageArea();
		}

		return false;
	}

	public boolean hasActionAfterEtl() {
		return this.getAfterEtlActionType() != null;
	}

	public void init(EtlConfiguration etlConf) {

		if (super.isInitialized()) {
			return;
		}

		this.setRelatedEtlConf(etlConf);

		this.applyIncludes();
		this.tryToLoadFromTemplate();

		if (this.getDoNotProcessSkippedRecords() == null) {
			this.setDoNotProcessSkippedRecords(
					this.hasParent() ? this.getParentConf().getDoNotProcessSkippedRecords() : false);
		}

		if (this.getMaxSupportedProcessors() <= 0) {
			this.setMaxSupportedProcessors(utilities.getAvailableProcessors());
		}

		if (this.dstType == null) {
			this.dstType = EtlDstType.db;
		}

		if (this.actionType == null) {
			this.actionType = EtlActionType.CREATE;
		}

		if (this.afterEtlActionType == null) {
			this.afterEtlActionType = EtlActionType.UNDEFINED;
		}

		if (this.processingMode == null) {
			this.processingMode = EtlProcessingModeType.SERIAL;
		}

		if (this.operationType == null) {
			this.operationType = EtlOperationType.ETL;
		}

		if (this.processingBatch == 0) {
			this.processingBatch = EtlOperationConfig.DEFAULT_BATCH_PROCESSING;
		}

		if (this.maxSupportedProcessors == 0) {
			this.maxSupportedProcessors = utilities.getAvailableProcessors();
		}

		if (this.fisicalCpuMultiplier == 0) {
			this.fisicalCpuMultiplier = 1;
		}

		if (this.parallelProcessingStrategy == null) {
			this.parallelProcessingStrategy = ParallelProcessingStrategyType.RANGE_PARTITIONING;
		}

		if (this.totalCountStrategy == null) {
			this.totalCountStrategy = EtlTotalRecordsCountStrategy.COUNT_ONCE;
		}

		if (this.getMaxSupportedProcessors() == 1) {
			this.setUseSharedConnectionPerThread(false);
		}

		if (this.isConsoleDst()) {
			this.setDoNotSaveOperationProgress(true);
		}

		if (this.getTotalAvaliableRecordsToProcess() != null) {
			this.setTotalCountStrategy(EtlTotalRecordsCountStrategy.USE_PROVIDED_COUNT);
		}

		if (this.getParallelProcessingStrategy().isMultiThreaded()) {

			if (this.getProcessingBatch() < this.getMaxSupportedProcessors()) {
				throw new EtlConfException("The user defined processingBatch (" + this.getProcessingBatch()
						+ ") must be higher or equals to maxSupportedProcessors (" + this.getMaxSupportedProcessors()
						+ ") whin the EtlOperationConfig: " + this);
			}
		}

		if (this.hasChild()) {
			this.getChild().setParent(this);
			this.getChild().init(this.getRelatedEtlConf());
		}

		this.setInitialized(true);
	}

	public boolean containsChild(EtlOperationType operation) {

		if (!this.hasChild()) {
			return false;
		}

		if (this.getChild().getOperationType() == operation) {
			return true;
		}

		return this.getChild().containsChild(operation);
	}

	public boolean usesDefaultRecords() {
		return this.isEtl();
	}

	@Override
	public void tryToReplacePlaceholders(EtlDatabaseObject schemaInfoSrc) {
	}

	public boolean doNotProcessSkippedRecords() {
		return isTrue(this.doNotProcessSkippedRecords);
	}

	public static <T extends EtlDatabaseObject> EtlOperationConfig fastCreate(EtlOperationType operationType,
			EtlConfiguration relatedEtlConfig) {
		EtlOperationConfig op = new EtlOperationConfig();

		op.setOperationType(operationType);
		op.setRelatedEtlConf(relatedEtlConfig);

		return op;
	}

	public static List<EtlOperationType> getSupportedOperations() {
		EtlOperationType[] supported = { EtlOperationType.ETL, EtlOperationType.DB_EXTRACT,
				EtlOperationType.DB_PREPARATION, EtlOperationType.DATABASE_MODEL_GENERATION };

		return utilities.parseArrayToList(supported);
	}

	public static EtlOperationConfig createDefaultOperation(EtlConfiguration relatedConfig) {
		return fastCreate(EtlOperationType.ETL, relatedConfig);
	}
}
