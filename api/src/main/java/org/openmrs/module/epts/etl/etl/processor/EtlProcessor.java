package org.openmrs.module.epts.etl.etl.processor;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;

import org.openmrs.module.epts.etl.conf.EtlChildItemConfiguration;
import org.openmrs.module.epts.etl.conf.EtlItemConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.JdbcTablePrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.PrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.conf.types.EtlActionType;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordWriter;
import org.openmrs.module.epts.etl.connector.capability.reader.ConnectorRecordReadersAggregator;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorRecordWritersAggregator;
import org.openmrs.module.epts.etl.engine.AbstractEtlSearchParams;
import org.openmrs.module.epts.etl.engine.Engine;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord;
import org.openmrs.module.epts.etl.etl.controller.EtlController;
import org.openmrs.module.epts.etl.etl.model.LoadingType;
import org.openmrs.module.epts.etl.etl.model.stage.EtlStageAreaObject;
import org.openmrs.module.epts.etl.etl.processor.transformer.TransformationType;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.EtlTransformationException;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.exceptions.MissingRequiredTransformationObject;
import org.openmrs.module.epts.etl.exceptions.NoDstForGivenSrcException;
import org.openmrs.module.epts.etl.exceptions.ParentNotYetMigratedException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.EtlInfo;
import org.openmrs.module.epts.etl.model.pojo.generic.DatabaseObjectDAO;
import org.openmrs.module.epts.etl.processor.TaskProcessor;
import org.openmrs.module.epts.etl.utilities.db.conn.ConnectionKeepAlive;
import org.openmrs.module.epts.etl.utilities.db.conn.ConnectionKeepAliveManager;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

public class EtlProcessor extends TaskProcessor<EtlDatabaseObject> {

	private ConnectionKeepAliveManager keepAliveManager = ConnectionKeepAliveManager.getInstance();

	public EtlProcessor(Engine<EtlDatabaseObject> monitor, IntervalExtremeRecord limits, boolean runningInConcurrency) {
		super(monitor, limits, runningInConcurrency);
	}

	@Override
	public void transformAndLoad(List<EtlDatabaseObject> etlObjects, ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers) throws DBException {

		try {
			performTransformation(getEtlItemConfiguration(), etlObjects, null, LoadingType.PRINCIPAL, readers, writers);

			load(etlObjects, readers, writers);
		} catch (Exception e) {
			logWarn("Error ocurred on thread {} On Records {} [{}]", getProcessorId(), getLimits());

			logError(e.getLocalizedMessage(), e);

			getTaskResultInfo().setFatalException(e);
		}
	}

	@Override
	public void transform(List<EtlDatabaseObject> etlObjects, ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers) throws DBException {

		performTransformation(getEtlItemConfiguration(), etlObjects, null, LoadingType.PRINCIPAL, readers, writers);
	}

	@Override
	public void load(List<EtlDatabaseObject> etlObjects, ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers) throws DBException {

		performLoading(getEtlItemConfiguration(), etlObjects, LoadingType.PRINCIPAL, readers, writers);

		EtlActionType action = getRelatedEtlOperationConfig().getAfterEtlActionType();

		if (action != null && !action.isUndefined()) {

			for (EtlDatabaseObject obj : etlObjects) {
				applyAfterEtlAction(obj, action, readers, writers);
			}
		}
	}

	public EtlLoadHelper performTransformationAndLoading(EtlItemConfiguration etlItemConf,
			List<EtlDatabaseObject> etlObjects, EtlDatabaseObject parentMigratedRec, LoadingType loadingType,
			ConnectorRecordReadersAggregator readers, ConnectorRecordWritersAggregator writers) throws DBException {

		this.performTransformation(etlItemConf, etlObjects, parentMigratedRec, loadingType, readers, writers);

		return performLoading(etlItemConf, etlObjects, loadingType, readers, writers);
	}

