package org.openmrs.module.epts.etl.model;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import org.openmrs.module.epts.etl.conf.AbstractEtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.EtlItemConfiguration;
import org.openmrs.module.epts.etl.conf.EtlOperationConfig;
import org.openmrs.module.epts.etl.conf.JdbcTableDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.PrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.destination.DestinationDataConfiguration;
import org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.ParentTable;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.types.ConflictResolutionType;
import org.openmrs.module.epts.etl.conf.types.RelationshipResolutionStrategy;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordWriter;
import org.openmrs.module.epts.etl.connector.capability.reader.ConnectorRecordReadersAggregator;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorRecordWritersAggregator;
import org.openmrs.module.epts.etl.controller.conf.tablemapping.FieldsMapping;
import org.openmrs.module.epts.etl.dbquickmerge.model.ParentInfo;
import org.openmrs.module.epts.etl.engine.Engine;
import org.openmrs.module.epts.etl.etl.controller.EtlController;
import org.openmrs.module.epts.etl.etl.model.EtlStatus;
import org.openmrs.module.epts.etl.etl.processor.EtlProcessor;
import org.openmrs.module.epts.etl.etl.processor.transformer.FieldTransformingInfo;
import org.openmrs.module.epts.etl.exceptions.EtlException;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.FieldsMappingException;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.exceptions.MissingParentException;
import org.openmrs.module.epts.etl.exceptions.ParentNotYetMigratedException;
import org.openmrs.module.epts.etl.inconsistenceresolver.model.InconsistenceInfo;
import org.openmrs.module.epts.etl.model.pojo.generic.DatabaseObjectDAO;
import org.openmrs.module.epts.etl.model.pojo.generic.EtlOperationItemResult;
import org.openmrs.module.epts.etl.model.pojo.generic.Oid;
import org.openmrs.module.epts.etl.model.pojo.generic.RecordWithDefaultParentInfo;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

public class EtlInfo extends AbstractEtlDataConfiguration {

	private static final ThreadLocal<Set<EtlInfo>> ETL_INFO_BEING_DESCRIBED = ThreadLocal
			.withInitial(() -> Collections.newSetFromMap(new IdentityHashMap<EtlInfo, Boolean>()));

	private static CommonUtilities utilities = CommonUtilities.getInstance();

	/*
	 * Indicate if there where parents which have been ingored
	 */
	protected boolean hasIgnoredParent;

	private EtlDatabaseObject transformedObject;

	private EtlDatabaseObject relatedSrcObject;

	private EtlStatus status;

	protected EtlException exceptionOnEtl;

	protected ConflictResolutionType conflictResolutionType;

	protected List<ParentInfo> parentsWithDefaultValues;

	protected Set<EtlDatabaseObject> avaliableSrcObjects;

	protected EtlProcessor processor;

	private EtlOperationItemResult<EtlDatabaseObject> resultItem;

	private EtlInfo parentEtlInfo;

	public EtlInfo(EtlDatabaseObject srcObject, EtlDatabaseObject transformedObject, EtlProcessor processor) {
		this.relatedSrcObject = srcObject;
		this.transformedObject = transformedObject;

		this.status = EtlStatus.UNDEFINED;

		this.conflictResolutionType = ConflictResolutionType.NONE;
		this.processor = processor;

		this.parentsWithDefaultValues = new ArrayList<ParentInfo>();

		if (this.transformedObject != null) {
			this.transformedObject.loadUniqueKeyValues();
		}

		if (!(this.relatedSrcObject.getRelatedConfiguration() instanceof PrimaryDataSourceConfiguration)) {
			throw new EtlExceptionImpl("Attempt to transform an object not associated with a primary data source: "
					+ this.relatedSrcObject);
		}

		this.resultItem = new EtlOperationItemResult<EtlDatabaseObject>(this.relatedSrcObject);
	}

	public boolean isHasIgnoredParent() {
		return this.hasIgnoredParent;
	}

	public void setHasIgnoredParent(boolean hasIgnoredParent) {
		this.hasIgnoredParent = hasIgnoredParent;
	}

	public EtlDatabaseObject getTransformedObject() {
		return this.transformedObject;
	}

	public void setTransformedObject(EtlDatabaseObject transformedObject) {
		this.transformedObject = transformedObject;
	}

