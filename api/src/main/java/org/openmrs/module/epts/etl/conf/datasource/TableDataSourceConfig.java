package org.openmrs.module.epts.etl.conf.datasource;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.openmrs.module.epts.etl.conf.AbstractTableConfiguration;
import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.DataSourceSide;
import org.openmrs.module.epts.etl.conf.interfaces.EtlAdditionalDataSource;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlSrcConf;
import org.openmrs.module.epts.etl.conf.interfaces.JoinableEntity;
import org.openmrs.module.epts.etl.conf.interfaces.MainJoiningEntity;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.types.ConditionClauseScope;
import org.openmrs.module.epts.etl.conf.types.JoinType;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader;
import org.openmrs.module.epts.etl.controller.conf.tablemapping.FieldsMapping;
import org.openmrs.module.epts.etl.etl.processor.EtlProcessor;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

/**
 * Represents a source table configuration. A {@link TableDataSourceConfig} is
 * used as an auxiliary extraction table as well as an extra data source
 */
public class TableDataSourceConfig extends AbstractTableConfiguration
		implements EtlAdditionalDataSource, JoinableEntity, MainJoiningEntity, EtlSrcConf {

	private List<FieldsMapping> joinFields;

	private String joinExtraCondition;

	private List<AuxExtractTable> auxExtractTable;

	/*
	 * Defines the type of SQL join used to link the extra table with the main
	 * table. The supported values are INNER, LEFT, or RIGHT. If this property is
	 * not specified, the default join type is LEFT. When the join type is set to
	 * INNER, the ETL process will skip the main record if no matching record is
	 * found in the extra table.
	 */
	private JoinType joinType;

	private ConditionClauseScope joinExtraConditionScope;

	private Boolean joinFieldsAlredyLoaded;

	public TableDataSourceConfig() {
		this.joinExtraConditionScope = ConditionClauseScope.JOIN_CLAUSE;
		this.joinType = JoinType.LEFT;
	}

	public List<FieldsMapping> getJoinFields() {
		return this.joinFields;
	}

	public void setJoinFields(List<FieldsMapping> joinFields) {
		this.joinFields = joinFields;
	}

	public String getJoinExtraCondition() {
		return this.joinExtraCondition;
	}

	public void setJoinExtraCondition(String joinExtraCondition) {
		this.joinExtraCondition = joinExtraCondition;
	}

	public List<AuxExtractTable> getAuxExtractTable() {
		return this.auxExtractTable;
	}

	public void setAuxExtractTable(List<AuxExtractTable> auxExtractTable) {
		this.auxExtractTable = auxExtractTable;
	}

	public JoinType getJoinType() {
		return this.joinType;
	}

	public void setJoinType(JoinType joinType) {
		this.joinType = joinType;
	}

	@Override
	public ConditionClauseScope getJoinExtraConditionScope() {
		return this.joinExtraConditionScope;
	}

	@Override
	public void setJoinExtraConditionScope(ConditionClauseScope joinExtraConditionScope) {
		this.joinExtraConditionScope = joinExtraConditionScope;
	}

	@Override
	public List<? extends JoinableEntity> getJoiningTable() {
		return this.getAuxExtractTable();
	}

	@Override
	@SuppressWarnings("unchecked")
	public void setJoiningTable(List<? extends JoinableEntity> joiningTable) {
		this.setAuxExtractTable((List<AuxExtractTable>) joiningTable);
	}

	@Override
	public Boolean isRequired() {
		return this.joinType.isInnerJoin();
	}

	@Override
	public PrimaryDataSourceConfiguration getRelatedPrimaryDataSource() {
		return (PrimaryDataSourceConfiguration) super.getParentConf();
	}

	@Override
	public void setRelatedPrimaryDataSource(PrimaryDataSourceConfiguration primaryDataSource) {
		super.setParentConf(primaryDataSource);
	}

	@Override
	public EtlConfiguration getRelatedEtlConf() {

		try {
			return this.getParentConf().getRelatedEtlConf();
		} catch (Exception e) {
			throw e;
		}
	}

	@Override
	public void setExtraConditionForExtract(String extraConditionForExtract) {

		if (extraConditionForExtract != null) {
			throw new ForbiddenOperationException(
					"Forbiden method for auxExtractTable(" + this + ") please use joinExtraCondition parameter!!!");
		}
	}

	@Override
	public String getName() {
		return super.getTableName();
	}

	@Override
	public DBConnectionInfo getRelatedConnInfo() {
		return this.getRelatedPrimaryDataSource().getRelatedConnInfo();
	}

	@Override
	public Boolean isGeneric() {
		return Boolean.FALSE;
	}

	@Override
	public TableConfiguration getJoiningEntity() {
		return this.getRelatedPrimaryDataSource().requireJdbc();
	}

	@Override
	public MainJoiningEntity getMainExtractTable() {
		return this.getRelatedPrimaryDataSource().requireJdbc();
	}

	@Override
	public void setMainExtractTable(MainJoiningEntity mainJoiningTable) {
		this.setParentConf(mainJoiningTable);
	}

	@Override
	public Boolean isJoinable() {
		return Boolean.TRUE;
	}

	@Override
	public Boolean isMainJoiningEntity() {
		return Boolean.TRUE;
	}

	@Override
	public String getCondition() {
		return null;
	}

	@Override
	public void init(EtlDataConfiguration relatedParent, EtlDatabaseObject etlSchemaObject, Connection srcConn,
			Connection dstConn) throws DBException {

		super.init(relatedParent, etlSchemaObject, srcConn, dstConn);

		if (this.auxExtractTable != null) {

			for (AuxExtractTable aux : this.auxExtractTable) {
				aux.init(this, etlSchemaObject, srcConn, dstConn);
			}
		}
	}

	@Override
	public Boolean doNotUseAsDatasource() {
		return Boolean.FALSE;
	}

	@Override
	public synchronized void fullLoad(Connection conn) throws DBException {

		if (super.isFullLoaded()) {
			return;
		}

		this.tryToGenerateTableAlias(this.getRelatedEtlConf());

		super.fullLoad(conn);
	}

	@Override
	public String getQuery() {
		String condition = super.generateConditionsFields(null, this.joinFields, this.joinExtraCondition);

		return this.generateSelectFromQuery() + " WHERE " + condition;
	}

	@Override
	public EtlDatabaseObject loadRelatedSrcObject(EtlProcessor processor, EtlDatabaseObject srcObject,
			EtlDatabaseObject dstObject, List<EtlDatabaseObject> avaliableSrcObjects, ConnectorRecordReader<?> reader)
			throws DBException {
		Connection srcConn = reader.unwrap(Connection.class);
		List<EtlDatabaseObject> list;

		if (!this.isPrepared()) {
			this.prepare(avaliableSrcObjects, srcConn);
		}

		list = this.getDefaultPreparedQuery().query(this.getRelatedEtlConf(), processor, srcObject, dstObject,
				avaliableSrcObjects, srcConn);

		if (utilities.listHasNoElement(list)) {
			return null;
		}

		if (utilities.arrayHasMoreThanOneElements(list)) {
			this.logWarn(
					"The datasource (" + this.getName() + ") returned more than one src objects for src: " + srcObject);
		}

		return list.get(0);
	}

	public String generateJoinCondition() {
		return super.generateJoinCondition(this.getRelatedPrimaryDataSource().requireJdbc(), this.joinFields,
				this.joinExtraCondition);
	}

	@Override
	public void loadOwnElements(EtlDatabaseObject schemaInfo, Connection conn) throws DBException {
		super.loadOwnElements(schemaInfo, conn);

		this.loadJoinElements(schemaInfo, DataSourceSide.OTHER_IS_DATA_SOURCE, conn);
		this.loadAlias();

		this.tryToLoadAuxExtraJoinTable(schemaInfo, conn);
	}

	@Override
	public MainJoiningEntity parseToJoining() throws ForbiddenOperationException {
		return this;
	}

	@Override
	public JoinableEntity parseToJoinable() throws ForbiddenOperationException {
		return this;
	}

	public void clone(TableDataSourceConfig toCloneFrom, PrimaryDataSourceConfiguration relatedPrimaryDataSource,
			EtlDatabaseObject schemaInfoSrc, Connection conn) throws DBException {
		super.clone(toCloneFrom, relatedPrimaryDataSource, schemaInfoSrc, conn);

		this.setJoinFields(toCloneFrom.getJoinFields());
		this.setJoinExtraCondition(this.getJoinExtraCondition());
		this.setRelatedPrimaryDataSource(relatedPrimaryDataSource);
		this.setJoinExtraConditionScope(toCloneFrom.getJoinExtraConditionScope());
		this.setResource(toCloneFrom.getResource() == null ? null : toCloneFrom.getResource().copy());

		if (toCloneFrom.hasAuxExtractTable()) {
			this.setAuxExtractTable(
					AuxExtractTable.cloneAll(toCloneFrom.getAuxExtractTable(), this, schemaInfoSrc, conn));
		}

		this.setJoinType(toCloneFrom.getJoinType());
	}

	@Override
	public void tryToLoadSchemaInfo(EtlDatabaseObject schemaInfoSrc, Connection conn)
			throws ForbiddenOperationException, DBException {
		super.tryToLoadSchemaInfo(schemaInfoSrc, conn);

		if (this.hasAuxExtractTable()) {

			for (AuxExtractTable tab : this.getAuxExtractTable()) {
				tab.tryToLoadSchemaInfo(schemaInfoSrc, conn);
			}
		}
	}

	@Override
	public void tryToReplacePlaceholdersOnOwnElements(EtlDatabaseObject schemaInfoSrc) {
		FieldsMapping.tryToReplacePlaceholders(this.getJoinFields(), schemaInfoSrc);

		this.setJoinExtraCondition(utilities.tryToReplacePlaceholders(this.getJoinExtraCondition(), schemaInfoSrc));

		AuxExtractTable.tryToReplacePlaceholders(this.getAuxExtractTable(), schemaInfoSrc);

	}

	@Override
	public Map<String, Object> retrieveAllAvailableTemplateParameters() {
		return EtlAdditionalDataSource.super.retrieveAllAvailableTemplateParameters();
	}

	@Override
	public boolean joinFieldsAlredyLoaded() {
		return isTrue(this.joinFieldsAlredyLoaded);
	}

	@Override
	public void markJoinFieldAsLoaded() {
		this.joinFieldsAlredyLoaded = true;
	}

	public static List<TableDataSourceConfig> cloneAll(List<TableDataSourceConfig> allToCloneFrom,
			PrimaryDataSourceConfiguration relatedPrimaryDataSource, EtlDatabaseObject schemaInfoSrc, Connection conn)
			throws DBException {

		List<TableDataSourceConfig> allCloned = null;

		if (utilities.listHasElement(allToCloneFrom)) {
			allCloned = new ArrayList<>(allToCloneFrom.size());

			for (TableDataSourceConfig aux : allToCloneFrom) {
				TableDataSourceConfig cloned = new TableDataSourceConfig();

				cloned.clone(aux, relatedPrimaryDataSource, schemaInfoSrc, conn);

				allCloned.add(cloned);
			}
		}

		return allCloned;
	}

	public static void tryToReplacePlaceholders(List<TableDataSourceConfig> extraTableDataSource,
			EtlDatabaseObject schemaInfoSrc) {

		if (utilities.listHasElement(extraTableDataSource)) {

			for (TableDataSourceConfig a : extraTableDataSource) {
				a.tryToReplacePlaceholders(schemaInfoSrc);
			}
		}
	}
}
