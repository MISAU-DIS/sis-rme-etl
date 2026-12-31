package org.openmrs.module.epts.etl.model;

import java.sql.Connection;
import java.util.List;

import org.openmrs.module.epts.etl.conf.datasource.EtlQueryOrderingInfo;
import org.openmrs.module.epts.etl.conf.datasource.JdbcTablePrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.SqlFunctionType;
import org.openmrs.module.epts.etl.engine.AbstractEtlSearchParams;
import org.openmrs.module.epts.etl.engine.Engine;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord;
import org.openmrs.module.epts.etl.model.base.BaseDAO;
import org.openmrs.module.epts.etl.model.base.VO;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.dialect.SqlIdentifiers;

public class SearchParamsDAO extends BaseDAO {

	@SuppressWarnings("rawtypes")
	public static <T extends VO> int countAll(AbstractSearchParams<T> parametros, IntervalExtremeRecord interval,
			Connection conn) throws DBException {

		return (int) retrieveExtremRecord((AbstractEtlSearchParams) parametros, SqlFunctionType.COUNT, interval, conn);
	}

	@SuppressWarnings("unchecked")
	public static <T extends EtlDatabaseObject> long retrieveExtremRecord(
			@SuppressWarnings("rawtypes") AbstractEtlSearchParams parametros, SqlFunctionType sqlFunctionType,
			IntervalExtremeRecord interval, Connection conn) throws DBException {

		SearchClauses<T> searchClauses = parametros.generateSearchClauses(interval, null, null, conn, null);

		int bkpQtyRecsPerSelect = searchClauses.getSearchParameters().getQtdRecordPerSelected();
		JdbcTablePrimaryDataSourceConfiguration tabConf;
		String bkpColumnsToSelect;
		EtlQueryOrderingInfo bkpOrderBy;
		String selectClause;
		String sql;
		Object[] parameters;
		SimpleValue simpleValue;

		searchClauses.getSearchParameters().setQtdRecordPerSelected(0);

		tabConf = parametros.getJdbcPrimaryDataSource();

		bkpColumnsToSelect = searchClauses.getColumnsToSelect();
		bkpOrderBy = parametros.getQueryOrderingInfo();

		parametros.setQueryOrderingInfo(null);

		selectClause = sqlFunctionType.toString() + "(" + tabConf.getTableAlias() + "."
				+ SqlIdentifiers.quoteIfNeeded(tabConf.getPrimaryKey().retrieveSimpleKeyColumnName()) + ") as value";

		searchClauses.setColumnsToSelect(selectClause);

		sql = searchClauses.generateSQL(conn);

		parameters = searchClauses.getParameters();

		try {
			simpleValue = find(SimpleValue.class, sql, parameters, conn);

			searchClauses.getSearchParameters().setQtdRecordPerSelected(bkpQtyRecsPerSelect);

			if (simpleValue != null && CommonUtilities.getInstance().stringHasValue(simpleValue.getValue())) {
				return simpleValue.longValue();
			}

			return 0;
		} finally {
			searchClauses.setColumnsToSelect(bkpColumnsToSelect);
			parametros.setQueryOrderingInfo(bkpOrderBy);
		}

	}

	public static <T extends VO> List<T> search(AbstractSearchParams<T> searchParams, Connection conn)
			throws DBException {

		SearchClauses<T> searchClauses = searchParams.generateSearchClauses(null, null, null, conn, null);

		String sql = searchClauses.generateSQL(conn);

		return search(searchParams.getRecordClass(), sql, searchClauses.getParameters(), conn);
	}

	@SuppressWarnings("unchecked")
	public static <T extends VO> List<T> search_(Engine<EtlDatabaseObject> engine, Connection conn) throws DBException {
		SearchClauses<T> searchClauses = (SearchClauses<T>) engine.getSearchParams().generateSearchClauses(null, null,
				null, conn, null);

		String sql = searchClauses.generateSQL(conn);

		List<T> records = (List<T>) search(engine.getSearchParams().getRecordClass(), sql,
				searchClauses.getParameters(), conn);

		return records;
	}
}
