package org.openmrs.module.epts.etl.etl.model;

import java.sql.Connection;
import java.util.List;

import org.openmrs.module.epts.etl.conf.AbstractTableConfiguration;
import org.openmrs.module.epts.etl.conf.JdbcTableDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.AuxExtractTable;
import org.openmrs.module.epts.etl.conf.datasource.PreparedQuery;
import org.openmrs.module.epts.etl.conf.datasource.PreparedQueryInfo;
import org.openmrs.module.epts.etl.conf.datasource.PrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.QueryDataSourceConfig;
import org.openmrs.module.epts.etl.conf.datasource.JdbcTablePrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataSource;
import org.openmrs.module.epts.etl.conf.interfaces.JoinableEntity;
import org.openmrs.module.epts.etl.conf.interfaces.MainJoiningEntity;
import org.openmrs.module.epts.etl.conf.interfaces.ParentTable;
import org.openmrs.module.epts.etl.conf.types.DbmsType;
import org.openmrs.module.epts.etl.controller.OperationController;
import org.openmrs.module.epts.etl.engine.AbstractEtlSearchParams;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.ThreadRecordIntervalsManager;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.SearchClauses;
import org.openmrs.module.epts.etl.model.pojo.generic.DatabaseObjectLoaderHelper;
import org.openmrs.module.epts.etl.utilities.db.DBUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;
import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseDialect;
import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseDialects;

public class EtlDatabaseObjectSearchParams extends AbstractEtlSearchParams<EtlDatabaseObject> {

	public EtlDatabaseObjectSearchParams(PrimaryDataSourceConfiguration primaryDataSource,
			ThreadRecordIntervalsManager<EtlDatabaseObject> limits) {
		super(primaryDataSource, limits);
	}

	public DatabaseObjectLoaderHelper getLoaderHealper() {
		return this.getJdbcPrimaryDataSource().getLoadHealper();
	}

	@Override
	public SearchClauses<EtlDatabaseObject> generateSearchClauses(IntervalExtremeRecord intervalExtremeRecord,
			EtlDatabaseObject parentObject, List<EtlDatabaseObject> auxDataSourceObjects, Connection srcConn,
			Connection dstConn) throws DBException {

		JdbcTablePrimaryDataSourceConfiguration srcConfig = this.getJdbcPrimaryDataSource();

		AuxQueryInfo auxQueryInfo = new AuxQueryInfo(new SearchClauses<EtlDatabaseObject>(this));

		auxQueryInfo.addColumnToSelect(
				this.determineDistinctClause(srcConfig, srcConn) + srcConfig.generateFullAliasedSelectColumns() + "\n");

		auxQueryInfo.setClauseFrom(srcConfig.generateSelectFromClauseContent());

		if (utilities.listHasElement(srcConfig.getAuxExtractTable())) {

			for (AuxExtractTable aux : srcConfig.getAuxExtractTable()) {
				this.loadAllAuxExtractTable(auxQueryInfo, aux, parentObject, auxDataSourceObjects, srcConn);
			}

			if (!auxQueryInfo.getAdditionalLeftJoinFields().isEmpty()) {
				auxQueryInfo.getSearchClauses().addToClauses(auxQueryInfo.getAdditionalLeftJoinFields());
			}
		}

		super.tryToAddLimits(intervalExtremeRecord, auxQueryInfo.getSearchClauses());

		super.tryToAddExtraConditionForExport(auxQueryInfo.getSearchClauses(), parentObject, auxDataSourceObjects,
				DbmsType.determineFromConnection(srcConn),
				org.openmrs.module.epts.etl.connector.jdbc.JdbcConnectorRuntimeAdapters.reader(srcConn),
				org.openmrs.module.epts.etl.connector.jdbc.JdbcConnectorRuntimeAdapters.writer(dstConn));

		super.tryToAddExtraJoinExtraConditions(auxQueryInfo.getSearchClauses(), parentObject, auxDataSourceObjects,
				DbmsType.determineFromConnection(srcConn),
				org.openmrs.module.epts.etl.connector.jdbc.JdbcConnectorRuntimeAdapters.reader(srcConn),
				org.openmrs.module.epts.etl.connector.jdbc.JdbcConnectorRuntimeAdapters.writer(dstConn));

		if (super.getFinalCheckStatus().onGoing()) {
			OpenConnection openedDstConn = null;

			try {

				if (dstConn == null) {
					openedDstConn = super.getRelatedEtlConf().openDstConn(super.getConfig());
					dstConn = openedDstConn;
				}

				if (DBUtilities.isSameDatabaseServer(srcConn, dstConn)
						&& super.getConfig().hasDstWithJoinFieldsToSrc()) {
					this.setExtraCondition(this.generateDestinationExclusionClause(srcConn, dstConn));
				} else {
					throw new RuntimeException(
							"The application cannot performe the final check as there is not join fields between the src and dst");
				}
			} finally {

				if (openedDstConn != null) {
					openedDstConn.markAsSuccessifullyTerminated();
					openedDstConn.finalizeConnection(super.getConfig());
				}
			}
		}

		if (utilities.stringHasValue(this.getExtraCondition())) {
			auxQueryInfo.getSearchClauses().addToClauses(this.getExtraCondition());
		}

		return auxQueryInfo.getSearchClauses();
	}

