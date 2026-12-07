package org.openmrs.module.epts.etl.conf.types;

/**
 * Defines when the local copy (materialization) of an external data source is refreshed. Whatever the
 * strategy, the copy is (re)loaded when the local table does not exist or when the definition of the
 * external data source changed since the last refresh, and it is never loaded twice in the same run of
 * the process.
 */
public enum ExternalDataSourceRefreshStrategy {
	// @formatter:off

	/**
	 * The copy is reloaded each time the process starts (default).
	 */
	ON_PROCESS_START,

	/**
	 * The copy is reloaded when the process starts and the last refresh is older than maxAgeSeconds.
	 */
	MAX_AGE,

	/**
	 * The copy is loaded only when the local table does not exist (or the definition changed).
	 */
	IF_MISSING;

	// @formatter:on

	public boolean isOnProcessStart() {
		return this == ON_PROCESS_START;
	}

	public boolean isMaxAge() {
		return this == MAX_AGE;
	}

	public boolean isIfMissing() {
		return this == IF_MISSING;
	}
}
