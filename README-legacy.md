# Introduction
The sisrme-etl module is an OpenMRS module designed to support generic and extensible ETL (Extract, Transform, Load) operations, along with additional data processing capabilities. It provides a flexible framework for defining data migration, transformation, and synchronization workflows across different data sources.

The sisrme-etl module can be integrated with an OpenMRS instance or executed as a stand-alone Java application, allowing it to be used in a wide range of deployment scenarios.

Please note that this module is currently under active development. As a result, some features may be incomplete, subject to change, or not yet fully stable.

# Architecture overview
The sisrme-etl module is implemented in Java and follows the OpenMRS module architecture. Its core functionality resides at the API level, enabling it to run both as part of an OpenMRS instance or as a stand-alone application.

At the highest level of the sisrme-etl architecture is the **ETL execution**, which represents a collection of operations executed together to achieve a specific objective.

![eptssync_arquitecture](docs/Eptssync_Arquitecture.png)

From a code perspective, a process is managed by the [ProcessController](api/src/main/java/org/openmrs/module/epts/etl/controller/ProcessController.java), while individual tasks (operations) are handled by the [OperationController](api/src/main/java/org/openmrs/module/epts/etl/controller/OperationController.java).

The ETL execution and its operations are defined through a JSON configuration file. This file contains all the information required to execute the workflow.

The process configuration is mapped to the [EtlConfiguration](api/src/main/java/org/openmrs/module/epts/etl/conf/EtlConfiguration.java) class, while each operation is mapped to the [EtlOperationConfig](api/src/main/java/org/openmrs/module/epts/etl/conf/EtlOperationConfig.java) class.

By default, each operation is applied to all configured root items. An operation can restrict that scope through an ETL-item whitelist and/or blacklist. The items are defined using the [EtlItemConfiguration](api/src/main/java/org/openmrs/module/epts/etl/conf/EtlItemConfiguration.java), which specifies the rules for extraction, transformation, and loading.

An [OperationController](api/src/main/java/org/openmrs/module/epts/etl/controller/OperationController.java) executes its tasks using a [TaskProcessor](api/src/main/java/org/openmrs/module/epts/etl/engine/TaskProcessor.java). These processors are orchestrated and monitored by the [Engine](api/src/main/java/org/openmrs/module/epts/etl/engine/Engine.java), which manages the execution lifecycle of the ETL process.

The interaction between these core components is illustrated in the diagram below.

![how-the-process-is-performed](docs/how-the-process-is-performed.png)

## The ETL Configuration File
The ETL configuration file is the core element of the application. It defines how the workflow should be executed and is organized into four main sections, as illustrated below.

![config-sections](docs/config-sections.png)

- **Section 1** contains general configurations that are typically applied across all operations and ETL items within the process.
- **Section 2** defines the database connection details for the source and/or destination systems.
- **Section 3** specifies the configuration parameters for each operation in the process.
- **Section 4** lists the ETL item configurations, defining the rules for how data extraction, transformation, and loading should be performed.

