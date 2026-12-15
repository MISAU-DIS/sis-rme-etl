package org.openmrs.module.epts.etl.resolveconflictsinstagearea.controller;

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
import org.openmrs.module.epts.etl.processor.TaskProcessor;
import org.openmrs.module.epts.etl.resolveconflictsinstagearea.model.ResolveConflictsInStageAreaSearchParams;
import org.openmrs.module.epts.etl.resolveconflictsinstagearea.processor.ResolveConflictsInStageAreaProcessor;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;

/**
 * This class is responsible for control dstRecord changes process
 * 
 * @author jpboane
 */
public class ResolveConflictsInStageAreaController extends OperationController<EtlStageRecordVO> {

	public ResolveConflictsInStageAreaController(ProcessController processController,
			EtlOperationConfig operationConfig) {
		super(processController, operationConfig);
	}

	@Override
	public TaskProcessor<EtlStageRecordVO> initRelatedTaskProcessor(Engine<EtlStageRecordVO> monitor,
			IntervalExtremeRecord limits, boolean runningInConcurrency) {
		return new ResolveConflictsInStageAreaProcessor(monitor, limits, runningInConcurrency);
	}

	@Override
	public AbstractEtlSearchParams<EtlStageRecordVO> initMainSearchParams(
			ThreadRecordIntervalsManager<EtlStageRecordVO> intervalsMgt, Engine<EtlStageRecordVO> engine) {

		AbstractEtlSearchParams<EtlStageRecordVO> searchParams = new ResolveConflictsInStageAreaSearchParams(engine,
				intervalsMgt);

		searchParams.setQtdRecordPerSelected(super.getQtyRecordsPerProcessing());
		searchParams.setSyncStartDate(super.getEtlConfiguration().getStartDate());

		return searchParams;
	}

	@SuppressWarnings("unchecked")
	@Override
	public long getMinRecordId(Engine<? extends EtlDatabaseObject> engine) {
		OpenConnection conn = null;

		ResolveConflictsInStageAreaSearchParams searchParams = new ResolveConflictsInStageAreaSearchParams(
				(Engine<EtlStageRecordVO>) engine, null);

		try {
			EtlStageRecordVO rec;

			conn = super.openSrcConnection(this);

			rec = SyncImportInfoDAO.getFirstRecord(searchParams, conn);

			return rec != null ? rec.getId() : 0;

		} catch (DBException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		} finally {
			this.finalizeConnection(conn);
		}
	}

	@SuppressWarnings("unchecked")
	@Override
	public long getMaxRecordId(Engine<? extends EtlDatabaseObject> engine) {
		OpenConnection conn = null;

		ResolveConflictsInStageAreaSearchParams searchParams = new ResolveConflictsInStageAreaSearchParams(
				(Engine<EtlStageRecordVO>) engine, null);

		try {
			EtlStageRecordVO rec;

			conn = super.openSrcConnection(this);

			rec = SyncImportInfoDAO.getLastRecord(searchParams, conn);

			return rec != null ? rec.getId() : 0;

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
		return false;
	}

	@Override
	public void afterEtl(List<EtlStageRecordVO> objs, ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers) throws DBException {
	}
}
