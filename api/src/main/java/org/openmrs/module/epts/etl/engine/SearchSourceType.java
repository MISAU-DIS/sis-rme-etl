package org.openmrs.module.epts.etl.engine;

import org.openmrs.module.epts.etl.conf.EtlItemConfiguration;

/**
 * On an {@link EtlItemConfiguration} Specify the search source type. The type
 * could be SOURCE OR TARGET. SOURCE tells that the search will be performed on
 * source table, and TARGET tell that the search will be performed on target
 * table
 */
public enum SearchSourceType {
	// @formatter:off
	/**
	 * Sorce table
	 */
	SOURCE,
	/**
	 * Target or Destination table
	 */
	TARGET;
	// @formatter:on

	public boolean isSource() {
		return this.equals(SOURCE);
	}

	public boolean isTarget() {
		return this.equals(TARGET);
	}
}
