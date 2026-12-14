package org.openmrs.module.epts.etl.conf.datasource;

/**
 * How the fields of a JSON record are laid out.
 */
public enum JsonRecordFormat {
	// @formatter:off
	/** A plain JSON object: each property is a field. */
	OBJECT,
	/**
	 * A change-message object whose fields are listed in a {@code columns} array:
	 * {@code {"columns": [{"name": ..., "column_type": ..., "value": ...}]}}.
	 */
	COLUMN_LIST
	// @formatter:on
}
