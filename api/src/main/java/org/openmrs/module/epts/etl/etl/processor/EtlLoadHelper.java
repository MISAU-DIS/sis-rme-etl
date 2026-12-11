package org.openmrs.module.epts.etl.etl.processor;

import java.io.File;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.EtlItemConfiguration;
import org.openmrs.module.epts.etl.conf.EtlOperationConfig;
import org.openmrs.module.epts.etl.conf.JdbcTableDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.types.EtlActionType;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordWriter;
import org.openmrs.module.epts.etl.connector.capability.reader.ConnectorRecordReadersAggregator;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorRecordWriterFactory;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorRecordWritersAggregator;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorWriteMode;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorWriteRequest;
import org.openmrs.module.epts.etl.engine.Engine;
import org.openmrs.module.epts.etl.etl.controller.EtlController;
import org.openmrs.module.epts.etl.etl.model.EtlStatus;
import org.openmrs.module.epts.etl.etl.model.LoadingType;
import org.openmrs.module.epts.etl.etl.model.EtlDatabaseObjectSearchParams;
import org.openmrs.module.epts.etl.etl.processor.transformer.TransformationType;
import org.openmrs.module.epts.etl.exceptions.EtlException;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.EtlTransformationException;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.exceptions.MissingParentException;
import org.openmrs.module.epts.etl.exceptions.NoDstForGivenSrcException;
import org.openmrs.module.epts.etl.exceptions.ParentNotYetMigratedException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.EtlInfo;
import org.openmrs.module.epts.etl.model.pojo.generic.DatabaseObjectDAO;
import org.openmrs.module.epts.etl.model.pojo.generic.EtlOperationItemResult;
import org.openmrs.module.epts.etl.model.pojo.generic.EtlOperationResultHeader;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.InconsistentStateException;
import org.openmrs.module.epts.etl.utilities.io.FileUtilities;

public class EtlLoadHelper {

	protected static CommonUtilities utilities = CommonUtilities.getInstance();

	private List<EtlDatabaseObject> srcObjects;

	private EtlProcessor processor;

	private LoadingType loadingType;

	private EtlItemConfiguration etlItemConf;

	private List<EtlDestinationConfiguration> dstConf;

	public EtlLoadHelper(EtlProcessor processor, EtlItemConfiguration etlItemConf, List<EtlDatabaseObject> srcObjects,
			LoadingType loadingType, boolean ignoreNoDstIssue) {
		this.processor = processor;
		this.etlItemConf = etlItemConf;
		this.srcObjects = srcObjects;
		this.loadingType = loadingType;

		this.dstConf = new ArrayList<>();

		for (EtlDatabaseObject obj : srcObjects) {

			if (obj.hasDestinationRecords()) {

				for (EtlDatabaseObject dst : obj.getDestinationObjects()) {

					if (!this.dstConf.contains(dst.getRelatedConfiguration())) {
						this.dstConf.add((EtlDestinationConfiguration) dst.getRelatedConfiguration());
					}
				}
			}
		}

		if (utilities.listHasNoElement(this.dstConf) && !ignoreNoDstIssue) {
			throw new NoDstForGivenSrcException(etlItemConf, srcObjects);
		}
	}

	public List<EtlDatabaseObject> getSrcObjects() {
		return this.srcObjects;
	}

	public EtlProcessor getProcessor() {
		return this.processor;
	}

	public EtlItemConfiguration getEtlItemConf() {
		return this.etlItemConf;
	}

	public List<EtlDestinationConfiguration> getDstConf() {
		return this.dstConf;
	}

	public Engine<? extends EtlDatabaseObject> getEngine() {
		return this.getProcessor().getEngine();
	}

	public EtlController getController() {
		return (EtlController) this.getEngine().getRelatedOperationController();
	}

	public EtlOperationConfig getEtlOperationConfig() {
		return this.getController().getOperationConfig();
	}