	public EtlDatabaseObject getRelatedSrcObject() {
		return this.relatedSrcObject;
	}

	public void setRelatedSrcObject(EtlDatabaseObject relatedSrcObject) {
		this.relatedSrcObject = relatedSrcObject;
	}

	public EtlStatus getStatus() {
		return this.status;
	}

	public void setStatus(EtlStatus status) {
		this.status = status;
	}

	public EtlException getExceptionOnEtl() {
		return this.exceptionOnEtl;
	}

	public void setExceptionOnEtl(EtlException exception) {
		this.exceptionOnEtl = exception;
	}

	public ConflictResolutionType getConflictResolutionType() {
		return this.conflictResolutionType;
	}

	public void setConflictResolutionType(ConflictResolutionType conflictResolutionType) {
		this.conflictResolutionType = conflictResolutionType;
	}

	public List<ParentInfo> getParentsWithDefaultValues() {
		return this.parentsWithDefaultValues;
	}

	public void setParentsWithDefaultValues(List<ParentInfo> parentsWithDefaultValues) {
		this.parentsWithDefaultValues = parentsWithDefaultValues;
	}

	public Set<EtlDatabaseObject> getAvaliableSrcObjects() {
		return this.avaliableSrcObjects;
	}

	public void setAvaliableSrcObjects(Set<EtlDatabaseObject> avaliableSrcObjects) {
		this.avaliableSrcObjects = avaliableSrcObjects;
	}

	public EtlProcessor getProcessor() {
		return this.processor;
	}

	public EtlOperationItemResult<EtlDatabaseObject> getResultItem() {
		return this.resultItem;
	}

	public EtlInfo getParentEtlInfo() {
		return this.parentEtlInfo;
	}

	public void setParentEtlInfo(EtlInfo parentRecord) {
		this.parentEtlInfo = parentRecord;
	}

	public EtlItemConfiguration getRelatedItemConf() {
		return ((EtlDestinationConfiguration) this.transformedObject.getRelatedConfiguration()).getParentConf();
	}

	public boolean isInReadyStatus() {
		return this.getStatus().isReady();
	}

	public boolean isInSuccessStatus() {
		return this.getStatus().isSuccess();
	}

	public boolean isInFailStatus() {
		return this.getStatus().isFail();
	}

	public boolean isInSkipStatus() {
		return this.getStatus().isSkip();
	}

