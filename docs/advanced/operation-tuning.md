# Operation tuning

Advanced options that change how operations count, resume and finish their ETL items.

## Resuming finished operations on new records

By default, once an ETL item finishes it is skipped on every later start. Set
`resumeFinishedOnNewRecords` to `true` on the operation to make it
incremental for newly inserted records:

```json
{
  "identifier": "etl_migration",
  "operationType": "ETL",
  "resumeFinishedOnNewRecords": "${resumeFinishedOnNewRecords}"
}
```

On each start, every finished item queries the current max record id of its
source:

- if it is not greater than the saved `max_record_id`, the item stays
  finished and its saved progress (finish time, processing and pause time) is
  not touched;
- otherwise the item is reopened and only `[savedMaxRecordId + 1, newMaxRecordId]`
  is processed. The count of the new records is added to the previous total,
  the processed count is kept, and the final check only covers the new
  interval. The time the item stayed finished is not counted as pause time;
- if the source was empty when the item finished, the whole new range is
  processed.

An ETL item may override the operation value with its own
`resumeFinishedOnNewRecords` (`true` or `false`).

Limitations:

- only records with an id greater than the saved max are detected. Updates on
  already processed records, and old records that only now satisfy the item
  filters (`extraConditionForExtract`, joins), are not reprocessed. Use a
  synchronization flow for those cases;
- the property is ignored when `mustRestartInTheEnd` is `true`, since that mode
  already reprocesses the whole range;
- it requires the operation progress to be saved: combining it with
  `doNotSaveOperationProgress` fails validation;
- for FILE sources the record id is the line number, so it only works for files
  that grow at the end.

In the OpenMRS module the value comes from the global property
`eptsetl.resumeFinishedOnNewRecords` (default `false`).

## Counting records with the extra data sources

By default the total of records of an ETL item (`total_records` on
`table_operation_progress_info`) is calculated only from the main extraction
query (main table, `auxExtractTable`, `extraConditionForExtract`). Records
later discarded by a required extra data source, or by the `applyCondition`
of the destinations, are still counted. Set `extraDataSourcesCountMode` at the
root of the ETL configuration to change that for the whole process:

```json
{
  "originAppLocationCode": "${locationName}",
  "extraDataSourcesCountMode": "${extraDataSourcesCountMode}",
  "operations": []
}
```

- `IGNORE` (default): only the main query is counted;
- `SQL`: each required extra data source that can be translated to SQL is added
  to the count query as an `EXISTS` condition. Supported:
  `extraTableDataSource` with join fields (no `@` parameters on the
  `joinExtraCondition`) and `extraQueryDataSource` whose `@` parameters are
  all fields of the main source (`@uuid` becomes `<mainAlias>.uuid`). The data
  source must have no `applyCondition` and be on the same database server as
  the main source. The others are listed in a WARN and not considered. Fast,
  the extraction query itself is not changed;
- `EVALUATE`: every candidate record is evaluated as on the transformation. A
  record is counted when, for at least one enabled destination, no required
  extra data source returns empty and the destination `applyCondition` is
  satisfied. Works with any connector, including data sources on another
  server (e.g. a lookup on the destination), but runs one query per record and
  data source (up to 4 threads, each with its own connections). Prefer it with
  `totalCountStrategy` `COUNT_ONCE`. Only supported by the ETL processor; other
  operations fall back to `SQL`.

An operation may override the configuration value with its own
`extraDataSourcesCountMode`, and an ETL item may override the operation value:

```json
{
  "identifier": "etl_migration",
  "operationType": "ETL",
  "extraDataSourcesCountMode": "SQL"
}
```

The item value wins over the operation value, which wins over the configuration
value; when none is set, `IGNORE` is used. The mode is also used to count the new records
added by `resumeFinishedOnNewRecords`.

In the OpenMRS module the value comes from the global property
`eptsetl.extraDataSourcesCountMode` (default `IGNORE`).

## Quick status check

On start, every operation loads the progress of each ETL item from
`table_operation_progress_info`, one query per item. Set `quickStatusCheck` to
`true` on the operation to read the finished status from the item file under
the operation status `threads` folder instead:

```json
{
  "identifier": "etl_migration",
  "operationType": "ETL",
  "quickStatusCheck": "${quickStatusCheck}"
}
```

- When an item finishes, the database is updated first and then a
  `finishedProgress` snapshot (status, min/max record id, total, processed,
  processing and pause time, start and finish time) is written to its file
  `<process status folder>/threads/<operation id>`. This happens whenever the
  progress is saved, so files are ready before the property is turned on.
