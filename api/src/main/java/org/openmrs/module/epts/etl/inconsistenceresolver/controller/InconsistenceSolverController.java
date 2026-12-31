package org.openmrs.module.epts.etl.inconsistenceresolver.controller;

import java.util.List;

import org.openmrs.module.epts.etl.conf.EtlOperationConfig;
import org.openmrs.module.epts.etl.connector.capability.reader.ConnectorRecordReadersAggregator;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorRecordWritersAggregator;
import org.openmrs.module.epts.etl.controller.OperationController;
import org.openmrs.module.epts.etl.controller.ProcessController;
import org.openmrs.module.epts.etl.engine.AbstractEtlSearchParams;
import org.openmrs.module.epts.etl.engine.Engine;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.ThreadRecordIntervalsManager;
import org.openmrs.module.epts.etl.inconsistenceresolver.model.InconsistenceSolverSearchParams;
import org.openmrs.module.epts.etl.inconsistenceresolver.processor.InconsistenceSolverProcessor;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.pojo.generic.DatabaseObjectDAO;
import org.openmrs.module.epts.etl.processor.TaskProcessor;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;

/**
 * This class is responsible for control the data inconsistence resolving in the
 * synchronization processs
 * 
 * @author jpboane
 */
public class InconsistenceSolverController extends OperationController<EtlDatabaseObject> {

	public InconsistenceSolverController(ProcessController processController, EtlOperationConfig operationConfig) {
		super(processController, operationConfig);
	}

	@Override
	public TaskProcessor<EtlDatabaseObject> initRelatedTaskProcessor(Engine<EtlDatabaseObject> monitor,
			IntervalExtremeRecord limits, boolean runningInConcurrency) {
		return new InconsistenceSolverProcessor(monitor, limits, runningInConcurrency);
	}

	@Override
	public AbstractEtlSearchParams<EtlDatabaseObject> initMainSearchParams(
			ThreadRecordIntervalsManager<EtlDatabaseObject> intervalsMgt, Engine<EtlDatabaseObject> engine) {
		AbstractEtlSearchParams<EtlDatabaseObject> searchParams = new InconsistenceSolverSearchParams(engine,
				intervalsMgt);

		searchParams.setQtdRecordPerSelected(super.getQtyRecordsPerProcessing());
		searchParams.setSyncStartDate(this.getProgressInfo().getStartTime());

		return searchParams;
	}

	@Override
	public long getMinRecordId(Engine<? extends EtlDatabaseObject> engine) {
		OpenConnection conn = null;

		try {
			EtlDatabaseObject obj;

			conn = super.openSrcConnection(this);

			obj = DatabaseObjectDAO.getFirstNeverProcessedRecordOnOrigin(engine.getJdbcPrimaryDataSource(), conn);

			if (obj != null) {
				return obj.getObjectId().asSimpleNumericValue();
			}

			return 0;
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

		try {
			EtlDatabaseObject obj;

			conn = super.openSrcConnection(this);

			obj = DatabaseObjectDAO.getLastNeverProcessedRecordOnOrigin(engine.getJdbcPrimaryDataSource(), conn);

			if (obj != null) {
				return obj.getObjectId().asSimpleNumericValue();
			}

			return 0;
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

	@Override
	public boolean canBeRunInMultipleEngines() {
		return true;
	}

	@Override
	public void afterEtl(List<EtlDatabaseObject> objs, ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers) throws DBException {

	}
}
