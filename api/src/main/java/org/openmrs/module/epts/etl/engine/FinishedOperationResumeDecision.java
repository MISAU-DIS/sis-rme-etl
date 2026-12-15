package org.openmrs.module.epts.etl.engine;

import java.util.function.LongSupplier;

/**
 * Decides whether an already finished etl item must be reopened because new
 * records appeared on the source (see {@code resumeFinishedOnNewRecords}).
 * <p>
 * Only records beyond the saved maxRecordId are considered: updates on already
 * processed records and old records that only now satisfy the item filters are
 * not detected.
 */
public final class FinishedOperationResumeDecision {

	private final long minRecordId;

	private final long maxRecordId;

	private final long resumeFromRecordId;

	private FinishedOperationResumeDecision(long minRecordId, long maxRecordId, long resumeFromRecordId) {
		this.minRecordId = minRecordId;
		this.maxRecordId = maxRecordId;
		this.resumeFromRecordId = resumeFromRecordId;
	}

	public long getMinRecordId() {
		return this.minRecordId;
	}

	public long getMaxRecordId() {
		return this.maxRecordId;
	}

	public long getResumeFromRecordId() {
		return this.resumeFromRecordId;
	}

	@Override
	public String toString() {
		return "[" + this.resumeFromRecordId + " - " + this.maxRecordId + "] (min " + this.minRecordId + ")";
	}

	/**
	 * @param savedMinRecordId   the minRecordId saved when the item was finished
	 * @param savedMaxRecordId   the maxRecordId saved when the item was finished
	 * @param currentMinRecordId supplies the current min record on the source (only
	 *                           called when nothing was found on the previous run)
	 * @param currentMaxRecordId supplies the current max record on the source
	 * @return the decision or null if there is no new record to process
	 */
	public static FinishedOperationResumeDecision decide(long savedMinRecordId, long savedMaxRecordId,
			LongSupplier currentMinRecordId, LongSupplier currentMaxRecordId) {

		if (savedMinRecordId == 0) {
			// The source was empty when the item was finished
			long newMin = currentMinRecordId.getAsLong();
			long newMax;

			if (newMin == 0) {
				return null;
			}

			newMax = currentMaxRecordId.getAsLong();

			return new FinishedOperationResumeDecision(newMin, Math.max(newMin, newMax), newMin);
		}

		long newMax = currentMaxRecordId.getAsLong();

		if (newMax <= savedMaxRecordId) {
			return null;
		}

		return new FinishedOperationResumeDecision(savedMinRecordId, newMax, savedMaxRecordId + 1);
	}

	/**
	 * Resolves the effective value of resumeFinishedOnNewRecords for an item.
	 * 
	 * @param itemValue           the value on the etl item (null means not defined)
	 * @param operationValue      the value on the operation
	 * @param resumable           true if the operation saves its progress
	 * @param mustRestartInTheEnd true if the operation restarts in the end (this
	 *                            mode already reprocesses the whole range, so it
	 *                            takes precedence)
	 */
	public static boolean isEnabled(Boolean itemValue, boolean operationValue, boolean resumable,
			boolean mustRestartInTheEnd) {

		if (!resumable || mustRestartInTheEnd) {
			return false;
		}

		return itemValue != null ? itemValue.booleanValue() : operationValue;
	}
}