	public boolean isPrincipalLoading() {
		return this.loadingType.isPrincipal();
	}

	private EtlConfiguration getEtlConfiguration() {
		return this.getProcessor().getRelatedEtlConfiguration();
	}

	/**
	 * @return
	 */
	public EtlActionType getActionType() {
		return this.getEtlOperationConfig().getActionType();
	}

	public void load(ConnectorRecordReadersAggregator readers, ConnectorRecordWritersAggregator writers)
			throws ParentNotYetMigratedException, DBException {

		boolean writeOperation;

		if (this.hasDstConf()) {

			for (EtlDestinationConfiguration dst : this.getDstConf()) {

				try {
					this.load(dst, readers, writers);
				} catch (Exception e) {
					this.logWarn("Error happened while perfoming load within etl {} with dstConf {}",
							dst.getParentConf(), dst);

					throw e;
				}

				if (!dst.getRelatedEtlConf().getGeneralBehaviourOnEtlException().log()) {
					EtlDatabaseObject err = this.retrieveFirstDstRecordWithUnresolvedError(dst);

					if (err != null) {
						this.logError("Found issues loading object {} {}",
								(EtlExceptionImpl) err.getEtlDefaultEtlException(), err,
								((EtlExceptionImpl) err.getEtlDefaultEtlException()).getLocalizedMessage());

						this.logWarn("Aborting operation");

						return;
					}
				}
			}
		}

		for (EtlDatabaseObject obj : this.getAllTransformedObjects()) {
			EtlInfo info = obj.getEtlInfo();

			if (info.hasExceptionOnEtl()) {
				info.markAsFailed();
			} else {
				info.markAsSuccess();
			}
		}

		writeOperation = this.getEtlOperationConfig().writeOperationHistory();

		if (writeOperation) {
			this.logInfo("Registering StageArea persistence within {}", this.generateAvaliableEtl());

			this.getEngine().registerStageAreaPersistence(this.getProcessor(), this.getSrcObjects(), readers, writers);

			this.logDebug("StageArea persistence registered!");
		}
	}

	private Set<EtlItemConfiguration> generateAvaliableEtl() {
		Set<EtlItemConfiguration> itemConf = new HashSet<>();

		for (EtlDestinationConfiguration dst : this.getDstConf()) {
			itemConf.add(dst.getParentConf());
		}

		return itemConf;
	}

	private EtlDatabaseObject retrieveFirstDstRecordWithUnresolvedError(EtlDestinationConfiguration dst) {

		for (EtlDatabaseObject r : this.getSrcObjects()) {
			EtlDatabaseObject dstObject = r.retriveDestinationRecord(dst);

			if (dstObject != null && dstObject.getEtlInfo().hasExceptionOnEtl()) {

				if (this.isIgnorableException(dst, dstObject.getEtlInfo().getExceptionOnEtl())) {
					this.logWarn("\n\t-> {} \n\t\t-> While processing record {} \n\t\t\t-> The issue will be logged!",
							((EtlExceptionImpl) dstObject.getEtlInfo().getExceptionOnEtl()).getSuperLocalizedMessage(),
							dstObject);

					continue;
				}

				return dstObject;
			}
		}

		return null;
	}

	private boolean isIgnorableException(EtlDestinationConfiguration dstConf, EtlException e) {
		boolean isInconsistency = e instanceof InconsistentStateException;

		Throwable cause = e.getException();

		DBException dbException = null;
		boolean isMarkRecordAsFailedBehaviour;

		while (cause != null) {

			if (cause instanceof DBException) {
				dbException = (DBException) cause;

				break;
			} else {
				cause = cause.getCause();
			}
		}

		isInconsistency = isInconsistency || dbException != null && dbException.isInconsistentDataException();

		isMarkRecordAsFailedBehaviour = dstConf.getInconsistencyBehavior().logging();

		if (isInconsistency && isMarkRecordAsFailedBehaviour) {
			return true;
		} else {
			return e instanceof EtlTransformationException;
		}
	}

