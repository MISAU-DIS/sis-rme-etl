package org.openmrs.module.epts.etl.processor;

import java.sql.Connection;
import java.util.List;

import org.openmrs.module.epts.etl.conf.AbstractEtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.EtlItemConfiguration;
import org.openmrs.module.epts.etl.conf.EtlOperationConfig;
import org.openmrs.module.epts.etl.conf.JdbcTableDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.JdbcTablePrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.PrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.types.EtlActionType;
import org.openmrs.module.epts.etl.conf.types.EtlDstType;
import org.openmrs.module.epts.etl.conf.types.EtlOperationStatus;
import org.openmrs.module.epts.etl.conf.types.EtlOperationType;
import org.openmrs.module.epts.etl.connector.ConnectorReadRequest;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader;
import org.openmrs.module.epts.etl.connector.capability.reader.ConnectorRecordReadersAggregator;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorRecordWritersAggregator;
import org.openmrs.module.epts.etl.controller.OperationController;
import org.openmrs.module.epts.etl.databasemodelgeneration.processor.DatabaseModelGenerationProcessor;
import org.openmrs.module.epts.etl.databasepreparation.controller.DatabasePreparationProcessor;
import org.openmrs.module.epts.etl.engine.AbstractEtlSearchParams;
import org.openmrs.module.epts.etl.engine.Engine;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.base.EtlObject;
import org.openmrs.module.epts.etl.model.pojo.generic.EtlOperationResultHeader;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.EtlLogger;
import org.openmrs.module.epts.etl.utilities.concurrent.MonitoredOperation;
import org.openmrs.module.epts.etl.utilities.concurrent.TimeController;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

/**
 * Represent a task Processor. A task processor performs the task which will end
 * up producing or consuming the the etl info.
 * <p>
 * There are several kinds of engines that performes diferents kind of
 * operations. All the avaliable operations are listed in
 * {@link EtlOperationType} enum
 * 
 * @author jpboane
 */
