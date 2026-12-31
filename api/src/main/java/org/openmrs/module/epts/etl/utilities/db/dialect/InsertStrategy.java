package org.openmrs.module.epts.etl.utilities.db.dialect;

/**
 * How the records of a batch are sent to the database
 */
public enum InsertStrategy {
	// @formatter:off
	/**
	 * One insert with all the records. The generated ids come in the same order.
	 */
	MULTIPLE_ROWS,
	/**
	 * One prepared insert sent once with the values of all the records. The
	 * generated ids are not returned.
	 */
	JDBC_BATCH,
	/**
	 * One prepared insert executed for each record, which returns its generated id.
	 */
	ONE_BY_ONE;
	// @formatter:on

	public boolean isMultipleRows() {
		return this == MULTIPLE_ROWS;
	}

	public boolean isJdbcBatch() {
		return this == JDBC_BATCH;
	}

	public boolean isOneByOne() {
		return this == ONE_BY_ONE;
	}
}
