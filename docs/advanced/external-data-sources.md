# External data sources

An external data source is data that the source database of the ETL cannot see, for example rows
of the destination database or of another server. It is declared once, on the root of the
configuration (`externalDataSources`), and is copied (materialized) to a local table when the
process starts, after the startup scripts and before the items are initialized. The items then
reference the local table in plain SQL (`extraConditionForExtract`, queries, scripts, extra data
sources...), like any other local table, and the same copy can serve any number of items.

```jsonc
"externalDataSources": [
  {
    "name": "dst_drug",
    "resource": {
      "connector": "migr-dst"
    },
    "query": "select drug_id, concept_id, name, retired from drug",
    "materialization": {
      "table": "sesp_sisrme_drug",
      "primaryKey": [
        "drug_id"
      ],
      "indexes": [
        "concept_id"
      ]
    }
  },
  {
    "name": "dst_person",
    "resource": {
      "connector": "migr-dst"
    },
    "query": "select p.person_id, p.uuid, (select count(*) from patient pt where pt.patient_id = p.person_id) as is_patient from person p",
    "materialization": {
      "table": "${etlMgtDb}.ext_dst_person",
      "primaryKey": [
        "person_id"
      ],
      "indexes": [
        "uuid"
      ],
      "refreshStrategy": "MAX_AGE",
      "maxAgeSeconds": 3600
    }
  }
]
```

An item can then exclude the persons already on the destination without looking at the
destination on each record:

```jsonc
"extraConditionForExtract": "not exists (select 1 from ${etlMgtDb}.ext_dst_person e where e.uuid = src_p.uuid)"
```

Because the condition is part of the main extraction query, the records it excludes are also
excluded from `total_records`, without `extraDataSourcesCountMode`.

Properties:

- `name` (required, unique) and `disabled` (optional, skips the data source);
- `resource.connector` (required): the connector where the data is read. Only JDBC connectors are
  supported for now;
- `query` or `table` (exactly one): the query to execute, or the table to copy entirely;
- `materialization.connector`: the JDBC connector where the local table is created. When omitted,
  the source connection of the ETL is used;
- `materialization.table` (required): the local table, optionally qualified with the schema
  (`${etlMgtDb}.ext_dst_person`). Each local table can belong to only one external data source;
- `materialization.structure`: `FROM_RESULTSET` (default for `query`) creates the columns from the
  result metadata, with the `primaryKey` and `indexes` of the materialization; `COPY_SOURCE_TABLE`
  (default for `table`) copies the definition of the source table, including primary key and
  indexes but without foreign keys;
- `materialization.primaryKey`: list of columns (only for `FROM_RESULTSET`);
- `materialization.indexes`: list of indexes, each one a comma separated list of columns
  (`["concept_id", "name, retired"]`);
- `materialization.batchSize`: rows per insert batch (default 1000);
- `materialization.refreshStrategy`:
  - `ON_PROCESS_START` (default): reloaded each time the process starts;
  - `MAX_AGE`: reloaded when the last refresh is older than `maxAgeSeconds` (required);
  - `IF_MISSING`: loaded only when the local table does not exist;
- `materialization.refreshMode`: `FULL` (only mode for now);
- `materialization.dropOnFinish`: drops the local table when the process ends.

Whatever the strategy, the local table is (re)loaded when it does not exist or when the
definition of the data source (connector, query/table, structure, primary key, indexes,
`localKeys` query or `localFilter`) changed
since the last refresh. A table is loaded at most once per run, even when several configurations of
a chain (`childConfigFilePath`) declare the same data source, so the first configuration of the
chain is usually the best place for it; the following ones can declare it too (with `IF_MISSING` or
`MAX_AGE`) to keep working when executed alone.

The refresh is atomic: the data is loaded on `<table>_ext_tmp`, which then replaces the local table
by changing its name, so the items never see a half loaded table. If the refresh fails the process
fails and the previous copy is kept. Each refresh is recorded on the table `etl_external_ds_state`
(on the schema of the materialization connector) with the definition hash, the number of rows,
the process id and the refresh dates.

The source result is streamed, so large data sources are not kept in memory.

The external data and the local table can be on different
[database engines](../guide/connectors.md#database-engines). When one of them is not MySQL, the
columns are created with the equivalent types of the local engine: the length, the precision and the
primary key are kept, `ENUM` and similar types become texts and the default values are not copied.

## Crossing the external data with local data

The external query runs on the external server, which cannot see the local data. Two options
restrict what is copied to what matters locally; they can be combined.

**`localKeys`**: a local query returns the keys; they are read in batches and each batch is sent
to the external query, where each `@column` (a column of the local query) is replaced by the list
of the values of the batch. Only the matching external rows travel through the network, and the
external query runs once per batch, not once per record.

```jsonc
{
  "name": "dst_person",
  "resource": {
    "connector": "migr-dst"
  },
  "localKeys": {
    "query": "select distinct uuid from person",
    "batchSize": 1000
  },
  "query": "select person_id, uuid from person where uuid in (@uuid)",
  "materialization": {
    "table": "${etlMgtDb}.ext_dst_person",
    "primaryKey": [
      "person_id"
    ],
    "indexes": [
      "uuid"
    ]
  }
}
```

- `localKeys.query` (required): runs on `localKeys.connector`, or on the materialization
  connector when omitted;
- `localKeys.batchSize`: keys per external query (default 1000);
- the external query must be a `query` and use at least one `@column`, normally as `in (@column)`.
  The same parameter may appear more than once. Null keys are ignored; when there are no keys the
  external query is executed once matching nothing, so the (empty) table is still created;
- with a `primaryKey`, an external row brought by more than one batch is copied only once.
  For now the keys are expanded per column, so they are meant for single column keys.

**`localFilter`**: a SQL condition evaluated on the local database, after the copy, over the
copied rows (alias `ext`). The rows for which it is not true are removed before the local table is
replaced. It accepts any local SQL condition, but the whole external data is transferred first, so
it suits small data sources or conditions that `localKeys` cannot express. The tables used on the
condition must be visible from the materialization connector.

```jsonc
"localFilter": "exists (select 1 from sesp_sisrme_metadata_mapping map where map.sisrme_value = ext.drug_id)"
```

Both options are part of the definition of the data source: changing them reloads the local
table.
