package org.openmrs.module.epts.etl.conf;

import java.sql.Connection;
import java.util.List;

import org.openmrs.module.epts.etl.conf.types.ConflictResolutionType;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.etl.model.stage.EtlStageAreaObject;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.pojo.generic.GenericDatabaseObject;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

/**
 * Represents any table related to etl configuration. Ex:
 * "table_operation_progress_info", "inconsistence_info"
 */
public class EtlConfigurationTableConf extends AbstractTableConfiguration {

	private List<EtlConfigurationTableConf> parentTables;
	private EtlConfiguration relatedEtlConf;

	public EtlConfigurationTableConf(String tableName, EtlConfiguration relatedEtlConf) {
		super.setTableName(tableName);

		this.relatedEtlConf = relatedEtlConf;
		/*
		 * ETL configuration and Stage Area tables belong to the ETL state database,
		 * which is currently backed by the source side. These descriptors are created
		 * outside the regular source configuration tree, so their side cannot be
		 * inherited during EtlItemConfiguration initialization.
		 */
		super.setEtlSide(EtlSide.SRC);

		super.setSchema(this.getSyncStageSchema());

		super.setOnConflict(ConflictResolutionType.KEEP_EXISTING);

		super.setEtlRecordClass(EtlStageAreaObject.class);
	}

	public List<EtlConfigurationTableConf> getParentTables() {
		return this.parentTables;
	}

	public void setParentTables(List<EtlConfigurationTableConf> parentTables) {
		this.parentTables = parentTables;
	}

	@Override
	public EtlConfiguration getRelatedEtlConf() {
		return this.relatedEtlConf;
	}

	public void setRelatedEtlConf(EtlConfiguration relatedEtlConf) {
		this.relatedEtlConf = relatedEtlConf;
	}

	@Override
	public Boolean isGeneric() {
		return false_();
	}

	@Override
	public DBConnectionInfo getRelatedConnInfo() {
		return this.relatedEtlConf.getStageConnInfo();
	}

	@Override
	public String getName() {
		return this.getTableAlias() != null ? this.getTableAlias() : super.getTableName();
	}

	@Override
	public String getQuery() {
		return null;
	}

	public boolean isSrcStageTable() {
		return this.getTableName().endsWith(STAGE_TABLE_SRC_SUFIX);
	}

	@Override
	public Class<? extends EtlDatabaseObject> generateEtlRecordClass(EtlSide side) throws ForbiddenOperationException {
		return GenericDatabaseObject.class;
	}

	@Override
	public Connection resolveConnection(Connection conn) throws DBException {
		return this.relatedEtlConf.toStageConnection(conn);
	}

	@Override
	public void fullLoad(Connection conn) throws DBException {
		super.setIgnorableFields(utilities.parseToList("creation_date"));

		super.fullLoad(this.resolveConnection(conn));
	}

	@Override
	public void loadOwnElements(EtlDatabaseObject schemaInfo, Connection conn) throws DBException {

	}

	@Override
	public void generateRelatedPojoClass(EtlSide app, Boolean fullClass) {
		// TODO Auto-generated method stub

	}

	@Override
	public void tryToReplacePlaceholdersOnOwnElements(EtlDatabaseObject schemaInfoSrc) {
		// TODO Auto-generated method stub

	}
}
