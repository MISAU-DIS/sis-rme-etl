package org.openmrs.module.epts.etl.conf;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.openmrs.module.epts.etl.conf.datasource.PrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.destination.DestinationDataConfiguration;
import org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataSource;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDstConf;
import org.openmrs.module.epts.etl.conf.interfaces.EtlItemConfigurationComponent;
import org.openmrs.module.epts.etl.conf.interfaces.EtlTransformTarget;
import org.openmrs.module.epts.etl.conf.interfaces.ParentTable;
import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.conf.types.ActionOnLoad;
import org.openmrs.module.epts.etl.conf.types.EtlDstType;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.conf.types.FieldMappingResolutionStrategy;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorWriteMode;
import org.openmrs.module.epts.etl.controller.conf.tablemapping.FieldsMapping;
import org.openmrs.module.epts.etl.etl.processor.transformer.DefaultRecordTransformer;
import org.openmrs.module.epts.etl.etl.processor.transformer.EtlRecordTransformer;
import org.openmrs.module.epts.etl.etl.processor.transformer.ParentOnDemandLoadTransformer;
import org.openmrs.module.epts.etl.exceptions.DatabaseResourceDoesNotExists;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.exceptions.RequireJdbcException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;

import com.fasterxml.jackson.annotation.JsonIgnore;

