package org.openmrs.module.epts.etl.conf.datasource;

import java.sql.Connection;
import java.util.List;

import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.controller.OperationController;
import org.openmrs.module.epts.etl.engine.AbstractEtlSearchParams;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.SearchClauses;
import org.openmrs.module.epts.etl.model.base.VOLoaderHelper;
import org.openmrs.module.epts.etl.utilities.db.SQLUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;
import org.openmrs.module.epts.etl.utilities.db.dialect.SqlIdentifiers;

/**
 * This search params allow the count query in multi-thread in a
 * {@link PreparedQuery}
 */
public class PreparedCountQuerySearchParams extends AbstractEtlSearchParams<EtlDatabaseObject> {

	PreparedQuery preparedQuery;

	public PreparedCountQuerySearchParams(PreparedQuery preparedQuery, IntervalExtremeRecord a) {
		super(null, null);

		this.preparedQuery = preparedQuery;
	}

	public PreparedQuery getPreparedQuery() {
		return this.preparedQuery;
	}

	public TableConfiguration getMainTableConf() {
		return this.getPreparedQuery().getCountFunctionInfo().getMainTable();
	}

	@Override
	protected VOLoaderHelper getLoaderHealper() {
		return null;
	}

	@Override
	public AbstractEtlSearchParams<EtlDatabaseObject> cloneMe() {
		return null;
	}

	@Override
	public String generateDestinationExclusionClause(Connection srcConn, Connection dstConn) throws DBException {
		return null;
	}

	@Override
	public SearchClauses<EtlDatabaseObject> generateSearchClauses(IntervalExtremeRecord intervalExtremeRecord,
			EtlDatabaseObject parentObject, List<EtlDatabaseObject> auxDataSourceObjects, Connection srcConn,
			Connection dstConn) throws DBException {

		SearchClauses<EtlDatabaseObject> searchClauses = new SearchClauses<EtlDatabaseObject>(this);
		PreparedQueryInfo pq;
		TableConfiguration tabConf;

		searchClauses.addColumnToSelect("1");

		pq = this.getPreparedQuery().generatePreparedQuery(
				((OpenConnection) srcConn).getDbConnInfo().getRelatedEtlConf(), null, parentObject, parentObject,
				auxDataSourceObjects, srcConn);

		searchClauses.addToClauseFrom(SQLUtilities.extractFromClauseOnSqlSelectQuery(pq.getPreparedQuery()));
		searchClauses.addToClauses(SQLUtilities.extractWhereClauseInASelectQuery(pq.getPreparedQuery()));

		tabConf = this.getPreparedQuery().getCountFunctionInfo().getMainTable();

		searchClauses.addToClauses(tabConf.getTableAlias() + "."
				+ SqlIdentifiers.quoteIfNeeded(tabConf.getPrimaryKey().retrieveSimpleKeyColumnName())
				+ " between ? and ?");

		searchClauses.addToParameters(pq.getParameters());

		searchClauses.addToParameters(intervalExtremeRecord.getMinRecordId());
		searchClauses.addToParameters(intervalExtremeRecord.getMaxRecordId());

		return searchClauses;
	}

	@Override
	public int countNotProcessedRecords(OperationController<EtlDatabaseObject> controller, Connection conn)
			throws DBException {
		// TODO Auto-generated method stub
		return 0;
	}

}
