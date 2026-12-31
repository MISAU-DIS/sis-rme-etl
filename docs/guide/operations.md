# Operations

An operation is a task applied to the ETL items of the configuration. The operations are declared
in `EtlConfiguration.operations` and run in the declared order; an operation may declare a
`child` operation that runs after it completes.

```json
{
  "operations": [
    {
      "operationType": "ETL",
      "processingBatch": 1000,
      "parallelProcessingStrategy": "RESULT_PARTITIONING",
      "etlItemConfigCodeWhiteList": [
        "patient",
        "encounter"
      ]
    }
  ]
}
```

The supported `operationType` values are: `ETL`, `DB_EXTRACT`, `DB_MERGE_FROM_SOURCE_DB`,
`DB_MERGE_FROM_JSON`, `DB_PREPARATION`, `DATABASE_MODEL_GENERATION`, `RESOLVE_CONFLICTS`,
`INCONSISTENCY_SOLVER`, `DETECT_MISSING_RECORDS`, `MISSING_RECORDS_DETECTOR`,
`CHANGED_RECORDS_DETECTOR`, `NEW_RECORDS_DETECTOR`, `OUTDATED_RECORDS_DETECTOR`,
`PHANTOM_RECORDS_DETECTOR`, `DETECT_GAPES`, `EXPORT`, `QUICK_EXPORT`, `LOAD`, `QUICK_LOAD`,
`TRANSPORT`, `PREPARATION`, `CONSOLIDATION` and `GENERIC_OPERATION`. `ETL` is the general
extraction, transformation and loading operation used by most configurations. Some operations are
[only available on MySQL](connectors.md#features-available-only-on-mysql).

## Item selection

Operations may select root items through `etlItemConfigCodeWhiteList` and
`etlItemConfigCodeBlackList`. Manually assigned `configCode` values must be
unique. Child operations inherit omitted lists from their parent operation,
and references are validated before execution.

## Properties

- *operationType*: Defines the type of operation to be executed for each ETL item in the configuration.
- *etlItemConfigCodeWhiteList*: Optional list of root ETL-item `configCode` values included in the operation. When omitted or empty, all root items are initially included.
- *etlItemConfigCodeBlackList*: Optional list of root ETL-item `configCode` values excluded from the operation. The blacklist is applied after the whitelist.

  Both lists accept only root items declared directly under `etlItemConfiguration`; child items follow their selected root item. Every referenced code is validated before the process starts. Unknown codes, duplicates, or a selection that produces no items make the configuration invalid. When a code occurs in both lists, the blacklist takes precedence. A child operation inherits each list omitted from its parent operation.

  ```json
  {
    "operationType": "ETL",
    "etlItemConfigCodeWhiteList": [
      "patient",
      "encounter",
      "observation"
    ],
    "etlItemConfigCodeBlackList": [
      "observation"
    ]
  }
  ```
- *processingBatch*: Specifies the number of records to be processed per batch. If not provided, a default value of 1000 is used.
- *parallelProcessingStrategy*: Defines how the search, transformation and persistence stages are
  distributed across the processing workers:
  - *RANGE_PARTITIONING* – The batch is divided into identifier ranges; each worker searches,
    transforms and persists its own range.
  - *RESULT_PARTITIONING* – The batch is searched once and the records are placed in a shared
    queue; workers consume them and transform and persist each record.
  - *PARALLEL_TRANSFORM_SERIAL_PERSIST* – The batch is searched once; several workers transform
    the records while a single worker persists them.
  - *SINGLE_THREAD* – The complete pipeline runs on a single worker.
- *maxSupportedProcessors*: Upper limit of processing workers.
- *fisicalCpuMultiplier*: When using a multi-threaded strategy, this value multiplies the number of available CPU cores to increase parallelism. Higher values may improve throughput but can also lead to resource contention and reduced performance.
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

- *disabled*: If set to true, the operation will not be executed.
- *child*: Defines a nested operation that will be executed after the main operation completes.
- *finishOnNoRemainRecordsToProcess*: Controls early termination of the operation. If true, the process finishes as soon as the expected number of records is processed, even if the maximum record range has not been reached.
- *streamIdleTimeoutSeconds*: For items whose source is a [message stream](connectors.md#message-streams), the number of seconds without new messages after which the stream ends, when *finishOnNoRemainRecordsToProcess* is true. Default 60. When *finishOnNoRemainRecordsToProcess* is false, the stream keeps waiting for messages until the process is stopped.
- *totalCountStrategy*: Defines how the total number of records to process is calculated:
  - *COUNT_ONCE* – Calculates total count only during the first execution (default)
  - *USE_MAX_RECORD_ID_AS_COUNT* – Uses the maximum record ID as an approximation of total count
  - *USE_PROVIDED_COUNT* – Uses a pre-defined total count
- *totalAvaliableRecordsToProcess*: Specifies the total number of records to process when using *USE_PROVIDED_COUNT* strategy.
- *resumeFinishedOnNewRecords*: Reopens finished ETL items when their source has new records. See [Resuming finished operations](../advanced/operation-tuning.md#resuming-finished-operations-on-new-records).
- *quickStatusCheck*: Reads the finished status of the ETL items from the process status files. See [Quick status check](../advanced/operation-tuning.md#quick-status-check).
- *extraDataSourcesCountMode*: Whether the extra data sources are considered when the total of records is calculated. See [Counting records with the extra data sources](../advanced/operation-tuning.md#counting-records-with-the-extra-data-sources).

## Advanced

The following features are described in [Operation tuning](../advanced/operation-tuning.md):

- resuming finished operations when new records arrive (`resumeFinishedOnNewRecords`);
- counting records with the extra data sources (`extraDataSourcesCountMode`);
- quick status check (`quickStatusCheck`);
- intro mode, for configuration sweep tests (`introMode`, `introModePercentage`);
- the OpenMRS search index processor.
