package org.openmrs.module.epts.etl.conf.types;

/**
 * Defines when a startup script is executed again on a database where it was already executed.
 */
public enum StartupScriptRunPolicy {
	// @formatter:off

	/** Executed only once on each database (default) */
	ONCE,

	/** Executed again when the content (checksum) of the script changes */
	ON_CHANGE,

	/** Executed each time the configuration starts. Only for idempotent scripts */
	ALWAYS;

	// @formatter:on
}