	private void load(EtlDestinationConfiguration dstConf, ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers) throws ParentNotYetMigratedException, DBException {
		this.loadToConnector(dstConf, readers, writers);
	}

	private void loadToConnector(EtlDestinationConfiguration dstConf, ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers) throws ParentNotYetMigratedException, DBException {

		if (dstConf.getDestinationDataConfiguration() instanceof JdbcTableDestinationConfiguration) {
			this.loadToDb(dstConf, readers, writers);
		} else {
			this.writeToConnector(dstConf, writers);
		}
	}

	private void writeToConnector(EtlDestinationConfiguration dstConf, ConnectorRecordWritersAggregator writers)
			throws DBException {
		List<EtlDatabaseObject> records = this.getAllTransformedObjects(dstConf, null);
		List<EtlDatabaseObject> ready;
		ConnectorRecordWriter<EtlDatabaseObject> writer;

		for (EtlDatabaseObject record : records) {
			record.loadObjectIdData();
			record.getEtlInfo().markAsReady();
		}

		ready = this.getAllReadyTransformedObjects(dstConf);

		writer = writers.get(dstConf);

		this.loadAndAddResult(writer.write(new ConnectorWriteRequest<>(ConnectorWriteMode.INSERT, ready)), dstConf);
	}

	private void loadToDb(EtlDestinationConfiguration dstConf, ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers) throws ParentNotYetMigratedException, DBException {

		if (!dstConf.isFullLoaded()) {
			dstConf.fullLoad();
		}

		this.beforeLoadToDb(dstConf, readers, writers);

		this.onLoadToDb(dstConf, writers);

		this.afterLoadToDb(dstConf, readers, writers);

	}

	/**
	 * @param srcConn
	 * @param dstConn
	 * @param config
	 * @param processedRecords
	 * @throws ParentNotYetMigratedException
	 * @throws DBException
	 */
	public void afterLoadToDb(EtlDestinationConfiguration dstConf, ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers) throws ParentNotYetMigratedException, DBException {

		if (this.getActionType().isCreate() || this.getActionType().isUpdate()) {

			for (EtlDatabaseObject loadRec : this.getAllReadyTransformedObjects(dstConf)) {

				if (loadRec.getEtlInfo().hasParentsWithDefaultValues()) {
					this.getEngine().registerDefaultParentPersistence(this.getProcessor(), loadRec.getEtlInfo());
				}

				if (loadRec.getEtlDefaultEtlException() == null) {
					loadRec.getEtlInfo().markAsSuccess();
				} else {
					loadRec.getEtlInfo().markAsFailed();
				}

				if (loadRec.getEtlInfo().isInSuccessStatus() && this.getEtlConfiguration().verifyRecordAfterCreate()) {
					this.logDebug("Verifying record after load: {}", loadRec);

					loadRec.validateIfRecordExistsOnDB(
							writers.get(loadRec.getRelatedConfiguration()).unwrap(Connection.class));
				}
			}
		}
	}

	void tryToAddToResult(EtlOperationItemResult<EtlDatabaseObject> resultItem) {

		if (this.isPrincipalLoading()) {
			this.getProcessor().getTaskResultInfo().addOrUpdate(resultItem);
		}
	}

	void loadAndAddResult(EtlOperationResultHeader<EtlDatabaseObject> result, EtlDestinationConfiguration dstConf) {

		if (this.isPrincipalLoading()) {

			if (result != null) {
				this.getProcessor().getTaskResultInfo().addAllFromOtherResult(result);
			}
		}
	}