public abstract class TaskProcessor<T extends EtlDatabaseObject> extends AbstractEtlDataConfiguration
		implements MonitoredOperation {

	/*
	 * public ConnectorRecordWritersAggregator createRecordWriters() throws
	 * DBException { return
	 * getEtlItemConfiguration().createDestinationWriters(getEngine()); }
	 * 
	 * public ConnectorRecordReader<T>
	 * createRecordReader(ConnectorRecordWritersAggregator writers) throws
	 * DBException { return
	 * getEtlItemConfiguration().createSourceReader(getSearchParams(), getEngine(),
	 * writers); }
	 * 
	 * public ConnectorRecordReadersAggregator
	 * createRecordReaders(ConnectorRecordWritersAggregator writers) throws
	 * DBException { ConnectorRecordReadersAggregator readers =
	 * getEtlItemConfiguration().createSourceReaders(getSearchParams(), getEngine(),
	 * writers); setRecordReaders(readers); return readers; } public
	 * ConnectorRecordReadersAggregator getRecordReaders() { return recordReaders; }
	 * 
	 * public void setRecordReaders(ConnectorRecordReadersAggregator recordReaders)
	 * { this.recordReaders = recordReaders; }
	 * 
	 * public ConnectorRecordReader<? extends EtlDatabaseObject>
	 * getRecordReader(EtlDataSource dataSource) {
	 * 
	 * if (recordReaders == null) { throw new
	 * IllegalStateException("Connector reader scope has not been initialized for this processor"
	 * ); } return recordReaders.get(dataSource); }
	 */

	private static final EtlLogger LOG = EtlLogger.getLogger(TaskProcessor.class);

	public static CommonUtilities utilities = CommonUtilities.getInstance();

	protected Engine<T> monitor;

	private String processorId;

	protected IntervalExtremeRecord limits;

	protected boolean runningInConcurrency;

	protected EtlOperationResultHeader<T> taskResultInfo;

	protected EtlOperationStatus operationStatus;

	public TaskProcessor(Engine<T> monitr, IntervalExtremeRecord limits, boolean runningInConcurrency) {
		this.monitor = monitr;
		this.limits = limits;
		this.runningInConcurrency = runningInConcurrency;
		this.taskResultInfo = new EtlOperationResultHeader<>(limits);
		this.operationStatus = EtlOperationStatus.NOT_INITIALIZED;
	}

	public String getProcessorId() {
		return this.processorId;
	}

	public void setProcessorId(String processorId) {
		this.processorId = processorId;
	}

	public IntervalExtremeRecord getLimits() {
		return this.limits;
	}

	public boolean isRunningInConcurrency() {
		return this.runningInConcurrency;
	}

	public void setRunningInConcurrency(boolean runningInConcurrency) {
		this.runningInConcurrency = runningInConcurrency;
	}

	public EtlOperationResultHeader<T> getTaskResultInfo() {
		return this.taskResultInfo;
	}

	public void setTaskResultInfo(EtlOperationResultHeader<T> taskResultInfo) {
		this.taskResultInfo = taskResultInfo;
	}

	@Override
	public EtlOperationStatus getOperationStatus() {
		return this.operationStatus;
	}

	@Override
	public void setOperationStatus(EtlOperationStatus operationStatus) {
		this.operationStatus = operationStatus;
	}

	@Override
	public EtlConfiguration getRelatedEtlConf() {
		return this.monitor.getRelatedEtlConf();
	}

	@Override
	public String getOperationId() {
		return this.getProcessorId();
	}

	public Engine<T> getEngine() {
		return this.monitor;
	}

	public OperationController<T> getRelatedOperationController() {
		return this.monitor.getController();
	}

	public EtlOperationConfig getRelatedEtlOperationConfig() {
		return this.getRelatedOperationController().getOperationConfig();
	}

	public EtlConfiguration getRelatedEtlConfiguration() {
		return this.getRelatedOperationController().getEtlConfiguration();
	}

	public EtlItemConfiguration getEtlItemConfiguration() {
		return this.monitor.getEtlItemConfiguration();
	}

	public String getMainSrcTableName() {
		return this.getPrimaryDataSource().getObjectName();
	}

	public JdbcTablePrimaryDataSourceConfiguration getJdbcPrimaryDataSource() {
		return this.monitor.getJdbcPrimaryDataSource();
	}

	public PrimaryDataSourceConfiguration getPrimaryDataSource() {
		return this.monitor.getPrimaryDataSource();
	}

	public AbstractEtlSearchParams<T> getSearchParams() {
		return this.getEngine().getSearchParams();
	}

	public EtlActionType getActionType() {
		return this.getRelatedEtlOperationConfig().getActionType();
	}

	public boolean isDbDst() {
		return this.getRelatedEtlOperationConfig().isDbDst();
	}

	public boolean isJsonDst() {
		return this.getRelatedEtlOperationConfig().isJsonDst();
	}

	public boolean isDumpDst() {
		return this.getRelatedEtlOperationConfig().isDumpDst();
	}

	public boolean isCsvDst() {
		return this.getRelatedEtlOperationConfig().isCsvDst();
	}

	public boolean isFileDst() {
		return this.getRelatedEtlOperationConfig().isFileDst();
	}

	@Override
	public EtlDataConfiguration getParentConf() {
		return null;
	}

	@Override
	public TimeController getTotalTimer() {
		throw new ForbiddenOperationException("Unimplemented method!");
	}

	@Override
	public TimeController getPauseTimer() {
		throw new ForbiddenOperationException("Unimplemented method!");
	}

	@Override
	public TimeController getProcessingTimer() {
		throw new ForbiddenOperationException("Unimplemented method!");
	}

	@Override
	public int getWaitTimeToCheckStatus() {
		throw new ForbiddenOperationException("Unimplemented method!");
	}

	public void resetForTransactionRetry() {
		this.taskResultInfo = new EtlOperationResultHeader<>(this.limits);
		this.operationStatus = EtlOperationStatus.NOT_INITIALIZED;
	}

	public void extractTransformAndLoad(boolean useMultiThreadSearch, ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers) throws DBException {
		ConnectorRecordReader<T> reader = readers.getPrimary();
		String threads;
		List<T> records = null;

		if (this.getRelatedEtlOperationConfig().isDisableMultithreadingSearch()
				|| this.getRelatedEtlOperationConfig().getParallelProcessingStrategy().isRangePartitioning()
				|| this.getRelatedEtlOperationConfig().getProcessingBatch() == 1) {
			useMultiThreadSearch = false;
		}

		threads = useMultiThreadSearch ? " USING " + utilities.getAvailableProcessors() + " THREADS"
				: " USING SINGLE THREAD";

		if (this.getLimits() != null) {
			this.logWarn("SERCHING NEXT RECORDS FOR LIMITS " + this.getLimits() + threads);
		} else {
			this.logInfo("SERCHING NEXT RECORDS " + threads);
		}

		if (this instanceof DatabasePreparationProcessor || this instanceof DatabaseModelGenerationProcessor) {
			records = this.getSearchParams().search(this.getLimits(), null, null, reader.unwrap(Connection.class),
					null);
		} else {
			records = reader.read(new ConnectorReadRequest<>(this.getLimits(), null, null, useMultiThreadSearch));
		}

		this.logDebug("SERCH NEXT MIGRATION RECORDS FOR ETL '" + this.getEtlItemConfiguration().getConfigCode()
				+ "' ON SOURCE '" + this.getPrimaryDataSource().getObjectName() + "' FINISHED. FOUND: '"
				+ utilities.arraySize(records) + "' RECORDS.");

		if (utilities.listHasElement(records)) {
			this.transformAndLoadExtractedRecords(records, readers, writers);
		} else {
			this.logDebug("NO SRC RECORD FOUND FOR ETL!");
		}

	}

	/**
	 * Processes records that were already extracted by the engine. This is used by
	 * result-partitioning strategies, where extraction must happen exactly once.
	 */
	public void transformAndLoadExtractedRecords(List<T> records, ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers) throws DBException {

		this.prepareExtractedRecords(records, writers);

		this.logWarn("PERFORMING " + this.getRelatedOperationController().getOperationType().name().toLowerCase()
				+ " OF '" + records.size() + "' RECORDS OF SOURCE '" + this.getPrimaryDataSource().getAlias() + "'");

		if (this.getActionType().isDelete()) {
			this.performeDelete(records, writers);
		} else {
			this.transformAndLoad(records, readers, writers);
		}

		this.logWarn("TASK {} ON {} RECORDS OF TABLE {} DONE ",
				this.getRelatedOperationController().getOperationType().name().toLowerCase(), " OF '" + records.size(),
				this.getPrimaryDataSource().getAlias());

	}

	/** Prepares and transforms records already extracted by the engine. */
	@SuppressWarnings("unchecked")
	public void transformExtractedRecords(List<T> records, ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers) throws DBException {

		this.prepareExtractedRecords(records, writers);

		this.transform((List<EtlDatabaseObject>) (List<?>) records, readers, writers);
	}

	/** Loads records previously transformed by one or more processors. */
	@SuppressWarnings("unchecked")
	public void loadTransformedRecords(List<T> records, ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers) throws DBException {

		this.getTaskResultInfo().setProcessedRecords((List<EtlDatabaseObject>) (List<?>) records);

		this.load((List<EtlDatabaseObject>) (List<?>) records, readers, writers);
	}

	public void load(List<EtlDatabaseObject> etlObjects, ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers) throws DBException {
		throw new ForbiddenOperationException("This processor does not support an independent load phase");
	}

	public void transformAndLoad(List<T> records, ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers) throws DBException {
		throw new ForbiddenOperationException("This processor does not support transform and load");
	}

	public void transform(List<EtlDatabaseObject> records, ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers) throws DBException {

		throw new ForbiddenOperationException("This processor does not support an independent transform phase");
	}

	private void prepareExtractedRecords(List<T> records, ConnectorRecordWritersAggregator writers) throws DBException {

		if (!utilities.listHasElement(records)) {
			return;
		}

		this.beforeSync(records);

		this.getTaskResultInfo().addProcessedRecords(records);
	}

	private void performeDelete(List<T> records, ConnectorRecordWritersAggregator writers) throws DBException {
		this.logDebug("Starting the deletion of " + records.size() + " "
				+ this.getJdbcPrimaryDataSource().getTableName() + " on db...");

		this.loadAndAddResult(TaskProcessorConnectorSupport.delete(this, records, writers));

		this.logDebug(records.size() + " " + this.getJdbcPrimaryDataSource().getTableName() + "  deleted on db!");

	}

	void loadAndAddResult(EtlOperationResultHeader<T> result) {

		if (result != null) {
			this.getTaskResultInfo().addAllFromOtherResult(result);
		}
	}

	public EtlDstType determineDstType(JdbcTableDestinationConfiguration dstConf) {
		ConnectorResource resource = dstConf.getResolvedResource();
		ConnectorType connectorType;

		if (resource == null) {
			throw new IllegalStateException("Destination resource has not been initialized for " + dstConf);
		}
		connectorType = resource.getEndpoint().getType();

		if (connectorType == ConnectorType.FILE) {
			return EtlDstType.json;
		}

		if (connectorType != ConnectorType.JDBC) {
			throw new ForbiddenOperationException(
					"Connector type '" + connectorType + "' does not use the legacy EtlDstType classification");
		}

		if (!this.getEtlItemConfiguration().usesLegacyDestinationResource(dstConf)) {
			return EtlDstType.db;
		}

		return this.determineLegacyDstType(dstConf);
	}

	private EtlDstType determineLegacyDstType(JdbcTableDestinationConfiguration dstConf) {
		EtlDstType dstType = dstConf.getDstType();

		if (dstType == null) {
			dstType = dstConf.getParentConf().requireJdbcPrimaryDataSource().getDstType();
		}

		if (dstType == null) {
			dstType = this.getEngine().getGlobalDstType();
		}

		return dstType;
	}

	private void beforeSync(List<T> records) {
		TableConfiguration primaryTable = this.getPrimaryDataSource().retrieveRelatedTableConf();

		if (primaryTable == null) {
			return;
		}

		for (EtlObject rec : records) {

			if (rec instanceof EtlDatabaseObject) {
				((EtlDatabaseObject) rec).loadObjectIdData(primaryTable);
			}
		}
	}

	@Override
	public String toString() {
		return this.getProcessorId() + " Limits [" + this.getSearchParams().getThreadRecordIntervalsManager() + "]";
	}

	public void logError(String msg, Exception e) {
		LOG.err(msg, e);
	}

	public void logError(String msg, Exception e, Object... arguments) {
		LOG.err(msg, e, arguments);
	}

	public void logError(String msg, Throwable throwable) {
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

	public void logTrace(String msg) {
		LOG.trace(msg);
	}

	public void logTrace(String msg, Object... arguments) {
		LOG.trace(msg, arguments);
	}

	public void logWarn(String msg) {
		LOG.warn(msg);
	}

	public void logWarn(String msg, Object... arguments) {
		LOG.warn(msg, arguments);
	}

	@Override
	public void logWarn(String msg, long interval, boolean suppressIfAnyRecentLog) {
		LOG.warn(msg, interval, suppressIfAnyRecentLog);
	}

	public boolean writeOperationHistory() {
		return this.getRelatedEtlOperationConfig().writeOperationHistory();
	}

	@SuppressWarnings("unchecked")
	@Override
	public boolean equals(Object obj) {

		TaskProcessor<T> e;

		if (obj == null || !(obj instanceof TaskProcessor)) {
			return false;
		}

		e = (TaskProcessor<T>) obj;

		return this.getProcessorId().equals(e.getProcessorId());
	}

	@Override
	public void tryToReplacePlaceholders(EtlDatabaseObject schemaInfoSrc) {
	}

	@Override
	public void requestStop() {
		throw new ForbiddenOperationException("Unimplemented method!");
	}

	@Override
	public boolean stopRequested() {
		throw new ForbiddenOperationException("Unimplemented method!");
	}

	@Override
	public void run() {
		throw new ForbiddenOperationException("Unimplemented method!");
	}

	public abstract TaskProcessor<T> initReloadRecordsWithDefaultParentsTaskProcessor(IntervalExtremeRecord limits);

}
