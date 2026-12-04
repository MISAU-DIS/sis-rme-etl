package org.openmrs.module.epts.etl.engine;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

import org.openmrs.module.epts.etl.conf.AbstractTableConfiguration;
import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.EtlItemConfiguration;
import org.openmrs.module.epts.etl.conf.EtlOperationConfig;
import org.openmrs.module.epts.etl.conf.datasource.PreparedQueryInfo;
import org.openmrs.module.epts.etl.conf.datasource.PrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.JdbcTablePrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.TableDataSourceConfig;
import org.openmrs.module.epts.etl.conf.interfaces.EtlAdditionalDataSource;
import org.openmrs.module.epts.etl.conf.interfaces.SqlFunctionType;
import org.openmrs.module.epts.etl.conf.types.DbmsType;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordWriter;
import org.openmrs.module.epts.etl.controller.OperationController;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.ThreadCurrentIntervals;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.ThreadRecordIntervalsManager;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.EtlTransformationException;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.AbstractSearchParams;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.SearchClauses;
import org.openmrs.module.epts.etl.model.SearchParamsDAO;
import org.openmrs.module.epts.etl.model.TableOperationProgressInfo;
import org.openmrs.module.epts.etl.model.base.BaseDAO;
import org.openmrs.module.epts.etl.model.base.VOLoaderHelper;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.db.SQLUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

public abstract class AbstractEtlSearchParams<T extends EtlDatabaseObject> extends AbstractSearchParams<T> {

	public static CommonUtilities utilities = CommonUtilities.getInstance();

	private Date syncStartDate;

	private ThreadRecordIntervalsManager<T> threadRecordIntervalsManager;

	private SearchSourceType searchSourceType;

	protected int savedCount;

	/**
	 * An extra SQL condition applied only to the count of records (see ExtraDataSourcesCountMode.SQL).
	 */
	private String countingExtraCondition;

	public String getCountingExtraCondition() {
		return countingExtraCondition;
	}

	/**
	 * Defines an extra SQL condition applied only when counting the records. The saved count is cleared
	 * when the condition changes.
	 */
	public void setCountingExtraCondition(String countingExtraCondition) {
		if (!java.util.Objects.equals(this.countingExtraCondition, countingExtraCondition)) {
			this.clearSavedCount();
		}

		this.countingExtraCondition = countingExtraCondition;
	}

	private PrimaryDataSourceConfiguration primaryDataSource;

	private MigrationFinalCheckStatus finalCheckStatus;

	public AbstractEtlSearchParams(PrimaryDataSourceConfiguration primaryDataSource,
			ThreadRecordIntervalsManager<T> limits) {
		this.threadRecordIntervalsManager = limits;
		this.searchSourceType = SearchSourceType.SOURCE;
		this.primaryDataSource = primaryDataSource;

		if (primaryDataSource instanceof JdbcTablePrimaryDataSourceConfiguration) {
			this.setQueryOrderingInfo(
					((JdbcTablePrimaryDataSourceConfiguration) primaryDataSource).getQueryOrderingInfo());
		}

		this.finalCheckStatus = MigrationFinalCheckStatus.NOT_INITIALIZED;
	}

	public void setSearchSourceType(SearchSourceType searchSourceType) {
		this.searchSourceType = searchSourceType;
	}

	public SearchSourceType getSearchSourceType() {
		return searchSourceType;
	}

	public Date getSyncStartDate() {
		return syncStartDate;
	}

	public void setSyncStartDate(Date syncStartDate) {
		this.syncStartDate = syncStartDate;
	}

	public EtlItemConfiguration getConfig() {
		return getPrimaryDataSource().getParentItemConfiguration();
	}

	public ThreadRecordIntervalsManager<T> getThreadRecordIntervalsManager() {
		return threadRecordIntervalsManager;
	}

	public void setThreadRecordIntervalsManager(ThreadRecordIntervalsManager<T> limits) {
		this.threadRecordIntervalsManager = limits;
	}

