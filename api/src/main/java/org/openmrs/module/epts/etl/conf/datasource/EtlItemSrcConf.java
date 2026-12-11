package org.openmrs.module.epts.etl.conf.datasource;

import java.sql.Connection;
import java.util.List;

import org.openmrs.module.epts.etl.conf.JdbcTableDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.EtlItemConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.JoinableEntity;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

/**
 * This class represent a table which can act as source of
 * {@link JdbcTablePrimaryDataSourceConfiguration} or
 * {@link JdbcTableDestinationConfiguration}. This allow the dynamic
 * configuration of {@link EtlItemConfiguration}
 */
public class EtlItemSrcConf extends JdbcTablePrimaryDataSourceConfiguration {

	private List<AuxExtractTable> auxExtractTable;

	private EtlItemConfiguration relatedItemConf;

	public List<AuxExtractTable> getAuxExtractTable() {
		return this.auxExtractTable;
	}

	public void setAuxExtractTable(List<AuxExtractTable> auxExtractTable) {
		this.auxExtractTable = auxExtractTable;
	}

	public EtlItemConfiguration getRelatedItemConf() {
		return this.relatedItemConf;
	}

	public void setRelatedItemConf(EtlItemConfiguration relatedItemConf) {
		this.relatedItemConf = relatedItemConf;
	}

	@Override
	public Boolean isGeneric() {
		return false_();
	}

	@Override
	public EtlItemConfiguration getParentConf() {
		return this.relatedItemConf;
	}

	@Override
	public DBConnectionInfo getRelatedConnInfo() {
		return this.getRelatedItemConf().getSrcConnInfo();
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
	public Boolean isJoinable() {
		return false_();
	}

	@Override
	public void loadOwnElements(EtlDatabaseObject schemaInfo, Connection conn) throws DBException {
		this.tryToLoadAuxExtraJoinTable(schemaInfo, conn);

		this.setFullLoaded(true);
	}

	@Override
	public Boolean doNotUseAsDatasource() {
		return false_();
	}

	@Override
	public JoinableEntity parseToJoinable() throws ForbiddenOperationException {
		throw new ForbiddenOperationException("Not joinable entity!!!");
	}
}
