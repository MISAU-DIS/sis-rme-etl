package org.openmrs.module.epts.etl.data.validation.missingrecords.model;

import java.sql.Connection;
import java.util.List;

import org.openmrs.module.epts.etl.conf.JdbcTableDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.JdbcTablePrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.types.DbmsType;
import org.openmrs.module.epts.etl.controller.conf.tablemapping.FieldsMapping;
import org.openmrs.module.epts.etl.engine.Engine;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.ThreadRecordIntervalsManager;
import org.openmrs.module.epts.etl.etl.model.EtlDatabaseObjectSearchParams;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.SearchClauses;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;
import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseDialects;
import org.openmrs.module.epts.etl.utilities.db.dialect.SqlIdentifiers;

public class DetectMissingRecordsSearchParams extends EtlDatabaseObjectSearchParams {

	JdbcTableDestinationConfiguration relatedDstConf;

	public DetectMissingRecordsSearchParams(Engine<EtlDatabaseObject> relatedEngine,
			ThreadRecordIntervalsManager<EtlDatabaseObject> limits) {

		super(relatedEngine.getJdbcPrimaryDataSource(), limits);
		OpenConnection dstConn = null;

		this.excludedRecords = null;

		this.relatedDstConf = new JdbcTableDestinationConfiguration();
		this.relatedDstConf.setTableName(super.getJdbcPrimaryDataSource().getTableName());
		this.relatedDstConf.setParentConf(relatedEngine.getEtlItemConfiguration());

		try {
			dstConn = relatedEngine.tryToOpenDstConn(this);

			this.relatedDstConf.fullLoad(dstConn);
		} catch (DBException e) {
			throw new RuntimeException(e);
		} finally {
			this.finalizeConnection(dstConn);
		}

	}

	@Override
	public SearchClauses<EtlDatabaseObject> generateSearchClauses(IntervalExtremeRecord intervalExtremeRecord,
			EtlDatabaseObject parentObject, List<EtlDatabaseObject> auxDataSourceObjects, Connection srcConn,
			Connection dstConn) throws DBException {

		JdbcTablePrimaryDataSourceConfiguration srcConfig = this.getJdbcPrimaryDataSource();

		SearchClauses<EtlDatabaseObject> searchClauses = new SearchClauses<EtlDatabaseObject>(this);
		String clauseFrom;

		searchClauses.addColumnToSelect(
				this.determineDistinctClause(srcConfig, srcConn) + srcConfig.generateFullAliasedSelectColumns() + "\n");

		clauseFrom = srcConfig.generateSelectFromClauseContent();

		// To avoid slowness, don't exclude if there is no limit
		if (super.hasLimits()) {
			String extraCondition = "";

			clauseFrom += " LEFT JOIN " + this.relatedDstConf.generateSelectFromClauseContent() + " ON "
					+ this.relatedDstConf.generateJoinConditionWithSrc();

			searchClauses.addToClauseFrom(clauseFrom);

			for (FieldsMapping uk : this.relatedDstConf.getJoinFields()) {

				if (!extraCondition.isEmpty()) {
					extraCondition += " OR ";
				}

				extraCondition += this.relatedDstConf.getAlias() + "." + SqlIdentifiers.quoteColumn(uk.getDstField())
						+ " is null";
			}

			searchClauses.addToClauses(extraCondition);

			super.tryToAddLimits(intervalExtremeRecord, searchClauses);
		} else {
			searchClauses.addToClauseFrom(clauseFrom);
		}

		super.tryToAddExtraConditionForExport(searchClauses, parentObject, auxDataSourceObjects,
				DbmsType.determineFromConnection(srcConn),
				org.openmrs.module.epts.etl.connector.jdbc.JdbcConnectorRuntimeAdapters.reader(srcConn),
				org.openmrs.module.epts.etl.connector.jdbc.JdbcConnectorRuntimeAdapters.writer(dstConn));

		if (utilities.stringHasValue(super.getExtraCondition())) {
			searchClauses.addToClauses(super.getExtraCondition());
		}

		return searchClauses;
	}

	/**
	 * Oracle does not compare long texts and binary columns
	 */
	private String determineDistinctClause(JdbcTablePrimaryDataSourceConfiguration srcConfig, Connection srcConn)
			throws DBException {

		if (!DatabaseDialects.of(srcConn).supportsDistinctOnLargeObjects()) {

			for (Field field : srcConfig.getFields()) {

				if (field.isTextField() || field.isClob()) {
					return "";
				}
			}
		}

		return "distinct ";
	}
}