	protected boolean hasLimits() {
		return this.threadRecordIntervalsManager != null;
	}

	public void removeLimits() {
		this.threadRecordIntervalsManager = null;
	}

	public MigrationFinalCheckStatus getFinalCheckStatus() {
		return finalCheckStatus;
	}

	public void setFinalCheckStatus(MigrationFinalCheckStatus finalCheckStatus) {
		this.finalCheckStatus = finalCheckStatus;
	}

	@SuppressWarnings({ "unchecked" })
	private void tryToAddExtraCondition(String extraCondition, SearchClauses<T> searchClauses, T parentObject,
			List<T> dataSourceObjects, DbmsType dbmsType, ConnectorRecordReader<?> reader,
			ConnectorRecordWriter<?> writer) throws EtlTransformationException, DBException {

		if (dataSourceObjects != null) {
			this.getRelatedEtlConf().trace("Search for parentObject..." + dataSourceObjects);
		}

		if (extraCondition != null) {
			List<EtlDatabaseObject> ds = (List<EtlDatabaseObject>) collectDataSourceObjects(parentObject,
					dataSourceObjects);

			PreparedQueryInfo pq = null;

			try {
				pq = SQLUtilities.prepareQueryReplacingDataSourceElementsWithParams(extraCondition,
						utilities.parseToList(this.getPrimaryDataSource().getAlias()), ds, getRelatedEtlConf(), reader,
						writer);
			} catch (Exception e) {
				throw e;
			}

			Object[] params = pq.extractParametersValueToArray();

			searchClauses.addToClauses(pq.getPreparedQuery());

			if (utilities.arrayHasElement(params)) {
				searchClauses.addToParameters(params);
			}
		}
	}

	/**
	 * @param searchClauses
	 * @throws DBException
	 * @throws EtlTransformationException
	 */
	public void tryToAddExtraConditionForExport(SearchClauses<T> searchClauses, T parentObject,
			List<T> dataSourceObjects, DbmsType dbmsType, ConnectorRecordReader<?> reader,
			ConnectorRecordWriter<?> writer) throws EtlTransformationException, DBException {

		tryToAddExtraCondition(this.getJdbcPrimaryDataSource().getExtraConditionForExtract(), searchClauses,
				parentObject, dataSourceObjects, dbmsType, reader, writer);
	}

	public void tryToAddExtraJoinExtraConditions(SearchClauses<T> searchClauses, T parentObject,
			List<T> dataSourceObjects, DbmsType dbmsType, ConnectorRecordReader<?> reader,
			ConnectorRecordWriter<?> writer) throws EtlTransformationException, DBException {

		JdbcTablePrimaryDataSourceConfiguration jdbcSource = getJdbcPrimaryDataSource();

		if (!jdbcSource.isJoinable()) {
			return;
		}

		if (parentObject == null) {
			throw new EtlExceptionImpl("The joinable primary data source requires the parent object!");
		}

		String extraCondition = jdbcSource.generateConditionsFields(parentObject, jdbcSource.getJoinFields(),
				jdbcSource.getJoinExtraCondition());

		tryToAddExtraCondition(extraCondition, searchClauses, parentObject, dataSourceObjects, dbmsType, reader,
				writer);
	}

	public EtlConfiguration getRelatedEtlConf() {
		return getPrimaryDataSource().getRelatedEtlConf();
	}

	/**
	 * @param searchClauses
	 * @param tableInfo
	 */
	public void tryToAddLimits(IntervalExtremeRecord intervalExtremeRecord,
			SearchClauses<EtlDatabaseObject> searchClauses) {

		if (intervalExtremeRecord != null) {

			if (!getPrimaryDataSource().getPrimaryKey().isCompositeKey()) {
				searchClauses.addToClauses(getPrimaryDataSource().getAlias() + "."
						+ getPrimaryDataSource().getPrimaryKey().retrieveSimpleKeyColumnName() + " between ? and ?");
				searchClauses.addToParameters(intervalExtremeRecord.getMinRecordId());
				searchClauses.addToParameters(intervalExtremeRecord.getMaxRecordId());
			} else {
				throw new ForbiddenOperationException("Not supported composite or not numeric key for limit query!");
			}
		}
	}

