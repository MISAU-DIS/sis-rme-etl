package org.openmrs.module.epts.etl.connector;

/** Identifies the technology used by a data endpoint. */
public enum ConnectorType {
	// @formatter:off
	JDBC,
	REST,
	MESSAGE_QUEUE,
	FILE,
	CONSOLE,
	CUSTOM
	// @formatter:on
}