	public boolean isInUndefinedStatus() {
		return this.getStatus().isUndefined();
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

	public EtlProcessor getTaskProcessor() {
		return this.processor;
	}

	public DBConnectionInfo getDefaultSrcConnInfo() {
		return this.getTaskProcessor().getDefaultSrcConnInfo();
	}

	public DBConnectionInfo getDefaultDstConnInfo() {
		return this.getTaskProcessor().getDefaultDstConnInfo();
	}

	public PrimaryDataSourceConfiguration getPrimaryDataSource() {
		return (PrimaryDataSourceConfiguration) this.relatedSrcObject.getRelatedConfiguration();
	}

	public EtlConfiguration getEtlConfiguration() {
		return this.getDstConf().getRelatedEtlConf();
	}

	public EtlDestinationConfiguration getDstConf() {
		return (EtlDestinationConfiguration) this.transformedObject.getRelatedConfiguration();
	}

	public Set<EtlDatabaseObject> getTransformationSrcObject() {
		return this.avaliableSrcObjects;
	}

	public void setTransformationSrcObject(Set<EtlDatabaseObject> avaliableSrcObjects) {
		this.avaliableSrcObjects = avaliableSrcObjects;
	}

	public boolean isReady() {
		return this.getStatus().isReady();
	}

	@Override
	public EtlDataConfiguration getParentConf() {
		return null;
	}

	@Override
	public EtlConfiguration getRelatedEtlConf() {
		return this.getDstConf().getRelatedEtlConf();
	}

	public void markAsFailed() {
		this.setStatus(EtlStatus.FAIL);
	}

	public void markAsSuccess() {
		this.setStatus(EtlStatus.SUCCESS);
	}

	public void markAsReady() {
		this.setStatus(EtlStatus.READY);
	}

	public void reloadParentsWithDefaultValues(Connection srcConn, Connection dstConn)
			throws ParentNotYetMigratedException, DBException {

		throw new ForbiddenOperationException("Rever este metodo");

		/*
		 * for (ParentInfo parentInfo : this.getParentsWithDefaultValues()) {
		 * 
		 * List<EtlDatabaseObject> recursive =
		 * retriveRecursiveRelationship(parentInfo.getParentTableConfInDst(), srcConn,
		 * dstConn);
		 * 
		 * if (utilities.listHasElement(recursive)) { getProcessor().
		 * logDebug("Recursive relationship found reloading parents for record " +
		 * this.getTransformedObject() + " with parent: " + recursive);
		 * 
		 * DatabaseObjectDAO.insert(recursive, srcConn); } else {
		 * List<PrimaryDataSourceConfiguration> availableSourcesForCurrentParent =
		 * parentInfo .getParentTableConfInDst()
		 * .findRelatedPrimaryDataSourcesWithMatchingDestination(getEtlOperationConfig()
		 * );
		 * 
		 * if (utilities.listHasNoElement(availableSourcesForCurrentParent)) { throw new
		 * ForbiddenOperationException(
		 * "There are relashioship which cannot auto resolved as there is no configured etl for "
		 * + parentInfo.getParentTableConfInDst().getTableName() +
		 * " as source and destination!"); }
		 * 
		 * EtlDatabaseObject dstParent = null; EtlDatabaseObject recordAsSrc = null;
		 * 
		 * for (PrimaryDataSourceConfiguration source :
		 * availableSourcesForCurrentParent) { DstConf dst =
		 * source.getParentItemConfiguration().findJdbcDestination(getEtlOperationConfig
		 * (), parentInfo.getParentTableConfInDst().getTableName());
		 * 
		 * recordAsSrc = source.newInstance();
		 * recordAsSrc.setRelatedConfiguration(source);
		 * 
		 * recordAsSrc.copyFrom(parentInfo.getParentRecordInOrigin());
		 * 
		 * dstParent = dst.getTransformerInstance().transform(this.getProcessor(),
		 * recordAsSrc, dst, null, TransformationType.INNER,
		 * JdbcConnectorRuntimeAdapters.reader(srcConn),
		 * JdbcConnectorRuntimeAdapters.writer(dstConn));
		 * 
		 * if (dstParent != null) { DBException exception = null;
		 * 
		 * try { recordAsSrc.getEtlInfo().setParentEtlInfo(this);
		 * 
		 * EtlLoadHelper.performeParentLoading(recordAsSrc, srcConn, dstConn); } catch
		 * (DBException e) { exception = e;
		 * 
		 * if (!exception.isIntegrityConstraintViolationException()) {
		 * this.getResultItem().setException(exception); } } finally {
		 * 
		 * if (recordAsSrc.getEtlInfo().getResultItem().hasInconsistences() || exception
		 * != null && exception.isIntegrityConstraintViolationException()) {
		 * 
		 * getProcessor().logDebug( "The parent for default for parent [" +
		 * parentInfo.getParentRecordInOrigin() +
		 * "] could not be loaded. The dstRecord [");
		 * 
		 * this.getResultItem()
		 * .addInconsistence(InconsistenceInfo.generate(getTransformedObject(),
		 * parentInfo.getParentTableConfInDst(),
		 * this.getDstConf().getOriginAppLocationCode())); } }
		 * 
		 * break; }
		 * 
		 * }
		 * 
		 * try {
		 * getTransformedObject().changeParentValue(parentInfo.getParentTableConfInDst()
		 * , dstParent); } catch (NullPointerException e) { e.printStackTrace();
		 * 
		 * throw e; } } }
		 */
	}

	public void loadDstParentInfo(ConnectorRecordReadersAggregator readers, ConnectorRecordWritersAggregator writers)
			throws ParentNotYetMigratedException, MissingParentException, DBException {

		JdbcTableDestinationConfiguration tabConf;
		PrimaryDataSourceConfiguration relationshipSource;
		Connection srcConn;
		Connection dstConn;

		if (!(this.getDstConf().getDestinationDataConfiguration() instanceof JdbcTableDestinationConfiguration)) {
			throw new ForbiddenOperationException(
					"Currently only JdbcTableDestinationConfiguration is supported for dstParent loading..");
		}

		tabConf = this.getDstConf().getTableDataDestination();

		if (!utilities.listHasElement(this.getDstConf().getParentRefInfo())) {
			return;
		}

		if (this.relationshipResolutionStrategy().skip()) {
			this.getRelatedEtlConf().debug("Skipping relationship resolution on object: {}", this.transformedObject);

			return;
		}

		this.getRelatedEtlConf().debug("Starting relationship resolution on object: {}", this.transformedObject);

		// An on-demand record can carry the caller's source configuration.
		relationshipSource = this.getDstConf().getPrimaryDataSource();
		srcConn = readers.get(relationshipSource).unwrap(Connection.class);

		dstConn = ((ConnectorRecordWriter<EtlDatabaseObject>) writers.get(this.getDstConf())).unwrap(Connection.class);

		for (ParentTable refInfo : this.getDstConf().getParentRefInfo()) {

			Field field = this.getTransformedObject().getField(refInfo);
			FieldTransformingInfo tinfo;

			if (!field.hasValue()) {
				continue;
			}

			tinfo = field.getTransformingInfo();

			if (tinfo == null) {
				throw new EtlExceptionImpl("DstField for parent does not have FieldTransformingInfo: " + refInfo);
			}

			if (this.relationshipResolutionStrategy().validateOnly()
					|| tinfo.getSrcField().relationshipResolutionStrategy().validateOnly()
					|| tinfo.isLoadedWithDstValue(this.getDstConf().getRelatedConnInfo())) {

				Oid prentOid = refInfo.generateParentOidFromChild(this.getTransformedObject());

				EtlDatabaseObject parent = DatabaseObjectDAO.getByOid(refInfo, prentOid, dstConn);

				if (parent == null) {
					this.getResultItem().addInconsistence(InconsistenceInfo.generate(this.getTransformedObject(),
							refInfo, this.getDstConf().getOriginAppLocationCode()));
				}
			} else {

				// We check if this parent is same to the parent dstConf
				// The FK for parent dstConf is already loaded with the dst PK
				boolean parentIsDstParentConf = tabConf.hasParentDstConf()
						&& tabConf.getTableName().equals(refInfo.getTableName());

				boolean skipDstParentLoad = false;

				skipDstParentLoad = tinfo.skipRelationshipResolution(this.getDstConf().getRelatedConnInfo())
						|| parentIsDstParentConf;

				if (!skipDstParentLoad) {
					EtlDatabaseObject parentInSrc;
					EtlDatabaseObject parentInDst = null;

					this.performeParentInfoInitialization(dstConn, refInfo);

					if (!this.getTransformedObject().hasAllPerentFieldsFilled(refInfo)) {
						continue;
					}

					if (refInfo.isMetadata()) {
						this.tryToLoadMissingMetadataInfo(refInfo, srcConn, dstConn);

						continue;
					}

					if (!this.checkIfParentMustBeLoaded(refInfo)) {
						continue;
					}

					parentInSrc = this.getTransformedObject().retrieveParentInSrcUsingDstParentInfo(refInfo,
							relationshipSource, srcConn);

					if (parentInSrc != null) {
						parentInDst = this.getTransformedObject().retrieveParentInDestination(refInfo, parentInSrc,
								dstConn);
					} else {

						try {

							if (refInfo.hasDefaultValueDueInconsistency()) {

								Oid key = refInfo.generateParentOidFromChild(this.getTransformedObject());

								if (refInfo.useSimplePk()) {
									key.asSimpleKey().setValue(refInfo.getDefaultValueDueInconsistency());
								} else {
									throw new ForbiddenOperationException(
											"There is a defaultValueDueInconsistency but the key is not simple on table "
													+ refInfo.getTableName());
								}

								parentInDst = this.getTransformedObject().retrieveParentByOid(refInfo, dstConn);
							} else {
								continue;
							}
						} finally {
							this.getResultItem()
									.addInconsistence(InconsistenceInfo.generate(this.getTransformedObject(), refInfo,
											this.getDstConf().getOriginAppLocationCode()));
						}
					}

					if (parentInDst == null) {
						parentInDst = refInfo.getDefaultObject(dstConn);

						if (parentInDst == null) {
							parentInDst = refInfo.generateAndSaveDefaultObject(srcConn, dstConn);
						} else {
							this.getRelatedEtlConf().trace(
									"Parent In Destination For Record {} was successifuly resolved: {}",
									this.getTransformedObject(), parentInDst);
						}

						// The parentInSrc will be null if it does not exists and were used default
						// parent
						if (parentInSrc != null) {
							this.getParentsWithDefaultValues().add(new ParentInfo(refInfo, parentInSrc));
						}
					}

					this.getTransformedObject().changeParentValue(refInfo, parentInDst);
				}
			}
		}

		this.getRelatedEtlConf().debug("Finished relationship resolution on object: {}", this.transformedObject);
	}

	private RelationshipResolutionStrategy relationshipResolutionStrategy() {
		return this.getRelatedEtlConf().getRelationshipResolutionStrategy();
	}

	/**
	 * Check if this records fulfill the condition for a parent if it is conditional
	 * 
	 * @param refInfo
	 * @return true if this record fulfill the conditions for parent or if the
	 *         parent is not conditional
	 */
	private boolean checkIfParentMustBeLoaded(ParentTable refInfo) {

		if (refInfo.hasConditionalFields()) {

			Field conditionalField;
			Object recordValue;

			if (refInfo.hasMoreThanOneConditionalFields()) {
				throw new ForbiddenOperationException("Currently not supported multiple conditional fields");
			}

			conditionalField = refInfo.getConditionalFields().get(0);
			recordValue = this.getTransformedObject().getFieldValue(conditionalField.getName());

			return refInfo.matchesConditionalFieldValue(conditionalField, recordValue);
		} else {
			return true;
		}
	}

	/**
	 * @param srcConn
	 * @param dstConn
	 * @param refInfo
	 * @throws DBException
	 * @throws ForbiddenOperationException
	 */
	private void tryToLoadMissingMetadataInfo(ParentTable refInfo, Connection srcConn, Connection dstConn)
			throws DBException, ForbiddenOperationException {

		EtlDatabaseObject parentInOrigin = this.getTransformedObject().retrieveParentInSrcUsingDstParentInfo(refInfo,
				this.getDstConf().getPrimaryDataSource(), srcConn);

		EtlDatabaseObject parent = null;

		if (parentInOrigin != null) {
			parent = this.getTransformedObject().retrieveParentByOid(refInfo, dstConn);

			if (parent == null) {
				this.getTaskProcessor().logWarn("Missing metadata " + parentInOrigin
						+ ". This issue will be documented on inconsitence_info table");

				this.getResultItem().addInconsistence(InconsistenceInfo.generate(this.getTransformedObject(), refInfo,
						this.getDstConf().getOriginAppLocationCode()));
			}
		} else {
			this.getTaskProcessor()
					.logWarn("Missing metadata " + refInfo.generateParentOidFromChild(this.getTransformedObject())
							+ ". This issue will be documented on inconsitence_info table");

			this.getResultItem().addInconsistence(InconsistenceInfo.generate(this.getTransformedObject(), refInfo,
					this.getDstConf().getOriginAppLocationCode()));
		}
	}

	/**
	 * @param dstConn
	 * @param refInfo
	 * @throws DBException
	 */
	private void performeParentInfoInitialization(Connection dstConn, ParentTable refInfo) throws DBException {

		if (!refInfo.isFullLoaded()) {
			refInfo.tryToGenerateTableAlias(this.getEtlConfiguration());

			refInfo.fullLoad(dstConn);
		}

		if (refInfo.useSharedPKKey()) {
			TableConfiguration sharedPkConf = refInfo.getSharedKeyRefInfo(dstConn);

			if (!sharedPkConf.isFullLoaded()) {
				sharedPkConf.tryToGenerateTableAlias(this.getEtlConfiguration());

				sharedPkConf.fullLoad(dstConn);
			}
		}

	}

	public List<EtlDatabaseObject> retriveRecursiveRelationship(ParentTable refInfo, Connection srcConn,
			Connection dstConn) throws DBException {

		JdbcTableDestinationConfiguration tabConf;
		List<EtlDatabaseObject> recursiveRelationship;
		EtlDatabaseObject parentInOrigin;
		EtlDatabaseObject parent;

		if (!(this.getDstConf().getDestinationDataConfiguration() instanceof JdbcTableDestinationConfiguration)) {
			throw new ForbiddenOperationException(
					"Currently only JdbcTableDestinationConfiguration is supported for dstParent loading..");
		}

		tabConf = this.getDstConf().getTableDataDestination();

		if (!utilities.listHasElement(this.getDstConf().getParentRefInfo())) {
			return null;
		}

		recursiveRelationship = new ArrayList<>();

		if (refInfo.isMetadata()) {
			return null;
		}

		this.performeParentInfoInitialization(dstConn, refInfo);

		if (!this.getTransformedObject().hasAllPerentFieldsFilled(refInfo)) {
			return null;
		}

		parentInOrigin = this.getTransformedObject().retrieveParentInSrcUsingDstParentInfo(refInfo,
				this.getPrimaryDataSource(), srcConn);

		if (parentInOrigin == null) {
			return null;
		}

		if (this.getTaskProcessor().getRelatedEtlConfiguration().isDoNotTransformsPrimaryKeys()) {
			parent = this.getTransformedObject().retrieveParentByOid(refInfo, dstConn);
		} else {
			EtlDatabaseObject recInDst = refInfo.createRecordInstance();

			recInDst.setRelatedConfiguration(refInfo);
			recInDst.copyFrom(parentInOrigin);
			recInDst.loadUniqueKeyValues(refInfo);
			recInDst.loadObjectIdData(refInfo);

			parent = this.getTransformedObject().retrieveParentInDestination(refInfo, parentInOrigin, dstConn);
		}

		if (parent == null) {

			if (!refInfo.isFullLoaded()) {
				refInfo.fullLoad(dstConn);
			}

			// If the relationship is self recursive
			if (refInfo.getTableName().equals(tabConf.getTableName())) {
				recursiveRelationship.add(RecordWithDefaultParentInfo.init(this.getRelatedSrcObject(),
						this.getTransformedObject(), parentInOrigin, refInfo, srcConn));
			}

			/*
			 * Check if there are recursive relationship between the child (this record) and
			 * its parent
			 * 
			 * We loop over all the parents of 'refInfo' which is parent of current record
			 * 
			 */
			for (ParentTable p : refInfo.getParentRefInfo()) {

				// Mean that the parent 'p' is the very same as the table of this record
				if (p.getTableName().equals(tabConf.getTableName())) {
					Object parentValue = parentInOrigin.getParentValue(p.getChildFieldName());

					if (parentValue != null) {
						recursiveRelationship.add(RecordWithDefaultParentInfo.init(this.getRelatedSrcObject(),
								this.getTransformedObject(), parentInOrigin, refInfo, srcConn));

						break;
					}

					/*
					 * this.getSrcRecord().loadObjectIdData();
					 * 
					 * if (parentValue != null &&
					 * parentValue.equals(this.getSrcRecord().getObjectId().asSimpleValue())) {
					 * recursiveRelationship.add(RecordWithDefaultParentInfo.init(this.getSrcRecord(
					 * ), this.getDstRecord(), parentInOrigin, refInfo, srcConn));
					 * 
					 * break; }
					 */
				}
			}
		}

		return recursiveRelationship;
	}

	public List<EtlDatabaseObject> retriveRecursiveRelationship(Connection srcConn, Connection dstConn)
			throws DBException {

		List<EtlDatabaseObject> recursiveRelationship;

		if (!utilities.listHasElement(this.getDstConf().getParentRefInfo())) {
			return null;
		}

		recursiveRelationship = new ArrayList<>();

		for (ParentTable refInfo : this.getDstConf().getParentRefInfo()) {
			List<EtlDatabaseObject> recursiveInfo = this.retriveRecursiveRelationship(refInfo, srcConn, dstConn);

			if (utilities.listHasElement(recursiveInfo)) {
				recursiveRelationship.addAll(recursiveInfo);
			}
		}

		return recursiveRelationship;
	}

	public void saveRecordsWithDefaultsParents(Connection srcConn) throws DBException {

		for (ParentInfo parentInfo : this.getParentsWithDefaultValues()) {
			RecordWithDefaultParentInfo defaultParentInfo = RecordWithDefaultParentInfo.init(this.getRelatedSrcObject(),
					this.getTransformedObject(), parentInfo.getParentRecordInOrigin(),
					parentInfo.getParentTableConfInDst(), srcConn);

			this.getProcessor().logDebug("Recursive relationship found reloading parents for record "
					+ this.getTransformedObject() + " with parent: " + defaultParentInfo);

			defaultParentInfo.save(defaultParentInfo.getRelatedConfiguration().requireRelatedTableConf(),
					ConflictResolutionType.KEEP_EXISTING, srcConn);
		}
	}

	public EtlDatabaseObject parseToEtlObject() {
		return this.getTransformedObject();
	}

	@Override
	public String toString() {
		Set<EtlInfo> descriptionsInProgress = ETL_INFO_BEING_DESCRIBED.get();

		if (!descriptionsInProgress.add(this)) {
			return "EtlInfo[recursive reference]";
		}

		try {
			return (this.getStatus() != null ? this.getStatus() + " " : "") + "Etl from [" + this.getRelatedSrcObject()
					+ "] to " + this.getTransformedObject();
		} finally {
			descriptionsInProgress.remove(this);

			if (descriptionsInProgress.isEmpty()) {
				ETL_INFO_BEING_DESCRIBED.remove();
			}
		}
	}

	@Override
	public boolean equals(Object obj) {

		EtlInfo other;

		if (!(obj instanceof EtlInfo)) {
			return false;
		}

		other = (EtlInfo) obj;

		return this.getRelatedSrcObject().equals(other.getRelatedSrcObject())
				&& this.getDstConf().equals(other.getDstConf());
	}

	public boolean hasParentEtlInfo() {
		return this.getParentEtlInfo() != null;
	}

	public boolean hasIgnoredParent() {
		return this.hasIgnoredParent;
	}

	public boolean hasExceptionOnEtl() {
		return this.getExceptionOnEtl() != null;
	}

	public boolean hasParentsWithDefaultValues() {
		return utilities.listHasElement(this.parentsWithDefaultValues);
	}

	@Override
	public void tryToReplacePlaceholders(EtlDatabaseObject schemaInfoSrc) {
	}

	/**
	 * @param EtlInfo
	 * @param srcConn
	 * @param destConn
	 * @throws DBException
	 * @throws ParentNotYetMigratedException
	 * @throws SQLException
	 */
	public static void determineMissingMetadataParent(EtlInfo EtlInfo, Connection srcConn, Connection destConn)
			throws MissingParentException, DBException {
		TableConfiguration dstConf = EtlInfo.getDstConf().getTableDataDestination();

		EtlDatabaseObject dstRecord = EtlInfo.getTransformedObject();

		for (ParentTable refInfo : dstConf.getParentRefInfo()) {
			Object oParentId;

			if (!refInfo.isMetadata()) {
				continue;
			}

			oParentId = dstRecord.getParentValue(refInfo.getChildFieldName());

			if (oParentId != null) {
				Integer parentId = (Integer) oParentId;

				EtlDatabaseObject parent = DatabaseObjectDAO.getByOid(refInfo,
						Oid.fastCreate(refInfo.getParentColumnOnSimpleMapping(), parentId), destConn);

				if (parent == null) {
					throw new MissingParentException(dstRecord, parentId, refInfo.getTableName(),
							EtlInfo.getDstConf().getOriginAppLocationCode(), refInfo, null);
				}
			}
		}
	}

	public static EtlInfo initEtlRecord(EtlProcessor processor, EtlDatabaseObject srcObject,
			EtlDatabaseObject destObject) {

		return new EtlInfo(srcObject, destObject, processor);
	}

	public static EtlInfo fastCreateForRecordAlradyLoadedWithDstData(EtlProcessor etlProcessor,
			EtlDatabaseObject srcObj, EtlDatabaseObject dstObj) {

		EtlInfo inf = new EtlInfo(srcObj, dstObj, etlProcessor);

		Object relatedConf = dstObj.getRelatedConfiguration();

		EtlDestinationConfiguration dstConf = relatedConf instanceof EtlDestinationConfiguration
				? (EtlDestinationConfiguration) relatedConf
				: ((DestinationDataConfiguration) relatedConf).getMainDestination();

		for (Field f : dstObj.getFields()) {

			try {
				FieldsMapping map = dstConf.getMappingUsingDstField(f.getName());

				f.setTransformingInfo(new FieldTransformingInfo(map, f.getValue(), dstConf));
			} catch (FieldsMappingException e) {
			}
		}

		return inf;
	}

}