	@SuppressWarnings("unchecked")
	public Class<T> getRecordClass() {
		return (Class<T>) getPrimaryDataSource()
				.generateEtlRecordClass(getPrimaryDataSource().requireEtlSide());
	}

	public PrimaryDataSourceConfiguration getPrimaryDataSource() {
		return primaryDataSource;
	}

	public JdbcTablePrimaryDataSourceConfiguration getJdbcPrimaryDataSource() {
		return getPrimaryDataSource().requireJdbc();
	}

	@Deprecated
	/**
	 * @return
	 */
	public List<TableDataSourceConfig> getExtraTableDataSource() {
		List<TableDataSourceConfig> extra = new ArrayList<>();

		for (EtlAdditionalDataSource a : getPrimaryDataSource().getParentSource().getAvailableAdditionalDataSources()) {

			if (a instanceof TableDataSourceConfig) {
				extra.add((TableDataSourceConfig) a);
			}
		}

		return extra;
	}

	/**
	 * @return
	 */
	public AbstractTableConfiguration getDstLastTableConfiguration() {
		return utilities.getLastRecordOnArray(getJdbcPrimaryDataSource().getParentConf().getJdbcDestinations());
	}

	public int countAllRecords(OperationController<T> controller, Connection conn) throws DBException {
		TableOperationProgressInfo progressInfo = null;

		try {
			progressInfo = controller.getProgressInfo().retrieveProgressInfo(getConfig());
		} catch (NullPointerException e) {
			throw new EtlExceptionImpl("Error on thread " + controller.getControllerId()
					+ ": Progress meter not found for Etl Confinguration [" + getConfig().getConfigCode() + "].");
		}

		long minRecordId = progressInfo.getProgressMeter().getMinRecordId();
		long maxRecordId = progressInfo.getProgressMeter().getMaxRecordId();

		return countAllRecords(minRecordId, maxRecordId, conn);
	}

	public EtlOperationConfig getRelatedEtlOperationConfig() {
		return getRelatedEtlConf().getOperations().get(0);
	}

	/**
	 * Forgets the count cached by {@link #countAllRecords(long, long, Connection)}
	 */
	public void clearSavedCount() {
		this.savedCount = 0;
	}

	public int countAllRecords(long minRecordId, long maxRecordId, Connection conn) throws DBException {
		if (this.savedCount > 0)
			return this.savedCount;

		int qtyProcessors = utilities.getAvailableProcessors();

		if (this.getRelatedEtlOperationConfig().isDisableMultithreadingSearch()) {
			qtyProcessors = 1;

			this.getRelatedEtlOperationConfig().getRelatedEtlConf()
					.warn("Performe count all records using single thread");
		} else {
			this.getRelatedEtlOperationConfig().getRelatedEtlConf()
					.warn("Performe count all records using multi-thread({})", qtyProcessors);
		}

		ThreadCurrentIntervals currIntervas = new ThreadCurrentIntervals(minRecordId, maxRecordId, qtyProcessors);

		List<CompletableFuture<Integer>> tasks = new ArrayList<>(qtyProcessors);

		for (IntervalExtremeRecord limits : currIntervas.getInternalIntervals()) {
			tasks.add(CompletableFuture.supplyAsync(() -> {

				try {
					AbstractEtlSearchParams<T> countParams = this.cloneMe();

					if (utilities.stringHasValue(this.countingExtraCondition)) {
						countParams.setExtraCondition(utilities.concatCondition(countParams.getExtraCondition(),
								this.countingExtraCondition, "AND"));
					}

					return SearchParamsDAO.countAll(countParams, limits, conn);
				} catch (DBException e) {
					throw new EtlExceptionImpl(e);
				}
			}));
		}

		// External variable to store the final sum
		AtomicLong finalSum = new AtomicLong(0);

		// Combine all tasks
		CompletableFuture<Void> allOf = CompletableFuture.allOf(tasks.toArray(new CompletableFuture[0]));

		// Handle results when all tasks are complete and update the external variable
		allOf.thenRun(() -> {
			long sum = tasks.stream().map(CompletableFuture::join).collect(Collectors.summingLong(Integer::intValue));
			finalSum.set(sum);
		});

		// Block and wait for all tasks to complete (optional)
		try {
			allOf.get();
		} catch (InterruptedException | ExecutionException e) {
			throw new RuntimeException(e);
		}

		this.savedCount = (int) finalSum.get();

		return this.savedCount;
	}