	/**
	 * Transforms and loads records for one explicitly selected destination. This is
	 * used by destinations created lazily (for example by an on-demand parent
	 * transformer), which are intentionally not part of the execution-wide writer
	 * registry.
	 */
	public EtlLoadHelper performTransformationAndLoading(EtlItemConfiguration etlItemConf,
			EtlDestinationConfiguration destination, List<EtlDatabaseObject> etlObjects,
			EtlDatabaseObject parentMigratedRec, LoadingType loadingType, ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers) throws DBException {

		this.performTransformation(etlItemConf, destination, etlObjects, parentMigratedRec, loadingType, readers,
				writers);

		return performLoading(etlItemConf, etlObjects, loadingType, readers, writers);
	}

	EtlLoadHelper performTransformationAndLoadingJdbc(EtlItemConfiguration etlItemConf,
			List<EtlDatabaseObject> etlObjects, EtlDatabaseObject parentMigratedRec, LoadingType loadingType,
			ConnectorRecordReader<EtlDatabaseObject> srcConn, ConnectorRecordWriter<EtlDatabaseObject> dstConn)
			throws DBException {

		throw new ForbiddenOperationException("Rever este metodo");

		/*
		 * ConnectorRecordWritersAggregator writers =
		 * JdbcConnectorRuntimeAdapters.writers(etlItemConf, dstConn);
		 * ConnectorRecordReadersAggregator readers =
		 * ConnectorRecordReadersAggregator.ofPrimary(JdbcConnectorRuntimeAdapters.
		 * reader(srcConn));
		 * 
		 * this.performTransformation(etlItemConf, etlObjects, parentMigratedRec,
		 * loadingType, readers, writers);
		 * 
		 * return performLoading(etlItemConf, etlObjects, loadingType, readers,
		 * writers);
		 */

	}

	private void performTransformation(EtlItemConfiguration etlItemConf, List<EtlDatabaseObject> etlObjects,
			EtlDatabaseObject parentMigratedRec, LoadingType loadingType, ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers) throws DBException {
		performTransformation(etlItemConf, null, etlObjects, parentMigratedRec, loadingType, readers, writers);
	}