	/**
	 * @param dstConn
	 * @param config
	 * @param objects
	 * @throws DBException
	 * @throws ForbiddenOperationException
	 */
	public void onLoadToDb(EtlDestinationConfiguration dstConf, ConnectorRecordWritersAggregator writers)
			throws DBException, ForbiddenOperationException {

		List<EtlDatabaseObject> objects = this.getAllReadyTransformedObjects(dstConf);

		ConnectorRecordWriter<EtlDatabaseObject> writer = writers.get(dstConf);
		Connection dstConn = writer.unwrap(Connection.class);

		JdbcTableDestinationConfiguration tabConf = dstConf.getTableDataDestination();

		if (this.getActionType().isCreate()) {
			List<EtlDatabaseObject> recordToUpdate;
			List<EtlDatabaseObject> recordToCreate;

			this.logDebug("Starting the insertion of " + objects.size() + " " + tabConf.getTableName() + " on db...");

			tabConf.setUseMysqlInsertIgnore(this.getEtlOperationConfig().useseMysqlInsertIgnore());

			recordToUpdate = new ArrayList<>();
			recordToCreate = new ArrayList<>();

			if (tabConf.hasActionWhenRecordIdIsSet()) {

				for (EtlDatabaseObject obj : objects) {

					if (obj.hasValuedObjectId()) {

						if (obj.hasSharedPkObj()) {
							// We want to prevent situation where the sharedObject is persisted but the
							// child object is not yet persisted

							EtlDatabaseObject recordOnDB = DatabaseObjectDAO.getByOid(tabConf, obj.getObjectId(),
									dstConn);

							if (recordOnDB == null) {
								recordToCreate.add(obj);
								continue;
							}
						}

						recordToUpdate.add(obj);
					} else {
						recordToCreate.add(obj);
					}
				}
			} else {
				recordToCreate = objects;
			}

			this.loadAndAddResult(writer.write(new ConnectorWriteRequest<>(ConnectorWriteMode.INSERT, recordToCreate)),
					dstConf);

			this.logDebug(recordToCreate.size() + " " + tabConf.getTableName() + "  inserted on db!");

			if (!recordToUpdate.isEmpty()) {
				this.loadAndAddResult(
						writer.write(new ConnectorWriteRequest<>(ConnectorWriteMode.UPDATE, recordToUpdate)), dstConf);
				this.logDebug(recordToUpdate.size() + " " + tabConf.getTableName() + "  updated on db!");
			}

		} else if (this.getActionType().isUpdate()) {
			this.logDebug("Starting the update of " + objects.size() + " " + tabConf.getTableName() + " on db...");

			this.loadAndAddResult(writer.write(new ConnectorWriteRequest<>(ConnectorWriteMode.UPDATE_ALL, objects)),
					dstConf);
			this.logDebug(objects.size() + " " + tabConf.getTableName() + " updated from db!");

		} else if (this.getActionType().isDelete()) {
			this.logDebug("Starting the deletion of " + objects.size() + " " + tabConf.getTableName() + " on db...");

			this.loadAndAddResult(writer.write(new ConnectorWriteRequest<>(ConnectorWriteMode.DELETE_ALL, objects)),
					dstConf);

			this.logDebug(objects.size() + " " + tabConf.getTableName() + "  deleted on db!");

		} else {
			throw new ForbiddenOperationException("Unsupported operation " + this.getActionType() + " on ETL");
		}
	}

	public List<EtlDatabaseObject> getAllSuccedTransformedObjects(EtlDestinationConfiguration dstConf) {
		return this.getAllTransformedObjects(dstConf, EtlStatus.SUCCESS);
	}

	private List<EtlDatabaseObject> getAllReadyTransformedObjects(EtlDestinationConfiguration dstConf) {
		return this.getAllTransformedObjects(dstConf, EtlStatus.READY);
	}

	public List<EtlDatabaseObject> getAllTransformedObjects(EtlDestinationConfiguration dstConf) {
		return this.getAllTransformedObjects(dstConf, null);
	}

