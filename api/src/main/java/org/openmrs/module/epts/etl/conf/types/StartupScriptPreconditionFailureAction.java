package org.openmrs.module.epts.etl.conf.types;

/**
 * What to do when the precondition of a list of startup scripts is not satisfied.
 */
public enum StartupScriptPreconditionFailureAction {
	// @formatter:off

	/** The process is aborted (default): the database is not the expected one */
	ABORT,

	/** The scripts of the list are not executed and the process continues */
	SKIP;

	// @formatter:on
}
