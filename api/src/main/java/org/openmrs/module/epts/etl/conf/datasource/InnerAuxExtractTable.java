package org.openmrs.module.epts.etl.conf.datasource;

import java.sql.Connection;
import java.util.List;

import org.openmrs.module.epts.etl.conf.AbstractTableConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataSource;
import org.openmrs.module.epts.etl.conf.interfaces.EtlSrcConf;
import org.openmrs.module.epts.etl.conf.interfaces.JoinableEntity;
import org.openmrs.module.epts.etl.conf.interfaces.MainJoiningEntity;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.types.ConditionClauseScope;
import org.openmrs.module.epts.etl.conf.types.JoinType;
import org.openmrs.module.epts.etl.controller.conf.tablemapping.FieldsMapping;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

/**
 * Represents an inner auxiliary table for data extraction. A
 * {@link InnerAuxExtractTable} is used as an auxiliary extraction table for an
 * {@link AuxExtractTable}
 */
public class InnerAuxExtractTable extends AbstractTableConfiguration
		implements JoinableEntity, EtlDataSource, EtlSrcConf {

	private List<FieldsMapping> joinFields;

	private String joinExtraCondition;

	private ConditionClauseScope joinExtraConditionScope;

	/*
	 * The join type between this additional src table with the main src table. It
	 * could be INNER or LEFT. If empty, a INNER join will be applied if the main
	 * table has only one additional src, and will be LEFT join if there are more
	 * than one additional src tables
	 */
	private JoinType joinType;

	private AuxExtractTable mainExtractTable;

	private Boolean doNotUseAsDatasource;

	private Boolean joinFieldsAlredyLoaded;

	public InnerAuxExtractTable() {
		this.joinExtraConditionScope = ConditionClauseScope.JOIN_CLAUSE;
	}

	@Override
	public List<FieldsMapping> getJoinFields() {
		return this.joinFields;
	}

	@Override
	public void setJoinFields(List<FieldsMapping> joinFields) {
		this.joinFields = joinFields;
	}

	@Override
	public String getJoinExtraCondition() {
		return this.joinExtraCondition;
	}

	@Override
	public void setJoinExtraCondition(String joinExtraCondition) {
		this.joinExtraCondition = joinExtraCondition;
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
	public JoinType getJoinType() {
		return this.joinType;
	}

	@Override
	public void setJoinType(JoinType joinType) {
		this.joinType = joinType;
	}

	public AuxExtractTable getMainExtractTable() {
		return this.mainExtractTable;
	}

	@Override
	public void setMainExtractTable(MainJoiningEntity mainJoiningTable) {
		this.mainExtractTable = (AuxExtractTable) mainJoiningTable;
	}

	public Boolean isDoNotUseAsDatasource() {
		return isTrue(this.doNotUseAsDatasource);
	}

	public void setDoNotUseAsDatasource(Boolean doNotUseAsDatasource) {
		this.doNotUseAsDatasource = doNotUseAsDatasource;
	}

	@Override
	public Boolean isGeneric() {
		return false_();
	}

	@Override
	public DBConnectionInfo getRelatedConnInfo() {
		return this.mainExtractTable.getRelatedConnInfo();
	}

	@Override
	public TableConfiguration getJoiningEntity() {
		return this.mainExtractTable;
	}

	@Override
	public Boolean isMainJoiningEntity() {
		return false_();
	}

	@Override
	public String getName() {
		return this.getTableName();
	}

	@Override
	public String getQuery() {
		return null;
	}

	@Override
	public Boolean doNotUseAsDatasource() {
		return this.isDoNotUseAsDatasource();
	}

	@Override
	public void loadOwnElements(EtlDatabaseObject schemaInfo, Connection conn) throws DBException {
	}

	@Override
	public MainJoiningEntity parseToJoining() throws ForbiddenOperationException {
		throw new ForbiddenOperationException("Not joining entity!!!");
	}

	public void clone(InnerAuxExtractTable toCloneFrom, AuxExtractTable relatedMainExtractTable,
			EtlDatabaseObject schemaInfoSrc, Connection conn) throws DBException {
		super.clone(toCloneFrom, relatedMainExtractTable, schemaInfoSrc, conn);

		this.setJoinFields(toCloneFrom.getJoinFields());
		this.setJoinExtraCondition(toCloneFrom.getJoinExtraCondition());
		this.setJoinType(toCloneFrom.getJoinType());
		this.setMainExtractTable(relatedMainExtractTable);
		this.setDoNotUseAsDatasource(toCloneFrom.isDoNotUseAsDatasource());
		this.setJoinExtraConditionScope(toCloneFrom.getJoinExtraConditionScope());
	}

	@Override
	public void tryToReplacePlaceholdersOnOwnElements(EtlDatabaseObject schemaInfoSrc) {
		FieldsMapping.tryToReplacePlaceholders(this.getJoinFields(), schemaInfoSrc);

		this.setJoinExtraCondition(utilities.tryToReplacePlaceholders(this.getJoinExtraCondition(), schemaInfoSrc));
	}

	@Override
	public boolean joinFieldsAlredyLoaded() {
		return isTrue(this.joinFieldsAlredyLoaded);
	}

	@Override
	public void markJoinFieldAsLoaded() {
		this.joinFieldsAlredyLoaded = true;
	}

	public static void tryToReplacePlaceholders(List<InnerAuxExtractTable> auxExtractTable,
			EtlDatabaseObject schemaInfoSrc) {

		if (auxExtractTable != null) {

			for (InnerAuxExtractTable i : auxExtractTable) {
				i.tryToReplacePlaceholders(schemaInfoSrc);
			}
		}
	}
}
