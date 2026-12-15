package org.openmrs.module.epts.etl.inconsistenceresolver.model;

import java.sql.Connection;
import java.util.List;

import org.openmrs.module.epts.etl.conf.AbstractTableConfiguration;
import org.openmrs.module.epts.etl.conf.types.DbmsType;
import org.openmrs.module.epts.etl.controller.OperationController;
import org.openmrs.module.epts.etl.engine.AbstractEtlSearchParams;
import org.openmrs.module.epts.etl.engine.Engine;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.ThreadRecordIntervalsManager;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.SearchClauses;
import org.openmrs.module.epts.etl.model.SearchParamsDAO;
import org.openmrs.module.epts.etl.model.base.VOLoaderHelper;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

public class InconsistenceSolverSearchParams extends AbstractEtlSearchParams<EtlDatabaseObject> {

	private boolean selectAllRecords;

	private Engine<EtlDatabaseObject> relatedEngine;

	public InconsistenceSolverSearchParams(Engine<EtlDatabaseObject> engine,
			ThreadRecordIntervalsManager<EtlDatabaseObject> limits) {
		super(engine.getJdbcPrimaryDataSource(), limits);

		this.relatedEngine = engine;
	}

	public Engine<EtlDatabaseObject> getRelatedEngine() {
		return this.relatedEngine;
	}

	@Override
	protected VOLoaderHelper getLoaderHealper() {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public SearchClauses<EtlDatabaseObject> generateSearchClauses(IntervalExtremeRecord recordLimits,
			EtlDatabaseObject parentObject, List<EtlDatabaseObject> auxDataSourceObjects, Connection srcConn,
			Connection dstConn) throws DBException {

		SearchClauses<EtlDatabaseObject> searchClauses = new SearchClauses<EtlDatabaseObject>(this);

		AbstractTableConfiguration tableInfo = this.getJdbcPrimaryDataSource();

		searchClauses.addColumnToSelect(tableInfo.generateFullAliasedSelectColumns());
		searchClauses.addToClauseFrom(tableInfo.generateSelectFromClauseContent());

		if (!this.selectAllRecords) {
			searchClauses.addToClauses("NOT EXISTS (SELECT 	id " + "			FROM    "
					+ tableInfo.generateFullSrcStageTableName() + "			WHERE   record_origin_id = "
					+ tableInfo.getTableName() + "." + tableInfo.getPrimaryKey() + ")");
			super.tryToAddLimits(recordLimits, searchClauses);

			super.tryToAddExtraConditionForExport(searchClauses, parentObject, auxDataSourceObjects,
					DbmsType.determineFromConnection(srcConn),
					org.openmrs.module.epts.etl.connector.jdbc.JdbcConnectorRuntimeAdapters.reader(srcConn),
					org.openmrs.module.epts.etl.connector.jdbc.JdbcConnectorRuntimeAdapters.writer(dstConn));
		}

		return searchClauses;
	}

	@Override
	public int countAllRecords(OperationController<EtlDatabaseObject> controller, Connection conn) throws DBException {
		InconsistenceSolverSearchParams auxSearchParams = new InconsistenceSolverSearchParams(this.getRelatedEngine(),
				this.getThreadRecordIntervalsManager());

		auxSearchParams.selectAllRecords = true;

		return SearchParamsDAO.countAll(auxSearchParams, null, conn);
	}

	@Override
	public synchronized int countNotProcessedRecords(OperationController<EtlDatabaseObject> controller, Connection conn)
			throws DBException {

		ThreadRecordIntervalsManager<EtlDatabaseObject> bkpLimits = this.getThreadRecordIntervalsManager();
		int count;

		this.removeLimits();

		count = SearchParamsDAO.countAll(this, null, conn);

		this.setThreadRecordIntervalsManager(bkpLimits);

		return count;
	}

	@Override
	public AbstractEtlSearchParams<EtlDatabaseObject> cloneMe() {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public String generateDestinationExclusionClause(Connection srcConn, Connection dstConn) throws DBException {
		// TODO Auto-generated method stub
		return null;
	}
}