## The common configuration
- *etlRootDirectory*: The absolute path to the directory where all process-related files will be stored.
- *dataModel*: Defines how database objects and physical schema metadata are represented and loaded, including the independent POJO packages and schemas for the source and destination databases. See [The Data Model configuration](#the-data-model-configuration).
- *childConfigFilePath*: The absolute path to another JSON configuration file defining a process to be executed after the current one completes. This enables chaining multiple processes in sequence, which is useful for scenarios such as merging multiple databases.
- *originAppLocationCode*: A token representing the location where the process is executed. In merge scenarios, this typically represents the source location.
- *manualStart*: An optional boolean indicating whether the process should be started manually. If set to true, the process will not start automatically when the application starts.
- *params*: A map of configurable parameters that can be referenced throughout the ETL configuration, typically within queries and transformers.
- *disabled*: Indicates whether the process is disabled.
- *syncStageSchema*: An optional value defining the database schema used for staging ETL data. If not specified, the default schema "etl_stage_area" will be used.
- *doNotTransformsPrimaryKeys*: Indicates whether primary keys should be transformed. If false, source primary keys are preserved in the destination; if true, new primary keys are generated.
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
- defaultFieldValues*: Defines a global set of default values to be applied when the ETL engine needs to create default records in the destination database;
- *primaryKeyInitialIncrementValue*: A numeric value added to the primary key of the first destination record across all configured tables. This property cannot be used when *autoIncrementHandlingType* is set to *AS_SCHEMA_DEFINED*. If provided without explicitly setting *autoIncrementHandlingType*, the value will default to *IGNORE_SCHEMA_DEFINITION*. This setting can be overridden at the *EtlItemConfiguration* or *DstConf* level.
- *dynamicSrcConf*: Enables dynamic configuration generation based on data stored in a database table. This allows a single configuration file to act as a template that is expanded into multiple configurations using table records. This is particularly useful when processing multiple source databases or environments dynamically.
- *finalizer*: Defines additional tasks to be executed after the process has completed.
- *startupScripts*: A list of SQL scripts to be executed during application startup. Scripts must be located in *@etlRootDirectory/dump-scripts/startup*. Scripts should be idempotent to avoid inconsistencies across multiple executions. Each execution is recorded on the target database itself (table *etl_executed_startup_script*), so a new or recreated database receives the scripts again.
- *reRunable*: By default, completed processes are not re-executed. When set to true, the process can be restarted and executed again from the beginning.
- *relatedEtlSrcTables*: Defines additional source tables that are not explicitly configured but are related to the main source tables. Declaring these tables ensures they are treated as part of the ETL domain rather than metadata, which is critical for correct relationship resolution, joins, and dependency handling.
- *defaultInconsistencyBehavior*: Defines the default behavior when a data inconsistency is detected during the ETL process. This acts as a global fallback when no specific behavior is defined at a lower level (e.g., field or transformer).
  Supported values:
  - *MARK_RECORD_AS_FAILED* – The record is marked as failed and processing continues.
  - *SET_TO_NULL* – The affected field value is set to null.
  - *ABORT_PROCESS* – The process is interrupted by throwing an exception.
- *defaultExceptionBehavior*: Defines the default behavior when an exception occurs during any phase of the ETL process (extraction, transformation, or loading). This setting acts as a global fallback when no more specific handling is defined.
  Supported values:
  - *LOG* – The exception is logged and processing continues with the next record.
  - *MARK_RECORD_AS_FAILED* – The record is marked as failed and processing continues.
  - *ABORT_PROCESS* – The exception is propagated and the ETL process is interrupted.
- *defaultSourceTable*: Defines the source table that should be used as the default source context when the ETL engine needs to create or transform records that do not originate from an actual source table.

  This property is primarily used by on-demand mechanisms such as *PARENT_ON_DEMAND_TRANSFORMER* and *DEFAULT_PARENT_ON_DEMAND_TRANSFORMER*. When an on-demand record must be created and no corresponding source record exists in the source database, the ETL engine uses the table specified in *defaultSourceTable* as the source configuration for the generated record.
  The default source table provides the transformation context required by the ETL engine, including access to available data sources, parameters, relationship resolution, and field mappings.

## The Data Model configuration

The optional *dataModel* element centralizes how database objects and physical schema metadata are represented and loaded. It also defines independent POJO packages and schemas for the source and destination connections.

```json
{
  "dataModel": {
    "databaseObjectInstantiationMode": "PRECOMPILED_POJO",
    "schemaMetadataMode": "PRECOMPILED_WITH_FALLBACK",
    "srcPojoPackageName": "source_openmrs",
    "dstPojoPackageName": "destination_openmrs",
    "srcDataModelId": "openmrs-2.6-source",
    "dstDataModelId": "openmrs-2.6-destination",
    "srcSchema": "openmrs_source",
    "dstSchema": "openmrs_destination",
	"overrideExistingDataModelElement": false,
	"autoGenerateDataModelForParents": false,
	"srcPojoDirectory": "../api/src/main/java",
	"binPojoDirectory": "../api/target/classes",
	"classPath": ["lib/sisrme-etl-api.jar", "lib/database-driver.jar"],
    "javaFormatterConfigurationFile": "conf/eclipse-java-formatter.xml"
  }
}
```

The element supports the following properties:

- **databaseObjectInstantiationMode** – Defines how database records are instantiated.
  - *DYNAMIC_GENERIC* – Creates generic database objects dynamically at runtime from the table schema.
  - *PRECOMPILED_POJO* – Uses table-specific generated and compiled POJO classes.
- **schemaMetadataMode** – Defines where the physical table metadata is loaded from.
  - *LIVE_DATABASE* – Always loads metadata directly from JDBC.
  - *PRECOMPILED* – Uses only the metadata files stored under `@etlRootDirectory/database-model/schema-metadata`. Missing or incompatible metadata causes the operation to fail.
  - *PRECOMPILED_WITH_FALLBACK* – Uses existing metadata files first and accesses JDBC only when compatible static metadata is not available.
- **srcPojoPackageName** – Package segment used for POJOs generated for source database objects.
- **dstPojoPackageName** – Package segment used for POJOs generated for destination database objects.
- **srcDataModelId** – Stable identity of the source data model used to store and locate reusable schema metadata independently of the JDBC URL and physical schema name.
- **dstDataModelId** – Stable identity of the destination data model used to store and locate reusable schema metadata independently of the JDBC URL and physical schema name.
- **srcSchema** – Database schema associated with the source connection.
- **dstSchema** – Database schema associated with the destination connection.
- **overrideExistingDataModelElement** – Controls whether existing generated data-model artifacts may be replaced. The default is `false`. When `true` and an enabled `DATABASE_MODEL_GENERATION` operation is configured, static metadata is ignored while the configuration trees are loaded, guaranteeing a fresh physical-schema read from JDBC. Only elements actually visited by the generation operation are overwritten; metadata, manifest associations and POJOs outside those trees are preserved.
  - When `false`, existing POJOs and physical schema metadata files are preserved and reused.
  - When `true`, existing POJO source and compiled classes are regenerated, and existing schema metadata files and their manifest entries are replaced.
- **autoGenerateDataModelForParents** – Controls whether the data-model elements of a table's configured parents are generated automatically. When `true`, after generating a table the processor recursively generates the elements for its parent references. When `false` or omitted (the default), generating a table does not automatically trigger generation of its parents.
- **srcPojoDirectory** – Optional directory where generated POJO `.java` files are written directly. The package hierarchy is created inside this directory. Relative paths are resolved from `etlRootDirectory`; absolute paths are used directly. The default is `@etlRootDirectory/database-model/java/src`.
- **binPojoDirectory** – Optional directory where generated POJO `.class` files are written directly. The package hierarchy is created inside this directory. Relative paths are resolved from `etlRootDirectory`; absolute paths are used directly. The default is `@etlRootDirectory/database-model/java/bin`.
- **classPath** – List of external directories or JAR files used to compile and load generated POJOs. A single string is also accepted.
- **javaFormatterConfigurationFile** – Optional path to an Eclipse Java Formatter profile exported as XML. Relative paths are resolved from `etlRootDirectory`. When omitted, generated Java source is written without applying a formatter.

If *databaseObjectInstantiationMode* is omitted, it defaults to *PRECOMPILED_POJO* when a source POJO package is configured; otherwise it defaults to *DYNAMIC_GENERIC*. If *schemaMetadataMode* is omitted, it defaults to *PRECOMPILED_WITH_FALLBACK* for precompiled POJOs and to *LIVE_DATABASE* for dynamic objects.

The source and destination settings are resolved independently. This allows the ETL to use different schemas and generated-class packages even when both databases use the same database engine or have tables with identical names.

## The Database configuration
This section defines the database connection settings used by the ETL process. It supports configuration for both the source database (*srcConnConf*) and the destination database (*dstConnConf*).

Each of these elements accepts the following parameters:

- *dataBaseUserName* – The username used to authenticate with the database.
- *dataBaseUserPassword* – The password used for database authentication.
- *connectionURI* – The JDBC connection URL used to establish the database connection.
- *driverClassName* – The fully qualified name of the JDBC driver class.
- *databaseSchemaPath* – An optional parameter specifying the path to a database schema script. If provided, and the target database does not exist, it will be created using this script.
- Additional JDBC connection pool configurations (from *javax.sql.DataSource* / connection pool implementation), including:
  - *maxActiveConnections* – Maximum number of active connections allowed.
  - *maxIdleConnections* – Maximum number of idle connections in the pool.
  - *minIdleConnections* – Minimum number of idle connections maintained in the pool.
  - *isolationLevel* - The connection isolation lavel supporting the JDBC isolation lavel. When ommited default to TRANSACTION_REPEATABLE_READ.
  - *defaultAutoCommit* - The auto commit behavior. When ommited default to false 
    
## dynamicSrcConf
This parameter enables dynamic generation of the *EtlConfiguration*. In this context, "dynamic" refers to the ability to derive configuration parameters from records stored in a database table, allowing multiple configurations to be produced from a single JSON definition.

With this approach, the configuration file acts as a template, which is expanded at runtime using data retrieved from the specified table. This is particularly useful when working with multiple source databases or environments, where the same ETL logic must be executed repeatedly with different input parameters.

For example, database connection details can be stored in a table (e.g., *src_database*), and each record can be used to generate and execute a distinct ETL configuration.

The basic structure of this parameter is shown below:
```
{
...
	"dynamicSrcConf":{
		"tableName":"",
		"extraConditionForExtract":"",
		"auxExtractTable":[
		
		  ]
		}
...
}
```


- *tableName*: The name of the database table that serves as the source for dynamic configuration generation.
- *extraConditionForExtract*: An optional SQL condition appended to the extraction query when retrieving records from the dynamic source table.
- *auxExtractTable*: An optional list of additional tables used to enrich or filter the extraction process. These tables can be joined to introduce extra conditions or act as supplementary data sources. For full details, refer to [AuxExtractTable](#aux-extract-table).

## The finalizer
The *finalizer* is an optional configuration element responsible for executing post-processing tasks after the ETL process has completed. It is typically used to perform cleanup operations, data adjustments, or any additional logic required once all ETL operations have finished.

A finalizer is implemented as a Java class. Currently, the only supported implementation is [SqlProcessFinalizer](api/src/main/java/org/openmrs/module/epts/etl/controller/SqlProcessFInalizer.java), which allows execution of SQL statements as part of the finalization step.

To use this finalizer, you must provide the *sqlFinalizerQuery*, which defines the SQL command to be executed. Optionally, you can specify the database connection to be used through the *connectionToUse* parameter.

Supported values for *connectionToUse*:
- *mainConnInfo* – Uses the main application connection
- *srcConnInfo* – Uses the source database connection (default)
- *dstConnInfo* – Uses the destination database connection

If *connectionToUse* is not specified, the finalizer will default to using *srcConnInfo*.

```
{
   ...
   "finalizer":{
      "finalizerFullClassName":"",
      "sqlFinalizerQuery":"",
      "connectionToUse":""
   }
   ...
}
```

## The Validator

For validators configured by connector ID, see
[Validator connectors](README.md#validator-connectors).
Defines a list of validation rules that are executed during the ETL process.

Validators allow dynamic validation of data, configuration values, or database state. They can be applied at any level of the ETL configuration and are useful for enforcing data integrity and business rules.

### Structure

```
{
   "validators":[
      {
         "name":"",
         "value":{
            "value":"",
            "transformer":""
         },
         "rule":{
            "type":"",
            "expectedValue":""
         },
         "message":"",
         "phase":"",
         "behavior":"",
         "connectionToUse":""
      }
   ]
}
```

### Fields

- **name** – Unique identifier of the validator
- **value** – Defines how the value to be validated is obtained
  - *value* – source value
  - *transformer* – optional transformer to compute the value
- **rule** – Defines the validation rule
  - *type* – validation type (e.g., EQUALS, NOT_NULL, EXISTS)
  - *expectedValue* – expected value (if applicable)
- **message** – Custom error message if validation fails
- **phase** – When the validation should be executed
  - BEFORE_LOAD
  - AFTER_LOAD
- **behavior** – Action to take if validation fails
  - MARK_RECORD_AS_FAILED
  - IGNORE
  - ABORT_PROCESS
- **connectionToUse** – Specifies which database connection should be used when executing the validator. By default, validators use the *srcConnInfo* connection. This property allows overriding the connection to *dstConnInfo* or *mainConnInfo* when required.  

### Example

```
  "validators": [
    {
      "name": "dst_location_is_hiv_department",
      "connectionToUse":"DST",
      "value": {
        "name": "${destination_location_id}",
        "dataType":"int",
        "transformer": "FAST_SQL_TRANSFORMER(select value_reference from ${dst_db}.location_attribute where attribute_type_id = 25 and location_id = ${destination_location_id})"
      },

      "rule": {
        "type": "EQUALS",
        "expectedValue":233595
      },

      "message": "The provided destination location ${destination_location_id} does not represent a valid hiv  department",
      
      "phase": "BEFORE_LOAD",
      
      "behavior": "ABORT_PROCESS"
    }
  ]
```
## Default Fields Values
Defines a global set of default values to be applied when the ETL engine needs to create default records in the destination database.

These default records are typically created when a record being transformed depends on a parent record that does not yet exist in the destination database. In such cases, the ETL engine may create a placeholder parent record to preserve referential integrity and allow the transformation process to continue.

Records created using these default values are usually considered inconsistent or non-authoritative and should not be treated as reliable business data. Therefore, the configured values should explicitly mark them as inactive, voided, retired, or otherwise invalid according to the destination data model.

### Example:
```
{
   "defaultFieldValues":{
      "voided":1,
      "date_voided":"1975-01-01",
      "void_reason":"Default Record",
      "retired":1,
      "date_retired":"1975-01-01",
      "retire_reason":"Default Record"
   }
}
```

In this example, any default record created by the ETL process will be marked as voided or retired, ensuring that it is not interpreted as valid production data.


## The Operation configuration
This section defines how ETL operations are executed. Each operation controls how the configured ETL items are processed, including execution strategy, performance tuning, and post-processing behavior.

:contentReference[oaicite:0]{index=0}

Each operation can be configured using the following fields:

- *operationType*: Defines the type of operation to be executed for each ETL item in the configuration.
- *etlItemConfigCodeWhiteList*: Optional list of root ETL-item `configCode` values included in the operation. When omitted or empty, all root items are initially included.
- *etlItemConfigCodeBlackList*: Optional list of root ETL-item `configCode` values excluded from the operation. The blacklist is applied after the whitelist.

  Both lists accept only root items declared directly under `etlItemConfiguration`; child items follow their selected root item. Every referenced code is validated before the process starts. Unknown codes, duplicates, or a selection that produces no items make the configuration invalid. When a code occurs in both lists, the blacklist takes precedence. A child operation inherits each list omitted from its parent operation.

  ```json
  {
    "operationType": "ETL",
    "etlItemConfigCodeWhiteList": ["patient", "encounter", "observation"],
    "etlItemConfigCodeBlackList": ["observation"]
  }
  ```
- *processingBatch*: Specifies the number of records to be processed per batch. If not provided, a default value of 1000 is used.
- *threadingMode*: Determines whether processing is performed using a single thread or multiple threads. Supported values:
  - *MULTI* – Multi-threaded processing (default)
  - *SINGLE* – Single-threaded processing
- *fisicalCpuMultiplier*: When using *MULTI* threading, this value multiplies the number of available CPU cores to increase parallelism. Higher values may improve throughput but can also lead to resource contention and reduced performance.
- *processingMode*: Defines how ETL items are processed:
  - *SERIAL* – ETL items are processed one at a time (default)
  - *PARALLEL* – All ETL items are processed concurrently
- *processorFullClassName*: The fully qualified class name of a custom processor implementation to override the default processing behavior.
- *skipFinalDataVerification*: Controls whether the final verification step is executed. This step checks if all source records were successfully processed into the destination. Setting this to true skips the verification, which can improve performance for large datasets.
- *doNotProcessSkippedRecords*: Controls whether the ETL engine skips the additional processing pass for records that could not be fully transformed because one or more required parents were replaced with default parent records. The default value is *false*, meaning these records are processed again after the regular interval processing finishes. Set it to *true* to prevent this reprocessing attempt.
- *doNotWriteOperationHistory*: By default, the ETL process records execution details in staging tables. Setting this to true disables history tracking, which can improve performance but reduces traceability.
- *useSharedConnectionPerThread*: When using multi-threading, setting this to true forces all threads to share the same database connection. This can reduce deadlocks but may impact performance. It is useful when consistency across batch operations is required. You cannot use this setting when connection defaultAutoCommit is set to true;
- *actionType*: Defines the action to be performed on the destination:
  - *CREATE* – Inserts new records (default)
  - *UPDATE* – Updates existing records
  - *DELETE* – Deletes records
- *afterEtlActionType*: Defines the action to be applied to the source record after it has been processed by the ETL.
  - *DELETE*: Permanently removes the record from the source table.
  - *MOVE_TO_STAGE_AREA*: Transfers the record to the ETL processing stage area. Records stored in the stage area are marked with a processing status and may be reprocessed later if necessary.
  - *MOVE_TO_STAGE_AREA_ON_SUCCESS*: Moves the source record only when all of its destination records were successfully loaded. A record for which there was nothing to load remains in the source table.
  - *MOVE_TO_STAGE_AREA_ON_NO_ERROR*: Moves the source record when processing produced no error. In addition to successfully loaded records, this includes records for which there was nothing to load.

  For either conditional action, records that do not satisfy the corresponding condition remain in the source table.

  When used together with *trackProcessingState*, records left in the source table are updated with their latest processing status, processing date, processing error, and retry count, allowing them to be evaluated or retried in future ETL executions.

- *dstType*: Specifies the output destination type:
  - *db* – Stores transformed records in the database
  - *json* – Writes records to a JSON file
  - *dump* – Writes SQL statements to a file
  - *csv* – Writes records to a CSV file
  - *console* – Outputs records to the console  
  When a file-based destination is used, files are stored under *@etlRootDirectory/data/@originAppLocationCode*
- *disabled*: If set to true, the operation will not be executed.
- *child*: Defines a nested operation that will be executed after the main operation completes.
- *finishOnNoRemainRecordsToProcess*: Controls early termination of the operation. If true, the process finishes as soon as the expected number of records is processed, even if the maximum record range has not been reached.
- *totalCountStrategy*: Defines how the total number of records to process is calculated:
  - *COUNT_ONCE* – Calculates total count only during the first execution (default)
  - *USE_MAX_RECORD_ID_AS_COUNT* – Uses the maximum record ID as an approximation of total count
  - *USE_PROVIDED_COUNT* – Uses a pre-defined total count
- *totalAvaliableRecordsToProcess*: Specifies the total number of records to process when using *USE_PROVIDED_COUNT* strategy.
- *resumeFinishedOnNewRecords*: If true, an ETL item already finished is reopened on the next start when its source has records beyond the saved max record id, and only those new records are processed. Can be overridden per ETL item. Ignored when *mustRestartInTheEnd* is true. Default: false. See [Resuming finished operations on new records](README.md#resuming-finished-operations-on-new-records).
- *quickStatusCheck*: If true, the finished status of each ETL item is read from its file under the process status *threads* folder instead of querying *table_operation_progress_info*. Items not finished on file are loaded from the database. Default: false. See [Quick status check](README.md#quick-status-check).
- *introMode* / *introModePercentage* (ETL configuration root): For configuration sweep tests. Each ETL item is finished as soon as the given percentage (default 10) of its records are processed. See [Intro mode](README.md#intro-mode).

## The etl item configuration
The ETL item configuration defines the rules for data extraction, transformation, and loading. Each operation within a process applies its logic to the configured ETL items. These items represent the core units of work in the ETL pipeline.

- *configCode*: Optional explicit identity of a root ETL item. When omitted, the source table name is used. Explicit codes are preserved when templates are applied and all effective root-item codes must be unique within the ETL configuration. Operations use these codes in `etlItemConfigCodeWhiteList` and `etlItemConfigCodeBlackList`.

Each ETL item typically contains two main components:
- *srcConf* – defines how data is extracted from the source
- *dstConf* – defines how data is transformed and loaded into the destination

```
{
   "srcConf":{
      "tableName":"",
      "extraConditionForExtract":"",
	  "trackProcessingState":"",
      "observationDateFields":[
      ],
      "sharePkWith":"",
      "metadata":"",
      "removeForbidden":"",
      "uniqueKeys":[
      ],
      "parents":[
      ],
	  "expansionQueryDataSource":{
	  },
	  "expansionTableDataSource":{
	  },
      "extraTableDataSource":[
      ],
      "extraQueryDataSource":[
      ],
      "queryOrderingInfo":{
         "fields":[ 
         ],
         "type":""
      },
      "onConflict":""
   },
   "dstConf":[
      
   ],
   "createDstTableIfNotExists":"",
   "autoIncrementHandlingType":"",
   "etlItemSrcConf":{
      
   },
   "disabled":"",
   "childItemConf":[
      
   ],
   "template":{
      "name":"template_name",
      "parameters":{
         "param1":"paramValue1",
         "param2":"paramValue2"
      }
   }
}
```


The *srcConf* defines how data is extracted from the source system, including filtering, joins, and additional data sources. The *dstConf* defines how the extracted data is transformed and loaded into one or more destination tables.

In simple scenarios where no transformation is required, these configurations may be omitted, allowing the ETL engine to automatically map destination fields from the source data.

ETL items can also leverage *templates*, which enable reuse and parameterization of configuration blocks. Templates help reduce duplication and improve maintainability, especially when dealing with similar ETL definitions that differ only by a few parameters (e.g., extraction conditions or target tables). Templates can be applied at multiple levels of the configuration, including *srcConf*, *dstConf*, and *childItemConf*.

Below are the main configuration elements available for an ETL item.

### The "srcConf"
The *srcConf* defines how data is extracted from the source system for a given ETL item. It specifies the main data source, as well as any additional data sources, filters, and extraction rules required during the ETL process.

The main configuration fields are described below:

- *tableName*: The name of the primary source table.
- *parents*: A list of parent table configurations. If no additional configuration is required for parent tables, this property can be omitted, as parent relationships are automatically inferred from the database schema.
- *metadata*: An optional boolean indicating whether the table should be treated as a metadata table.
- *removeForbidden*: An optional boolean indicating whether records from this table can be automatically removed when inconsistencies are detected.
- *observationDateFields*: An optional list of date fields used to identify records affected within a specific time range (e.g., records created or updated within a given period).
- *extraConditionForExtract*: An optional SQL condition appended to the extraction query to filter the records to be processed.
- *uniqueKeys*: An optional list defining unique key constraints. This is not required if the table already defines explicit unique keys at the database level.
- *auxExtractTable*: An optional list of auxiliary tables used to enrich or filter the extraction process. These tables are typically joined to the main table and can also act as additional data sources.
- *extraTableDataSource*: An optional list of auxiliary tables to be used as additional data sources during transformation.
- *extraQueryDataSource*: An optional list of custom queries used as additional data sources.
- *extraObjectDataSource*: An optional list of object-based data source configurations.
- *queryOrderingInfo*: provide the ordering to be used when querying the src table. The fields list the ordering fields and the supported types are "ASC" and "DSC";
- *onConflict*: Refers to [dstConf.onConflict](#onConflict), defining how conflicts should be handled during processing;
- *trackProcessingState*: Indicates whether records from this source configuration should store their ETL processing state directly in the source table.

  When enabled, the ETL engine updates the source record after each processing attempt using the following fields:

  - *processing_status* – Current processing status of the record.
  - *processing_date* – Date and time of the latest processing attempt.
  - *processing_error* – Error message recorded when processing fails.
  - *retry_count* – Number of failed processing attempts.

  Source configurations with *trackProcessingState* enabled must expose all required processing state fields:

  - *processing_status*
  - *processing_date*
  - *processing_error*
  - *retry_count*

  This feature is especially useful for queue-based ETL processes, where failed records must remain in the source table so they can be retried later.

Below are additional details for the more complex configurations within *srcConf*.

#### Unique Keys
The *"uniqueKeys"* property allows explicit configuration of unique key constraints for the source table.

If the table already defines unique keys at the database level, this configuration is not required, as the ETL engine will automatically detect and use them. However, in cases where the database metadata is incomplete, unavailable, or needs to be overridden, unique keys can be manually defined using this property.

When specified, the unique keys must follow the structure shown below.

``` {
   "srcConf":{
      "uniqueKeys":[
         {
            "fields":[
               {
                  "name":""
               }
            ]
         }
      ]
   }
}
```
#### Parents configuration
A parent is defined as an object representing a relationship between the current source table and another table (typically via a foreign key).

In most cases, it is not necessary to explicitly configure parents, as the ETL engine automatically detects and resolves parent relationships using the database schema metadata. However, when additional customization is required, parents can be explicitly defined in the configuration.

A parent can include additional properties to control how the relationship is handled during the ETL process. When no extra configuration is needed, the parent entry can be omitted entirely.

When explicitly defined, a parent configuration should follow the structure shown below:

```
{
   "srcConf":{
      "parents":[
         {
            "tableName":"",
            "refMapping":[
               {
                  "childFieldName":"",
                  "parentFieldName":"",
                  "defaultValueDueInconsistency":"",
                  "setNullDueInconsistency":"",
                  "ignorable":""
               }
            ],
            "conditionalFields":[
               {
                  "name":"person_attribute_type_id",
                  "value":"7, 8, 9"
               }
            ],
            "defaultValueDueInconsistency":"",
            "setNullDueInconsistency":""
         }
      ]
   }
}
```
For each parent, it is possible to define a **mapping**, which specifies how child fields relate to parent fields. Within the *mapping* configuration, the following properties can also be defined: *defaultValueDueInconsistency*, *setNullDueInconsistency*, and *ignorable*.

- *defaultValueDueInconsistency*: If defined, this value will replace the original child field value when the referenced parent record cannot be found.
- *setNullDueInconsistency*: A boolean flag. When set to true, the child field value will be set to null if the referenced parent record is not found.
- *ignorable*: Indicates whether the relationship can be ignored when inconsistencies occur.

In addition to field mappings, the parent configuration supports *conditionalFields*. These fields define conditions under which a specific relationship should be applied, allowing relationships to be selectively enforced rather than globally applied to all records.

The *value* of a conditional field may contain either a single value or multiple alternative values separated by commas. Multiple values are evaluated using OR semantics. For example, `"value":"7, 8, 9"` applies the relationship when the record field is `7`, `8`, or `9`. Whitespace around each comma-separated value is ignored, while comparison remains case-sensitive. Only one conditional field per parent relationship is currently supported.

A common example can be found in the OpenMRS data model. In the *person_attribute* table, the fields *person_attribute_type_id* and *value* are used such that the meaning of *value* depends on the type. For instance, when *person_attribute_type_id = 7*, the *value* represents a reference to a record in the *location* table. In this scenario, a conditional relationship can be defined between *person_attribute* and *location*, where the condition is based on *person_attribute_type_id = 7*.

It is also possible to define global *defaultValueDueInconsistency* and *setNullDueInconsistency* properties at the parent level. When defined at this level, these values apply to all mappings within the relationship, providing a consistent fallback behavior across all child-parent mappings.

#### The auxExtractTable table configuration
<a name="aux-extract-table"></a>

The **"auxExtractTable"** element allows the definition of additional tables to be joined with the main source table during data extraction.

These tables serve two main purposes:
- Enable the inclusion of additional filtering conditions based on related tables
- Act as supplementary data sources for the ETL item during transformation

By configuring *auxExtractTable*, it is possible to enrich the extraction logic with more complex joins and conditions, without modifying the main source table definition. This is particularly useful when the required filtering or data depends on related tables rather than the primary source table alone.

```
{
   "srcConf":{
      "auxExtractTable":[
         {
            "tableName":"",
            "joinExtraCondition":"",
            "joinExtraConditionScope":"",
            "joinFields":[
               {
                  "srcField":"",
                  "srcValue":"",
                  "dstField":"",
                  "dstValue":""
               }
            ],
            "joinType":"",
            "doNotUseAsDatasource":"",
            "auxExtractTable":[
               
            ]
         }
      ]
   }
}
```	 

As shown in the configuration above, each *auxExtractTable* entry supports the following properties:

- **tableName** – The name of the table to be joined with the main source table.
- **joinExtraCondition** – An additional SQL condition to be applied during the join operation.
- **joinFields** – Optional fields defining how the join should be performed. These should only be specified when the relationship between tables is not defined in the data model or when custom/static join conditions are required.
- **joiningType** – The type of join to be performed. Supported values are: *INNER*, *LEFT*, and *RIGHT*.
- **joinExtraConditionScope** – Defines where the *joinExtraCondition* will be applied:
  - *JOIN_CLAUSE* – The condition is applied directly within the JOIN statement.
  - *WHERE_CLAUSE* – The condition is applied in the main query WHERE clause.
- **doNotUseAsDatasource** – When set to true, the auxiliary table will not be used as a data source during transformation. By default, every *auxExtractTable* is also considered an available data source.

**NOTE**: It is possible to define nested *auxExtractTable* elements. Each auxiliary table can itself include additional auxiliary tables, allowing the construction of complex join hierarchies and advanced extraction conditions.

###### The Joining Fields
<a name="joinFields"></a>

The **joinFields** property defines how an *auxExtractTable* is joined with the main source table.

In most cases, this property can be omitted, as the ETL engine is able to automatically determine join conditions based on foreign key relationships defined in the database schema. However, manual configuration of **joinFields** may be required in the following scenarios:

- When the database schema does not define explicit foreign key relationships.
- When custom or static join conditions need to be applied.

Each entry in *joinFields* is typically defined using a pair of fields: *srcField* and *dstField*:
- *srcField* – Refers to a field in the auxiliary table (*auxExtractTable*).
- *dstField* – Refers to a field in the main source table.

For more advanced use cases, static conditions can also be defined using:
- *srcField* and *srcValue*
- *dstField* and *dstValue*

This approach provides additional flexibility, allowing both dynamic field-based joins and fixed-value conditions to be combined when defining the join logic.

#### The expansionDataSource configuration

The **expansionQueryDataSource** and **expansionTableDataSource** configurations define an additional data source capable of expansion a single primary source record into multiple independent transformation contexts.

Unlike the existing **extra*** data sources, which enrich the current transformation context without changing the number of records being transformed, an **expansion** data source may return multiple records. Each returned record creates a new transformation context that is processed independently and may therefore produce a separate destination record.

The primary source record loaded by **srcConf** remains available in every generated transformation context.

Only **one** expansion data source may be defined per **SrcConf**. Currently, the ETL engine supports the following expansion data source types:

- **expansionQueryDataSource** – Expands the primary source record using the result of a SQL query.
- **expansionTableDataSource** – Expands the primary source record using records from another database table.

##### Difference from the existing extra data sources

The distinction between **extra** data sources and **expansion** data sources is fundamental:

**Extra data sources** (such as **extraQueryDataSource**, **extraTableDataSource**, **extraJsonDataSource**, and **extraObjectDataSource**) are intended to **enrich** the current transformation context. They provide additional information for the current source record but **never change the number of transformation contexts**. Regardless of how much data they retrieve, they always contribute to the transformation of the same destination record.

In contrast, an **expansion** data source is intended to **expand** the transformation. Instead of enriching the current context, it generates one transformation context for each record it returns. Consequently, a single primary source record may produce multiple destination records.

The following diagram illustrates the difference:

```
Primary Source Record
        │
        ├──────────────► extraDataSource
        │                    │
        │                    ▼
        │            One enriched transformation context
        │
        └──────────────► expansionDataSource
                             │
                             ├────────► Transformation Context #1
                             ├────────► Transformation Context #2
                             └────────► Transformation Context #N
```

##### Example

```
{
   "srcConf":{
      "tableName":"patient",
      "tableAlias":"patient_main_src_ds",

      "expansionQueryDataSource":{
         "name":"patient_encounter_src_ds",
         "query":"select encounter_id, encounter_type, encounter_datetime from encounter e where e.patient_id = patient_main_src_ds.patient_id"
      }
   }
}
```

In this example, each **patient** record loaded by **srcConf** becomes the primary transformation context.

The **expansionQueryDataSource** retrieves all encounters belonging to the current patient. Each encounter returned by the query generates a new transformation context containing:

- the original **patient** source record; and
- the corresponding **encounter** record.

If a patient has three encounters, the ETL engine will generate three independent transformation contexts and execute the configured ETL logic separately for each one.

Each generated context may still be enriched by the existing **extra*** data sources before the destination transformation takes place.


#### The extra data source configurations

Extra data sources provide additional information required during the transformation process. Unlike the primary source defined by **srcConf**, they do not create new transformation contexts or produce additional destination records. Instead, they enrich the current transformation context with supplementary data that may be required by mappings, conditions, or transformers.

Each extra data source is executed within the context of the current source record, making its result available to the transformation through a unique data source name.

The ETL engine currently supports the following types of extra data sources:

- **extraQueryDataSource** – Retrieves additional data by executing a SQL query.
- **extraTableDataSource** – Retrieves additional data directly from a database table.
- **extraJsonDataSource** – Loads additional data from a JSON document.
- **extraObjectDataSource** – Loads additional data from a Java object.

Although each data source type has its own configuration, they all share a common set of concepts and behaviors described in this section. These include properties such as whether the data source is required, how missing required objects are handled, and other common configuration options.

If additional records must generate independent transformation contexts, an **Expansion Data Source** should be used instead of an extra data source.

##### The extra Table DataSource Configuration

The **"extraTableDataSource"** element allows the definition of additional tables to be used as data sources alongside the main source table defined in the ETL configuration.

These auxiliary tables are typically joined with the main table to enrich the extracted dataset with additional attributes or to enable more advanced filtering conditions during the extraction phase. Unlike *auxExtractTable*, which focuses primarily on join conditions, *extraTableDataSource* explicitly introduces new data sources that can be referenced during transformation.

The relevant configuration for an extra table data source is illustrated below.
```
{
   "srcConf":{
      "extraTableDataSource":[
         {
            "tableName":"",
            "joinExtraCondition":"",
            "joinExtraConditionScope":"", 
            "joinFields":[
               {
                  "srcField":"",
                  "srcValue":"",
                  "dstField":"",
                  "dstValue":""
               }
            ],
            "joinType":"",
            "auxExtractTable": [
	    ]
         }
      ]
   }
}
```

As shown in the configuration above, each **extraTableDataSource** may define the following properties:

- **tableName** – Specifies the name of the additional table that will be used as an auxiliary data source during extraction.

- **joinExtraCondition** – Defines an additional SQL condition applied when joining this table with the main data source. This condition can be used to further restrict or refine the joined records beyond the default join logic.

- **joinFields** – Defines optional join fields used to establish the relationship between the main table and the extra table. These should only be specified when the relationship cannot be automatically inferred from the data model or when custom join logic is required. (See [The Joining Fields](#joinFields))

- **joinType** – Defines the type of SQL join used to connect the extra table with the main table. Supported values are *INNER*, *LEFT*, and *RIGHT*. If not specified, the default join type is *LEFT*. When set to *INNER*, the ETL process will skip the main record if no matching record exists in the extra table.

- **joinExtraConditionScope** – Specifies where the **joinExtraCondition** will be applied within the generated SQL statement:
  - *JOIN_CLAUSE* – The condition is applied within the JOIN clause
  - *WHERE_CLAUSE* – The condition is applied in the main WHERE clause

- **auxExtractTable** – Allows the definition of nested auxiliary tables to be joined with the **extraTableDataSource**. These tables can be used to introduce additional filtering conditions or provide supplementary data for the extraction logic. (See [AuxExtractTable](#aux-extract-table))
- 
#### The extraQueryDataSource configuration

The **"extraQueryDataSource"** element allows the definition of additional queries to be used as data sources alongside the main table. These queries can provide complementary data required during transformation or enable more advanced extraction logic.

The configuration structure is shown below:

```
{
   "srcConf":{
      "extraQueryDataSource":[
         {
            "name":"",
            "query":"", 
            "script":
            "required":""
			"applyCondition":""
         }
      ]
   }
}
```


Each *extraQueryDataSource* entry supports the following properties:

- **name** – A unique identifier for the additional query data source.
- **query** – The SQL query to be executed. This query will act as a virtual data source during the ETL process.
- **script** – The relative path to a file containing the SQL query. The application will look for this file under *@etlRootDirectory/dump-scripts/*. This property is only used if the *query* field is not provided.
- **required** – A boolean flag indicating whether the result of the query is mandatory. If set to true and the query does not return any result, the corresponding source record will be skipped.
- **applyCondition**: Optional SQL-like condition that determines whether this data source should be loaded during the transformation phase. The data source is loaded only when the condition evaluates to **true**. For the supported condition syntax and examples, see <a href="#using-conditions">Using Conditions on Configurations</a>.

##### The extraObjectDataSource configuration
The **extraObjectDataSource** allows the definition of custom object-based data sources that can be used during the ETL process.

Unlike table or query data sources, an object data source provides values through explicitly defined fields. These values can either be:
- statically configured within the object data source, or
- dynamically generated using a custom generator.

Generators are user-defined components responsible for producing values at runtime. They can implement custom logic, including complex computations or integrations with external systems. Currently, only Java-based generators are supported.

This type of data source is particularly useful when:
- the required data does not exist in the database
- values must be computed dynamically
- external logic needs to be injected into the ETL process

```
"extraObjectDataSource":[
   {
      "name":"",
      "objectFields":[
         {
            "name":"",
            "value":"",
			"defaultValue": ""
            "transformer":"",
            "dataType":"",
		    "overrideTriggerValue": ""	
         }
      ],
      "objectLanguage":"",
      "fieldsValuesGenerator":""
   }
]	 
```	
Each **extraObjectDataSource** defines an additional object-based data source whose values are dynamically generated during the ETL execution. This configuration allows the creation of synthetic objects that do not necessarily exist as records in the source database but are required to support the destination mapping.

Each **extraObjectDataSource** is defined by the following properties:

- **name**: a unique identifier for the datasource within the ETL item configuration. This name is used to reference the datasource in other configuration sections such as mappings or child destination configurations.
- **objectFields**: the list of fields that compose the generated object. Each field definition contains the following attributes:
  - (1) *name*: the unique name of the field within the datasource object.
  - (2) *value*: defines the value assigned to the field. The value may be a constant, a parameter, or an expression. Parameter values must start with the symbol '@' followed by an identifier. If no value is provided, the system assumes that the value will be generated by the configured fieldsValuesGenerator.
  - (3) *defaultValue*: specifies the default value to be used when the evaluated value results in null.
  <a name="field-transformers"></a>
  - (4) *transformer*: defines a transformation applied to the evaluated field value. Transformers allow complex processing such as expression evaluation, string manipulation, database lookups, or value mapping. The following transformer types are supported:
    - **ARITHMETIC_TRANSFORMER** Evaluates arithmetic expressions defined in the field value. The expression may contain numeric literals, arithmetic operators, and dynamic parameters referencing source fields. Before evaluation, any dynamic parameters are resolved and the resulting expression is evaluated using the exp4j expression engine.;
 	- **STRING_TRANSFORMER(input:expression,null_operand_behavior:behavior)**: Evaluates string expressions and applies string manipulation operations using standard Java `String` methods.
	
	  The transformer supports both simple and complex expressions containing:
	
	  - constant string values;
	  - fields from available data sources;
	  - dynamic ETL parameters;
	  - nested transformers;
	  - chained Java `String` method calls.
	
	  The transformer uses named parameters, allowing additional configuration options to be introduced without changing the parameter order.
	
	  **Syntax:**
	
		```
		STRING_TRANSFORMER(
		input:expression,
		null_operand_behavior:behavior
		)
		````
	
	**Parameters:**
	
	- **input:expression** – Defines the string expression to evaluate. This parameter is required.
	
	  The expression may contain an initial value followed by one or more chained Java `String` method calls:
	
	  ```
	  (value)
	      .method1(arg1, arg2, ...)
	      .method2(...)
	      .methodN(...)
	  ```
	
	  Where:
	
	  - **value** is the initial value to be transformed;
	  - **methodX** is a supported method from the Java `String` class;
	  - **argX** is an optional method argument.
	
	  The initial value and method arguments may contain:
	
	  - constant values;
	  - fields from available data sources;
	  - dynamic ETL parameters;
	  - nested transformers.
	
	- **null_operand_behavior:behavior** – Optional parameter that defines how the transformer should behave when a `null` value is encountered while evaluating the initial value or any method argument.
	
	  Supported values are:
	
	  - **ABORT_PROCESS** – Raises an exception when a null operand is encountered.
	  - **USE_EMPTY_STRING** – Replaces the null operand with an empty string (`""`) and continues evaluating the expression.
	  - **RETURN_NULL** – Stops evaluating the expression and returns `null`. The mapping-level **nullValueBehavior** is then applied to the result.
	
	The expression is evaluated from left to right. The result of each method invocation becomes the input of the next method in the chain.
	
	Before invoking a string method, the ETL engine:
	
	- resolves fields from available data sources;
	- resolves dynamic ETL parameters;
	- executes nested transformers;
	- converts method arguments to the parameter types expected by the selected Java `String` method.
	
	Nested transformers are evaluated before the string method in which they are used.
	
	**Example using a simple expression:**
	
		````
		STRING_TRANSFORMER(
		input:(John).toUpperCase()
		)
		```
	
	**Example using chained methods:**
	
		```
		STRING_TRANSFORMER(
		input:(hello world).substring(0,5).toUpperCase()
		)
		```
	
	**Example using a dynamic ETL parameter:**

	
		```
		STRING_TRANSFORMER(
		input:(@name).trim().toLowerCase()
		)
		```
	
	**Example using fields and a nested transformer:**
	
		```
		STRING_TRANSFORMER(
		input:(person_name_src_ds.given_name)
		.concat(FUNCTION_TRANSFORMER(type:SPACE))
		.concat(person_name_src_ds.family_name)
		)
		```
	
	The previous expression is evaluated in the following order:
	
	1. Resolve `person_name_src_ds.given_name`.
	2. Execute `FUNCTION_TRANSFORMER(type:SPACE)`.
	3. Concatenate the resulting space character.
	4. Resolve `person_name_src_ds.family_name`.
	5. Concatenate the family name.
	6. Return the final string.
	
	**Example using null operand handling:**
	
		```
		STRING_TRANSFORMER(
		input:(person_name_src_ds.given_name)
		.concat(FUNCTION_TRANSFORMER(type:SPACE))
		.concat(person_name_src_ds.family_name),
		null_operand_behavior:USE_EMPTY_STRING
		)
		```
	
	In this example, if `person_name_src_ds.family_name` resolves to `null`, it is replaced with an empty string and the expression continues.
	
	**Example returning null:**
	
		```
		{
		"dstField":"display_name",
		"transformer":"STRING_TRANSFORMER(input:(person_name_src_ds.given_name).concat(FUNCTION_TRANSFORMER(type:SPACE)).concat(person_name_src_ds.family_name),null_operand_behavior:RETURN_NULL)",
		"nullValueBehavior":"IGNORE"
		}
		```
	
	In this example, if any operand resolves to `null`, the transformer stops evaluating the expression and returns `null`. The mapping-level **nullValueBehavior** then determines how the returned value should be handled.
	
	The **null_operand_behavior** parameter controls only null values encountered while evaluating the string expression. It is different from **nullValueBehavior**, which is evaluated after the transformer has produced its final result.
	
	The transformer evaluates expressions using Java reflection, dynamically identifying and invoking the appropriate `String` methods at runtime.
	
	If the expression is invalid, a method cannot be resolved, an argument cannot be converted to the required type, or a null operand violates the configured **null_operand_behavior**, an exception is raised according to the ETL error-handling configuration.
  
    - **MAPPING_TRANSFORMER(mapping_table,mapping_src_field,mapping_dst_field,extra_condition:extra_condition_value,on_missing:on_missing_value,input:valueOrTransformer)** performs value transformation using a lookup table stored in the database.
      The transformer searches for a record in the specified mapping table where the value of the input matches the configured *mapping_src_field*. If a matching record is found, the value of *mapping_dst_field* is returned as the transformed value.
      
      Required parameters:
       - *mapping_table* – Name of the mapping table
       - *mapping_src_field* – Field in the mapping table used for lookup
       - *mapping_dst_field* – Field in the mapping table whose value will be returned

      Optional parameters:
       - *input:valueOrTransformer* – Defines the value to be used as input for the mapping lookup. If not specified, the input value will be determined automatically from the field being transformed.

        This parameter supports:
          - direct values (e.g. `input:42`)
          - source fields (e.g. `input:concept_id`)
          - dynamic ETL parameters (e.g. `input:@concept_id`)
          - nested transformers (e.g. `input:COALESCE_TRANSFORMER(...)`)
    
        When a nested transformer is provided, it will be executed first and its output will be used as the input value for the mapping lookup.

      - *extra_condition:extra_condition_value* – additional SQL condition used to filter the mapping table

      - *on_missing:on_missing_value* – Defines the behavior when no mapping is found  
    
	  Supported values:
       - *MARK_RECORD_AS_FAILED* – The record is marked as failed and processing continues
       - *SET_TO_NULL* – The destination field is assigned null
       - *ABORT_PROCESS* – The ETL process is aborted with an exception
       - *USE_INPUT* – The original input value is returned without applying any mapping

      **Parameter rules:**
       - Optional parameters can be provided in any order using the `key:value` format
       - The transformer automatically detects and applies only the parameters that are defined
       - When multiple transformers are used (nested transformers), execution occurs from inner to outer

      **Example:**
      
		  ```
		  MAPPING_TRANSFORMER(
		      sesp_sisrme_metadata_mapping,
		      sesp_value,
		      sisrme_value,
		      on_missing:USE_INPUT,
		      extra_condition:mapping_group="concept",
		      input:COALESCE_TRANSFORMER(
		          ${aliases_prefix}_order_obs_src_ds_name.value_coded,
		          ${aliases_prefix}_obs_src_ds_name.value_coded,
		          ${aliases_prefix}_obs_src_ds_name.concept_id
		      )
		  )
	 	 ```
	 
	  In this example:
	  - The *COALESCE_TRANSFORMER* is executed first to determine the input value
	  - The resulting value is used to lookup the mapping table *sesp_sisrme_metadata_mapping*
	  - The lookup is filtered using the condition `mapping_group="concept"`
	  - If no mapping is found, the original input value is returned due to `USE_INPUT`

    - **FUNCTION_TRANSFORMER(type:functionType,input:inputValue)** Executes a general-purpose utility function and returns its result as the transformed value.	
		This transformer is intended for small, reusable operations that do not require a dedicated field transformer. Supported functions may convert values, produce special characters, or return commonly used utility values.
		
		The **type** parameter identifies the function to execute.
		
		The **input** parameter is optional or required depending on the selected function. When provided, the input may be:
		  - a constant value;
		  - a field from an available data source;
		  - a dynamic ETL parameter;
		  - the result of another transformer.
		
		 When a nested transformer is supplied as input, the nested transformer is executed first and its result is passed to the selected function.
		
		**Syntax:**
		
			```
			FUNCTION_TRANSFORMER(
			type:functionType,
			input:inputValue
			)
    		```
		
		**Supported functions:**
		
		- **TO_STRING** – Converts the input value to its string representation. The **input** parameter is required.
		- **EMPTY_STRING** – Returns an empty string. The **input** parameter is not required.
		- **SPACE** – Returns a single space character. The **input** parameter is not required.
		- **NEW_LINE** – Returns a line separator. The **input** parameter is not required.
		- **TAB** – Returns a tab character. The **input** parameter is not required.
		
		**Examples:**
		
		Convert a value to string:
		
			```
			FUNCTION_TRANSFORMER(
			type:TO_STRING,
			input:123
			)
			```
		
		Return a single space:
		
			```
			FUNCTION_TRANSFORMER(type:SPACE)
			```
		
		Return an empty string:
		
			```
			FUNCTION_TRANSFORMER(type:EMPTY_STRING)
			```
		
		Use the result of another transformer as input:
		
			```
			FUNCTION_TRANSFORMER(
			type:TO_STRING,
			input:COALESCE_TRANSFORMER(
			value_text,
			value_coded,
			value_numeric
			)
			)
			```
		
		In the previous example, **COALESCE_TRANSFORMER** is executed first. Its result is then converted to a string by **FUNCTION_TRANSFORMER**.
		
		The **FUNCTION_TRANSFORMER** should be used only for small and generic utility operations. Complex operations, database lookups, date processing, string manipulation, or domain-specific logic should continue to use their corresponding specialized transformers.

    - **FAST_SQL_TRANSFORMER(sqlQuery)** or **FAST_SQL_TRANSFORMER(query:sqlQuery, queryConnection:SOURCE|DESTINATION)** retrieves the field value by executing a SQL query. The query must return at least one column. The transformer uses the first column of the first row as the destination field value. If the query returns no rows or the resulting value is null, the transformer will:
      - apply the destination field default value if defined, or
      - raise an ETL transformation exception otherwise.

      The optional `queryConnection` parameter selects which connection executes the query.

      - `SOURCE` uses the source connection. This is the default when the parameter is omitted, including when the SQL query is supplied as the only argument.
      - `DESTINATION` uses the destination connection.

      To run the query on the destination connection, use the named `query` parameter together with `queryConnection`.

      ```text
      FAST_SQL_TRANSFORMER(query:select name from location where location_id = 25, queryConnection:DESTINATION)
      ```

    - **COALESCE_TRANSFORMER(fieldOrValue1, ..., fieldOrValuen)** Returns the first non-null value obtained from a sequence of candidate inputs. Each parameter is evaluated in order and transformed into a value; if the result of the first parameter is null, the transformer evaluates the second, and so on until a non-null value is found. If all evaluated parameters result in null, the final result is null.
Parameters may represent fixed values, dynamic parameters, or fields from available data sources. When referencing a field, it can be specified using the simple form "field" or the qualified form "dataSourceName.field" when disambiguation between data sources is required.
    - **SIMPLE_VALUE_TRANSFORMER(input:inputValue)** Performs a direct assignment to the destination field. When **input** is provided, the resolved input value is assigned. Otherwise, the resolved mapping **srcValue** is used. This transformer is applied automatically when no explicit transformer is defined..
    - **NULL_VALUE_TRANSFORMER()**: Explicitly maps the destination field to `null`.
      This transformer does not require any parameters and always returns `null` as the transformed value. It is useful when a destination field must intentionally be left empty or cleared during transformation.

      Example:
      ```
       {
         "dstField":"date_stopped",
         "transformer":"NULL_VALUE_TRANSFORMER()"
       }
      ```

      In this example, the field *date_stopped* will be explicitly assigned `null`.

      This transformer is different from an unmapped field. An unmapped field may still be handled by the configured *mappingResolutionStrategy* or default values, while **NULL_VALUE_TRANSFORMER()** explicitly produces a `null` value for the field.

      The destination field must be allowed to receive null values. If the field is not configured to accept null, the ETL engine will apply the configured null-handling behavior.

<<<<<<< HEAD
    - **PARENT_ON_DEMAND_TRANSFORMER(parentTable,source_connector:connectorId,source_resource_name:resourceName,source_resource_alias:alias,parent_field_oin_datasource_object:srcField,on_demand_check_condition:conditionOrSqlFile,template:templateName,template_param_paramName:srcFieldOrValue,...,dstField₁:srcFieldOrValue₁,...,dstFieldₙ:srcFieldOrValueₙ, override_fields:field1,field2,...)**: Ensures that a related parent record exists in the destination table and returns its primary key as the transformed value. The transformer may resolve the parent from the source database, reuse an already existing parent previously created on demand in the destination database, or create the parent on demand when necessary. `source_connector` selects the JDBC connector used to inspect and read the parent source independently of the ETL item's primary source. `source_resource_name` defaults to `parentTable`. When `source_connector` is omitted, the ETL `defaultSourceConnector` is used. The generated destination resource keeps the connector of the principal destination and replaces only its resource name with `parentTable`.
=======
    - **PARENT_ON_DEMAND_TRANSFORMER(parentTable,parent_field_oin_datasource_object:srcField,on_demand_check_condition:conditionOrSqlFile,template:templateName,template_param_paramName:srcFieldOrValue,...,dstField₁:srcFieldOrValue₁,...,dstFieldₙ:srcFieldOrValueₙ, override_fields:field1,field2,...,skip_relationship_resolution_for_fields:field1,field2,...)**: Ensures that a related parent record exists in the destination table and returns its primary key as the transformed value. The transformer may resolve the parent from the source database, reuse an already existing parent previously created on demand in the destination database, or create the parent on demand when necessary.
>>>>>>> master
      The transformer requires the parent table name and at least one of the following special parameters:
      - *parent_field_oin_datasource_object:srcField* – identifies the source field used to resolve the parent record from the source database
      - *on_demand_check_condition:conditionOrSqlFile* – defines how the ETL engine should search for an already existing parent record previously created on demand in the destination database.  
        This parameter supports two formats:
         - **Inline SQL condition**  
           Example: `patient_id=patient_id and date_started=encounter_datetime`
         - **SQL file reference**  
           Example: `on_demand_check_condition:on_demand_order_group_check_condition.sql`  
      	   In this case, the SQL condition will be loaded from a file located in the directory:  
          `@etlRootDirectory/dump-scripts/`

		    ⚠️ **Important behavior**:
		    - The condition is always evaluated against the **destination database**
		    - Therefore, all fields referenced in the condition are expected to correspond to **destination fields**
		    - If a value used in the condition originates from the source (or another data source), the ETL engine will attempt to resolve it into its corresponding destination value **whenever possible**
		    - This automatic resolution is only possible if the referenced field is part of the data available for the on-demand parent creation process (e.g., defined via template parameters or mappings)
		  - *template:templateName* – optional parameter that defines the template used to initialize the **EtlItemConfiguration** responsible for creating or loading the parent on demand. This allows reuse of predefined ETL configurations and reduces duplication.

      **Template parameters injection**
      
      	When a *template* is provided, it is also possible to dynamically inject parameters into that template using a **flat prefix-based approach**.
  	  	Template parameters must follow the format:
      	```template_param_<paramName>:srcFieldOrValue```
       
      	Where:
	  - *paramName* – the name of the parameter defined in the template
      - *srcFieldOrValue* – the value assigned to the parameter, which may be:
        - a field from available data sources (e.g. *@patient_id*)
        - a constant value (e.g. *42*)
        - a dynamic ETL parameter starting with *@* (e.g. *@migration_location_id*)
        - *null* or empty (to assign a null value)

        These parameters are resolved at runtime and injected into the template before the parent record is created or loaded.

      **Additional field mappings**
    
        Additional parameters may be used to populate fields of the parent record when it needs to be created. Each additional parameter must follow the format:

        ```
        dstField:srcFieldOrValue
        ```
        
	   The value assigned to *dstField* may be:
        - a field from the available data sources (e.g. *date_started:encounter_datetime*)
        - a constant value (e.g. *visit_type_id:42*)
  	    - a dynamic ETL parameter starting with *@* (e.g. *location_id:@migration_location_id*)
  	    - the literal *null* to explicitly set the field to null (e.g. *date_stopped:null*)
  	    - omitted after the colon to implicitly set the field to null (e.g. *indication_concept_id:*)

  		**Override existing parent fields**

  		- *override_fields:field1,field2,...* – defines the list of fields that should be updated when an existing parent record is reused.
			By default, when a parent record already exists in the destination database, it is reused as-is and no updates are applied.
			However, in some scenarios it may be necessary to update specific fields of the existing parent using the same transformation 	logic defined for parent creation.

  			Behavior:
  				- The specified fields are recomputed using their corresponding mappings
  				- The computed values overwrite the existing values in the destination parent record
  				- Only the listed fields are updated; all other fields remain unchanged
  				- The same transformation rules apply as for parent creation

      **Skip relationship resolution for selected fields**

      - *skip_relationship_resolution_for_fields:field1,field2,...* – Optional comma-separated list of field names for which automatic relationship resolution is skipped in `AbstractEtlFieldTransformer.resolveDstValues`.
        The listed fields retain their already transformed values instead of being resolved to the corresponding destination record identifiers. Use this parameter when those values are already suitable for the destination lookup or condition.
        If omitted, the normal relationship resolution rules apply.

        Example: `skip_relationship_resolution_for_fields:value_coded,concept_id`

		  **Example**
		
		  ```
		  ParentOnDemandLoadTransformer(
		      visit,
		      parent_field_oin_datasource_object:visit_id,
		      on_demand_check_condition:patient_id=patient_id and date_started=encounter_datetime,
		      template:visit_on_demand_template,
		      template_param_patient_id:@patient_id,
		      template_param_visit_date:@encounter_datetime,
		      visit_type_id:42,
		      date_started:encounter_datetime,
		      location_id:@migration_location_id,
		      date_stopped:null,
		      indication_concept_id:
		  )
		  ```
		
		  In this example:
		  - A record in the *visit* table will be created on demand if it does not yet exist
		  - The template *visit_on_demand_template* is used to initialize the ETL configuration
		  - The template parameters *patient_id* and *visit_date* are dynamically injected
		  - The field *date_started* is populated from *encounter_datetime*
		  - The field *visit_type_id* receives the constant value *42*
		  - The field *location_id* uses the dynamic parameter *@migration_location_id*
		  - The fields *date_stopped* and *indication_concept_id* are set to null
       
	   - **PARENT_ON_DEMAND_LOAD_WITH_DEFAULTS_TRANSFORMER(...)**: Specialized version of **PARENT_ON_DEMAND_TRANSFORMER** that enables the use of default values when creating parent records on demand.

          This transformer follows the same configuration format and behavior as **PARENT_ON_DEMAND_TRANSFORMER**, but automatically configures the generated destination mapping to use the *MANUAL_WITH_DEFAULTS* mapping resolution strategy.

          Internally, it applies:

          ```
             mapping_resolution_strategy:MANUAL_WITH_DEFAULTS
          ```

          This causes the ETL engine to:

          1. Apply all field mappings explicitly defined in the transformer configuration.
          2. Populate any remaining unmapped destination fields using their configured default values.

          Default values may originate from:
           - field-level default values;
           - destination table schema defaults;
           - global *defaultFieldValues* defined in the ETL configuration.

           No automatic field mapping is performed for unmapped fields.

           This transformer is especially useful when creating default or placeholder parent records in the destination database, where only a subset of fields needs to be explicitly defined while the remaining fields should automatically receive their default values.

           For full parameter details and behavior, refer to **PARENT_ON_DEMAND_TRANSFORMER**.

      For full parameter details, refer to **PARENT_ON_DEMAND_TRANSFORMER**.


	   - **UUID_ON_DEMAND_TRANSFORMER(table_name:tableName,lookup_condition:condition,skip_relationship_resolution_for_fields:field1,field2,...)**: Retrieves the UUID of an existing destination record or generates a new UUID when no matching record is found.

		The transformer searches the specified **destination table** using the configured *lookup_condition*. If a matching record exists, the UUID of that record is returned. Otherwise, a new UUID is generated and returned.

		Because the lookup is always performed against the **destination database**, every value used in the *lookup_condition* must represent the corresponding value in the destination database. However, the ETL engine automatically attempts to resolve values originating from source data sources into their corresponding destination values before executing the lookup. If a referenced value requires relationship resolution and cannot be resolved, the transformer throws an exception. Fields listed in *skip_relationship_resolution_for_fields* bypass this resolution and retain their already transformed values.

		**Required parameters:**
			- *table_name:tableName* – Destination table where the lookup should be performed.
			- *lookup_condition:condition* – Condition used to search for an existing destination record. The condition may be provided either as an inline expression or as the name of a SQL script located under **dump-scripts**.

	  			When a SQL script is used, dynamic placeholders may be declared using the syntax `${parameter_name}`. Their values are supplied through additional transformer parameters.

        **Optional parameters:**

        - *skip_relationship_resolution_for_fields:field1,field2,...* – Comma-separated list of field names to exclude from automatic relationship resolution in `AbstractEtlFieldTransformer.resolveDstValues` before the lookup. The listed fields retain their already transformed values, which must be suitable for the destination lookup. If omitted, the normal relationship resolution rules apply.

          Example: `skip_relationship_resolution_for_fields:value_coded,concept_id`

		**Inline example:**

		```
			UUID_ON_DEMAND_TRANSFORMER(
			table_name:encounter,
			lookup_condition:encounter_type=@dst_encounter_type_id and patient_id=cd4_obs_dst_ds.person_id and encounter_datetime=cd4_obs_dst_ds.obs_datetime
			)
		```

		**SQL script example:**

		Script (**dump-scripts/lookup_condition_for_orders.sql**)

		```sql
			1 = (
	    	select 1
	      	from orders o
	     	where o.order_type_id = ${order_type_id}
	       		and o.concept_id = ${concept_id}
	       	and o.encounter_id = ${encounter_id}
		)
		```

		**Transformer**

		```
		UUID_ON_DEMAND_TRANSFORMER(
			table_name:orders,
			lookup_condition:lookup_condition_for_orders.sql,
			order_type_id:103,
			concept_id:cd4_obs_src_ds.concept_id,
			encounter_id:cd4_obs_dst_ds.encounter_id
		)
		```

		In the previous example, the ETL engine loads the SQL script, replaces each placeholder with the corresponding transformer parameter, resolves any source values to their destination equivalents when necessary, and finally executes the lookup against the destination database.

		This transformer is useful when different records must consistently reference the same destination entity, even when that entity may not have been created yet.

    - **DATE_TRANSFORMER(input:valueOrTransformer,operation:operationName,input_format:format,output_format:format,amount:number,unit:unitName,on_invalid:behavior)**  
  		Performs date and datetime transformations. It can parse string values into dates, format dates as strings, and apply basic date operations such as adding or subtracting days, months, years, hours, minutes, or seconds.
  
  		Supported parameters:
  	    - *input:valueOrTransformer* – Defines the value to be transformed. It may be a field, fixed value, dynamic parameter, or another transformer.
        - *operation:operationName* – Defines the operation to apply.
        - *input_format:format* – Format used to parse the input value when it is a string.
        - *output_format:format* – Format used to format the resulting date as a string.
        - *amount:number* – Numeric value used by date arithmetic operations.
        - *unit:unitName* – Unit used by arithmetic operations. Supported values may include *DAYS*, *MONTHS*, *YEARS*, *HOURS*, *MINUTES*, and *SECONDS*.
        - *on_invalid:behavior* – Optional behavior when the date cannot be parsed or transformed.
        - 
       Supported operations:
       - *PARSE* – Converts a string into a date/datetime.
       - *FORMAT* – Formats a date/datetime into a string.
       - *ADD* – Adds time to a date/datetime.
       - *SUBTRACT* – Subtracts time from a date/datetime.
       - *NOW* – Returns the current date/datetime.
       - *START_OF_DAY* – Returns the date at the beginning of the day.
       - *END_OF_DAY* – Returns the date at the end of the day.

       Examples:
       - DATE_TRANSFORMER(input:encounter_datetime,operation:FORMAT,output_format:yyyy-MM-dd)
       - DATE_TRANSFORMER(input:birthdate,operation:ADD,amount:1,unit:YEARS)
       - DATE_TRANSFORMER(input:@migration_date,operation:PARSE,input_format:yyyy-MM-dd)
       - DATE_TRANSFORMER(input:COALESCE_TRANSFORMER(obs_datetime,encounter_datetime),operation:FORMAT,output_format:yyyy-MM-dd HH:mm:ss)
	  
- (5) *dataType*: an optional attribute used to explicitly define the data type of the field value. When not specified, the system will infer the type from the transformation result. Supported data types include: *int*, *long*, *double*, *string*, *date*, and *boolean*.
  - (6) *overrideTriggerValue*: specifies a value that triggers the override mechanism. If the transformed field value equals this value, the final value will be replaced by the configured defaultValue.
- **objectLanguage**: defines the scripting or expression language used to process field generation when custom logic is required. This property can be omitted if no custom field generator is used.
- **fieldsValuesGenerator**: specifies the fully qualified class name of a custom field value generator responsible for dynamically producing the values of the fields defined in objectFields.

For demo see [exploring-objectdatasource-field-transformers](docs/demo/README.md#exploring-objectdatasource-field-transformers) session.

#### The extraJsonDataSource configuration

The **extraJsonDataSource** extracts one or more structured business objects from a JSON document and exposes them as additional ETL data sources.

Unlike **extraQueryDataSource** and **extraTableDataSource**, which retrieve data from external relational databases, an **extraJsonDataSource** parses a JSON payload that is already available within the current transformation context. Once parsed, the JSON objects behave exactly like any other ETL data source and may be referenced by mappings, transformers, conditions, lookup operations, and parent loading configurations.

This configuration is particularly useful when integrating with systems that exchange complex business entities as JSON documents instead of normalized database tables.

##### How it works

The **extraJsonDataSource** reads a JSON document from the configured **payload** property and transforms it into one or more independent ETL data sources.

The JSON document always produces:

- one **primary output data source**, representing the main business object contained in the JSON document; and
- zero or more **related output data sources**, representing additional business objects referenced by the primary object.

Once the JSON document has been parsed, the ETL engine no longer works directly with the JSON structure. Instead, every generated output data source behaves exactly like any other ETL data source available during the transformation.

##### Configuration properties

- **name** – Unique name assigned to the JSON data source.

- **payload** – Field or expression containing the JSON document to be parsed. The value is resolved from the current transformation context and must evaluate to a valid JSON document.

- **outputDataSource** – Defines the primary business object extracted from the JSON document.

- **relatedOutputDataSources** – Defines additional business objects contained in the same JSON document that should be exposed as independent ETL data sources.

##### The outputDataSource configuration

The **outputDataSource** defines the primary object extracted from the JSON document.

Its configuration contains the following properties:

- **name** – Name assigned to the generated ETL data source.
- **fields** – List of fields exposed by the generated data source.

Only the configured fields become available for mappings, transformers, conditions, and other ETL operations.

##### The relatedOutputDataSources configuration

Business objects contained in a JSON document often reference additional related objects such as patients, users, visits, providers, locations, or other domain entities.

The **relatedOutputDataSources** configuration allows these related objects to be exposed as independent ETL data sources.

Each related output data source defines:

- **name** – Name assigned to the generated ETL data source.
- **childField** – Field in the primary output object that identifies the related object.
- **fields** – List of fields exposed by the generated data source.

The ETL engine automatically resolves each related object referenced by the primary object using the configured **childField**. Each resolved object becomes an independent data source available throughout the remainder of the transformation.

##### Example

```
{
   "extraJsonDataSource":[
      {
         "name":"encounter_sisrme_event",
         "payload":"sync_msg.entity_payload",

         "outputDataSource":{
            "name":"encounter_src_ds",
            "fields":[
               "encounter_id",
               "encounter_type",
               "patient_id",
               "location_id",
               "encounter_datetime",
               "creator",
               "date_created",
               "visit_id",
               "uuid"
            ]
         },

         "relatedOutputDataSources":[
            {
               "name":"encounter_patient_src_ds",
               "childField":"patient_id",
               "fields":[
                  "patient_id",
                  "creator",
                  "date_created",
                  "allergy_status",
                  "uuid"
               ]
            },
            {
               "name":"visit_src_ds",
               "childField":"visit_id",
               "fields":[
                  "visit_id",
                  "patient_id",
                  "visit_type_id",
                  "date_started",
                  "date_stopped",
                  "location_id",
                  "creator",
                  "date_created",
                  "uuid"
               ]
            },
            {
               "name":"creator_user_src_ds",
               "childField":"creator",
               "fields":[
                  "user_id",
                  "username",
                  "person_id",
                  "date_retired",
                  "uuid",
                  "email"
               ]
            }
         ]
      }
   ]
}
```

##### Processing flow

In the previous example, the ETL engine performs the following steps:

1. Reads the JSON document stored in **sync_msg.entity_payload**.
2. Parses the document into its corresponding business objects.
3. Creates the primary data source **encounter_src_ds**.
4. Resolves the related objects referenced by **patient_id**, **visit_id**, and **creator**.
5. Creates the related data sources:
   - **encounter_patient_src_ds**
   - **visit_src_ds**
   - **creator_user_src_ds**
6. Adds every generated data source to the current transformation context.

From this point forward, the transformation no longer interacts directly with the JSON document. Instead, all generated objects behave exactly like any other ETL data source.

##### Relationship resolution

The **childField** property specifies which field in the primary output object identifies a related object contained in the JSON document.

For example:

```
{
   "childField":"patient_id"
}
```

indicates that the **patient_id** field of the primary object references another business object representing the patient.

Likewise:

- **visit_id** resolves the related visit object.
- **creator** resolves the related user object.

The ETL engine automatically performs these associations while constructing the transformation context.

##### Generated data sources

After processing the previous example, the following ETL data sources become available:

```
sync_msg
encounter_src_ds
encounter_patient_src_ds
visit_src_ds
creator_user_src_ds
```

These generated data sources can be referenced exactly like any other source or extra data source throughout the remaining ETL configuration.

##### Typical use cases

The **extraJsonDataSource** is particularly useful when integrating with messaging systems, event-driven architectures, REST APIs, or synchronization platforms where complete business entities are exchanged as JSON documents.

Instead of manually parsing JSON values through mappings or transformers, the ETL engine converts the document into a collection of strongly defined ETL data sources, allowing the remainder of the transformation to use a consistent and uniform data access model regardless of whether the source data originated from a relational database or a JSON document.

##### The use of params within Src Configuration
The *srcConf* supports the use of dynamic parameters in queries and configuration fields. These parameters allow flexible and reusable configurations by enabling values to be injected at runtime.

Parameters are defined as identifiers prefixed with "@", for example: *location_id = @locationId*.

They can be used in multiple contexts, including:

1. As a selected field:  
   *SELECT @param1 AS value FROM tab1 WHERE att2 = 1*

2. In comparison clauses:  
   *SELECT * FROM tab1 WHERE att2 = @param2*

3. In *IN* clauses:  
   *SELECT * FROM tab1 WHERE att1 IN (@param2)*

4. As a database resource (e.g., dynamic table names):  
   *SELECT * FROM @table_name WHERE att1 = value1*

5. In *tableName* definitions across the configuration, for example:  
   *{"tableName":"@mainSchema.@nameOfTable"}*

Parameters can be used in various parts of the configuration, including:
- *joinExtraCondition*
- *extraConditionForExtract*
- *query*
- *tableName*
- and other SQL-related fields

The value of a parameter is resolved following this order of precedence:

1. From the *params* property defined in the process configuration  
2. From other properties within the ETL configuration file  
3. From the current main source object being processed  

For a practical example, see [the-power-of-parameters](docs/demo/README.md#the-power-of-parameters).

### The "DstConf"
The "dstConf '' element is used to configure the destination object in an ETL operation. This element can be omitted if the dst fields can be automatically mapped from the available datasources;
If the "dstConf '' has more than one element or if the mapping cannot be automatically done, then it could be configured following the explanation below.

```
{
   "dstConf":[
      {
         "tableName":"",
         "preferredDataSource":[
            
         ],
         "unmappedFieldBehavior":"",
         "applyCondition":"",
         "dstType":"",
         "includeAllFieldsFromDataSource":"",
         "autoIncrementHandlingType":"",
         "primaryKeyInitialIncrementValue":"",
         "mappingResolutionStrategy":"",
         "allowDuplicateDestinationMappings":"",
		 "skipRelationshipResolution":"",
		 "identifiedRecordAction",
		 "inconsistencyBehavior",
         "mapping":[
            {
               "dataSourceName":"",
               "srcField":"",
               "srcValue":"",
               "dstField":"",
               "defaultValue":"",
               "mapToNullValue":"",
               "dataType":"",
               "overrideTriggerValue":"",
               "nullValueBehavior":"",
               "skipRelationshipResolution":"",
               "applyCondition":"", 
               "transformer":"",
               "skipRelationshipResolution"
            }
         ],
         "joinFields":[
            {
               "srcField":"",
               "srcValue":"",
               "dstField":"",
               "dstValue":""
            }
         ],
         "onConflict":"",
         "winningRecordFieldsInfo":[
            
         ]
      }
   ]
}
```		

Bellow is the explanation for each field:
- **tableName** the destination table name;
- **preferredDataSource** a comma separated list of tokens representing the data sources names from the "srcConf" in order of preference.  This is important when it comes to auto-mapping, if a certain dst field is present in multiple datasources. If there is only one datasource or if each field in the dst table appears only in one datasource, then this element could be omitted.
- **unmappedFieldBehavior**: Defines the behavior to be applied when a destination field cannot be populated because no explicit mapping exists and the ETL engine is unable to automatically determine a suitable source field.

  This setting is evaluated during the transformation phase whenever a destination field remains unmapped after all configured mappings and automatic field resolution rules have been applied.

  Supported values:

  - *ABORT_PROCESS* – The ETL process is interrupted and an exception is raised. This option is recommended when all destination fields are considered mandatory and any missing mapping should be treated as a configuration error.

  - *IGNORE* – The unmapped field is ignored. No value is assigned to the field and the ETL process continues normally.

  - *USE_DEFAULT* – The ETL engine attempts to populate the field using the values defined in the global *defaultFieldValues* configuration. If a matching default value exists for the destination field, that value will be used; otherwise the field will remain unset.
- **applyCondition**: Optional SQL-like condition that determines whether this destination configuration should process the current source object. Only source objects satisfying the condition will be transformed by this destination configuration. For the supported condition syntax and examples, see <a href="#using-conditions">Using Conditions on Configurations</a>.
- **dstType** the destination type for this specific dstConf. If not present will be applied the "dstType" from operationConfiguration;
- **includeAllFieldsFromDataSource** If true, all the fields from all the data sources in "srcConf" will be included on the destination table (if it is automatically generated by the application); in contrast, only the mapped fields will be included on the destination table.
- **allowDuplicateDestinationMappings**: Allows multiple mappings to be defined for the same destination field.
  
    By default, each destination field can only have one mapping. This prevents ambiguous transformations and avoids accidentally assigning multiple values to the same field.

    When this property is set to true, multiple mappings for the same destination field are allowed, but each duplicated mapping must define an *applyCondition*. These conditions must be mutually exclusive, ensuring that only one mapping can be applied for a given source record.
    This is useful when the value of a destination field depends on different source conditions.
- **identifiedRecordAction** – Defines how the ETL should persist records whose destination primary key is explicitly resolved during the transformation process. By default, identified records are treated as new records and are inserted into the destination table. Supported values are:
  - **UPDATE** – Updates all destination fields that were materialized during the transformation.
  - **PATCH_EXISTING** – Updates only the destination fields listed in **patchFields**.

  See <a href="#updating-identified-records">Updating Identified Records</a> for more details.
- *inconsistencyBehavior*: Overrides the global etl defaultInconsistencyBehavior;
- **incompleteMappingBehavior** – Defines the default behavior to apply when one or more mappings within this destination configuration become incomplete after template parameter resolution. This behavior is inherited by all mappings in the **dstConf**, unless explicitly overridden by the mapping itself. Supported values are:
  - **ABORT_PROCESS** – Treat incomplete mappings as configuration errors and abort the ETL configuration loading process.
  - **DISCARD_MAPPING** – Automatically remove incomplete mappings and continue processing the remaining mappings.
  - 
- **mapping** defines explicit field mappings between one or more source data sources and the destination table. Manual mappings are typically required when a destination field cannot be automatically resolved by the configured mapping strategy.

  Each mapping supports the following properties:

  - **(1) dataSourceName** – Name of the data source from which the value should be obtained. This property can be omitted when the source field exists in only one available data source or when a preferred data source has been configured. Alternatively, the data source name may be specified directly as part of the **srcField**, for example: `patient_src_ds.patient_id`.

  - **(2) srcField** – Source field whose value will be mapped to the destination field. A field transformer expression may also be specified instead of a plain field reference.

  - **(3) srcValue** – Constant value or transformer expression to be assigned to the destination field.

  - **(4) dstField** – Destination field that will receive the transformed value.

  - **(5) defaultValue** – Value assigned when the evaluated source value is `null`.

  - **(6) mapToNullValue** – When `true`, the destination field is explicitly assigned the value `null`.

  - **(7) dataType** – Optional data type used to convert the final transformed value before assigning it to the destination field. By default, the data type is inferred from the evaluated expression. Supported values are: `int`, `long`, `double`, `string`, `date`, and `boolean`.

  - **(8) overrideTriggerValue** – Value that activates the override mechanism. When the evaluated value equals this value, it is replaced by the configured **defaultValue**.

  - **(9) nullValueBehavior** – Defines the behavior applied when the evaluated mapping results in a `null` value. By default, `null` values are accepted. Supported values are:
    - **ALLOW** – Assign the `null` value to the destination field.
    - **MARK_RECORD_AS_FAILED** – Mark the current record as failed while allowing the ETL process to continue.
    - **ABORT_PROCESS** – Abort the ETL process according to the configured error handling strategy.

  - **(10) skipRelationshipResolution** – Determines whether relationship (foreign key) resolution should be skipped for this field. When set to `true`, the transformed value is written directly to the destination field without validating or resolving the corresponding parent record in the destination database. This option should only be used when referential integrity is guaranteed externally.

    **Warning:** Disabling relationship resolution may result in invalid foreign key references if the supplied value does not exist in the destination database.

  - **(11) applyCondition** – Optional SQL-like condition that determines whether the mapping should be executed. If the condition evaluates to `false`, the mapping is skipped and the destination field remains unmapped. The final value is then determined by the configured **mappingResolutionStrategy** and any applicable default values. For the supported syntax and examples, see <a href="#using-conditions">Using Conditions on Configurations</a>.

    When a mapping is skipped:

    - the source value is not evaluated;
    - transformers are not executed;
    - the destination field remains unmapped;
    - the final field value is determined by the configured mapping resolution strategy.

    Example:

    ```
    {
       "srcField":"void_user_dst.user_id",
       "dstField":"voided_by",
       "applyCondition":"main_src_ds.voided = 1"
    }
    ```

    In this example, the **voided_by** field is populated only when the source record is marked as voided.

  - **(12) transformer** – Defines an additional transformation applied to the evaluated value before it is assigned to the destination field. Transformers support operations such as expression evaluation, string manipulation, value conversion, database lookups, and custom business logic. See <a href="#field-transformers">Field Transformers</a> for more details.

  - **(13) incompleteMappingBehavior** – Defines how the ETL should handle mappings that become incomplete after template parameter resolution. By default, incomplete mappings are treated as configuration errors. Supported values are:
    - **ABORT_PROCESS** – Treat the incomplete mapping as a configuration error and abort the ETL configuration loading process.
    - **DISCARD_MAPPING** – Remove the incomplete mapping from the configuration and continue processing the remaining mappings.

-  **joinFields** allow the specification of the joining fields to the srcConf. Usually the joining fields can be automatically generated if the src and dst use the same unique keys. The joining fields are important when it comes to determining if all the src records were processed. If the joining fields are not present then the final verification of the process will be skipped for that specific table. (See [The Joining Fields](#joinFields)) 
- **autoIncrementHandlingType**: define how the schema defined auto-increment will be handled. The possible values: (1) AS_SCHEMA_DEFINED meaning that the Etl process will respect the Auto-Increment as defined on table Schema definition. This is the default behavior of the Etl Configuration (2) IGNORE_SCHEMA_DEFINITION meaning that the auto-increment defined by table schema will be ignored and the application itself will handle the key values.
- *primaryKeyInitialIncrementValue*: this override the same property defined on Etl Item Configuration.
<a name="onConflict"></a>
- **onConflict**: Defines how conflicts should be resolved during the ETL process (note: when not present, the correspondent configuration from "srcConf" will be used). A conflict occurs when an incoming record clashes with an existing one in the destination. The supported resolution strategies are:
  - `KEEP_EXISTING`: Retains the existing record unchanged, ignoring the incoming data.
  - `UPDATE_EXISTING`: Replaces the existing record with the incoming one.

- **mappingResolutionStrategy**: Defines how field mappings should be resolved for this destination configuration.

  The ETL engine supports two types of field mappings:
  - manually configured mappings, defined in the *mapping* section;
  - automatically inferred mappings, dynamically generated by matching compatible source and destination fields.

  This property controls whether manual mappings, automatic mappings, or both should be used.

  Supported values:
  - *MANUAL_ONLY* – Uses only mappings explicitly defined in the *mapping* section. Automatically inferred mappings are ignored.
  - *AUTO_ONLY* – Uses only mappings automatically inferred by the ETL engine. Manually configured mappings are ignored.
  - *MANUAL_THEN_AUTO* – Uses manually configured mappings first, then automatically infers mappings for destination fields that were not manually mapped. This is the default behavior.
  - *MANUAL_WITH_DEFAULTS* – Uses only mappings explicitly defined in the *mapping* section. After all manual mappings have been applied, any destination fields that remain unmapped are automatically populated using their configured default values.

    No automatic field mapping is performed in this mode.

    Default values may originate from:
     - field-level default values;
     - destination table schema defaults;
     - global *defaultFieldValues* defined in the ETL configuration, when applicable.

       This strategy is particularly useful when creating records that must contain predefined values for all mandatory fields, while still maintaining full control over the fields explicitly mapped by the ETL configuration.

-  **winningRecordFieldsInfo** optional list indicating the fields to be checked when there is conflict between an record with existing one on the etl process. When merge existing record, the incoming dstRecord will win if the listed fields have the specified values. Below is an example of winningRecordFieldsInfo.
  
```
{
   "dstConf":{
      "tableName":"location",
      "winningRecordFieldsInfo":[
         [
            {
               "name":"is_selected",
               "value":"1"
            },
            {
               "name":"voided",
               "value":"0"
            }
         ],
         [
            {
               "name":"fullProcessed",
               "value":"tue"
            }
         ]
      ]
   }
}
```	  

As can be seen the "winningRecordFieldsInfo" is a list of lists, listing the fields which will be used to determine which record will win when there are conflicts between an incoming record and existing one. In the above example, if the incoming record has value 1 on field "is_selected" AND has value 0 on field "voided" OR  if the "fullProcessed" field has value true, then the incoming record will win.  Note that for the outer list the join condition will be "OR" and for the inner list the join condition will be "AND".

### The etlItemSrcConf
The etlItemSrcConf allows the dynamic configuration of Etl Items. This means that item elements can be dynamically gathered from one or more tables. Note that the etlItemSrcConf has the very same elements with SrcConf.     

### Other Properities for Etl Item Configuration
- *manualMapPrimaryKeyOnField*: if present, the value from this field will be mapped as a primary key for all tables that don't have a primary key but have a field with a name matching this field. This value will be overridden by the corresponding value in the SrcConf or DstConf if present there.
- *autoIncrementHandlingType*: define how the schema defined auto-increment will be handled. The possible values: (1) AS_SCHEMA_DEFINED meaning that the Etl process will respect the Auto-Increment as defined on table Schema definition. This is the default behavior of the Etl Configuration (2) IGNORE_SCHEMA_DEFINITION meaning that the auto-increment defined by table schema will be ignored and the application itself will handle the key values. The value for this property can be overridden by the value from the same property from nf.
- *createDstTableIfNotExists*: if set to true, the dst table will be automaticaly created in the dst database if it does not exists.
- *disabled*: this propertie allows the item to bem ignored on the etl process.  
- *primaryKeyInitialIncrementValue*: this overrides the same property globaly defined on Etl Configuration;

### The "childItemConf"
The childItemConf represents a list of ETL configuration items used to process records that are related to the main records defined in the etlItemConf. These typically correspond to records stored in related tables and must often be processed within the same transaction as the main record.

For example, when migrating a person, it may also be necessary to migrate related records such as person_name and person_attribute. In this case, the person entity would be defined in the main etlItemConf, while the related entities (person_name, person_attribute) would be defined inside childItemConf.

This configuration element is defined as shown below:

```
{
   "childItemConf":[
      {
         "relatedParentDstConfName":"",
         "srcConf":{
            "tableName":""
         },
         "dstConf":[
            
         ],
         "childItemConf":[
            
         ]
      }
   ]
}
```
As shown above, a child configuration item has the same structure as the main etlItemConf. The main difference is the optional attribute *relatedParentDstConfName*.

This attribute specifies which dstConf from the parent etlItemConf the child item is associated with. It becomes mandatory when the parent etlItemConf defines more than one *dstConf*, so that the ETL engine can correctly determine the relationship between the parent and child configurations.

Additionally, since *childItemConf* itself supports nested childItemConf, it is possible to define multiple levels of related entities, allowing the ETL process to handle complex hierarchical data structures.


### Using Conditions on Configurations
<a name="using-conditions"></a>

Several ETL configuration elements support conditional execution through the **applyCondition** propertie. These conditions allow the ETL engine to dynamically decide whether a configuration element should participate in the current transformation based on the available source data or the ETL configuration itself.

Conditional execution is supported by multiple configuration elements, including:

- **DstConf.applyCondition** – Determines whether a destination configuration should process the current source object.
- **FieldsMapping.applyCondition** – Determines whether a field mapping should be executed.
- **QueryDataSource.applyCondition** – Determines whether an auxiliary query data source should be loaded for the current source object.
- Other configuration elements may also support conditional execution following the same rules.

#### Condition Syntax

Conditions use a SQL-like syntax and may reference:

- Fields from any available data source.
- ETL parameters.
- Constant values.
- Configuration checks through **ETL_CONF_CHECK(...)**.

Examples:

```
patient_src_ds.gender = 'M'

patient_src_ds.location_id != null

encounter_src_ds.encounter_type = 6 and patient_src_ds.voided = 0

@location_id = 5
```

The condition is evaluated immediately before the corresponding configuration element is processed. If the condition evaluates to **true**, the element participates in the ETL execution; otherwise, it is ignored.

---

#### ETL Configuration Checks

Conditions may also inspect ETL configuration metadata using the **ETL_CONF_CHECK(...)** function.

This function allows decisions to be based on the structure or state of ETL configuration elements instead of only the values contained in the current source object.

##### Syntax

```
ETL_CONF_CHECK(
    conf:configurationName,
    operation:operationName,
    field:fieldName
)
```

##### Parameters

- **conf** – Name or alias of the ETL configuration or data source to inspect.
- **operation** – Type of configuration check to perform.
- **field** – Field involved in the check (required only by operations that operate on fields).

##### Supported operations

- **EXISTS** – Returns **true** if the specified configuration or data source exists.
- **DOES_NOT_EXIST** – Returns **true** if the specified configuration or data source does not exist.
- **HAS_FIELD** – Returns **true** if the specified configuration or data source exposes the given field.
- **COUNT_FIELDS** – Returns the number of available fields.
- **COUNT_RECORDS** – Returns the number of records available for the referenced configuration or data source.

##### Examples

Verify whether a configuration exists:

```
ETL_CONF_CHECK(
    conf:person_address_person_src_ds,
    operation:EXISTS
)
```

Verify whether a configuration does not exist:

```
ETL_CONF_CHECK(
    conf:person_address_person_src_ds,
    operation:DOES_NOT_EXIST
)
```

Verify whether a configuration contains a specific field:

```
ETL_CONF_CHECK(
    conf:${aliases_prefix}_src_ds,
    operation:HAS_FIELD,
    field:location_id
)
```

The previous expression evaluates to **true** only if the data source identified by `${aliases_prefix}_src_ds` exists and exposes the field **location_id**.

Configuration checks are particularly useful when working with dynamic or heterogeneous ETL configurations, where data sources or fields may or may not be available depending on the process configuration.

The following example loads an auxiliary data source only when the source data source contains the field **location_id** and the current source object has a non-null value for that field.

```
{
   "name":"${aliases_prefix}_location_dst_ds",
   "script":"sesp_location_query.sql",
   "applyCondition":"ETL_CONF_CHECK(conf:${aliases_prefix}_src_ds,operation:HAS_FIELD,field:location_id) and ${aliases_prefix}_src_ds.location_id != null"
}
```

Similarly, the following example loads the auxiliary data source only if the referenced configuration exists:

```
{
   "name":"person_address_person_dst_ds",
   "script":"person_address_person_query.sql",
   "applyCondition":"ETL_CONF_CHECK(conf:person_address_person_src_ds,operation:EXISTS)"
}
```

#### Evaluation Rules

- Conditions are evaluated immediately before the corresponding configuration element is processed.
- If the condition evaluates to **true**, the element participates in the ETL execution.
- If the condition evaluates to **false**, the element is ignored without raising an error.
- Ignoring an element does not affect the processing of other configuration elements.

## The Template

Defines a reusable configuration template that can be applied to an ETL item or any of its nested configuration elements. Templates allow common configurations to be reused across different ETL processes, reducing duplication and improving maintainability by parameterizing only the parts that vary, such as extraction conditions, table names, mappings, or filters.

A template is referenced by its **name** and may optionally receive parameters:

```json
{
   "template":{
      "name":"template_name",
      "parameters":{
         "param1":"paramValue1",
         "param2":"paramValue2"
      }
   }
}
```

Templates are defined externally in JSON files and loaded from the configured templates directory.

A template definition follows the structure:

```json
{
   "name":"template_name",
   "parameters":[
      "param1",
      "param2"
   ],
   "template":{
      ...
   }
}
```

Multiple template definitions may be distributed across different JSON files within the templates directory. This allows templates to be organized by purpose or functional area instead of requiring all templates to be maintained in a single file.

For example:

```text
config/
├── migration.json
├── templates/
│   ├── encounter-templates.json
│   ├── obs-templates.json
│   ├── patient-templates.json
│   └── synchronization/
│       └── sync-templates.json
└── sync-child/
    └── ...
```

### Template Storage

The directory from which template files are loaded is controlled by the global **templatesDir** configuration.

```json
{
   "etlConfDir":"/opt/etl/config",
   "templatesDir":"templates"
}
```

The **templatesDir** may be specified as either a relative or absolute filesystem path.

When a relative path is provided, it is resolved relative to **etlConfDir**.

For example:

```json
{
   "etlConfDir":"/opt/etl/config",
   "templatesDir":"shared/templates"
}
```

resolves the templates directory to:

```text
/opt/etl/config/shared/templates
```

When **templatesDir** is an absolute path, that path is used directly.

For example:

```json
{
   "templatesDir":"/opt/shared/etl-templates"
}
```

uses:

```text
/opt/shared/etl-templates
```

regardless of the configured **etlConfDir**.

#### Default Template Directory

If **templatesDir** is not specified, the ETL engine uses:

```text
templates
```

as the default templates directory relative to **etlConfDir**.

Therefore:

```json
{
   "etlConfDir":"/opt/etl/config"
}
```

implicitly resolves the templates directory to:

```text
/opt/etl/config/templates
```

If **etlConfDir** is also omitted, the directory containing the main ETL configuration file is used as the configuration root.

For example, given:

```text
/opt/my-etl/
├── migration.json
└── templates/
    ├── common.json
    └── encounters.json
```

and no explicit **etlConfDir** or **templatesDir**, the ETL engine resolves the templates directory as:

```text
/opt/my-etl/templates
```

The effective templates directory can therefore be summarized as:

```text
templatesDir is absolute
        ↓
Use templatesDir directly

templatesDir is relative
        ↓
Resolve from etlConfDir

templatesDir is omitted
        ↓
Use <etlConfDir>/templates

etlConfDir is also omitted
        ↓
Use <main configuration directory>/templates
```

### Template Discovery

During configuration loading, the ETL engine discovers template definitions from the configured templates directory and makes them available by their **name**.

Once loaded, templates are referenced from ETL configurations only by name:

```json
{
   "template":{
      "name":"encounter_to_encounter"
   }
}
```

The configuration using the template does not need to know which physical JSON file contains its definition.

This separation allows template files to be reorganized without requiring changes to every ETL configuration that uses them.

Templates can be applied to any supported configuration element, including but not limited to:

* the root `EtlItemConfiguration`;
* `srcConf`;
* `dstConf`;
* `childItemConf`;
* data source configurations;
* mappings;
* other nested configuration elements that support templates.

When a template is applied, its configuration is used to construct the target element and any supplied template parameters are resolved according to the template parameter rules.

This mechanism is especially useful when multiple ETL configurations share similar structures but differ only in specific parameters such as extraction conditions, table names, field mappings, data source aliases, or filters.

## "includeFragments"

*includeFragments* allows external configuration fragments to be included at the point where they are declared.

This feature is useful for splitting large ETL configuration files into smaller, independently maintained files. It is especially helpful when multiple team members need to work on different parts of the same ETL process, such as different *childItemConf* entries under a shared parent ETL item.

Each fragment may define either a single configuration object or a list of configuration objects. During configuration loading, the ETL engine reads the referenced fragments and injects their content into the current configuration element.

Fragment files are referenced using *srcPath*. One or more paths can be supplied in the same value, separated by commas. Each path supports the same file, directory, and wildcard behavior as an individual *srcPath*. Paths are processed from left to right and whitespace around each path is ignored. The paths are resolved relative to the global *etlConfDir* configuration, which defines the directory where ETL configuration files are stored. The *etlConfDir* must point to a real filesystem directory. If it is not specified, the ETL engine will use the directory where the main configuration file is located.

### Example:

```
{
   "etlConfDir":"/opt/etl/config",
   "etlItemConfiguration":[
      {
         "srcConf":{
            "tableName":"my_favorite_tab"
         },
         "dstConf":[
            {
               "tableName":"main_dst_tab"
            }
         ],
         "include":[
            {
               "target":"childItemConf",
               "srcPath":"sync-child/core/*.json, sync-child/extensions/*.json, sync-child/custom.json"
            }
         ]
      }
   ]
}
```

In this example, the JSON files under **sync-child/core**, followed by those under **sync-child/extensions**, and finally **sync-child/custom.json**, will be loaded and inserted as *childItemConf* entries. Files matched within each path retain the existing alphabetical ordering.

If *etlConfDir* is omitted, the same relative *srcPath* will be resolved from the directory where the main ETL configuration file is located.

This mechanism differs from templates. Templates are intended for reusable and parameterized configuration blocks, while fragments are intended to split a large configuration into smaller files for better organization and team collaboration.

### Templates vs. includeFragments

Templates and **includeFragments** both allow ETL configurations to be distributed across multiple files, but they serve different purposes.

**Templates** provide reusable and optionally parameterized configuration definitions. A template may be referenced multiple times from different parts of one or more ETL configurations.

**includeFragments**, on the other hand, is intended to physically split a large ETL configuration into smaller configuration fragments that are assembled during configuration loading.

In general:

* use **templates** when a configuration block is intended to be **reused**;
* use **includeFragments** when a configuration is being **split into independently maintained parts**.

Both mechanisms resolve their files from the ETL configuration structure, allowing large ETL processes to remain modular and easier to maintain.


```markdown
### Updating Identified Records

By default, every transformed record is treated as a new record and is inserted into the destination table.

However, some migration and synchronization scenarios require the ETL to update an existing destination record instead of creating a new one. This is typically achieved by resolving the destination record identifier (primary key) during the transformation process.

For example, a mapping may resolve the destination record identifier using a database lookup:

```json
{
   "dstField":"obs_id",
   "transformer":"FAST_SQL_TRANSFORMER(select obs_id from ${dst_db}.obs where uuid = person_complex_attribute_detail_src_ds.uuid)"
}
```

A destination record is considered **identified** whenever the destination primary key field is assigned a non-null value during the transformation process.

No additional configuration is required to identify a destination record. The ETL automatically detects when the destination primary key has been populated and switches from the normal insertion workflow to the identified record workflow.

The action to perform on an identified record is controlled by the **identifiedRecordAction** property.

#### identifiedRecordAction
<a name="updating-identified-records"></a>

Defines how the ETL should persist a record whose destination primary key has been resolved during the transformation process.

Supported values are:

| Value | Description |
|--------|-------------|
| **UPDATE** | Updates all destination fields that were materialized during the transformation. |
| **PATCH_EXISTING** | Updates only the destination fields listed in **patchFields**. |

If the destination primary key is not resolved, the ETL follows the normal insertion workflow.

#### Example

```json
{
   "dstConf":[
      {
         "tableName":"obs",
         "identifiedRecordAction":"PATCH_EXISTING",
         "patchFields":[
            "obs_datetime",
            "value_text",
            "date_changed"
         ],
         "mapping":[
            {
               "dstField":"obs_id",
               "transformer":"COALESCE_TRANSFORMER(
                   FAST_SQL_TRANSFORMER(select obs_id from ${dst_db}.obs ob where ob.uuid = person_complex_attribute_detail_src_ds.uuid),
                   FAST_SQL_TRANSFORMER(select obs_id from ${dst_db}.obs ob where ob.encounter_id = tarv_transferred_in_obs_dst_ds.encounter_id and ob.concept_id = 1369 limit 1)
               )",
               "nullValueBehavior":"IGNORE"
            }
         ]
      }
   ]
}
```

In this example, the ETL first attempts to resolve the destination **obs_id**.

- If no identifier is found, a new record is inserted.
- If an identifier is found, the corresponding destination record is considered identified and the configured **identifiedRecordAction** is applied.

#### Processing flow

```
Transform destination record
          ↓
Resolve destination primary key
          ↓
Was the primary key resolved?
          │
          ├── No
          │      ↓
          │   Insert new record
          │
          └── Yes
                 ↓
        Apply identifiedRecordAction
```

#### Relationship with Conflict Resolution

The **identifiedRecordAction** mechanism is independent from **onConflict**.

An identified record is intentionally selected during the transformation by resolving its primary key before persistence.

A conflict, on the other hand, occurs when the ETL attempts to insert a new record and a uniqueness constraint (such as a UUID or another unique field) is violated.

Therefore:

- **identifiedRecordAction** handles records that are explicitly identified before persistence.
- **onConflict** handles unexpected uniqueness conflicts detected during persistence.

Both mechanisms are independent and may coexist within the same destination configuration.


## Default configuration files templates
In this section are listed some templates for configuration files for specific etl processes. For demo please check [this session](https://github.com/csaude/openmrs-module-epts-etl/blob/master/docs/demo/README.md#etl-quick-examples).

### The generic etl configuration template
This could be used for simple or complex etl processes. Using this template each src record will be transformed and saved to the destination database. The template for this process can be found [here](docs/process_templates/generic_etl.json)


### The database merge configuration template
The database merge is a process of joining together one or more databases. The template for this process can be found [here](docs/process_templates/db_merge.json)

### The database extract configuration template
The database extraction is a process of extracting a set of data from the src database to a dst database. The template for this process can be found [here](docs/process_templates/db_extract.json)

### The records update configuration template
The record update can be useful if you want to perform the update of records using data from a src database. The template for this process can be found [here](docs/process_templates/db_update.json)

### The records deletion configuration template
This process performs physical remotion of records on the target database. The template for this process can be found [here](docs/process_templates/db_delete.json) 


## Examples 
For demo examples please check [this session](docs/demo/README.md#etl-quick-examples).

# Running the application
To run this application you should (1) get the jar file either from the releases or (2) cloning and compiling the [eptssync project](https://github.com/FriendsInGlobalHealth/openmrs-module-eptssync.git).

If you go for the second option follow the steps bellow from your machine
```
git clone https://github.com/csaude/openmrs-module-epts-etl.git
cd openmrs-module-epts-etl
mvn clean install -DskipTests
```

Once you have the jar and have set up the configuration file (or configurations file) you can run the application hitting the below command.
```
java -Dlog.level=LOG_LEVEL -jar epts-etl-api-1.0.jar "path/to/configuration/file"
```
The LOG_LEVEL can be one of the following: DEBUG, INFO, WARN, ERR