	/**
	 * The records of a single table are already different from each other, so they
	 * do not need to be compared. Some engines cannot compare long texts and binary
	 * columns.
	 */
	private String determineDistinctClause(JdbcTablePrimaryDataSourceConfiguration srcConfig, Connection srcConn)
			throws DBException {
		DatabaseDialect dialect = DatabaseDialects.of(srcConn);

		if (!utilities.listHasElement(srcConfig.getAuxExtractTable()) && srcConfig.getPrimaryKey() != null) {
			return "";
		}

		if (!dialect.supportsDistinctOnLargeObjects()) {

			for (Field field : srcConfig.getFields()) {

				if (field.isTextField() || field.isClob()) {
					throw new ForbiddenOperationException("The table " + srcConfig.getTableName()
							+ " cannot be joined with other tables (auxExtractTable), because " + dialect
							+ " does not compare the content of the column " + field.getName()
							+ ". Use a condition with EXISTS on extraConditionForExtract instead");
				}
			}
		}

		return "distinct ";
	}

	private void loadAllAuxExtractTable(AuxQueryInfo queryInfo, MainJoiningEntity aux, EtlDatabaseObject parentObject,
			List<EtlDatabaseObject> auxDataSourceObjects, Connection srcConn)
			throws ForbiddenOperationException, DBException {

		this.loadAuxExtractTable(queryInfo, aux.parseToJoinable(), parentObject, auxDataSourceObjects, srcConn);

		if (aux.hasAuxExtractTable()) {

			for (JoinableEntity jEntity : aux.getJoiningTable()) {
				this.loadAuxExtractTable(queryInfo, jEntity, parentObject, auxDataSourceObjects, srcConn);
			}
		}
	}

	private void loadAuxExtractTable(AuxQueryInfo queryInfo, JoinableEntity aux, EtlDatabaseObject parentObject,
			List<EtlDatabaseObject> auxDataSourceObjects, Connection srcConn)
			throws ForbiddenOperationException, DBException {

		JdbcTablePrimaryDataSourceConfiguration srcConfig = this.getJdbcPrimaryDataSource();

		SearchClauses<EtlDatabaseObject> searchClauses = queryInfo.getSearchClauses();
		String clauseFrom = queryInfo.getClauseFrom();
		String additionalLeftJoinFields = queryInfo.getAdditionalLeftJoinFields();

		String joinType = aux.getJoinType().toString();
		String extraJoinQuery = aux.generateJoinConditionsFields();
		String newLine;

		if (aux.getJoinExtraConditionScope().isWhereClause() && aux.hasJoinExtraCondition()) {
			searchClauses.addToClauses(aux.getJoinExtraCondition());
		}

		if (utilities.stringHasValue(extraJoinQuery)) {
			PreparedQuery pQ = PreparedQuery.prepare(
					QueryDataSourceConfig.fastCreate(extraJoinQuery, this.getJdbcPrimaryDataSource()),
					super.getConfig().getRelatedEtlConf(),
					EtlDataSource.extractDataSourceFromObjects(
							super.collectDataSourceObjects(parentObject, auxDataSourceObjects)),
					true, DbmsType.determineFromConnection(srcConn));

			PreparedQueryInfo pQInfo = pQ.generatePreparedQuery(this.getRelatedEtlConf(), null, parentObject,
					parentObject, auxDataSourceObjects, srcConn);

			Object[] params = pQInfo.extractParametersValueToArray();

			extraJoinQuery = pQInfo.getPreparedQuery();

			searchClauses.addToParameters(params);
		}

		newLine = clauseFrom.toUpperCase().contains("JOIN") ? "\n" : "";

		clauseFrom = clauseFrom + " " + newLine + joinType + " join " + aux.generateSqlTableName() + " "
				+ aux.getTableAlias() + " on " + extraJoinQuery;

		if (aux.useSharedPKKey()) {

			ParentTable shrd = aux.getSharedTableConf(srcConn);

			clauseFrom += "\n" + joinType + " join " + shrd.generateSelectFromClauseContent() + " on "
					+ shrd.generateJoinCondition();
		}

		if (aux.getMainExtractTable().getJoiningTable().size() > 1 && aux.getJoinType().isLeftJoin()) {

			if (aux.getPrimaryKey() == null) {
				throw new ForbiddenOperationException("The aux table " + aux.getTableName() + " in relation "
						+ srcConfig.getTableName() + " does not have primary key");
			}

			additionalLeftJoinFields = utilities.concatCondition(additionalLeftJoinFields,
					aux.getPrimaryKey().generateSqlNotNullCheckWithDisjunction(), "or");
		}

		if (!aux.doNotUseAsDatasource()) {
			String fullSelectColumns = queryInfo.getColumnsToSelect() + ","
					+ aux.requireRelatedTableConf().generateFullAliasedSelectColumns();

			queryInfo.setColumnsToSelect(fullSelectColumns);
		}

		queryInfo.setSearchClauses(searchClauses);
		queryInfo.setClauseFrom(clauseFrom);
		queryInfo.setAdditionalLeftJoinFields(additionalLeftJoinFields);
	}