	private void performTransformation(EtlItemConfiguration etlItemConf,
			EtlDestinationConfiguration selectedDestination, List<EtlDatabaseObject> etlObjects,
			EtlDatabaseObject parentMigratedRec, LoadingType loadingType, ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers) throws DBException {

		PrimaryDataSourceConfiguration primarySource = etlItemConf.getPrimaryDataSource();
		ConnectorRecordReader<?> primaryReader = loadingType == LoadingType.CHILD ? readers.get(primarySource)
				: readers.getPrimary();
		Connection srcConn = primaryReader.unwrap(Connection.class);

		this.debug("Starting transformation of {} {}", etlObjects.size(), primarySource.getAlias());

		List<ConnectionKeepAlive> keepAlives = registerDestinationKeepAlives(writers);

		try {

			if (etlItemConf.canQuickTransform(this)) {
				logWarn("Performing quick tranformation of {} {}", etlObjects.size(), primarySource.getAlias());

				for (EtlDatabaseObject srcRecord : etlObjects) {
					this.quickTransformRecord(srcRecord);
				}

				logWarn("Quick tranformation done on {} {}", etlObjects.size(), primarySource.getAlias());

			} else {

				for (EtlDatabaseObject srcRecord : etlObjects) {
					/*
					 * if (srcRecord.isTrackable() &&
					 * getRelatedEtlOperationConfig().hasActionAfterEtl() &&
					 * getRelatedEtlOperationConfig().getAfterEtlActionType().includeTracking()) {
					 * srcRecord.changeStatusToProcessing(srcConn); }
					 */

					TableConfiguration primaryTable = primarySource.retrieveRelatedTableConf();

					if (primaryTable != null && (!(primarySource instanceof JdbcTablePrimaryDataSourceConfiguration)
							|| !((JdbcTablePrimaryDataSourceConfiguration) primarySource).doNotUseAsDatasource())) {
						srcRecord.loadObjectIdData(primaryTable);
					}

					List<EtlDatabaseObject> avaliableSrcDs = parentMigratedRec != null
							? new ArrayList<>(parentMigratedRec.collectAllAvaliableSrcObjects())
							: new ArrayList<>();

					for (EtlDestinationConfiguration dstConf : etlItemConf.getDestinations()) {

						if (selectedDestination != null && dstConf != selectedDestination) {
							continue;
						}

						if (dstConf.isDisabled()) {
							logTrace("Skiping transformation of dstConf {} as it is disabled", dstConf);

							continue;
						}

						ConnectorRecordWriter<?> writer = writers.get(dstConf);
						List<EtlDatabaseObject> expansion = null;

						JdbcTablePrimaryDataSourceConfiguration srcConf = primarySource instanceof JdbcTablePrimaryDataSourceConfiguration
								? (JdbcTablePrimaryDataSourceConfiguration) primarySource
								: null;

						if (srcConf != null && srcConf.hasExpansionDs()) {
							logTrace("Starting expation of record {} within the dstConf {}", srcRecord, dstConf);

							expansion = srcConf.getExpansionDataSource().expand(this, srcRecord, avaliableSrcDs, null,
									srcConn);
						} else {
							expansion = utilities.parseToList(srcRecord);
						}

						if (utilities.listHasElement(expansion)) {

							for (EtlDatabaseObject expanded : expansion) {

								if (srcConf != null && srcConf.hasExpansionDs()) {
									logTrace(
											"Starting the transformation of record {} with expanstion {} within the dstConf {}",
											srcRecord, expanded, dstConf);
								} else {
									logTrace("Starting the transformation of record {} within the dstConf {}",
											srcRecord, dstConf);
								}

								this.transformRecord(srcRecord, expanded, parentMigratedRec, dstConf, primaryReader,
										writer);

								if (srcConf != null && srcConf.hasExpansionDs()) {
									logTrace(
											"Finished transformation of record {} with expanstion {} within the dstConf {}. Current transformed objects within the srcObject {}",
											srcRecord, expanded, dstConf, srcRecord);
								} else {
									logTrace(
											"Finished transformation of record {} within the dstConf {}. Current transformed objects within the srcObject {}",
											srcRecord, dstConf, srcRecord);
								}
							}
						} else {

							if (!getRelatedEtlConf().doNotWarnOnNoDstObjectFound()) {
								logWarn("Expansion of record result on empty list:" + srcRecord);
							} else {
								logDebug("Expansion of record result on empty list:" + srcRecord);
							}
						}
					}
				}
			}
		} finally {
			closeKeepAlives(keepAlives);
		}

		this.debug("Finished transformation of {} {}", etlObjects.size(), primarySource.getAlias());
	}

	private List<ConnectionKeepAlive> registerDestinationKeepAlives(ConnectorRecordWritersAggregator writers) {
		List<ConnectionKeepAlive> keepAlives = new ArrayList<>();

		for (Connection connection : writers.unwrapAll(Connection.class)) {
			keepAlives.add(keepAliveManager.register(connection, new ReentrantLock(), this));
		}
		return keepAlives;
	}

	private void closeKeepAlives(List<ConnectionKeepAlive> keepAlives) {

		for (ConnectionKeepAlive keepAlive : keepAlives) {
			keepAlive.close();
		}
	}

