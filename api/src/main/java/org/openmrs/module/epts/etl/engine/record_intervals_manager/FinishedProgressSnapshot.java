package org.openmrs.module.epts.etl.engine.record_intervals_manager;

import java.util.Date;

import org.openmrs.module.epts.etl.conf.types.EtlOperationStatus;
import org.openmrs.module.epts.etl.engine.EtlProgressMeter;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * Snapshot of the progress of an etl item when it is finished. It is written in
 * the item file under the "threads" folder so that, with
 * {@code quickStatusCheck}, a finished item can be recognized on start without
 * querying the table_operation_progress_info.
 */
public class FinishedProgressSnapshot {

	private String status;

	private long minRecordId;

	private long maxRecordId;

	private int total;

	private int processed;

	private double processingTime;

	private double pauseTime;

	private Long startTime;

	private Long finishTime;

	/**
	 * True when the item was finished by the intro mode (records may remain)
	 */
	private boolean introMode;

	public FinishedProgressSnapshot() {
	}

	public String getStatus() {
		return this.status;
	}

	public void setStatus(String status) {
		this.status = status;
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

	public int getTotal() {
		return this.total;
	}

	public void setTotal(int total) {
		this.total = total;
	}

	public int getProcessed() {
		return this.processed;
	}

	public void setProcessed(int processed) {
		this.processed = processed;
	}

	public double getProcessingTime() {
		return this.processingTime;
	}

	public void setProcessingTime(double processingTime) {
		this.processingTime = processingTime;
	}

	public double getPauseTime() {
		return this.pauseTime;
	}

	public void setPauseTime(double pauseTime) {
		this.pauseTime = pauseTime;
	}

	public Long getStartTime() {
		return this.startTime;
	}

	public void setStartTime(Long startTime) {
		this.startTime = startTime;
	}

	public Long getFinishTime() {
		return this.finishTime;
	}

	public void setFinishTime(Long finishTime) {
		this.finishTime = finishTime;
	}

	public boolean isIntroMode() {
		return this.introMode;
	}

	public void setIntroMode(boolean introMode) {
		this.introMode = introMode;
	}

	@JsonIgnore
	public boolean isFinished() {
		return this.status != null && EtlOperationStatus.valueOf(this.status).finished();
	}

	/**
	 * Rebuilds the progress meter as it would be loaded from the
	 * table_operation_progress_info
	 */
	public EtlProgressMeter toProgressMeter() {
		return EtlProgressMeter.fullInit(EtlOperationStatus.valueOf(this.status), toDate(this.startTime),
				toDate(this.finishTime), this.processingTime, this.pauseTime, this.minRecordId, this.maxRecordId,
				this.total, this.processed);
	}

	public static FinishedProgressSnapshot fromProgressMeter(EtlProgressMeter pm) {
		FinishedProgressSnapshot s = new FinishedProgressSnapshot();

		s.status = pm.getStatus() != null ? pm.getStatus().name() : null;
		s.minRecordId = pm.getMinRecordId();
		s.maxRecordId = pm.getMaxRecordId();
		s.total = pm.getTotal();
		s.processed = pm.getProcessed();
		s.processingTime = pm.getProcessingTimer() != null ? pm.getProcessingTimer().getElapsedSeconds() : 0;
		s.pauseTime = pm.getPauseTimer() != null ? pm.getPauseTimer().getElapsedSeconds() : 0;
		s.startTime = pm.getStartTime() != null ? pm.getStartTime().getTime() : null;
		s.finishTime = pm.getFinishTime() != null ? pm.getFinishTime().getTime() : null;

		return s;
	}

	private static Date toDate(Long time) {
		return time != null ? new Date(time) : null;
	}
}
