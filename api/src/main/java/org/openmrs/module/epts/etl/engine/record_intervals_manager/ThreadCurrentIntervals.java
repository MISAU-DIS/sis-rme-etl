package org.openmrs.module.epts.etl.engine.record_intervals_manager;

import java.util.ArrayList;
import java.util.List;

import org.openmrs.module.epts.etl.utilities.CommonUtilities;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * Represents the current intervals to be processed in an
 * {@link ThreadRecordIntervalsManager}
 */
public class ThreadCurrentIntervals extends IntervalExtremeRecord {

	static final CommonUtilities utilities = CommonUtilities.getInstance();

	private List<IntervalExtremeRecord> internalIntervals;

	private boolean initialized;

	private int qtyProcessors;

	private boolean skippedRecordProcessed;

	public ThreadCurrentIntervals() {
	}

	public ThreadCurrentIntervals(long minRecordId, long maxRecordId, int qtyProcessors) {
		super(minRecordId, maxRecordId);

		this.qtyProcessors = qtyProcessors;

		this.init();
	}

	public List<IntervalExtremeRecord> getInternalIntervals() {
		return this.internalIntervals;
	}

	public void setInternalIntervals(List<IntervalExtremeRecord> internalIntervals) {
		this.internalIntervals = internalIntervals;
	}

	public boolean isInitialized() {
		return this.initialized;
	}

	public void setInitialized(boolean initialized) {
		this.initialized = initialized;
	}

	public int getQtyProcessors() {
		return this.qtyProcessors;
	}

	public boolean isSkippedRecordProcessed() {
		return this.skippedRecordProcessed;
	}

	public void setSkippedRecordProcessed(boolean skippedRecordProcessed) {
		this.skippedRecordProcessed = skippedRecordProcessed;
	}

	@JsonIgnore
	public boolean isFullProcessed() {
		return utilities.listHasNoElement(this.getAllNotProcessed()) && this.isSkippedRecordProcessed();
	}

	private void init() {
		long qtyAvaliablerecords = this.getMaxRecordId() - this.getMinRecordId() + 1;
		long engineAlocatedRecs;
		IntervalExtremeRecord currLimits = null;

		if (qtyAvaliablerecords < this.getQtyProcessors()) {
			this.qtyProcessors = (int) qtyAvaliablerecords;
		}

		engineAlocatedRecs = qtyAvaliablerecords / this.getQtyProcessors();

		this.internalIntervals = new ArrayList<>(this.qtyProcessors);

		for (int i = 0; i < this.getQtyProcessors(); i++) {
			IntervalExtremeRecord limits;

			if (currLimits == null) {
				limits = new IntervalExtremeRecord(this.getMinRecordId(),
						this.getMinRecordId() + engineAlocatedRecs - 1);

				currLimits = limits;

			} else {

				// Last processor
				if (i == this.getQtyProcessors() - 1) {
					limits = new IntervalExtremeRecord(currLimits.getMaxRecordId() + 1, this.getMaxRecordId());
				} else {
					limits = new IntervalExtremeRecord(currLimits.getMaxRecordId() + 1,
							currLimits.getMaxRecordId() + engineAlocatedRecs);
				}
				currLimits = limits;
			}

			this.getInternalIntervals().add(limits);
		}
	}

	@JsonIgnore
	public List<IntervalExtremeRecord> getAllNotProcessed() {
		List<IntervalExtremeRecord> notProcessed = new ArrayList<>();

		if (this.getInternalIntervals() == null) {
			return notProcessed;
		}

		for (IntervalExtremeRecord i : this.getInternalIntervals()) {

			if (!i.isProcessed()) {
				notProcessed.add(i);
			}
		}

		return notProcessed;
	}

	@JsonIgnore
	public ThreadCurrentIntervals cloneMe() {
		ThreadCurrentIntervals cloned = new ThreadCurrentIntervals(this.getMinRecordId(), this.getMaxRecordId(),
				this.getQtyProcessors());

		cloned.setInternalIntervals(new ArrayList<>());

		if (this.hasInternalIntervals()) {

			for (IntervalExtremeRecord er : this.getInternalIntervals()) {
				cloned.getInternalIntervals().add(er.cloneMe());
			}
		}

		cloned.setInternalIntervals(this.getInternalIntervals());

		return cloned;
	}

	@JsonIgnore
	private boolean hasInternalIntervals() {
		return utilities.listHasElement(this.getInternalIntervals());
	}

	@Override
	public void markAsProcessed() {

		if (this.getInternalIntervals() == null) {
			return;
		}

		for (IntervalExtremeRecord i : this.getInternalIntervals()) {
			i.markAsProcessed();
		}
	}

	public void markSkippedRecordsAsProcessed() {
		this.setSkippedRecordProcessed(true);
	}
}
