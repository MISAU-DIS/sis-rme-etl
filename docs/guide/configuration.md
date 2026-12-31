# Configuration

The ETL is driven by a JSON configuration file, mapped to the
[EtlConfiguration](../../api/src/main/java/org/openmrs/module/epts/etl/conf/EtlConfiguration.java)
class.

An `EtlConfiguration` normally contains:

- general settings, such as `originAppLocationCode` and `etlRootDirectory`;
- a reusable `connectors` catalog;
- optional `validators` checked before the process starts;
- one or more `operations`;
- optional `dataModel`, `startupScripts` and `params` settings;
- one or more root `etlItemConfiguration` entries.

```text
EtlConfiguration
  ├─ originAppLocationCode, etlRootDirectory, ...
  ├─ connectors[]
  ├─ validators[]
  ├─ operations[]
  ├─ dataModel
  ├─ startupScripts[]
  ├─ params
  └─ etlItemConfiguration[]
       ├─ source
       │    ├─ connector ──────────────> connector endpoint
       │    ├─ exactly one primary source
       │    │    ├─ tableDataSource ───> tableName
       │    │    ├─ jsonDataSource ────> name
       │    │    └─ csvDataSource ─────> name
       │    └─ extra*DataSource[]
       └─ destinations[]
            ├─ resource ───────────────> ConnectorRecordWriter
            └─ inferred/explicit physical adapter
```

The primary source is inferred during initialization. There is no `primary`
property: exactly one of `tableDataSource`, `jsonDataSource` or
`csvDataSource` must be configured.

The file is usually organized in eight sections:

![config-sections](../config-sections.png)

