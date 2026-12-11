package org.openmrs.module.epts.etl.engine.record_intervals_manager;

import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;

/**
 * Indicate the min and max dstRecord id to be processed in a certain thread or
 * thread iteration
 */
public class IntervalExtremeRecord {

	private boolean processed;

	private long minRecordId;

	private long maxRecordId;

	public IntervalExtremeRecord() {
	}

	public IntervalExtremeRecord(long minRecordId, long maxRecordId) {

		if (minRecordId > maxRecordId) {
			throw new ForbiddenOperationException(
					"The minRecordId cannot be greater that the maxRecordId [minRecordId: " + minRecordId
							+ ", maxRecordId: " + maxRecordId);
		}

		this.minRecordId = minRecordId;
		this.maxRecordId = maxRecordId;
	}

	public boolean isProcessed() {
		return this.processed;
	}

	public void setProcessed(boolean processed) {
		this.processed = processed;
	}

	public long getMinRecordId() {
		return this.minRecordId;
	}

	public void setMinRecordId(long minRecordId) {
		this.minRecordId = minRecordId;
	}

	public long getMaxRecordId() {
		return this.maxRecordId;
	}

	public void setMaxRecordId(long maxRecordId) {
		this.maxRecordId = maxRecordId;
	}

	public void reset(long minRecordId, long maxRecordId) {
		this.setMinRecordId(minRecordId);
		this.setMaxRecordId(maxRecordId);
	}

	@Override
	public String toString() {
		return this.getMinRecordId() + " - " + this.getMaxRecordId();
	}

	@Override
	public boolean equals(Object obj) {
		IntervalExtremeRecord intervalExtremeRecord;

		if (!(obj instanceof IntervalExtremeRecord)) {
			return false;
		}

		intervalExtremeRecord = (IntervalExtremeRecord) obj;

		return this.getMinRecordId() == intervalExtremeRecord.getMinRecordId()
				&& this.getMaxRecordId() == intervalExtremeRecord.getMaxRecordId();
	}

	public void markAsProcessed() {
		this.processed = true;
	}

	public IntervalExtremeRecord cloneMe() {
		IntervalExtremeRecord i = new IntervalExtremeRecord(this.minRecordId, this.maxRecordId);

		i.setProcessed(this.processed);

		return i;
	}
}
