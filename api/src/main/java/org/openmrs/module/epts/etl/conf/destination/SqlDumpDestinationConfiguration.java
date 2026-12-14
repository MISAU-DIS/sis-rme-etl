package org.openmrs.module.epts.etl.conf.destination;

/**
 * Logical destination records written as SQL INSERT statements (a dump). The
 * table of the statements is the {@code tableName} property of the resource or,
 * without it, the resource name without its extension.
 */
public class SqlDumpDestinationConfiguration extends AbstractRecordDestinationConfiguration {
}
