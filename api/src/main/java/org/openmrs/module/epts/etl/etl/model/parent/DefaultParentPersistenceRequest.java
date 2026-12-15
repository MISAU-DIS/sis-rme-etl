package org.openmrs.module.epts.etl.etl.model.parent;

import org.openmrs.module.epts.etl.connector.capability.reader.ConnectorRecordReadersAggregator;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorRecordWritersAggregator;
import org.openmrs.module.epts.etl.etl.model.persistence.EnginePersistenceRequest;
import org.openmrs.module.epts.etl.etl.model.persistence.PersistenceType;
import org.openmrs.module.epts.etl.model.EtlInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

/** Persists the default-parent information generated for one ETL record. */
public final class DefaultParentPersistenceRequest implements EnginePersistenceRequest {

	private final EtlInfo etlInfo;

	public DefaultParentPersistenceRequest(EtlInfo etlInfo) {
		this.etlInfo = etlInfo;
	}

	@Override
	public PersistenceType getType() {
		return PersistenceType.DEFAULT_PARENT;
	}

	@Override
	public int size() {
		return this.etlInfo.getParentsWithDefaultValues().size();
	}

	@Override
	public void persist(ConnectorRecordReadersAggregator readers, ConnectorRecordWritersAggregator writers)
			throws DBException {

		this.etlInfo.saveRecordsWithDefaultsParents(readers.getEtlSrcConn());
	}

}