	private Connection destinationConnection(ConnectorRecordWritersAggregator writers,
			EtlDestinationConfiguration destination) {

		try {
			return writers.get(destination).unwrap(Connection.class);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	private Connection firstJdbcDestinationConnection(ConnectorRecordWritersAggregator writers) {
		List<Connection> connections = writers.unwrapAll(Connection.class);
		return connections.isEmpty() ? null : connections.get(0);
	}

	private EtlLoadHelper performLoading(EtlItemConfiguration etlItemConf, List<EtlDatabaseObject> etlObjects,
			LoadingType loadingType, ConnectorRecordReadersAggregator readers, ConnectorRecordWritersAggregator writers)
			throws DBException, ParentNotYetMigratedException {
		EtlLoadHelper loadHelper = null;

		try {
			loadHelper = new EtlLoadHelper(this, etlItemConf, etlObjects, loadingType, etlItemConf.ignoreNoDstIssue());
		} catch (NoDstForGivenSrcException e) {
			tryToLogOrThrowNoDstForGivenSrcException(etlObjects, e, readers, firstJdbcDestinationConnection(writers));
		}

		if (loadHelper != null && loadHelper.hasDstConf()) {
			loadHelper.load(readers, writers);
			tryToPerfomeEtlOnChild(etlItemConf, loadHelper, readers, writers);
			logInfo("ETL OPERATION [" + etlItemConf.getConfigCode() + "] DONE ON " + etlObjects.size() + "' RECORDS");
		} else {
			String msg = "NO DST OBJECT WAS FOUND FOR ETL[" + etlItemConf.getConfigCode() + "] ON '" + etlObjects.size()
					+ "' RECORDS";

			if (!getRelatedEtlConf().doNotWarnOnNoDstObjectFound()) {
				logWarn(msg);
			} else {
				logDebug(msg);
			}

			// Children must only run for parents which produced a destination record. The src
			// records are passed down only when the item has no enabled destination at all.
			if (hasEnabledDestination(etlItemConf)) {
				logDebug("Skipping child items of {} as no parent dst record was produced",
						etlItemConf.getConfigCode());
			} else {
				tryToPerfomeEtlOnChild(etlItemConf, etlObjects, readers, writers);
			}
		}
		return loadHelper;
	}

	private boolean hasEnabledDestination(EtlItemConfiguration etlItemConf) {

		if (etlItemConf.getDestinations() == null) {
			return false;
		}

		for (EtlDestinationConfiguration destination : etlItemConf.getDestinations()) {

			if (!destination.isDisabled()) {
				return true;
			}
		}

		return false;
	}

	private void quickTransformRecord(EtlDatabaseObject srcRecord) throws DBException {

		EtlDatabaseObject dstObject = this.getEtlItemConfiguration().getDestinations().get(0).createRecordInstance();

		dstObject.markAsNotCollactable();

		dstObject.copyFrom(srcRecord);

		dstObject.setEtlInfo(EtlInfo.fastCreateForRecordAlradyLoadedWithDstData(this, srcRecord, dstObject));

		srcRecord.addDestinationRecord(dstObject);
	}

	private void transformRecord(EtlDatabaseObject srcRecord, EtlDatabaseObject srcRecordExpansion,
			EtlDatabaseObject parentMigratedRec, EtlDestinationConfiguration dstConf, ConnectorRecordReader<?> reader,
			ConnectorRecordWriter<?> writer) throws DBException {

		try {
			logDebug("Initializing the transformation process of record {} ", srcRecord);

			EtlDatabaseObject transitionalTransformedObject = dstConf.createRecordInstance();

			transitionalTransformedObject.markAsNotCollactable();

			transitionalTransformedObject
					.setEtlInfo(EtlInfo.initEtlRecord(this, srcRecord, transitionalTransformedObject));

			Set<EtlDatabaseObject> avaliableSrcObjects = dstConf.getTransformerInstance().collectSourceObjects(this,
					srcRecord, srcRecordExpansion, transitionalTransformedObject, parentMigratedRec, dstConf,
					TransformationType.PRINCIPAL, reader, writer);

			if (transitionalTransformedObject.getEtlDefaultEtlException() != null) {
				throw (EtlExceptionImpl) transitionalTransformedObject.getEtlDefaultEtlException();
			}

			EtlDatabaseObject dstObject = null;

			if (utilities.setHasElement(avaliableSrcObjects) || dstConf.isDoNotUseSrcConfAsDataSource()) {

				if (dstConf.shouldBeProcessed(srcRecord, avaliableSrcObjects, reader, writer)) {

					dstObject = dstConf.getTransformerInstance().transform(this, srcRecord, avaliableSrcObjects,
							dstConf, parentMigratedRec, TransformationType.PRINCIPAL, reader, writer);

					if (dstObject != null) {
						srcRecord.addDestinationRecord(dstObject);

						logTrace("dstRecord " + srcRecord + " transforming to " + dstObject);
					} else {
						throw new EtlTransformationException("The srcObject could not be transformed", dstObject,
								getGeneralBehaviourOnEtlException());
					}
				}
			}

			logDebug("Transformation process of record {} is finalized! Transformed record -> {}", srcRecord,
					dstObject);

		} catch (MissingRequiredTransformationObject e) {
			tryToLogOrThrowException(srcRecord, dstConf, e);
		} catch (EtlTransformationException e) {
			tryToLogOrThrowException(srcRecord, dstConf, e);
		}
	}

	private void tryToLogOrThrowNoDstForGivenSrcException(List<EtlDatabaseObject> records, NoDstForGivenSrcException e,
			ConnectorRecordReadersAggregator readers, Connection dstConn) throws DBException {

		ActionOnEtlIssue defaultBehavior = this.getRelatedEtlConf().getDefaultExceptionBehavior();
		ActionOnEtlIssue exceptionBehavior = e.getAction();

		if (defaultBehavior.abort()) {
			throw e;
		}

		if (defaultBehavior.useExceptionBehavior()) {

			if (exceptionBehavior == null) {
				throw e;
			}

			if (exceptionBehavior.logging()) {
				Connection srcConn = readers.getEtlSrcConn();

				for (EtlDatabaseObject record : records) {
					EtlStageAreaObject r = record.generateSrcStageRecord(srcConn, dstConn);
					r.setFieldValue("last_sync_try_err", utilities.garantirXCaracteres(e.getLocalizedMessage(), 499));
					r.save(r.getStageTableConfiguration(), srcConn);
				}
			} else {
				throw e;
			}
		}

	}

	private void tryToLogOrThrowException(EtlDatabaseObject record, EtlDestinationConfiguration mappingInfo,
			EtlTransformationException e) {
		ActionOnEtlIssue defaultBehavior = mappingInfo.getRelatedEtlConf().getDefaultExceptionBehavior();
		ActionOnEtlIssue exceptionBehavior = e.getAction();

		if (defaultBehavior.abort()) {
			logError("Error Happen while processing record {} \n\t -> {}", e, record, e.getLocalizedMessage());

			throw e;
		}

		if (defaultBehavior.logging()) {
			logWarn("Errror Happen while processing record {} \n\t -> {}", e, record, e.getLocalizedMessage());

			createDefaultFailedDstObject(record, mappingInfo, e);
		} else if (defaultBehavior.useExceptionBehavior()) {

			if (exceptionBehavior == null) {
				throw e;
			}

			if (exceptionBehavior.logging()) {
				logWarn("Error Happen while processing record {} \n\t -> {}", e, record, e.getLocalizedMessage());

				createDefaultFailedDstObject(record, mappingInfo, e);
			} else {
				throw e;
			}
		}
	}

	/**
	 * @param record
	 * @param mappingInfo
	 * @param e
	 */
	private void createDefaultFailedDstObject(EtlDatabaseObject record, EtlDestinationConfiguration mappingInfo,
			EtlTransformationException e) {

		if (!getRelatedEtlConf().doNotWarnOnNoDstObjectFound()) {
			logWarn("Issues found when transforming record " + record + ". The issue will be logged: "
					+ e.getLocalizedMessage());
		}

		EtlDatabaseObject dstObject = mappingInfo.createRecordInstance();

		dstObject.setEtlInfo(EtlInfo.initEtlRecord(this, record, dstObject));

		dstObject.getEtlInfo().setExceptionOnEtl(e);

		record.addDestinationRecord(dstObject);
	}

	private void tryToPerfomeEtlOnChild(EtlItemConfiguration itemConf, EtlLoadHelper loadHelper,
			ConnectorRecordReadersAggregator readers, ConnectorRecordWritersAggregator writers) throws DBException {

		tryToPerfomeEtlOnChild(itemConf,
				childItemConf -> loadHelper.getAllSuccedTransformedObjects(childItemConf.getRelatedParentDstConf()),
				readers, writers);
	}

	private void tryToPerfomeEtlOnChild(EtlItemConfiguration itemConf,
			Function<EtlChildItemConfiguration, List<EtlDatabaseObject>> objectsProvider,
			ConnectorRecordReadersAggregator readers, ConnectorRecordWritersAggregator writers) throws DBException {

		if (!itemConf.hasChildItemConf()) {
			return;
		}

		logDebug("Starting the load of child within the conf: " + itemConf.getConfigCode());

		for (EtlChildItemConfiguration childItemConf : itemConf.getChildItemConf()) {
			childItemConf.fullLoad(this.getRelatedEtlOperationConfig());

			List<EtlDatabaseObject> records = objectsProvider.apply(childItemConf);

			if (records == null || records.isEmpty()) {
				continue;
			}

			for (EtlDatabaseObject rec : records) {
				performeEtlOnChildItem(childItemConf, rec, readers, writers);
			}
		}
	}

	private void tryToPerfomeEtlOnChild(EtlItemConfiguration etlItemConf, List<EtlDatabaseObject> etlObjects,
			ConnectorRecordReadersAggregator readers, ConnectorRecordWritersAggregator writers) throws DBException {

		tryToPerfomeEtlOnChild(etlItemConf, childItemConf -> etlObjects, readers, writers);
	}

	private void performeEtlOnChildItem(EtlChildItemConfiguration itemConf, EtlDatabaseObject transformedParent,
			ConnectorRecordReadersAggregator readers, ConnectorRecordWritersAggregator writers) throws DBException {

		ConnectorRecordReader<?> childPrimaryReader = readers.get(itemConf.getPrimaryDataSource());

		EtlDestinationConfiguration parentDestination = transformedParent
				.getRelatedConfiguration() instanceof EtlDestinationConfiguration
						? (EtlDestinationConfiguration) transformedParent.getRelatedConfiguration()
						: null;

		Connection parentDstConn = parentDestination != null && parentDestination.isJdbcDestination()
				? destinationConnection(writers, parentDestination)
				: null;
		ConnectorRecordWriter<?> childWriter = firstDestinationWriter(itemConf, writers);

		try {
			EtlDatabaseObject srcObject = transformedParent.isSrcObject() ? transformedParent
					: transformedParent.getEtlInfo().getRelatedSrcObject();

			transformedParent.loadObjectIdData();

			if (getRelatedEtlConf().verifyRecordAfterCreate()) {
				logWarn("Verifying the existence of parent record {} on destination db", transformedParent);

				transformedParent.validateIfRecordExistsOnDB(parentDstConn);

				logDebug("The existence of parent record {} on db was confirmed", transformedParent);
			}

			if (itemConf.shouldBeProcessed(srcObject, null, childPrimaryReader, childWriter)) {

				List<EtlDatabaseObject> avaliableSrcObjects = transformedParent.isSrcObject() ? null
						: new ArrayList<>(transformedParent.getEtlInfo().getAvaliableSrcObjects());

				List<EtlDatabaseObject> etlObjects = itemConf.getPrimaryDataSource().searchRecords(this.getEngine(),
						srcObject, avaliableSrcObjects, childPrimaryReader);

				if (!etlObjects.isEmpty()) {

					for (EtlDatabaseObject obj : etlObjects) {
						srcObject.addChildObject(obj);
					}

					try {
						performTransformationAndLoading(itemConf, etlObjects,
								transformedParent.isDstObject() ? transformedParent : null, LoadingType.CHILD, readers,
								writers);
					} catch (Exception e) {
						logWarn("Error happened while perfoming etl within child {} with dstConf {}", itemConf,
								itemConf.getDestinations());

						throw e;
					}
				}
			}
		} catch (Exception e) {
			logWarn("Error happened while perfoming etl within child {} with dstConf {}", itemConf,
					itemConf.getDestinations());

			throw e;
		}
	}

	private ConnectorRecordWriter<?> firstDestinationWriter(EtlItemConfiguration itemConf,
			ConnectorRecordWritersAggregator writers) {

		if (itemConf.getDestinations() == null) {
			return null;
		}

		for (EtlDestinationConfiguration destination : itemConf.getDestinations()) {

			if (!destination.isDisabled()) {

				try {
					return writers.get(destination);
				} catch (IllegalArgumentException e) {
					// Try the next enabled destination.
				}
			}
		}
		return null;
	}

	@Override
	public AbstractEtlSearchParams<EtlDatabaseObject> getSearchParams() {
		return super.getSearchParams();
	}

	public DBConnectionInfo getDstConnInfo() {
		return this.getRelatedOperationController().getDstConnInfo();
	}

	@Override
	public DBConnectionInfo getSrcConnInfo() {
		return this.getRelatedOperationController().getSrcConnInfo();
	}

	@Override
	public EtlController getRelatedOperationController() {
		return (EtlController) super.getRelatedOperationController();
	}

	private void applyAfterEtlAction(EtlDatabaseObject obj, EtlActionType action,
			ConnectorRecordReadersAggregator readers, ConnectorRecordWritersAggregator writers) throws DBException {

		Connection srcConn = readers.getEtlSrcConn();
		Connection dstConn = firstJdbcDestinationConnection(writers);

		if (action.isDelete()) {
			DatabaseObjectDAO.remove(obj, srcConn);
			return;
		}

		EtlStageAreaObject stageRecord = obj.generateProcessedRecord(srcConn, dstConn);

		if (action.moveToStageArea()) {
			moveToStageArea(obj, stageRecord, srcConn);
			return;
		}

		if (action.moveToStageAreaOnSuccess()) {

			if (stageRecord.isLoadedSuccessifuly()) {
				moveToStageArea(obj, stageRecord, srcConn);
			} else {
				trackFailedProcessingIfConfigured(obj, stageRecord, srcConn);
			}
			return;
		}

		if (action.moveToStageAreaOnNoError()) {

			if (stageRecord.hasNoError()) {
				moveToStageArea(obj, stageRecord, srcConn);
			} else {
				trackFailedProcessingIfConfigured(obj, stageRecord, srcConn);
			}
		}
	}

	private void moveToStageArea(EtlDatabaseObject sourceRecord, EtlStageAreaObject stageRecord, Connection srcConn)
			throws DBException {

		stageRecord.save(stageRecord.getRelatedConfiguration(), srcConn);

		DatabaseObjectDAO.remove(sourceRecord, srcConn);
	}

	private void trackFailedProcessingIfConfigured(EtlDatabaseObject sourceRecord, EtlStageAreaObject stageRecord,
			Connection srcConn) throws DBException {

		JdbcTablePrimaryDataSourceConfiguration srcConf = (JdbcTablePrimaryDataSourceConfiguration) sourceRecord
				.getRelatedConfiguration();

		if (srcConf.trackProcessingState()) {
			sourceRecord.trackProcessingState(stageRecord, srcConn);
		}
	}

	@Override
	public TaskProcessor<EtlDatabaseObject> initReloadRecordsWithDefaultParentsTaskProcessor(
			IntervalExtremeRecord limits) {
		ReloadRecordsWithDefaultParentProcessor p = new ReloadRecordsWithDefaultParentProcessor(this.getEngine(),
				limits, false);

		p.setRelatedEtlProcessor(this);

		return p;
	}
}