1. **General settings** applied across all operations and ETL items of the process, such as
   `originAppLocationCode` and `etlRootDirectory` (see [Root properties](#root-properties)).
2. **`connectors`**: the endpoints of the source and destination systems (see [Connectors](connectors.md)).
3. **`validators`**: conditions checked when the configuration starts; a failure can abort the process or
   only be logged (see [Validators](../advanced/validators.md)).
4. **`operations`**: the parameters of each [operation](operations.md) in the process.
5. **`dataModel`**: how database objects and the physical schema metadata are represented and loaded (see
   [Data model](../advanced/data-model.md)).
6. **`startupScripts`**: SQL scripts run on the source or destination databases before the ETL items are
   processed (see [Startup scripts](../advanced/startup-scripts.md)).
7. **`params`**: values that can be referenced throughout the configuration, typically in queries and
   transformers (see [Parameters in SQL](sources.md#parameters-in-sql-param)).
8. **`etlItemConfiguration`**: the [ETL items](sources.md), defining the rules for how data extraction,
   transformation and loading should be performed.

## Root properties

- *etlRootDirectory*: The absolute path to the directory where all process-related files will be stored.
- *dataModel*: Defines how database objects and physical schema metadata are represented and loaded. See [Data model](../advanced/data-model.md).
- *childConfigFilePath*: The absolute path to another JSON configuration file defining a process to be executed after the current one completes. This enables chaining multiple processes in sequence, which is useful for scenarios such as merging multiple databases.
- *originAppLocationCode*: A token representing the location where the process is executed. In merge scenarios, this typically represents the source location.
- *manualStart*: An optional boolean indicating whether the process should be started manually. If set to true, the process will not start automatically when the application starts.
- *params*: A map of configurable parameters that can be referenced throughout the ETL configuration, typically within queries and transformers.
- *disabled*: Indicates whether the process is disabled.
- *syncStageSchema*: An optional value defining the database schema used for staging ETL data. If not specified, the default schema "etl_stage_area" will be used.
- *stageConnector*: The `id` of the JDBC connector whose database keeps the stage area. If not specified, it is kept in the source database or, when the user cannot create it there, in a file. See [ETL state connection](connectors.md#etl-state-connection).
- *doNotTransformsPrimaryKeys*: Indicates whether primary keys should be transformed. If true, source primary keys are preserved in the destination; if false, new primary keys are generated.
- *manualMapPrimaryKeyOnField*: If specified, this field will be used as the primary key for tables that do not explicitly define one but contain a matching field. This value can be overridden at the ETL item configuration level.
- *relationshipResolutionStrategy*: Defines how the ETL engine handles relationship (foreign key) resolution. By default, the engine attempts to resolve and validate related records in the destination database.
  Supported values:
  - *RESOLVE* – Default behavior. The ETL engine resolves and retrieves the corresponding record in the destination database.
  - *SKIP* – Skips relationship resolution. The transformed value is written directly to the destination field without validation.
  - *VALIDATE_ONLY* – Only validates that the referenced record exists in the destination database. If not, the process reacts according to the configured error handling strategy.
- *autoIncrementHandlingType*: Defines how auto-increment fields defined at the database schema level should be handled.
  - *AS_SCHEMA_DEFINED* – The ETL process respects the auto-increment behavior defined in the schema (default).
  - *IGNORE_SCHEMA_DEFINITION* – The ETL process ignores the schema definition and manually controls primary key generation.
  This value can be overridden at the ETL item configuration level.
- *defaultFieldValues*: Global default values used when the ETL engine creates default records in the destination; see [Default field values](#default-field-values).
- *primaryKeyInitialIncrementValue*: The initial value of the auto-increment (or identity) of the destination tables. When the
  ETL configuration is loaded, the auto-increment of each destination table that is empty and has an
  auto-increment primary key is restarted with this value; the records loaded afterwards
  receive their primary keys from the database, starting at that value. Tables that already have records keep their
  current sequence, and the value is ignored when it is not greater than zero. When the ETL generates the primary
  keys itself, the value is also used as the id of the default record created for a destination table. If
  *autoIncrementHandlingType* is not set and the value is greater than zero, it defaults to
  *IGNORE_SCHEMA_DEFINITION* (used for the tables that cannot have their auto-increment changed). This setting can
  be overridden at the ETL item or destination level.
- *dynamicSrcConf*: Expands the configuration once per record of a dynamic source (a table, JSON or CSV read through a connector). See [Dynamic configuration](../advanced/dynamic-src-conf.md).
- *finalizer*: Defines additional tasks to be executed after the process has completed. See [Finalizer](../advanced/finalizer.md).
- *startupScripts*: Lists of SQL scripts executed when the configuration starts, each bound to one database. See [Startup scripts](../advanced/startup-scripts.md).
- *reRunable*: By default, completed processes are not re-executed. When set to true, the process can be restarted and executed again from the beginning.
- *relatedEtlSrcTables*: Defines additional source tables that are not explicitly configured but are related to the main source tables. Declaring these tables ensures they are treated as part of the ETL domain rather than metadata, which is critical for correct relationship resolution, joins, and dependency handling.
- *defaultInconsistencyBehavior*: Defines the default behavior when a data inconsistency is detected during the ETL process. This acts as a global fallback when no specific behavior is defined at a lower level (e.g., field or transformer).
  Supported values:
  - *MARK_RECORD_AS_FAILED* – The record is marked as failed and processing continues.
  - *SET_TO_NULL* – The affected field value is set to null.
  - *ABORT_PROCESS* – The process is interrupted by throwing an exception.
- *defaultExceptionBehavior*: The behavior applied to an exception that carries no behavior of its own, such as an
  unexpected database or transformation error. Several ETL elements define their own behavior for the issues they
  detect, and that behavior always takes precedence over this property (see
  [Exception handling](#exception-handling)). The default is *ABORT_PROCESS*. Supported values:
  - *ABORT_PROCESS* – The exception is propagated and the ETL process is interrupted.
  - *LOG* – The exception is logged and the record is marked as failed; processing continues with the next record.
  - *MARK_RECORD_AS_FAILED* – Same as *LOG*: the record is marked as failed and processing continues.
  - *IGNORE* – A warning is logged and the record is skipped without being marked as failed.
- *forceExceptionBehavior*: Optional. When defined, it is applied to every exception and overrides both the
  behavior defined by the ETL elements and *defaultExceptionBehavior*. Useful, for example, to abort on any error
  while testing a configuration (`ABORT_PROCESS`) or to never stop a long run (`LOG`). Supported values:
  *ABORT_PROCESS*, *LOG* and *MARK_RECORD_AS_FAILED*.
- *defaultSourceTable*: Defines the source table that should be used as the default source context when the ETL engine needs to create or transform records that do not originate from an actual source table.

  This property is primarily used by on-demand mechanisms such as *PARENT_ON_DEMAND_TRANSFORMER* and *DEFAULT_PARENT_ON_DEMAND_TRANSFORMER*. When an on-demand record must be created and no corresponding source record exists in the source database, the ETL engine uses the table specified in *defaultSourceTable* as the source configuration for the generated record.
  The default source table provides the transformation context required by the ETL engine, including access to available data sources, parameters, relationship resolution, and field mappings.
- *connectors*, *defaultSourceConnector*, *defaultDestinationConnector*: the endpoints used by the
  sources and destinations. The *defaultSourceConnector* is required and must be a JDBC connector,
  because it also holds the [ETL state](connectors.md#etl-state-connection). See
  [Connectors](connectors.md).
- *operations*: the operations of the process; see [Operations](operations.md).
- *etlItemConfiguration*: the ETL items; see [ETL items and sources](sources.md).
- *etlConfDir*: Directory of the configuration files, used to resolve templates and include
  fragments. When omitted, the directory of the main configuration file is used.
- *templatesDir*: Directory of the [templates](../advanced/templates.md) (default `templates`,
  relative to *etlConfDir*).
- *include*: [Include fragments](#include-fragments).
- *validators*: Checks executed when the configuration starts. See [Validators](../advanced/validators.md).
- *externalDataSources*: Data copied from remote databases into local tables when the configuration
  starts. See [External data sources](../advanced/external-data-sources.md).
- *ignoreAllStartupScripts*: When true, no startup script is executed.
- *quickStatusCheck*, *introMode*, *introModePercentage*: see
  [Operation tuning](../advanced/operation-tuning.md).

## Exception handling

When an error happens while a record is processed, the ETL decides what to do in this order:

| Order | Source of the behavior | Applies when |
|---|---|---|
| 1 | *forceExceptionBehavior* (root) | it is defined |
| 2 | The behavior defined by the ETL element that raised the error | the element defines one |
| 3 | *defaultExceptionBehavior* (root) | always, as the fallback |

The ETL elements that define their own behavior include:

- *missingRequiredObjectBehavior* of the source or its `processingPolicy`, applied when a required
  extra data source returns no record (see [Processing policy](sources.md#processing-policy));
- *nullValueBehavior* of a destination field mapping, applied when the mapping produces a `null` value (see
  [Destinations](destinations.md));
- *on_missing* of the [MAPPING_TRANSFORMER](transformers.md#mapping_transformer), applied when no mapping is
  found.

For example, with `"defaultExceptionBehavior": "ABORT_PROCESS"` and a source with
`"missingRequiredObjectBehavior": "MARK_RECORD_AS_FAILED"`, a missing required object marks the record as failed
and the process continues, while any other error still aborts the process.

## Placeholders (`${...}`)

Any value of the configuration (and of templates, fragments and the SQL files loaded by the ETL)
may contain placeholders such as `${migrDstDb}`. They are replaced in the raw JSON before it is
read. A placeholder is resolved, in this order, from:

1. the template parameters, when the text belongs to a [template](../advanced/templates.md);
2. the OpenMRS global properties whose name starts with `eptsetl.` (the prefix is removed, so
   `eptsetl.locationName` resolves `${locationName}`; `${eptsetl.locationName}` also works);
3. the properties file named by the Java system property `etl.env.file`;
4. the Java system properties;
5. the environment variables.

A placeholder without value aborts the loading with `Missing placeholder value for: <name>`. Values
inserted in a JSON string are escaped. Placeholders can also hold non-string values: write them
without quotes (for example `"processingBatch": ${processingBatch}`).

Placeholders are different from `@param` parameters, which are resolved while the records are
processed; see [Parameters in SQL](sources.md#parameters-in-sql-param).

## Default field values

Defines a global set of default values to be applied when the ETL engine needs to create default records in the destination database.

These default records are typically created when a record being transformed depends on a parent record that does not yet exist in the destination database. In such cases, the ETL engine may create a placeholder parent record to preserve referential integrity and allow the transformation process to continue.

Records created using these default values are usually considered inconsistent or non-authoritative and should not be treated as reliable business data. Therefore, the configured values should explicitly mark them as inactive, voided, retired, or otherwise invalid according to the destination data model.

Example:

```
{
  "defaultFieldValues": {
    "voided": 1,
    "date_voided": "1975-01-01",
    "void_reason": "Default Record",
    "retired": 1,
    "date_retired": "1975-01-01",
    "retire_reason": "Default Record"
  }
}
```

In this example, any default record created by the ETL process will be marked as voided or retired, ensuring that it is not interpreted as valid production data.

### Recursive relationships between default records

Some tables reference each other, or themselves, through mandatory foreign keys (for example `person.creator` references `users`, `users.person_id` references `person` and `users.creator` references `users`). When the destination has no record in these tables, the ETL engine generates the default records of the whole cycle at once, on the destination connection:

1. While the default record of a table is being generated, a reference to a table whose default record is still being generated (including the table itself) receives a provisional value (`0`), and the foreign key checks are disabled: those of the session on MySQL (`SET FOREIGN_KEY_CHECKS = 0`), and those of the tables of the cycle on the other engines, where the user needs permission to alter these tables.
2. As soon as the referenced default record is saved, the provisional values are replaced by its key (`UPDATE`).
3. When the outermost generation ends, the foreign key checks are restored to their previous value.

The generation of default records is serialized across threads. This automatic resolution requires tables with a simple primary key; otherwise the ETL stops with an error asking for the default records to be created manually. A destination that already contains at least one record in these tables (e.g. the OpenMRS `admin` user and its person) never goes through this path, because any existing record is used as the default.

## Include fragments

Include fragments allows external configuration fragments to be included at the point where they are declared.

This feature is useful for splitting large ETL configuration files into smaller, independently maintained files. It is especially helpful when multiple team members need to work on different parts of the same ETL process, such as different *childItemConf* entries under a shared parent ETL item.

Each fragment may define either a single configuration object or a list of configuration objects. During configuration loading, the ETL engine reads the referenced fragments and injects their content into the current configuration element.

Fragment files are referenced using *srcPath*. One or more paths can be supplied in the same value, separated by commas. Each path supports the same file, directory, and wildcard behavior as an individual *srcPath*. Paths are processed from left to right and whitespace around each path is ignored. The paths are resolved relative to the global *etlConfDir* configuration, which defines the directory where ETL configuration files are stored. The *etlConfDir* must point to a real filesystem directory. If it is not specified, the ETL engine will use the directory where the main configuration file is located.

Example:

```
{
  "etlConfDir": "/opt/etl/config",
  "etlItemConfiguration": [
    {
      "source": {
        "tableDataSource": {
          "tableName": "my_favorite_tab"
        }
      },
      "destinations": [
        {
          "name": "main_dst_tab"
        }
      ],
      "include": [
        {
          "target": "childItemConf",
          "srcPath": "sync-child/core/*.json, sync-child/extensions/*.json, sync-child/custom.json"
        }
      ]
    }
  ]
}
```

In this example, the JSON files under **sync-child/core**, followed by those under **sync-child/extensions**, and finally **sync-child/custom.json**, will be loaded and inserted as *childItemConf* entries. Files matched within each path retain the existing alphabetical ordering.

If *etlConfDir* is omitted, the same relative *srcPath* will be resolved from the directory where the main ETL configuration file is located.

This mechanism differs from templates. Templates are intended for reusable and parameterized configuration blocks, while fragments are intended to split a large configuration into smaller files for better organization and team collaboration.

The `target` names the property that receives the fragments (for example `childItemConf`,
`etlItemConfiguration`, `externalDataSources` or `startupScripts`); a list property receives the
entries of every fragment. See [Templates vs. include fragments](../advanced/templates.md#templates-vs-include-fragments).

## Validation at startup

The configuration is validated before processing. In particular:

- `source` must define exactly one primary variant;
- JSON and CSV sources require a non-empty, valid `fields` list;
- JSON and CSV primary sources require `name`;
- non-JDBC primary sources require `source`;
- connector IDs and primary resource names must resolve unambiguously;
- table/query additional sources require their resolved connector to be JDBC;
- `extraObjectDataSource` and `extraJsonRecordDataSource` accept any primary source;
- a destination declares at most one type block (`tableDataDestination`, `jsonDataDestination`,
  `csvDataDestination`, `sqlDataDestination` or `consoleDataDestination`);
- JSON and CSV destinations, and destinations without a type block on a non-JDBC connector,
  require `fields`;
- the type block of a destination must be compatible with its connector;
- unknown JSON configuration properties are rejected.