	public List<EtlDatabaseObject> getAllTransformedObjects() {
		List<EtlDatabaseObject> allOfDst = new ArrayList<>();

		for (EtlDatabaseObject obj : this.getSrcObjects()) {

			if (!obj.hasDestinationRecords()) {
				continue;
			}

			allOfDst.addAll(obj.getDestinationObjects());
		}

		return allOfDst;
	}

	public List<EtlDatabaseObject> getAllTransformedObjects(EtlDestinationConfiguration dstConf, EtlStatus status) {
		List<EtlDatabaseObject> allOfDst = new ArrayList<>();

		for (EtlDatabaseObject srcObject : this.getSrcObjects()) {
			EtlDatabaseObject dstObject = srcObject.retriveDestinationRecord(dstConf);

			if (dstObject != null && (status == null || dstObject.getEtlInfo().getStatus().equals(status))) {
				allOfDst.add(dstObject);
			}
		}

		return allOfDst;
	}

	/**
	 * @param srcConn
	 * @param dstConn
	 * @param objects
	 * @param processedRecords
	 * @throws DBException
	 * @throws ParentNotYetMigratedException
	 * @throws MissingParentException
	 */
	public void beforeLoadToDb(EtlDestinationConfiguration dstConf, ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers)
			throws DBException, ParentNotYetMigratedException, MissingParentException {

		List<EtlDatabaseObject> toLoad = this.getAllTransformedObjects(dstConf);

		this.logDebug("Preparing the load of " + toLoad.size());

		if (dstConf.getRelatedEtlConf().getRelationshipResolutionStrategy().skip()) {
			return;
		}

		for (EtlDatabaseObject obj : toLoad) {

			EtlInfo etlInfo;

			if (obj.getEtlInfo().hasExceptionOnEtl()) {
				continue;
			}

			etlInfo = obj.getEtlInfo();

			this.logTrace("Preparing the load of dstRecord " + etlInfo.getTransformedObject());

			if (this.getActionType().isCreate() || this.getActionType().isUpdate()) {
				String errorMsg;

				etlInfo.loadDstParentInfo(readers, writers);

				errorMsg = "Found inconsistences on dstRecord " + etlInfo.getTransformedObject()
						+ " but all were resolved!";

				if (!etlInfo.getResultItem().hasUnresolvedInconsistences()) {
					etlInfo.setStatus(EtlStatus.READY);

					if (etlInfo.getResultItem().hasInconsistences()) {
						this.logTrace(errorMsg);
					}
				} else {
					InconsistentStateException e = new InconsistentStateException(
							etlInfo.getResultItem().getInconsistenceInfo());

					if (this.getEtlConfiguration().getDefaultInconsistencyBehavior().abortProcess()) {
						this.logError("Error while processing record: " + obj, e);

						throw e;
					} else {
						etlInfo.setExceptionOnEtl(e);
						etlInfo.setStatus(EtlStatus.FAIL);
					}
				}
			} else {
				etlInfo.setStatus(EtlStatus.READY);
			}

			this.tryToAddToResult(etlInfo.getResultItem());

		}

	}

	public void loadToFile(EtlDestinationConfiguration dstConf) throws ParentNotYetMigratedException, DBException {
		List<EtlDatabaseObject> toLoad = this.getAllTransformedObjects(dstConf);
		List<EtlDatabaseObject> objs;
		String dataFile;
		String data = null;

		for (EtlDatabaseObject obj : toLoad) {
			obj.loadObjectIdData();
			obj.getEtlInfo().markAsReady();
		}

		objs = this.getAllReadyTransformedObjects(dstConf);

		dataFile = this.getEngine().getDataDir().getAbsolutePath() + File.separator + objs.get(0).generateTableName();

		if (this.getEngine().isJsonDst()) {
			data = utilities.parseToJSON(objs);

			dataFile += ".json";
		} else if (this.getEngine().isCsvDst()) {
			dataFile += ".csv";

			data = utilities.parseToCSVWithoutHeader(objs, dstConf.getExcludedFields(),
					dstConf.getCsvDataDestination().getDelimiter());
		} else if (this.getEngine().isDumpDst()) {
			dataFile += ".sql";

			data = TableConfiguration.generateInsertDump(objs);
		}

		synchronized (this.getEngine()) {
			boolean includeHeader = FileUtilities.isEmpty(new File(dataFile)) && this.getEngine().isCsvDst();

			if (includeHeader) {
				FileUtilities.write(dataFile, utilities.generateCsvHeader(objs.get(0), dstConf.getExcludedFields(),
						dstConf.getCsvDataDestination().getDelimiter()));
			}

			FileUtilities.write(dataFile, data);
		}

		this.getProcessor().getTaskResultInfo().addSuccessfulRecords(objs);
	}

