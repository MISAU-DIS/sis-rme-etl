package org.openmrs.module.epts.etl.dbquickload.processor;

import org.openmrs.module.epts.etl.dbquickload.model.DBQuickLoadSearchParams;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.ThreadRecordIntervalsManager;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

import com.fasterxml.jackson.annotation.JsonIgnore;

public class QuickLoadLimits extends ThreadRecordIntervalsManager<EtlDatabaseObject> {

	private DBQuickLoadSearchParams searchParams;

	public QuickLoadLimits() {
	}

	@JsonIgnore
	public DBQuickLoadSearchParams getRelatedSearchParams() {
		return this.searchParams;
	}

	public void setRelatedSearchParams(DBQuickLoadSearchParams searchParams) {
		this.searchParams = searchParams;
	}

	@Override
	public boolean canGoNext() {

		try {
			return this.searchParams.countNotProcessedRecords(super.getEngine().getController(), null) > 0;
		} catch (DBException e) {
			throw new RuntimeException(e);
		}
	}

	@Override
	public synchronized void moveNext() {
	}
}