- On start, an item whose file holds a finished snapshot is loaded from the file
  and the database is not queried. Items without a file, without a finished
  snapshot or with an unreadable file are loaded from the database as before.
- Items finished before this feature have no snapshot. With
  `resumeFinishedOnNewRecords` the snapshot is written the first time they are
  checked; otherwise it is written the next time they finish.
- When `resumeFinishedOnNewRecords` reopens an item, its file is replaced by the
  new intervals, so an interrupted run is loaded from the database again.

The database stays the source of truth for running items, but finished items
are trusted from the file. If you reset an item directly in
`table_operation_progress_info`, also delete its file in `threads` (deleting the
process status folder, as `reRunable` does, removes all of them). The property
requires the operation progress to be saved: combining it with
`doNotSaveOperationProgress` fails validation.

### Process level

`quickStatusCheck` can also be set at the root of the ETL configuration (the
process). Even with the item check, a finished process still builds all its
operations and loads every item before noticing there is nothing to do. With the
process check:

```json
{
  "originAppLocationCode": "${locationName}",
  "quickStatusCheck": "${quickStatusCheck}",
  "operations": []
}
```

- When a process ends and all its items are really finished, a `finishTime` is
  written to its status file `<process status folder>/<process id>_process`.
  Processes whose operations use `mustRestartInTheEnd` or
  `resumeFinishedOnNewRecords`, disabled processes and testing items never get
  a `finishTime`, so they are always checked item by item. A process finished in
  intro mode is marked with `introMode` and only skipped while the intro mode is
  on (see [Intro mode](#intro-mode)).
- On start, a process whose status file has a `finishTime` is skipped without
  building its operations, and the chain moves on to `childConfigFilePath`. A
  `reRunable` process whose re-run conditions are satisfied is not skipped.
- Processes finished before this feature get the `finishTime` the next time they
  are found finished by the normal check.

To run a skipped process again, delete its status file (or the whole process
status folder).

## Intro mode

The intro mode is meant for sweep tests of the configurations, where each item
(fragment) does not need to be processed to the end. Set it at the root of the
ETL configuration:

```json
{
  "introMode": "${introMode}",
  "introModePercentage": "${introModePercentage}"
}
```

- Each ETL item of an `ETL` operation is finished, and marked as `FINISHED`,
  as soon as `introModePercentage` (default 10, from 1 to 100) of its records
  are processed, even if records remain. The check runs between processing
  batches, so up to one `processingBatch` more may be processed. When the total
  is unknown, the analyzed record id range is used instead.
- Other operation types (`DB_PREPARATION`, `DATABASE_MODEL_GENERATION`, ...)
  and operations with `mustRestartInTheEnd` are processed normally.
- The final data verification is skipped for an item finished by the intro
  mode, and its intervals file in `threads` keeps where it stopped, marked with
  `introModeFinished`.
- With `quickStatusCheck`, the finished snapshot of such items and the
  `finishTime` of a process finished in intro mode are marked with
  `introMode`. They are trusted (and skipped) only while the intro mode is on,
  so repeated sweep runs are fast. Once it is off, those items and processes
  are checked on `table_operation_progress_info` again.

To complete the remaining records, turn the intro mode off and:

- with `resumeFinishedOnNewRecords` on, nothing else is needed: the items
  finished by the intro mode are reopened and resumed from where they stopped
  (including new records, if any);
- otherwise, un-finish the items in `table_operation_progress_info` (change the
  status): they resume from their intervals file as any interrupted item.

In the OpenMRS module the value comes from the global property
`eptsetl.quickStatusCheck` (default `false`), used for both levels.

## OpenMRS search index processor

The operation that updates the OpenMRS search index (`afterEtlActionType`
`DELETE`, staging table `sesp_sisrme_index_update_staging`) takes its processor
from the `openmrsIndexUpdateProcessor` variable:

```json
"processorFullClassName": "${openmrsIndexUpdateProcessor}"
```

- `org.openmrs.module.epts.etl.openmrs.processor.OpenMrsInternalIndexUpdateProcessor`
  (default): uses the in-process OpenMRS API (`Context`). It only works when the
  ETL is started by the OpenMRS module.
- `org.openmrs.module.epts.etl.openmrs.processor.OpenMrsIndexUpdateProcessor`:
  calls the OpenMRS REST endpoint (`openmrsBaseUrl`, `openmrsEndpoint`) with
  `openmrsUsername`/`openmrsPassword` or `openmrsBearerToken`. Use it when the
  ETL runs outside OpenMRS (command line or IDE).

In the OpenMRS module the value comes from the global property
`eptsetl.openmrsIndexUpdateProcessor`.
