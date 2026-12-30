package org.openmrs.module.epts.etl.etl.controller;

import java.lang.reflect.Constructor;
import java.util.List;

import org.openmrs.module.epts.etl.conf.EtlOperationConfig;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.capability.reader.ConnectorRecordReadersAggregator;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorRecordWritersAggregator;
import org.openmrs.module.epts.etl.connector.file.FileConnectorRecordReader;
import org.openmrs.module.epts.etl.controller.ProcessController;
import org.openmrs.module.epts.etl.controller.SiteOperationController;
import org.openmrs.module.epts.etl.engine.AbstractEtlSearchParams;
import org.openmrs.module.epts.etl.engine.Engine;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.ThreadRecordIntervalsManager;
import org.openmrs.module.epts.etl.etl.model.EtlDatabaseObjectSearchParams;
import org.openmrs.module.epts.etl.etl.processor.EtlProcessor;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.processor.TaskProcessor;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;

/**
 * This class is responsible for control the Etl process.
 * 
 * @author jpboane
 */
public class EtlController extends SiteOperationController<EtlDatabaseObject> {

	public EtlController(ProcessController processController, EtlOperationConfig operationConfig,
			String originLocationCode) {
		super(processController, operationConfig, originLocationCode);
	}

	@Override
	public boolean isDisabled() {
		return false;
	}

	@SuppressWarnings({ "rawtypes", "unchecked" })
	@Override
	public TaskProcessor<EtlDatabaseObject> initRelatedTaskProcessor(Engine<EtlDatabaseObject> monitor,
			IntervalExtremeRecord limits, boolean runningInConcurrency) {

		if (super.getOperationConfig().getProcessorClazz() != null) {

			Class[] parameterTypes = { Engine.class, IntervalExtremeRecord.class, Boolean.class };

			try {
				Constructor<TaskProcessor<? extends EtlDatabaseObject>> a = super.getOperationConfig()
						.getProcessorClazz().getConstructor(parameterTypes);

				return (TaskProcessor<EtlDatabaseObject>) a.newInstance(monitor, limits, runningInConcurrency);
			} catch (Exception e) {
				throw new ForbiddenOperationException(e);
			}
		} else {
			return new EtlProcessor(monitor, limits, runningInConcurrency);
		}
	}

	@Override
	public long getMinRecordId(Engine<? extends EtlDatabaseObject> engine) {

		OpenConnection conn = null;

		if (engine.getEtlItemConfiguration().getResolvedSrcResource().getEndpoint().getType() == ConnectorType.FILE) {
			return FileConnectorRecordReader.countRecords(engine.getEtlItemConfiguration().getResolvedSrcResource(),
					engine.getPrimaryDataSource()) > 0 ? 1 : 0;
		}

		try {
			conn = super.openSrcConnection(this);

			return engine.getJdbcPrimaryDataSource().getMinRecordId(engine, conn);
		} catch (DBException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		} finally {
			this.finalizeConnection(conn, this);
		}
	}

	@Override
	public long getMaxRecordId(Engine<? extends EtlDatabaseObject> engine) {

		OpenConnection conn = null;

		if (engine.getEtlItemConfiguration().getResolvedSrcResource().getEndpoint().getType() == ConnectorType.FILE) {
			return FileConnectorRecordReader.countRecords(engine.getEtlItemConfiguration().getResolvedSrcResource(),
					engine.getPrimaryDataSource());
		}

		try {
			conn = super.openSrcConnection(this);

			return engine.getJdbcPrimaryDataSource().getMaxRecordId(engine, conn);
		} catch (DBException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		} finally {
			this.finalizeConnection(conn, this);
		}
	}

	@Override
	public boolean canBeRunInMultipleEngines() {
		return true;
	}

	@Override
	public boolean supportsStreamSources() {
		return true;
	}

	public AbstractEtlSearchParams<EtlDatabaseObject> initMainSearchParams(
			ThreadRecordIntervalsManager<EtlDatabaseObject> intervalsMgt, Engine<EtlDatabaseObject> engine) {

		AbstractEtlSearchParams<EtlDatabaseObject> searchParams = new EtlDatabaseObjectSearchParams(
				engine.getPrimaryDataSource(), intervalsMgt);

		searchParams.setQtdRecordPerSelected(super.getQtyRecordsPerProcessing());
		searchParams.setSyncStartDate(super.getEtlConfiguration().getStartDate());

		return searchParams;
	}

	@Override
	public void afterEtl(List<EtlDatabaseObject> objs, ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers) throws DBException {
	}

}
