package org.openmrs.module.epts.etl.conf.types;

/**
 * Defines how the structure of the local table of an external data source is determined.
 */
public enum ExternalDataSourceStructure {
	// @formatter:off

	/**
	 * The columns are created from the metadata of the result of the query (or of the table). The
	 * primary key and the indexes come from the materialization configuration. Default for a query.
	 */
	FROM_RESULTSET,

	/**
	 * The definition of the source table (columns, types, primary key and indexes) is copied, without
	 * the foreign keys. Only allowed for a table external data source, for which it is the default.
	 */
	COPY_SOURCE_TABLE;

	// @formatter:on

	public boolean isFromResultset() {
		return this == FROM_RESULTSET;
	}

	public boolean isCopySourceTable() {
		return this == COPY_SOURCE_TABLE;
	}
}
