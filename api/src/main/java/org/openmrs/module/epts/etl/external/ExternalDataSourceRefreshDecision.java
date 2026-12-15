package org.openmrs.module.epts.etl.external;

import org.openmrs.module.epts.etl.conf.types.ExternalDataSourceRefreshStrategy;

/**
 * What must be done with the local table of an external data source when the
 * process starts.
 */
public enum ExternalDataSourceRefreshDecision {
	// @formatter:off
	/** The data source was already materialized on the current run of the process */
	SKIP_ALREADY_REFRESHED_ON_RUN(false),
	/** The local table is up to date according to the refresh strategy */
	SKIP_UP_TO_DATE(false),
	/** The local table does not exist */
	REFRESH_MISSING(true),
	/** The definition of the data source changed since the last refresh */
	REFRESH_DEFINITION_CHANGED(true),
	/** The refresh strategy is ON_PROCESS_START */
	REFRESH_ON_PROCESS_START(true),
	/** MAX_AGE strategy and there is no record of the last refresh */
	REFRESH_NO_STATE(true),
	/** MAX_AGE strategy and the last refresh is older than maxAgeSeconds */
	REFRESH_EXPIRED(true);
	// @formatter:on

	private final boolean refresh;

	ExternalDataSourceRefreshDecision(boolean refresh) {
		this.refresh = refresh;
	}

	public boolean isRefresh() {
		return this.refresh;
	}

	/**
	 * @param strategy              the refresh strategy
	 * @param maxAgeSeconds         the max age (for
	 *                              {@link ExternalDataSourceRefreshStrategy#MAX_AGE})
	 * @param alreadyRefreshedOnRun if the data source was already materialized on
	 *                              the current run
	 * @param tableExists           if the local table exists
	 * @param storedHash            the definition hash of the last refresh (null if
	 *                              there is no record)
	 * @param currentHash           the current definition hash
	 * @param ageSeconds            seconds since the last refresh (null if there is
	 *                              no record)
	 */
	public static ExternalDataSourceRefreshDecision decide(ExternalDataSourceRefreshStrategy strategy,
			Integer maxAgeSeconds, boolean alreadyRefreshedOnRun, boolean tableExists, String storedHash,
			String currentHash, Long ageSeconds) {

		if (alreadyRefreshedOnRun && tableExists) {
			return SKIP_ALREADY_REFRESHED_ON_RUN;
		}

		if (!tableExists) {
			return REFRESH_MISSING;
		}

		if (storedHash != null && !storedHash.equals(currentHash)) {
			return REFRESH_DEFINITION_CHANGED;
		}

		switch (strategy) {
		case ON_PROCESS_START:
			return REFRESH_ON_PROCESS_START;

		case IF_MISSING:
			return SKIP_UP_TO_DATE;

		case MAX_AGE:
			if (storedHash == null || ageSeconds == null) {
				return REFRESH_NO_STATE;
			}

			return maxAgeSeconds != null && ageSeconds > maxAgeSeconds ? REFRESH_EXPIRED : SKIP_UP_TO_DATE;

		default:
			throw new IllegalArgumentException("Unsupported refresh strategy: " + strategy);
		}
	}
}
