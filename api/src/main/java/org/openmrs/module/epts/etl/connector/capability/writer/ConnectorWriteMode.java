package org.openmrs.module.epts.etl.connector.capability.writer;

/** Persistence operation requested from a destination connector. */
public enum ConnectorWriteMode {
	// @formatter:off
	INSERT,
	UPDATE,
	UPDATE_ALL,
	DELETE_ALL
	// @formatter:on
}
