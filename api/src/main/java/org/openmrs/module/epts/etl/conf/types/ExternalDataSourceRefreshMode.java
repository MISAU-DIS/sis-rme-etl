package org.openmrs.module.epts.etl.conf.types;

/**
 * Defines how the local copy of an external data source is refreshed.
 */
public enum ExternalDataSourceRefreshMode {
	// @formatter:off

	/**
	 * All the data is reloaded on a temporary table which then atomically replaces the local table.
	 */
	FULL;

	// @formatter:on
}