	public List<T> search(IntervalExtremeRecord intervalExtremeRecord, T parentObject, List<T> auxDataSourceObjects,
			Connection srcConn, Connection dstCOnn) throws DBException {
		SearchClauses<T> searchClauses = this.generateSearchClauses(intervalExtremeRecord, parentObject,
				auxDataSourceObjects, srcConn, dstCOnn);

		String sql = searchClauses.generateSQL(srcConn);

		if (getJdbcPrimaryDataSource().limitToOneResult()) {
			sql = sql + "\n limit 1";
		}

		if (getRelatedEtlConf() != null) {
			getRelatedEtlConf().trace("Using query for intervals " + intervalExtremeRecord + " > \n------------ \n "
					+ this.generateFulfilledQuery(intervalExtremeRecord, parentObject, auxDataSourceObjects, srcConn,
							dstCOnn)
					+ "\n----------------");
		}

		Object[] params = searchClauses.getParameters();

		try {
			return BaseDAO.search(this.getLoaderHealper(), this.getRecordClass(), sql, params, srcConn);
		} catch (DBException e) {
			throw e;
		}
	}

	public long retrieveExtremeRecord(SqlFunctionType sqlFunction, Connection conn) throws DBException {
		return SearchParamsDAO.retrieveExtremRecord(this, sqlFunction, null, conn);
	}

	public List<T> searchNextRecordsInMultiThreads(IntervalExtremeRecord interval, T parentObject,
			List<T> auxDataSourceObjects, Connection srcConn, Connection dstConn) throws DBException {

		if (interval == null) {
			throw new ForbiddenOperationException(
					"For multithreading search you must specify the IntervalExtremeRecord");
		}

		ThreadCurrentIntervals currIntervals = new ThreadCurrentIntervals(interval.getMinRecordId(),
				interval.getMaxRecordId(), utilities.getAvailableProcessors());

		List<CompletableFuture<List<T>>> tasks = new ArrayList<>(currIntervals.getInternalIntervals().size());

		for (IntervalExtremeRecord limits : currIntervals.getInternalIntervals()) {

			tasks.add(CompletableFuture.supplyAsync(() -> {

				try {
					return this.search(limits, parentObject, auxDataSourceObjects, srcConn, dstConn);
				} catch (DBException e) {
					throw new EtlExceptionImpl(e);
				}
			}));
		}

		CompletableFuture<Void> allOf = CompletableFuture.allOf(tasks.toArray(new CompletableFuture[0]));

		CompletableFuture<List<T>> allSearchedRecords = allOf.thenApply(
				v -> tasks.stream().map(CompletableFuture::join).flatMap(List::stream).collect(Collectors.toList()));

		try {
			return allSearchedRecords.get();
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new EtlExceptionImpl("Interrupted while searching for records", e);
		} catch (ExecutionException e) {
			throw new EtlExceptionImpl("Error Happened when searching for records", e);
		}
	}

	/**
	 * Clone this search params to another object. Note that the
	 * {@link #threadRecordIntervalsManager} are not cloned
	 * 
	 * @return the cloned search params
	 */
	public abstract AbstractEtlSearchParams<T> cloneMe();

	protected abstract VOLoaderHelper getLoaderHealper();

	public abstract int countNotProcessedRecords(OperationController<T> controller, Connection conn) throws DBException;

	public abstract String generateDestinationExclusionClause(Connection srcConn, Connection dstConn)
			throws DBException;

}