	void logTrace(String msg) {
		this.getProcessor().logTrace(msg);
	}

	void logDebug(String msg) {
		this.getProcessor().logDebug(msg);
	}

	void logDebug(String msg, Object... arguments) {
		this.getProcessor().logDebug(msg, arguments);
	}

	void logInfo(String msg) {
		this.getProcessor().logInfo(msg);
	}

	void logInfo(String msg, Object... arguments) {
		this.getProcessor().logInfo(msg, arguments);
	}

	void logWarn(String msg) {
		this.getProcessor().logWarn(msg);
	}

	void logWarn(String msg, Object... arguments) {
		this.getProcessor().logWarn(msg, arguments);
	}

	void logError(String msg, Exception e) {
		this.getProcessor().logError(msg, e);
	}

	void logError(String msg, Exception e, Object... arguments) {
		this.getProcessor().logError(msg, e, arguments);
	}

	public boolean hasDstConf() {
		return utilities.listHasElement(this.getDstConf());
	}

	public static void performeParentLoading(EtlDatabaseObject srcObject, ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers) throws ParentNotYetMigratedException, DBException {

		EtlInfo etlInfo = srcObject.getDestinationObjects().get(0).getEtlInfo();

		TableConfiguration relatedTable = srcObject.getRelatedConfiguration().retrieveRelatedTableConf();
		String sourceDescription = relatedTable != null ? relatedTable.getFullTableDescription()
				: srcObject.getRelatedConfiguration().getObjectName();
		String msg = "Initializing the load of parent record [" + sourceDescription + srcObject + "]";

		String tree = "";

		EtlInfo parent = srcObject.getEtlInfo();

		while (parent != null) {

			if (tree.isEmpty()) {
				tree = parent.getTransformedObject().toString();
			} else {
				tree = tree + " <<<< " + parent.getTransformedObject().toString();
			}

			parent = parent.getParentEtlInfo();
		}

		msg += " Tree Info: [" + tree + "]";

		etlInfo.getProcessor().logTrace(msg);

		new EtlLoadHelper(etlInfo.getProcessor(), etlInfo.getPrimaryDataSource().getParentItemConfiguration(),
				utilities.parseToList(srcObject), LoadingType.PARENT, false)
				.load(etlInfo.getDstConf(), readers, writers);
	}

	public static EtlLoadHelper fastLoadRecord(EtlProcessor processor, EtlDatabaseObject srcRecord,
			EtlDestinationConfiguration dstConf, TransformationType transformationType, ConnectorRecordReader<?> reader,
			ConnectorRecordWriter<?> writer) throws ParentNotYetMigratedException, DBException {

		EtlItemConfiguration conf = dstConf.getParentConf();
		List<EtlDestinationConfiguration> destinations = new ArrayList<>();

		collectOnDemandDestinations(conf, destinations, java.util.Collections.newSetFromMap(new IdentityHashMap<>()));

		if (!canReuseOnDemandWriter(destinations, writer)) {
			ConnectorRecordWritersAggregator destinationWriters = conf.createDestinationWriters(processor);

			try {
				EtlLoadHelper result = loadOnDemandWithReaders(processor, srcRecord, dstConf, destinationWriters);

				destinationWriters.markAvaliableCapabilitiesAsSuccessifullyTerminected();
				return result;
			} finally {
				destinationWriters.finalizeAvaliableCapabilities(processor);
			}
		}
		return loadOnDemandWithReaders(processor, srcRecord, dstConf, createOnDemandWriters(destinations, writer));
	}