public class JdbcTableDestinationConfiguration extends AbstractTableConfiguration implements EtlDataSource, EtlDstConf,
		EtlTransformTarget, EtlItemConfigurationComponent, DestinationDataConfiguration {

	private Boolean automaticalyGenerated;

	private EtlDstType dstType;

	private Boolean inMemoryTable;

	@JsonIgnore
	private EtlDestinationConfiguration parentDestination;

	public JdbcTableDestinationConfiguration() {
		this.setEtlSide(EtlSide.DST);
	}

	public JdbcTableDestinationConfiguration(String tableName) {
		this();

		super.setTableName(tableName);
	}

	public Boolean isAutomaticalyGenerated() {
		return isTrue(this.automaticalyGenerated);
	}

	public void setAutomaticalyGenerated(Boolean automaticalyGenerated) {
		this.automaticalyGenerated = automaticalyGenerated;
	}

	public EtlDstType getDstType() {
		return this.dstType;
	}

	public void setDstType(EtlDstType dstType) {
		this.dstType = dstType;
	}

	public Boolean isInMemoryTable() {
		return isTrue(this.inMemoryTable);
	}

	public void setInMemoryTable(Boolean inMemoryTable) {
		this.inMemoryTable = inMemoryTable;
	}

	@Override
	public void setParentDestination(EtlDestinationConfiguration parentDestination) {
		this.parentDestination = parentDestination;
	}

	@Override
	public ActionOnEtlIssue getIncompleteMappingBehavior() {
		return this.logicalDestination().getIncompleteMappingBehavior();
	}

	public void setIncompleteMappingBehavior(ActionOnEtlIssue incompleteMappingBehavior) {
		this.logicalDestination().setIncompleteMappingBehavior(incompleteMappingBehavior);
	}

	public Boolean getAllowDuplicateDestinationMappings() {
		return this.logicalDestination().getAllowDuplicateDestinationMappings();
	}

	public void setAllowDuplicateDestinationMappings(Boolean allowDuplicateDestinationMappings) {
		this.logicalDestination().setAllowDuplicateDestinationMappings(allowDuplicateDestinationMappings);
	}

	public ActionOnEtlIssue getOnMissingRequiredSrcObject() {
		return this.logicalDestination().getOnMissingRequiredSrcObject();
	}

	public void setOnMissingRequiredSrcObject(ActionOnEtlIssue onMissingRequiredSrcObject) {
		this.logicalDestination().setOnMissingRequiredSrcObject(onMissingRequiredSrcObject);
	}

	public ActionOnEtlIssue getUnmappedFieldBehavior() {
		return this.logicalDestination().getUnmappedFieldBehavior();
	}

	public void setUnmappedFieldBehavior(ActionOnEtlIssue onMissingMapping) {

		this.logicalDestination().setUnmappedFieldBehavior(onMissingMapping);
	}

	@Override
	public String getCondition() {
		return this.applyCondition();
	}

	public Boolean getIgnoreNoDstIssue() {
		return this.logicalDestination().getIgnoreNoDstIssue();
	}

	public void setIgnoreNoDstIssue(Boolean ignoreNoDstIssue) {
		this.logicalDestination().setIgnoreNoDstIssue(ignoreNoDstIssue);
	}

	public Boolean getUseAsDataSource() {
		return this.logicalDestination().getUseAsDataSource();
	}

	public void setUseAsDataSource(Boolean useAsDataSource) {
		this.logicalDestination().setUseAsDataSource(useAsDataSource);
	}

	public ActionOnEtlIssue getOnMultipleDataSourceWithSameName() {
		return this.logicalDestination().getOnMultipleDataSourceWithSameName();
	}

	public void setOnMultipleDataSourceWithSameName(ActionOnEtlIssue onMultipleDataSourceWithSameName) {
		this.logicalDestination().setOnMultipleDataSourceWithSameName(onMultipleDataSourceWithSameName);
	}

	public ActionOnEtlIssue getOnMultipleDataSourceForSameMapping() {
		return this.logicalDestination().getOnMultipleDataSourceForSameMapping();
	}

	public void setOnMultipleDataSourceForSameMapping(ActionOnEtlIssue onMultipleDataSourceForSameMapping) {
		this.logicalDestination().setOnMultipleDataSourceForSameMapping(onMultipleDataSourceForSameMapping);
	}

	public Boolean isLoadedDataSourceInfo() {
		return this.logicalDestination().isLoadedDataSourceInfo();
	}

	public Boolean getLoadedDataSourceInfo() {
		return this.logicalDestination().getLoadedDataSourceInfo();
	}

	public void setLoadedDataSourceInfo(Boolean loadedDataSourceInfo) {
		this.logicalDestination().setLoadedDataSourceInfo(loadedDataSourceInfo);
	}

	public Boolean isDoNotUseSrcConfAsDataSource() {
		return this.getPrimaryDataSource().doNotUseAsDatasource();
	}

	public String getApplyCondition() {
		return this.logicalDestination().getApplyCondition();
	}

	public void setSrcObjectCondition(String applyCondition) {
		this.logicalDestination().setApplyCondition(applyCondition);
	}

	public Boolean isIncludeAllFieldsFromDataSource() {
		return this.logicalDestination().getIncludeAllFieldsFromDataSource();
	}

	public void setIncludeAllFieldsFromDataSource(Boolean includeAllFieldsFromDataSource) {
		this.logicalDestination().setIncludeAllFieldsFromDataSource(includeAllFieldsFromDataSource);
	}

	public EtlRecordTransformer getTransformerInstance() {
		return this.logicalDestination().getTransformerInstance();
	}

	public void setTransformerInstance(EtlRecordTransformer transformerInstance) {
		this.logicalDestination().setTransformerInstance(transformerInstance);
	}

	public String getTransformer() {
		return this.logicalDestination().getTransformer();
	}

	public void setTransformer(String transformer) {
		this.logicalDestination().setTransformer(transformer);
	}

	public List<List<FieldsMapping>> getGeneratedJoinFields() {
		return this.logicalDestination().getGeneratedJoinFields();
	}

	public void setGeneratedJoinFields(List<List<FieldsMapping>> generatedJoinFields) {
		this.logicalDestination().setGeneratedJoinFields(generatedJoinFields);
	}

	public List<String> getPreferredDataSource() {
		return this.logicalDestination().getPreferredDataSource();
	}

	public void setPreferredDataSource(List<String> preferredDataSource) {
		this.logicalDestination().setPreferredDataSource(preferredDataSource);
	}

	public List<FieldsMapping> getJoinFields() {
		return this.logicalDestination().getJoinFields();
	}

	public void setJoinFields(List<FieldsMapping> joinFields) {
		this.logicalDestination().setJoinFields(joinFields);
	}

	@Override
	public Boolean isGeneric() {
		return Boolean.FALSE;
	}

	public List<FieldsMapping> getMapping() {
		return this.logicalDestination().getMapping();
	}

	public void setMapping(List<FieldsMapping> manualFieldsMapping) {
		this.logicalDestination().setMapping(manualFieldsMapping);
	}

	public List<FieldsMapping> getAllMapping() {
		return this.logicalDestination().getAllMapping();
	}

	public void setAllMapping(List<FieldsMapping> allMapping) {
		this.logicalDestination().setAllMapping(allMapping);
	}

	public List<String> getExcludedFields() {
		return this.logicalDestination().getExcludedFields();
	}

	public void setExcludedFields(List<String> excludedFields) {
		this.logicalDestination().setExcludedFields(excludedFields);
	}

	@Override
	public List<String> getIgnorableFields() {
		return this.logicalDestination().getIgnorableFields();
	}

	@Override
	public void setIgnorableFields(List<String> ignorableFields) {
		this.logicalDestination().setIgnorableFields(ignorableFields);
	}

	@Override
	public List<String> getPatchFields() {
		return this.logicalDestination().getPatchFields();
	}

	@Override
	public void setPatchFields(List<String> patchFields) {
		this.logicalDestination().setPatchFields(patchFields);
	}

	public Boolean getDisabled() {
		return this.logicalDestination().getDisabled();
	}

	@Override
	public Boolean isDisabled() {
		return this.logicalDestination().isDisabled();
	}

	@Override
	public void setDisabled(Boolean disabled) {
		this.logicalDestination().setDisabled(disabled);
	}

	public Boolean getFieldsMappingAlredyGenerated() {
		return this.logicalDestination().getFieldsMappingAlreadyGenerated();
	}

	public void setFieldsMappingAlredyGenerated(Boolean fieldsMappingAlredyGenerated) {
		this.logicalDestination().setFieldsMappingAlreadyGenerated(fieldsMappingAlredyGenerated);
	}

	public FieldMappingResolutionStrategy getMappingResolutionStrategy() {
		return this.logicalDestination().getMappingResolutionStrategy();
	}

	public void setMappingResolutionStrategy(FieldMappingResolutionStrategy mappingResolutionStrategy) {
		this.logicalDestination().setMappingResolutionStrategy(mappingResolutionStrategy);
	}

	@Override
	public List<EtlDataSource> getAllPrefferredDataSource() {
		return this.logicalDestination().getAllPrefferredDataSource();
	}

	@Override
	public void setAllPrefferredDataSource(List<EtlDataSource> ds) {
		this.logicalDestination().setAllPrefferredDataSource(ds);
	}

	@Override
	public List<EtlDataSource> getAllNotPrefferredDataSource() {
		return this.logicalDestination().getAllNotPrefferredDataSource();
	}

	@Override
	public void setAllNotPrefferredDataSource(List<EtlDataSource> ds) {
		this.logicalDestination().setAllNotPrefferredDataSource(ds);
	}

	public List<EtlDataSource> getAllAvaliableDataSource() {
		return this.logicalDestination().getAllAvaliableDataSource();
	}

	@Override
	public void setAllAvaliableDataSource(List<EtlDataSource> ds) {
		this.logicalDestination().setAllAvaliableDataSource(ds);
	}

	public PrimaryDataSourceConfiguration getPrimaryDataSource() {
		return this.getParentConf().getPrimaryDataSource();
	}

	@Override
	public EtlItemConfiguration getParentConf() {
		return (EtlItemConfiguration) super.getParentConf();
	}

	@Override
	public void setParentConf(EtlDataConfiguration parent) {
		super.setParentConf((EtlItemConfiguration) parent);
	}

	@Override
	public String getName() {
		return this.getTableAlias() != null ? this.getTableAlias() : this.getTableName();
	}

	@Override
	public String getQuery() {
		return null;
	}

	@Override
	public EtlItemConfiguration getParentEtlItemConf() {
		return this.getParentConf();
	}

	public ActionOnLoad getIdentifiedRecordAction() {
		return this.logicalDestination().getIdentifiedRecordAction();
	}

	public void setIdentifiedRecordAction(ActionOnLoad identifiedRecordAction) {
		this.logicalDestination().setIdentifiedRecordAction(identifiedRecordAction);
	}

	@Override
	public EtlDestinationConfiguration getMainDestination() {
		return this.parentDestination;
	}

	@Override
	public Set<ConnectorWriteMode> getSupportedWriteModes() {
		return EnumSet.allOf(ConnectorWriteMode.class);
	}

	private EtlDestinationConfiguration logicalDestination() {

		if (this.parentDestination == null) {
			throw new EtlConfException("JDBC table destination '" + super.getTableName()
					+ "' is not attached to an EtlDestinationConfiguration");
		}
		return this.parentDestination;
	}

	@Override
	public ActionOnEtlIssue inconsistencyBehavior() {
		return this.logicalDestination().inconsistencyBehavior();
	}

	@Override
	public Boolean allowDuplicateDestinationMappings() {
		return this.logicalDestination().allowDuplicateDestinationMappings();
	}

	public ActionOnEtlIssue onMissingRequiredSrcObject() {
		return this.logicalDestination().onMissingRequiredSrcObject();
	}

	@Override
	public EtlDatabaseObject getTargetDefaultObject(Connection srcConn, Connection dstConn) throws DBException {
		return this.logicalDestination().getTargetDefaultObject(srcConn, dstConn);
	}

	@Override
	public ActionOnEtlIssue unmappedFieldBehavior() {
		return this.getUnmappedFieldBehavior();
	}

	public Boolean ignoreNoDstIssue() {
		return this.logicalDestination().ignoreNoDstIssue();
	}

	@Override
	public Boolean useAsDataSource() {
		return this.logicalDestination().useAsDataSource();
	}

	public ActionOnEtlIssue onMultipleDataSourceWithSameName() {
		return this.logicalDestination().onMultipleDataSourceWithSameName();
	}

	public ActionOnEtlIssue onMultipleDataSourceForSameMapping() {
		return this.logicalDestination().onMultipleDataSourceForSameMapping();
	}

	/**
	 * Returns all destination configurations that:
	 * <ul>
	 * <li>belong to the same parent ETL item configuration;</li>
	 * <li>appear before this destination configuration;</li>
	 * <li>are configured to be used as transformation data sources.</li>
	 * </ul>
	 *
	 * <p>
	 * The returned list preserves the declaration order in the ETL configuration,
	 * allowing subsequent destination mappings to reference records produced by
	 * previously executed destination configurations.
	 *
	 * @param conn the database connection (currently unused)
	 * @return all preceding destination configurations that can be used as data
	 *         sources
	 */
	@Override
	public List<EtlTransformTarget> retrievePreviousDataSourceTargets() {
		return this.logicalDestination().retrievePreviousDataSourceTargets();
	}

	public Boolean hasParentDstConf() {
		return this.getPrimaryDataSource().getParentConf() instanceof EtlChildItemConfiguration;
	}

	public Boolean hasChildDstConf() {
		return this.getParentConf().hasChildItemConf();
	}

	public String applyCondition() {
		return this.logicalDestination().applyCondition();
	}

	public Boolean includeAllFieldsFromDataSource() {
		return this.isIncludeAllFieldsFromDataSource();
	}

	public Boolean hasTransformer() {
		return this.getTransformer() != null;
	}

	public Boolean useDefaultTransformer() {
		return this.getTransformerInstance() instanceof DefaultRecordTransformer;
	}

	public DBConnectionInfo getRelatedConnInfo() {
		ConnectorResource resource = super.getResolvedResource();

		if (resource == null || resource.getEndpoint() == null) {
			throw new RequireJdbcException(
					"The connector resource is not initialized for destination '" + this.getObjectName() + "'");
		}

		if (resource.getEndpoint().getType() != ConnectorType.JDBC) {
			throw new RequireJdbcException("Destination '" + this.getObjectName() + "' is not JDBC-backed");
		}
		return resource.getEndpoint().unwrap(DBConnectionInfo.class);
	}

	@Override
	public synchronized void fullLoad() throws DBException {
		OpenConnection conn = this.getRelatedConnInfo().openConnection(this);

		try {
			this.fullLoad(conn);
		} finally {
			this.finalizeConnection(conn, this);
		}
	}

	private List<EtlDataSource> avaliableDataSources() {
		List<EtlDataSource> dataSource = new ArrayList<>();

		dataSource.add(this.getPrimaryDataSource());

		if (this.getParentConf().getSource().hasAdditionalDataSource()) {
			dataSource.addAll(this.getParentConf().getSource().getAvailableAdditionalDataSources());
		}

		return dataSource;
	}

	@Override
	public synchronized void fullLoad(Connection conn) throws DBException {

		if (!this.isInMemoryTable()) {

			if (!this.hasManualMapPrimaryKeyOnField()) {
				super.setManualMapPrimaryKeyOnField(this.getRelatedEtlConf().getManualMapPrimaryKeyOnField());
			}

			super.fullLoad(conn);
		} else {

			try {
				this.setFieldsLoaded(true);

				this.loadDataSourceInfo(conn);

				if (this.hasMapping()) {
					this.setFields(
							FieldsMapping.parseAllToField(this.getMapping(), this, this.avaliableDataSources(), conn));

					if (this.includeAllFieldsFromDataSource()) {

						for (EtlField field : this.getPrimaryDataSource().getEtlFields()) {

							if (!this.containsField(field.getName())) {
								this.getFields().add(field);
								this.addMapping(FieldsMapping.converteFromEtlField(field, this, conn));
							}
						}
					}
				} else {
					this.setFields(EtlField.convertToSimpleFiled(this.getPrimaryDataSource().getEtlFields()));
				}

				if (this.getPrimaryDataSource().hasPK()) {

					if (this.containsAllFields(utilities
							.parseList(this.getPrimaryDataSource().getPrimaryKey().getFields(), Field.class))) {
						this.setPrimaryKey(
								(PrimaryKey) ((PrimaryKey) this.getPrimaryDataSource().getPrimaryKey()).clone());
					}
				}

				this.setPrimaryKeyInfoLoaded(true);

				if (!this.getPrimaryDataSource().getUniqueKeys().isEmpty()) {

					for (UniqueKeyInfo uk : this.getPrimaryDataSource().getUniqueKeys()) {

						if (this.containsAllFields(utilities.parseList(uk.getFields(), Field.class))) {

							if (this.hasUniqueKeys() && !this.getUniqueKeys().contains(uk)) {
								this.addUniqueKey(uk);
							}
						}
					}
				}

				this.setUniqueKeyInfoLoaded(true);

				this.setFullLoaded(true);
			} catch (CloneNotSupportedException e) {
				throw new EtlExceptionImpl(e);
			}

		}

	}

	/**
	 * Find a parent which with same name in src
	 * 
	 * @param dstParent the parent to find the correspondent one in the src
	 * @return the related parent in src
	 * @throws ForbiddenOperationException if the @param dstParent is not a parent
	 *                                     of this table or if it is not in the src
	 */
	public ParentTable findCorrespondentSrcParentConf(ParentTable dstParent) throws ForbiddenOperationException {
		List<ParentTable> parents = this.findAllRefToParent(dstParent.getTableName());

		if (!utilities.listHasElement(parents)) {
			throw new ForbiddenOperationException(
					"The table " + dstParent.getTableName() + " is not parent of " + this.getTableName());
		}

		parents = this.getPrimaryDataSource().requireJdbc().findAllRefToParent(dstParent.getTableName());

		if (!utilities.listHasElement(parents)) {
			throw new ForbiddenOperationException("The table " + dstParent.getTableName() + " is not parent of "
					+ this.getTableName() + " in the src");
		}

		return parents.get(0);
	}

	@Override
	public void loadOwnElements(EtlDatabaseObject schemaInfo, Connection conn) throws DBException {
		super.loadOwnElements(schemaInfo, conn);
	}

	public Boolean useSrcConfAsDataSource() {
		return !this.isDoNotUseSrcConfAsDataSource();
	}

	@Override
	public void loadDataSourceInfo(Connection conn) throws DBException {
		this.logicalDestination().loadDataSourceInfo(conn);
	}

	/**
	 * Generates SQL join condition between this destination table and its src table
	 * using the {@link #joinField}
	 * 
	 * @param sourceTableAlias      alias name for source table
	 * @param destinationTableAlias alias name for destination table
	 * @return the generated join condition based on {@link #joinField}
	 */
	@JsonIgnore
	public String generateJoinConditionWithSrc() {
		String fullCondition = "";

		String ownAlias = super.getTableAlias();
		String relatedTableAlias = this.getPrimaryDataSource().requireJdbc().getTableAlias();

		for (int outerConter = 0; outerConter < this.getGeneratedJoinFields().size(); outerConter++) {
			List<FieldsMapping> joindFields = this.getGeneratedJoinFields().get(outerConter);

			String currJoinCondition = "";

			for (int innerCounter = 0; innerCounter < joindFields.size(); innerCounter++) {

				if (innerCounter > 0) {
					currJoinCondition += " AND ";
				}

				// Force the alias to be from the sharedPk table
				if (this.useSharedPKKey() && !this.containsField(joindFields.get(innerCounter).getDstField())) {
					ownAlias = this.getSharedKeyRefInfo(null).getAlias();
				}

				if (this.getPrimaryDataSource().requireJdbc().useSharedPKKey()
						&& !this.getPrimaryDataSource().containsField(joindFields.get(innerCounter).getSrcField())) {
					relatedTableAlias = this.getPrimaryDataSource().requireJdbc().getSharedKeyRefInfo(null).getAlias();
				}

				currJoinCondition += ownAlias + "." + joindFields.get(innerCounter).getDstField() + " = "
						+ relatedTableAlias + "." + joindFields.get(innerCounter).getSrcField();
			}

			if (outerConter > 0) {
				fullCondition = "(" + fullCondition + ") OR (" + currJoinCondition + ")";
			} else {
				fullCondition = "(" + currJoinCondition + ")";
			}

		}

		if (!utilities.stringHasValue(fullCondition) && this.isMetadata()) {
			fullCondition = super.getTableAlias() + "." + super.getPrimaryKey().retrieveSimpleKeyColumnName() + " = "
					+ this.getPrimaryDataSource().requireJdbc().getTableAlias() + "."
					+ super.getPrimaryKey().retrieveSimpleKeyColumnName();
		}

		return fullCondition;
	}

	public Boolean hasJoinFields() {
		return utilities.listHasElement(this.getGeneratedJoinFields());
	}

	public Boolean hasMapping() {
		return utilities.listHasElement(this.getMapping());
	}

	public void clone(JdbcTableDestinationConfiguration toCloneFrom, EtlItemConfiguration relatedItemConf,
			EtlDatabaseObject schemaInfoSrc, Connection conn) throws DBException {

		super.clone(toCloneFrom, relatedItemConf, schemaInfoSrc, conn);
		this.setDstType(toCloneFrom.getDstType());
	}

	@Override
	public void tryToReplacePlaceholdersOnOwnElements(EtlDatabaseObject schemaInfoSrc) {
		// Transformation placeholders belong to EtlDestinationConfiguration.
	}

	@Override
	public boolean equals(Object obj) {
		boolean se = super.equals(obj);

		if (obj instanceof JdbcTableDestinationConfiguration && se) {
			JdbcTableDestinationConfiguration thisDstConf = (JdbcTableDestinationConfiguration) this;
			JdbcTableDestinationConfiguration otherDstConf = (JdbcTableDestinationConfiguration) obj;

			if (thisDstConf.hasAlias()) {
				return thisDstConf.getTableAlias().equals(otherDstConf.getTableAlias());
			} else if (otherDstConf.hasAlias()) {
				return otherDstConf.getTableAlias().equals(thisDstConf.getTableAlias());
			}

			if (thisDstConf.hasCondition()) {
				return thisDstConf.applyCondition().equals(otherDstConf.applyCondition());
			}

			if (otherDstConf.hasCondition()) {
				return otherDstConf.applyCondition().equals(thisDstConf.applyCondition());
			}
		}

		return se;
	}

	public void init(EtlItemConfiguration relatedItemConf, Connection srcConn, Connection dstConn) throws DBException {

		if (super.isInitialized()) {
			return;
		}

		synchronized (LOCK) {

			if (super.isInitialized()) {
				return;
			}

			if (!this.isInMemoryTable()) {
				super.init(relatedItemConf, relatedItemConf.getRelatedEtlSchemaObject(), srcConn, dstConn);

				if (this.hasAlias()) {
					this.setUsingManualDefinedAlias(true);

					this.getRelatedEtlConf().tryToAddToBusyTableAliasName(this.getTableAlias());
				}

				this.getRelatedEtlConf().addConfiguredTable(this);
				super.setInitialized(true);
			}
		}
	}

	public void ensureEtlStageTableExists(EtlCounter counter, Connection srcConn,
			DestinationConnectorConnections destinationConnections) throws DBException {
		Connection dstConn = destinationConnections.getIfJdbc(this);

		this.fullLoad(dstConn);
		// On-demand destinations may have skipped logical fullLoad during item loading.
		// Transformers must see the item's sources before their expressions are parsed.
		this.loadDataSourceInfo(srcConn);
		this.createRelatedDstSyncStage(srcConn);
		this.createRelatedSyncStageAreaDstUniqueKeysTable(srcConn);

		if (this.hasMapping()) {

			for (FieldsMapping map : this.getMapping()) {

				if (!map.hasTransformer()) {
					continue;
				}
				map.tryToLoadTransformer(this.logicalDestination());
				map.getTransformerInstance().init();
				map.getTransformerInstance().determineTransformerType();

				if (map.getTransformerType().isParentOnDemand()
						|| map.getTransformerType().isParentOnDemandWithDefaults()) {
					ParentOnDemandLoadTransformer onDemand = (ParentOnDemandLoadTransformer) map
							.getTransformerInstance();
					EtlItemConfiguration onDemandEtlConf;
					EtlOperationConfig defaultOperation;

					if (onDemand.getExistingParentItemConf() != null) {
						onDemand.getExistingParentItemConf().ensureEtlStageTableExists(counter,
								this.getParentConf().getRelatedEtlConf().getDefaultOperation(), srcConn);
					}

					onDemandEtlConf = onDemand.getOnDemandCreateParentItemConf();
					defaultOperation = this.getParentConf().getRelatedEtlConf().getDefaultOperation();
					onDemandEtlConf.ensureEtlStageTableExists(counter, defaultOperation, srcConn);
				}
			}
		}
	}

	@Override
	public Map<String, Object> retrieveAllAvailableTemplateParameters() {
		return EtlItemConfigurationComponent.super.retrieveAllAvailableTemplateParameters();
	}

	@Override
	public void tryToLoadSchemaInfo(EtlDatabaseObject schemaInfoSrc, Connection conn)
			throws DBException, ForbiddenOperationException, DatabaseResourceDoesNotExists {

		if (!this.isInMemoryTable()) {
			super.tryToLoadSchemaInfo(schemaInfoSrc, conn);
		}
	}

	@Override
	public FieldMappingResolutionStrategy mappingResolutionStrategy() {
		return this.logicalDestination().mappingResolutionStrategy();
	}

	@Override
	public String toString() {
		String str = super.toString();

		str += this.hasCondition() ? ", [applyCondition: " + this.getCondition() + "]" : "";

		return str;
	}

	public boolean executeUpdateOnIdentifiedRecordAction() {
		return this.logicalDestination().executeUpdateOnIdentifiedRecordAction();
	}

	public boolean executePatchUpdateOnIdentifiedRecordAction() {
		return this.logicalDestination().executePatchUpdateOnIdentifiedRecordAction();
	}

	public EtlDataSource findParentDataSource(ParentTable ref) {
		return this.logicalDestination().findParentDataSource(ref);
	}

	public boolean hasActionWhenRecordIdIsSet() {
		return this.getIdentifiedRecordAction() != null;
	}

	public static List<JdbcTableDestinationConfiguration> generateDefaultDstConf(final EtlItemConfiguration itemConf)
			throws DBException {

		synchronized (itemConf) {

			OpenConnection dstConn;

			if (!itemConf.hasDestinations()) {

				dstConn = itemConf.getRelatedEtlConf().openDstConn(itemConf);

				try {
					return createDefaultDstConf(itemConf, dstConn.getSchema(),
							itemConf.getRelatedEtlConf().getDefaultDstConnInfo());
				} catch (SQLException e) {
					throw new DBException(e);
				} finally {
					dstConn.finalizeConnection(itemConf);
				}
			} else {
				return null;
			}
		}
	}

	public static List<JdbcTableDestinationConfiguration> generateDefaultDstConf(final EtlItemConfiguration itemConf,
			DBConnectionInfo connectionInfo) {

		synchronized (itemConf) {
			return itemConf.hasDestinations() ? null
					: createDefaultDstConf(itemConf, connectionInfo.getSchema(), connectionInfo);
		}
	}

	private static List<JdbcTableDestinationConfiguration> createDefaultDstConf(EtlItemConfiguration itemConf,
			String schema, DBConnectionInfo connectionInfo) {
		var sourceTable = itemConf.getPrimaryDataSource().requireJdbc();
		JdbcTableDestinationConfiguration map = new JdbcTableDestinationConfiguration();

		map.setTableName(sourceTable.getTableName());
		map.setSchema(schema);
		map.setDstType(sourceTable.getDstType());
		map.setObservationDateFields(sourceTable.getObservationDateFields());
		map.setRemoveForbidden(sourceTable.isRemoveForbidden());
		map.setOnConflict(sourceTable.onConflict());
		map.setWinningRecordFieldsInfo(sourceTable.getWinningRecordFieldsInfo());
		map.setManualMapPrimaryKeyOnField(sourceTable.getManualMapPrimaryKeyOnField());
		map.setAutomaticalyGenerated(true);
		map.setParentConf(itemConf);
		return utilities.parseToList(map);
	}

	public static List<JdbcTableDestinationConfiguration> cloneAll(
			List<JdbcTableDestinationConfiguration> allToCloneFrom, EtlItemConfiguration relatedItemConf,
			EtlDatabaseObject schemaInfoSrc, Connection conn) throws DBException {

		List<JdbcTableDestinationConfiguration> allCloned = null;

		if (utilities.listHasElement(allToCloneFrom)) {
			allCloned = new ArrayList<>(allToCloneFrom.size());

			for (JdbcTableDestinationConfiguration aux : allToCloneFrom) {
				JdbcTableDestinationConfiguration cloned = new JdbcTableDestinationConfiguration();

				cloned.setIgnoreMissingParameters(true);
				cloned.clone(aux, relatedItemConf, schemaInfoSrc, conn);

				allCloned.add(cloned);
			}
		}

		return allCloned;
	}
}
