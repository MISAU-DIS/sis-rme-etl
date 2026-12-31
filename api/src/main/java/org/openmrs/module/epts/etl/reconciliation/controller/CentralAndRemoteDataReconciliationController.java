package org.openmrs.module.epts.etl.reconciliation.controller;

import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import org.openmrs.module.epts.etl.common.model.EtlStageRecordVO;
import org.openmrs.module.epts.etl.common.model.SyncImportInfoDAO;
import org.openmrs.module.epts.etl.conf.EtlOperationConfig;
import org.openmrs.module.epts.etl.connector.capability.reader.ConnectorRecordReadersAggregator;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorRecordWritersAggregator;
import org.openmrs.module.epts.etl.controller.OperationController;
import org.openmrs.module.epts.etl.controller.ProcessController;
import org.openmrs.module.epts.etl.engine.AbstractEtlSearchParams;
import org.openmrs.module.epts.etl.engine.Engine;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.ThreadRecordIntervalsManager;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.pojo.generic.DatabaseObjectDAO;
import org.openmrs.module.epts.etl.processor.TaskProcessor;
import org.openmrs.module.epts.etl.reconciliation.model.CentralAndRemoteDataReconciliationSearchParams;
import org.openmrs.module.epts.etl.reconciliation.processor.CentralAndRemoteDataReconciliationProcessor;
import org.openmrs.module.epts.etl.utilities.db.DBUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;

/**
 * This class is responsible for control dstRecord changes process
 * 
 * @author jpboane
 */
public class CentralAndRemoteDataReconciliationController extends OperationController<EtlDatabaseObject> {

	public CentralAndRemoteDataReconciliationController(ProcessController processController,
			EtlOperationConfig operationConfig) {
		super(processController, operationConfig);
	}

	public boolean isMissingRecordsDetector() {
		return this.getOperationType().isMissingRecordsDetector();
	}

	public boolean isOutdateRecordsDetector() {
		return this.getOperationType().isOutdatedRecordsDetector();
	}

	public boolean isPhantomRecordsDetector() {
		return this.getOperationType().isPhantomRecordsDetector();
	}

	@Override
	public AbstractEtlSearchParams<EtlDatabaseObject> initMainSearchParams(
			ThreadRecordIntervalsManager<EtlDatabaseObject> intervalsMgt, Engine<EtlDatabaseObject> engine) {

		AbstractEtlSearchParams<EtlDatabaseObject> searchParams = new CentralAndRemoteDataReconciliationSearchParams(
				engine, intervalsMgt, this.getOperationType());

		searchParams.setQtdRecordPerSelected(super.getQtyRecordsPerProcessing());

		searchParams.setSyncStartDate(super.getEtlConfiguration().getStartDate());

		return searchParams;
	}

	@Override
	public void onStart() {

		try {

			if (!this.existDataReconciliationInfoTable()) {
				this.generateDataReconciliationInfoTable();
			}
		} catch (DBException e) {
			throw e.parseToRuntimeException();
		}

		super.onStart();
	}

	@Override
	public TaskProcessor<EtlDatabaseObject> initRelatedTaskProcessor(Engine<EtlDatabaseObject> monitor,
			IntervalExtremeRecord limits, boolean runningInConcurrency) {
		return new CentralAndRemoteDataReconciliationProcessor(monitor, limits, runningInConcurrency);
	}

	@Override
	public long getMinRecordId(Engine<? extends EtlDatabaseObject> engine) {
		OpenConnection conn = null;
		long id = 0;

		if (engine.getJdbcPrimaryDataSource().getTableName().equalsIgnoreCase("users")) {
			return 0;
		}

		try {
			conn = super.openSrcConnection(this);

			if (this.isMissingRecordsDetector()) {
				EtlStageRecordVO record = SyncImportInfoDAO
						.getFirstMissingRecordInDestination(engine.getJdbcPrimaryDataSource(), conn);

				id = record != null ? record.getId() : 0;
			} else if (this.isOutdateRecordsDetector()) {
				id = DatabaseObjectDAO.getFirstRecord(engine.getJdbcPrimaryDataSource(), conn);
			} else if (this.isPhantomRecordsDetector()) {
				EtlDatabaseObject record = DatabaseObjectDAO
						.getFirstPhantomRecordInDestination(engine.getJdbcPrimaryDataSource(), conn);

				id = record != null ? record.getObjectId().asSimpleNumericValue() : 0;
			}

			return id;
		} catch (DBException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		} finally {
			this.finalizeConnection(conn);
		}
	}

	@Override
	public long getMaxRecordId(Engine<? extends EtlDatabaseObject> engine) {
		OpenConnection conn = null;
		long id = 0;

		if (engine.getJdbcPrimaryDataSource().getTableName().equalsIgnoreCase("users")) {
			return 0;
		}

		try {
			conn = super.openSrcConnection(this);

			if (this.isMissingRecordsDetector()) {
				EtlStageRecordVO record = SyncImportInfoDAO
						.getLastMissingRecordInDestination(engine.getJdbcPrimaryDataSource(), conn);

				id = record != null ? record.getId() : 0;
			} else if (this.isOutdateRecordsDetector()) {
				id = DatabaseObjectDAO.getLastRecord(engine.getJdbcPrimaryDataSource(), conn);
			} else if (this.isPhantomRecordsDetector()) {
				EtlDatabaseObject record = DatabaseObjectDAO
						.getLastPhantomRecordInDestination(engine.getJdbcPrimaryDataSource(), conn);

				id = record != null ? record.getObjectId().asSimpleNumericValue() : 0;
			}

			return id;
		} catch (DBException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		} finally {
			this.finalizeConnection(conn);
		}
	}

	@Override
	public boolean mustRestartInTheEnd() {
		return false;
	}

	public boolean existDataReconciliationInfoTable() throws DBException {

		String schema = super.getEtlConfiguration().getSyncStageSchema();
		String resourceType = DBUtilities.RESOURCE_TYPE_TABLE;
		String tabName = "data_conciliation_info";

		OpenConnection conn = super.openSrcConnection(this);

		try {

			return DBUtilities.isResourceExist(schema, null, resourceType, tabName, conn);
		} catch (SQLException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		} finally {
			conn.markAsSuccessifullyTerminated();
			conn.finalizeConnection(this);
		}
	}

	private void generateDataReconciliationInfoTable() {
		OpenConnection conn = null;

		String sql = "";

		sql += "CREATE TABLE " + super.getEtlConfiguration().generateStageTableName("data_conciliation_info") + " (\n";
		sql += "id int(11) NOT NULL AUTO_INCREMENT,\n";
		sql += "record_uuid varchar(100) NOT NULL,\n";
		sql += "record_origin_location_code varchar(100) NOT NULL,\n";
		sql += "reason_type varchar(100) NOT NULL,\n";
		sql += "table_name VARCHAR(100) NOT NULL,\n";
		sql += "creation_date datetime DEFAULT CURRENT_TIMESTAMP,\n";
		sql += "PRIMARY KEY (id)\n";
		sql += ") ENGINE=InnoDB;\n";

		try {
			Statement st;

			conn = super.openSrcConnection(this);

			st = conn.createStatement();
			st.addBatch(sql);
			st.executeBatch();

			st.close();

			conn.markAsSuccessifullyTerminated();
		} catch (SQLException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		} finally {

			if (conn != null) {
				conn.finalizeConnection(this);
			}
		}
	}

	@Override
	public boolean canBeRunInMultipleEngines() {
		return false;
	}

	@Override
	public void afterEtl(List<EtlDatabaseObject> objs, ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers) throws DBException {
	}
}