	static void collectOnDemandDestinations(EtlItemConfiguration item, List<EtlDestinationConfiguration> destinations,
			Set<EtlItemConfiguration> visited) {

		if (!visited.add(item)) {
			return;
		}

		if (item.hasDestinations()) {
			destinations.addAll(item.getDestinations());
		}

		if (item.hasChildItemConf()) {

			for (EtlItemConfiguration child : item.getChildItemConf()) {
				collectOnDemandDestinations(child, destinations, visited);
			}
		}
	}

	static boolean canReuseOnDemandWriter(List<EtlDestinationConfiguration> destinations,
			ConnectorRecordWriter<?> writer) {

		for (EtlDestinationConfiguration destination : destinations) {

			if (destination.getResolvedResource() == null) {
				throw new IllegalArgumentException(
						"The on-demand destination has no resolved resource: " + destination);
			}

			if (writer.getResource() != null
					&& writer.getResource().getEndpoint() != destination.getResolvedResource().getEndpoint()) {
				return false;
			}
		}
		return true;
	}

	static ConnectorRecordWritersAggregator createOnDemandWriters(List<EtlDestinationConfiguration> destinations,
			ConnectorRecordWriter<?> writer) {
		Map<ConnectorResource, ConnectorRecordWriter<? extends EtlDatabaseObject>> destinationWriters;
		Map<EtlDestinationConfiguration, ConnectorResource> destinationResources;

		if (!canReuseOnDemandWriter(destinations, writer)) {
			throw new IllegalArgumentException("On-demand destinations require their own connector connections");
		}
		destinationWriters = new IdentityHashMap<>();
		destinationResources = new IdentityHashMap<>();

		for (EtlDestinationConfiguration destination : destinations) {
			ConnectorResource resource = destination.getResolvedResource();

			if (!destinationWriters.containsKey(resource)) {
				destinationWriters.put(resource, createOnDemandWriter(destination, writer));
			}
			destinationResources.put(destination, resource);
		}

		return new ConnectorRecordWritersAggregator(destinationWriters, destinationResources);
	}

	private static EtlLoadHelper loadOnDemandWithReaders(EtlProcessor processor, EtlDatabaseObject srcRecord,
			EtlDestinationConfiguration destination, ConnectorRecordWritersAggregator writers) throws DBException {
		EtlItemConfiguration item = destination.getParentConf();
		ConnectorRecordReadersAggregator readers = item.createSourceReaders(
				new EtlDatabaseObjectSearchParams(item.getPrimaryDataSource(), null), processor, writers);

		try {
			EtlLoadHelper result = processor.performTransformationAndLoading(item, destination,
					utilities.parseToList(srcRecord), null, LoadingType.PARENT, readers, writers);

			readers.markAvaliableCapabilitiesAsSuccessifullyTerminected();
			return result;
		} finally {
			readers.finalizeAvaliableCapabilities(processor);
		}
	}

	private static ConnectorRecordWriter<? extends EtlDatabaseObject> createOnDemandWriter(
			EtlDestinationConfiguration destination, ConnectorRecordWriter<?> currentWriter) {

		if (destination.getResolvedResource() == null) {
			throw new IllegalArgumentException("The on-demand destination has no resolved resource: " + destination);
		}

		if (destination.isJdbcDestination()) {
			return ConnectorRecordWriterFactory.create(destination.getResolvedResource(),
					destination.requireJdbcTableDestination(), currentWriter.unwrap(Connection.class));
		}

		return ConnectorRecordWriterFactory.create(destination.getResolvedResource(), null);
	}
}
