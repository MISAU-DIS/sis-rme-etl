package org.openmrs.module.epts.etl.engine;

/**
 * Decides when an etl item processed in intro mode must be finished.
 */
public final class IntroModeLimit {

	private IntroModeLimit() {
	}

	/**
	 * @param percentage           the percentage of records to process (1 to 100)
	 * @param total                the total of records of the item (0 or less when
	 *                             unknown)
	 * @param processed            the records already processed
	 * @param minRecordId          the min record of the item
	 * @param maxRecordId          the max record of the item
	 * @param lastAnalyzedRecordId the last record id of the processed intervals (0
	 *                             if nothing was analyzed yet). Only used when the
	 *                             total is unknown
	 * @return true if the percentage of records was reached
	 */
	public static boolean isReached(int percentage, long total, long processed, long minRecordId, long maxRecordId,
			long lastAnalyzedRecordId) {

		long range;
		long analyzed;

		if (percentage >= 100) {
			return false;
		}

		if (total > 0) {
			long target = (long) Math.ceil(total * percentage / 100.0);

			return processed >= Math.max(1, target);
		}

		range = maxRecordId - minRecordId + 1;

		if (range <= 0 || lastAnalyzedRecordId < minRecordId) {
			return false;
		}

		analyzed = lastAnalyzedRecordId - minRecordId + 1;

		return analyzed * 100 >= range * percentage;
	}
}
