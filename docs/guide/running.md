# Running the ETL

## Build

```bash
git clone git@github.com:MISAU-DIS/sis-rme-etl.git
cd sis-rme-etl
mvn clean install -DskipTests
```

The build and the execution need Java 11 or later.

The build produces the API JAR (`api/target/sisrme-etl-api-<version>.jar`), the OpenMRS module and
the optional [connector modules](connectors.md#connector-modules), each one as a single JAR with
its client libraries:

- `connector-kafka/target/connectors/etl-connector-kafka.jar`;
- `connector-jms/target/connectors/etl-connector-jms.jar`.

The JDBC drivers of PostgreSQL, SQL Server and Oracle are also
[optional modules](connectors.md#database-engines); the driver of MySQL is in the API JAR:

- `driver-postgresql/target/connectors/etl-driver-postgresql.jar`;
- `driver-sqlserver/target/connectors/etl-driver-sqlserver.jar`;
- `driver-oracle/target/connectors/etl-driver-oracle.jar`.

## Standalone

Run the API JAR with an ETL configuration:

```bash
java -Dlog.level=INFO -jar sisrme-etl-api-1.0.jar "path/to/configuration/file.json"
```

- `log.level` is one of `DEBUG`, `INFO`, `WARN` and `ERR`.
- `etl.env.file` (optional) names a properties file used to resolve the configuration
  [placeholders](configuration.md#placeholders-), for example
  `-Detl.env.file=etl/env.properties`.

### Installing connector modules

A connector or driver module is installed by adding its JAR to the classpath. Keep the module JARs in a
folder of their own and start the ETL with its main class:

```bash
java -Dlog.level=INFO \
  -cp "app/sisrme-etl-api-1.0.jar:app/connectors/*" \
  org.openmrs.module.epts.etl.Main "path/to/configuration/file.json"
```

On Windows, separate the classpath entries with `;`. The `JMS` module also needs the JMS client
library of the broker in the same folder (for example `artemis-jms-client-all` for ActiveMQ
Artemis).

When the ETL runs outside OpenMRS, the operations that depend on the OpenMRS API must use
processors that do not need it (see
[OpenMRS search index processor](../advanced/operation-tuning.md#openmrs-search-index-processor)).

## As an OpenMRS module

The module starts the configuration named by the global property `eptsetl.startupFile` when
`eptsetl.enabled` is true. Every global property whose name starts with `eptsetl.` is available to the
configuration as a placeholder, without the prefix (`eptsetl.migrDstDb` resolves `${migrDstDb}`).

The connector and driver modules are packaged into the OpenMRS module with the Maven profiles of the
same name:

```bash
mvn clean install -DskipTests -Pconnector-kafka,connector-jms,driver-postgresql
```

The `connector-jms` profile does not include the JMS client of a broker: add the client library
of the broker as a dependency of that profile in `omod/pom.xml`.

The global properties declared by the module are listed below. Besides the engine settings, many of
them are placeholders used by the SIS-RME migration and synchronization configurations.

| Property | Default | Description |
|---|---|---|
| `eptsetl.autoCommit` | `false` | Enable automatic database commit. |
| `eptsetl.binaryLogWriting` | `false` | Whether the changes made by the ETL must be written to the MySQL binary log (true, false or DEFAULT to keep the server setting). |
| `eptsetl.openmrsIndexUpdateProcessor` | `org.openmrs.module.epts.etl.openmrs.processor.OpenMrsInternalIndexUpdateProcessor` | Processor used by the OpenMRS search index update operation: org.openmrs.module.epts.etl.openmrs.processor.OpenMrsInternalIndexUpdateProcessor (in-process OpenMRS API, default) or org.openmrs.module.epts.etl.openmrs.processor.OpenMrsIndexUpdateProcessor (HTTP, for runs outside OpenMRS). |
| `eptsetl.ccrProgramId` | `6` | CCR program ID. |
| `eptsetl.etlConfDir` | `/opt/openmrs/etl/conf` | Directory containing ETL configuration files. |
| `eptsetl.connectionIsolationLevel` | `TRANSACTION_REPEATABLE_READ` | Database transaction isolation level. |
| `eptsetl.driveClassName` | `com.mysql.cj.jdbc.Driver` | JDBC driver class. |
| `eptsetl.dataModelType` | `static` | EPTS ETL data model type. |
| `eptsetl.defaultExceptionBehavior` | `ABORT_PROCESS` | Behavior applied to exceptions that carry no behavior of their own. |
| `eptsetl.defaultInconsistencyBehavior` | `ABORT_PROCESS` | Default behavior when an inconsistency is detected. |
| `eptsetl.disableDemographics` | `true` | Disable demographic processing. |
| `eptsetl.syncDstConnectionURI` |  | SYNC: Destination database connection URI. |
| `eptsetl.migrDstConnectionURI` |  | MIGR: Destination database connection URI. |
| `eptsetl.syncDstDb` |  | SYNC: Destination database name. |
| `eptsetl.migrDstDb` |  | MIGR: Destination database name. |
| `eptsetl.syncDstUserPassword` |  | SYNC: Destination database password. |
| `eptsetl.migrDstUserPassword` |  | MIGR: Destination database password. |
| `eptsetl.syncDstUserName` |  | SYNC: Destination database username. |
| `eptsetl.migrDstUserName` |  | MIGR: Destination database username. |
| `eptsetl.enabled` | `false` | Enables or disables automatic ETL execution. |
| `eptsetl.extraCondition` | `true` | Enable additional extraction conditions for synchronization. |
| `eptsetl.hivDestinationLocationId` | `DESTINATION_LOCATION_ID` | Destination location ID for HIV data. |
| `eptsetl.ignoreAllStartupScripts` | `false` | EPTS ETL ignore startup scripts. |
| `eptsetl.migrSrcStartupScripts` | `migr/src/metadata_mapping.sql;migr/src/sesp_sisrme_drug.sql` | Startup scripts (separated by ;) executed on the migration source database. |
| `eptsetl.migrDstStartupScripts` | `migr/dst/prepare_schema.sql;migr/dst/ensure_default_admin.sql` | Startup scripts (separated by ;) executed on the migration destination database. |
| `eptsetl.syncSrcStartupScripts` | `sync/src/metadata_mapping.sql;sync/src/sync_data_structure.sql` | Startup scripts (separated by ;) executed on the sync source database. |
| `eptsetl.includedPatientExtraCondition` | `true` | Enable additional patient extraction conditions. |
| `eptsetl.encounterToMigrateCondition` | `not exists` | Operator applied to sesp_sisrme_encounter_to_migrate on the encounter extraction conditions: exists migrates only the listed encounters (initial central migration); not exists migrates the remaining ones (local health facility server). |
| `eptsetl.includedPersonBExtraCondition` | `true` | Enable additional person B extraction conditions. |
| `eptsetl.includedPersonExtraCondition` | `true` | Enable additional person extraction conditions. |
| `eptsetl.locationName` | `CS JNUNO_Mabjaia` | Source location name used by the ETL. |
| `eptsetl.logLevel` | `WARN` | Default ETL log level. |
| `eptsetl.logLevelConfiguration` | `WARN` | Log level for ETL configuration. |
| `eptsetl.logLevelConnection` | `WARN` | Log level for ETL database connections. |
| `eptsetl.logLevelController` | `WARN` | Log level for ETL controllers. |
| `eptsetl.logLevelDao` | `WARN` | Log level for ETL DAO operations. |
| `eptsetl.logLevelEngine` | `WARN` | Log level for ETL engines. |
| `eptsetl.logLevelProcessor` | `WARN` | Log level for ETL processors. |
| `eptsetl.maxSupportedProcessors` | `1` | Maximum number of processors supported by the ETL. |
| `eptsetl.parallelProcessingStrategy` | `SINGLE_THREAD` | Parallel processing strategy used by the ETL. |
| `eptsetl.prepProgramId` | `25` | PrEP program ID. |
| `eptsetl.processingBatch` | `100` | Number of records processed in each batch. |
| `eptsetl.etlRootDir` | `/opt/openmrs/etl` | Root directory used by the ETL. |
| `eptsetl.runInDebugMode` | `false` | Enable ETL debug execution mode. |
| `eptsetl.smiDestinationLocationId` | `DESTINATION_LOCATION_ID` | Destination location ID for SMI data. |
| `eptsetl.syncSrcConnectionURI` |  | SYNC: Source database connection URI. |
| `eptsetl.migrSrcConnectionURI` |  | MIGR: Source database connection URI. |
| `eptsetl.syncSrcDb` |  | SYNC: Source database name. |
| `eptsetl.migrSrcDb` |  | MIGR: Source database name. |
| `eptsetl.srcLocationList` | `SOURCE_LOCATION_LIST` | List of source locations. |
| `eptsetl.syncSrcUserPassword` |  | SYNC: Source database password. |
| `eptsetl.migrSrcUserPassword` |  | MIGR: Source database password. |
| `eptsetl.syncSrcUserName` |  | SYNC: Source database username. |
| `eptsetl.migrSrcUserName` |  | MIGR: Source database username. |
| `eptsetl.stageRecordIssueBehavior` | `ABORT_PROCESS` | Behavior when an issue is detected in a staging record. |
| `eptsetl.startupFile` | `/opt/openmrs/etl/conf/sync/sis_rme_sesp_sync.json,/opt/openmrs/etl/conf/migr/sesp_sis_rme_migration.json` | EPTS ETL startup configuration file. |
| `eptsetl.syncDestinationLocationId` | `212` | Destination location ID for synchronization. |
| `eptsetl.syncFragments` | `sync/sesp-sync-fragments/*.json` | Path to synchronization fragment configuration files. |
| `eptsetl.tarvProgramId` | `2` | TARV program ID. |
| `eptsetl.binPojoDirectory` | `database-model/pojo/target/classes` | Optional directory where compiled POJO classes are written. |
| `eptsetl.srcPojoDirectory` | `database-model/pojo/src/main/java` | Optional directory where generated POJO source files are written. |
| `eptsetl.maxActiveConnections` | `12` | Maximum number of active database connections. |
| `eptsetl.maxIdleConnections` | `12` | Maximum number of idle database connections. |
| `eptsetl.minIdleConnections` | `4` | Minimum number of idle database connections. |
| `eptsetl.defaultUserId` | `1` | Default OpenMRS user ID used by the ETL. |
| `eptsetl.dstTarvServiceId` | `TARV_SERVICE_ID` | Destination TARV service ID. |
| `eptsetl.dstCcrServiceId` | `CCR_SERVICE_ID` | Destination CCR service ID. |
| `eptsetl.dstPrepServiceId` | `PREP_SERVICE_ID` | Destination PrEP service ID. |
| `eptsetl.overrideExistingDataModelElement` | `false` | Whether existing ETL data model elements should be overridden. |
| `eptsetl.autoGenerateDataModelForParents` | `false` | Whether data model should be automatically generated for parent elements. |
| `eptsetl.disableDataModelGeneration` | `true` | Disable automatic data model generation. |
| `eptsetl.disableMultithreadingSearch` | `false` | Disable multithreading during data search. |
| `eptsetl.resumeFinishedOnNewRecords` | `false` | When true, an ETL item already finished is reopened on the next start if its source has records beyond the saved max record id, and only those new records are processed. Ignored when mustRestartInTheEnd is true. |
| `eptsetl.extraDataSourcesCountMode` | `IGNORE` | Defines whether the extra data sources (and the destinations applyCondition) are considered when the total of records of each ETL item is calculated: IGNORE (only the main extraction query is counted), SQL (required extra data sources translatable to SQL are added to the count query) or EVALUATE (each candidate record is evaluated as on the transformation). Set at the root of the ETL configuration; can be overridden per operation and per ETL item. |
| `eptsetl.quickStatusCheck` | `false` | When true, the finished status of each ETL item is read from its file under the process status "threads" folder instead of querying table_operation_progress_info. Items not finished on file are still loaded from the database. At process level, a process whose status file has a finish time is skipped without building its operations. |
| `eptsetl.introMode` | `false` | Intro mode for configuration sweep tests: each ETL item is finished as soon as introModePercentage of its records are processed, even if records remain. Turn it off to complete them later. |
| `eptsetl.introModePercentage` | `10` | Percentage (1 to 100) of the records of each ETL item processed in intro mode. |
| `eptsetl.openmrsBaseUrl` | `http://refapp-tomcat:8080/openmrs` | Base URL of the OpenMRS REST API. |
| `eptsetl.openmrsReadinessTimeoutSeconds` | `240` | Maximum time to wait for OpenMRS startup before cancelling automatic ETL startup. |
| `eptsetl.openmrsReadinessPollSeconds` | `30` | Interval between OpenMRS startup readiness checks. |
| `eptsetl.openmrsStartupStabilizationSeconds` | `60` | Continuous readiness period required after the OpenMRS HTTP connector becomes available and before the ETL starts. |
| `eptsetl.openmrsUsername` |  | Username used to authenticate with the OpenMRS REST API. |
| `eptsetl.openmrsPassword` |  | Password used to authenticate with the OpenMRS REST API. |
| `eptsetl.runningRemigrate` | `false` | Enable remigration rules. |
| `eptsetl.syncStageSchema` | `data_migration_stage_area` | Staging database schema used by migration and remigration. |

## The ETL root directory

`etlRootDirectory` holds the files of the process. Its main folders are:

- `dump-scripts/` – SQL files referenced by the configuration (`extraConditionForExtract`,
  `script`, transformers, validators), and `dump-scripts/startup/` for the
  [startup scripts](../advanced/startup-scripts.md);
- `process_status/` – the state of the process and of its operations (including the `threads`
  files read by the [quick status check](../advanced/operation-tuning.md#quick-status-check));
  creating `process_status/stop_requested.info` asks the running process to stop;
- `database-model/schema-metadata/` – the precompiled schema metadata (see
  [Data model](../advanced/data-model.md));
- `stage/` – the file of the stage area, when it is not kept in a database (see
  [ETL state connection](connectors.md#etl-state-connection));
- `data/<originAppLocationCode>/` – the files written by file-based destinations.

## Process templates

Templates of configuration files for common processes.

### The generic etl configuration template

This could be used for simple or complex etl processes. Using this template each src record will be transformed and saved to the destination database. The template for this process can be found [here](../process_templates/generic_etl.json)

### The database merge configuration template

The database merge is a process of joining together one or more databases. The template for this process can be found [here](../process_templates/db_merge.json)

### The database extract configuration template

The database extraction is a process of extracting a set of data from the src database to a dst database. The template for this process can be found [here](../process_templates/db_extract.json)

### The records update configuration template

The record update can be useful if you want to perform the update of records using data from a src database. The template for this process can be found [here](../process_templates/db_update.json)

### The records deletion configuration template

This process performs physical remotion of records on the target database. The template for this process can be found [here](../process_templates/db_delete.json)

## Examples

Runnable examples are available in [docs/demo](../demo/README.md#etl-demos).