	@Override
	public synchronized int countNotProcessedRecords(OperationController<EtlDatabaseObject> controller, Connection conn)
			throws DBException {
		return this.countAllRecords(controller, conn);
	}

	@Override
	public AbstractEtlSearchParams<EtlDatabaseObject> cloneMe() {
		EtlDatabaseObjectSearchParams cloned = new EtlDatabaseObjectSearchParams(this.getJdbcPrimaryDataSource(), null);

		return cloned;
	}

	@Override
	public String generateDestinationExclusionClause(Connection srcConn, Connection dstConn) throws DBException {

		String extraCondition = "";

		if (!DBUtilities.isSameDatabaseServer(srcConn, dstConn)) {
			throw new ForbiddenOperationException(
					"The database server must be the same to generate exlusion clause!!!");
		}

		for (JdbcTableDestinationConfiguration dst : super.getConfig().getJdbcDestinations()) {

			if (!dst.hasJoinFields() || super.getConfig().requireJdbcPrimaryDataSource().hasRequiredExtraDataSource()) {
				continue;
			}

			if (!extraCondition.isEmpty()) {
				extraCondition = " OR ";
			} else {
				extraCondition = "(";
			}

			extraCondition += " NOT EXISTS (" + this.generateDestinationJoinSubquery(dst, dstConn) + ")";
		}

		return extraCondition.isEmpty() ? extraCondition : (extraCondition + ")");

	}

	public String generateDestinationIntersetionClause(Connection srcConn, Connection dstConn) throws DBException {

		String extraCondition = "";

		if (!DBUtilities.isSameDatabaseServer(srcConn, dstConn)) {
			throw new ForbiddenOperationException(
					"The database server must be the same to generate exlusion clause!!!");
		}

		for (JdbcTableDestinationConfiguration dst : super.getConfig().getJdbcDestinations()) {

			if (!dst.hasJoinFields()) {
				continue;
			}

			if (!extraCondition.isEmpty()) {
				extraCondition = " AND ";
			} else {
				extraCondition = "(";
			}

			extraCondition += " EXISTS (" + this.generateDestinationJoinSubquery(dst, dstConn) + ")";
		}

		return extraCondition += ")";
	}

	private String generateDestinationJoinSubquery(JdbcTableDestinationConfiguration dstConf, Connection dstConn)
			throws DBException {

		AbstractTableConfiguration srcTabConf = this.getJdbcPrimaryDataSource();

		String fromClause = dstConf.generateSelectFromClauseContent();

		String dstJoinSubquery = "";
		String joinCondition = dstConf.generateJoinConditionWithSrc();

		if (utilities.stringHasValue(joinCondition)) {
			dstJoinSubquery += " SELECT * ";
			dstJoinSubquery += " FROM    " + fromClause;
			dstJoinSubquery += " WHERE " + joinCondition;
		} else {
			throw new ForbiddenOperationException("There is no join condition between the src ["
					+ srcTabConf.getTableName() + "] and it destination table [" + dstConf.getTableName() + "]");
		}

		return dstJoinSubquery;
	}

}
