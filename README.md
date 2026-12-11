# SIS-RME ETL

SIS-RME ETL is a configurable extraction, transformation and loading engine.
The current architecture separates the logical source model from the connector
that transports its records. An ETL item selects the endpoint through
`source.connector`; its primary data source describes the logical records,
while `source.name` identifies the physical table, file, route, queue or
topic.

The previous database-oriented configuration remains supported and is
documented separately in [README-legacy.md](README-legacy.md).

## Configuration overview

An `EtlConfiguration` normally contains:

- a reusable `connectors` catalog;
- optional default source and destination connectors;
- one or more root `etlItemConfiguration` entries;
- one or more `operations`;
- optional data-model, template, validation and finalization settings.

```text
EtlConfiguration
  ├─ connectors[]
  ├─ operations[]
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

## Connectors

Connectors are declared once in `EtlConfiguration.connectors`. A connector is
not intrinsically a source or destination; the source or destination that
references it determines the required read or write capability.

```json
{
  "connectors": [
    {
      "id": "openmrs-source",
      "type": "JDBC",
      "uri": "jdbc:mysql://source-host/openmrs",
      "userName": "etl_reader",
      "password": "${source_password}",
      "properties": {
        "driverClassName": "com.mysql.cj.jdbc.Driver",
        "schema": "openmrs"
      }
    },
    {
      "id": "input-files",
      "type": "FILE",
      "uri": "/var/lib/sis-rme-etl/input"
    },
    {
      "id": "jsonl-output",
      "type": "FILE",
      "uri": "/var/lib/sis-rme-etl/output"
    }
  ],
  "defaultSourceConnector": "openmrs-source",
  "defaultDestinationConnector": "jsonl-output"
}
```

| Property | Meaning |
|---|---|
| `id` | Unique connector identifier. |
| `type` | `JDBC`, `FILE`, `REST`, `MESSAGE_QUEUE` or `CUSTOM`. |
| `uri` | Native endpoint address, such as a JDBC URL or filesystem root. |
| `userName` | Optional endpoint user name. |
| `password` | Optional endpoint password. |
| `properties` | Connector-specific properties. |

`REST`, `MESSAGE_QUEUE` and `CUSTOM` are extension points and require a
concrete reader or writer implementation before use.

### ETL state connection

The runtime currently persists its own processing state through a JDBC source
connection. This connection is independent from the connector that reads the
business records:

1. an explicit `srcConnInfo` supplies the state connection;
2. otherwise, a JDBC `defaultSourceConnector` supplies it;
3. if neither is available, or the default connector is not JDBC,
   `srcConnInfo` is required.

An item can therefore read JSON or CSV while ETL state remains in a database.

### Binary log writing (MySQL)

A JDBC connector can decide whether the changes it makes are written to the
MySQL binary log, without disabling the binary log on the server. Set the
connector property `binaryLogWriting`:

| Value | Effect on each session obtained from the pool |
|---|---|
| omitted, empty or `DEFAULT` | Nothing is changed; the server default applies. |
| `false` | `SET SESSION sql_log_bin = 0`: changes are not written to the binary log. |
| `true` | `SET SESSION sql_log_bin = 1`: changes are written to the binary log. |

```json
{
  "id": "migr-dst",
  "type": "JDBC",
  "uri": "jdbc:mysql://localhost:3306/sisrme",
  "properties": {
    "binaryLogWriting": "${binaryLogWriting}"
  }
}
```

The same field (`binaryLogWriting`) is accepted on legacy `srcConnInfo`,
`dstConnInfo` and `mainConnInfo` objects. At runtime the policy can be changed
through `DBConnectionService#disableBinaryLogWriting()`,
`enableBinaryLogWriting()` and `useServerDefaultBinaryLogWriting()`.

Notes:

- the database user needs `SESSION_VARIABLES_ADMIN` (or
  `SYSTEM_VARIABLES_ADMIN`/`SUPER`); otherwise obtaining a connection fails
  with a clear error;
- the value is applied when a connection is taken from the pool and only when
  that pooled session does not have it yet; connections already open keep their
  value until they are returned;
- one pool is shared by every configuration that uses the same connection URI,
  so the first configuration defines the policy and conflicting values are
  logged as warnings;
- changes that skip the binary log do not reach replicas or binlog-based
  tools (CDC, Debezium, point-in-time recovery). Use `false` only for data that
  must stay local to that server;
- only MySQL connections support this property.

## The `source` configuration

`source` is the connector-neutral aggregate for all inputs of one ETL item. It
selects the connector and owns one inferred primary source, optional
additional sources and source processing policies.

### Connector and resource identity

Configure `name`, `alias`, `connector` and `connectorProperties` directly on `source` or each entry in `destinations`. Sources also accept `layout` and `recordPath` at that level. These input fields populate the existing internal resource object; extraction, adapters and connector resolution continue to use that object. The nested `resource` input remains supported for compatibility. Do not mix nested and flattened resource fields in the same declaration (the existing source connector selector remains supported). Serialization and template override paths retain the internal `resource` representation.


```jsonc
"source": {
  "name": "patient",
  "connector": "openmrs-source",
  "tableDataSource": {
    "tableName": "patient"
  }
}
```

`source.connector` identifies the endpoint and `source.name` identifies
what is read inside that endpoint. If the connector is omitted,
`defaultSourceConnector` is used; for a JDBC table, the legacy state connector
may also provide the endpoint. For JDBC sources, the root resource identity is optional because
the table name already provides a safe physical fallback. For non-JDBC sources,
the root resource identity is required so that physical access remains separate from the logical data
model.

The primary data source `name` is the logical ETL data-source identity. The
physical file, route, queue, topic or table belongs to `name`.
`alias` is an optional logical identity for disambiguating resources
that share the same physical name. When omitted, it defaults to
`name`. For JDBC resources, an explicitly configured alias becomes
the corresponding `tableAlias`.

Every primary variant also accepts `alias`. This is the logical name used by
field mappings, preferred-data-source selection and expression lookup. When it
is omitted, it defaults to the primary `name` (or the JDBC table identity).
When both primary `alias` and `source.alias` are present, the resource
alias is canonical and is propagated to the primary source during item
initialization.

| `source` property | Meaning |
|---|---|
| `name` | Physical resource name. |
| `alias` | Optional logical alias. |
| `connector` | Endpoint ID; falls back to `defaultSourceConnector`. |
| `connectorProperties` | Generic resource properties passed to the connector. |
| `layout`, `recordPath` | Source record layout and JSON Pointer to records. |
| `tableDataSource` | JDBC primary record model; mutually exclusive with JSON and CSV. |
| `jsonDataSource` | JSON primary record model and fields. |
| `csvDataSource` | CSV primary record model, fields and parsing options. |
| `extraTableDataSource` | Additional JDBC tables. |
| `extraQueryDataSource` | Additional SQL queries. |
| `extraObjectDataSource` | Connector-neutral calculated/transformed objects. |
| `extraJsonDataSource` | Additional JSON-derived objects. |
| `extraJsonRecordDataSource` | Nested records extracted from the primary JSON record. |
| `processingPolicy` | Source policies such as result limiting and processing-state tracking. |
| `missingRequiredObjectBehavior` | Behaviour when a required source object is absent. `processingPolicy.missingRequiredObjectBehavior` takes precedence. If both are omitted, JDBC uses its primary-source setting when available. |

All primary variants expose `name`, `alias`, `fields` where applicable and the
common ETL record-model capabilities. JDBC retains its relational properties
such as `tableName`, joins and extraction conditions. JSON owns its logical
fields. CSV additionally owns `delimiter`, `hasHeader`, `charset`, `quote` and
`escape`.

### JDBC table source

```json
{
  "configCode": "migrate-patients",
  "source": {
    "connector": "openmrs-source",
    "tableDataSource": {
      "tableName": "patient",
      "alias": "source_patient"
    }
  },
  "destinations": [
    {
      "name": "patient",
      "alias": "destination_patient",
      "connector": "destination-db",
      "tableDataDestination": {}
    }
  ]
}
```

`tableDataSource` contains table-specific extraction and relational metadata.
Its `tableName` is also the physical resource name supplied to the connector.
The modern `alias` property maps internally to the JDBC `tableAlias`.

### JSON source

```json
{
  "configCode": "import-patient-events",
  "source": {
    "name": "events/patients.jsonl",
    "connector": "input-files",
    "jsonDataSource": {
      "name": "patientEvent",
      "alias": "patient_event",
      "fields": [
        {
          "name": "uuid",
          "dataType": "java.lang.String",
          "allowNull": false
        },
        {
          "name": "birthdate",
          "dataType": "java.util.Date"
        }
      ]
    },
    "layout": "JSON_LINES",
    "recordPath": "/"
  },
  "destinations": [
    {
      "name": "patient",
      "connector": "destination-db",
      "tableDataDestination": {}
    }
  ]
}
```

`recordPath` uses JSON Pointer syntax to locate the records in the
physical content. `/` selects the root. `JSON_LINES`, `ARRAY` and `OBJECT`
describe the physical layout. The `jsonDataSource` describes only one logical
record; its `fields` list feeds the normal ETL `Field` model used by mappings
and transformations.

Related objects embedded in a JSON record are declared as
`extraJsonRecordDataSource` directly under `source`, alongside the other
`extra*DataSource` families. They become ordinary auxiliary ETL source objects,
keeping the existing data-source and transformation model intact. For example,
given a document whose records are stored in `person_data` and contain an
`address` object:

```json
{
  "configCode": "import-person-data",
  "source": {
    "name": "person-data.json",
    "connector": "input-files",
    "jsonDataSource": {
      "name": "person",
      "fields": [
        {
          "name": "id",
          "dataType": "java.lang.Integer",
          "allowNull": false
        },
        {
          "name": "full_name",
          "dataType": "java.lang.String"
        },
        {
          "name": "uuid",
          "dataType": "java.lang.String"
        }
      ]
    },
    "extraJsonRecordDataSource": [
      {
        "name": "address",
        "path": "/address",
        "cardinality": "ONE",
        "required": false,
        "fields": [
          {
            "name": "id",
            "dataType": "java.lang.Integer"
          },
          {
            "name": "person_id",
            "dataType": "java.lang.Integer"
          },
          {
            "name": "full_address",
            "dataType": "java.lang.String"
          },
          {
            "name": "uuid",
            "dataType": "java.lang.String"
          }
        ]
      }
    ],
    "layout": "ARRAY",
    "recordPath": "/person_data"
  },
  "destinations": [
    {
      "name": "person",
      "connector": "destination-db",
      "tableDataDestination": {}
    }
  ]
}
```

Each extra source has its own flat field model and is attached to the primary
record through `auxLoadObject`. `ONE` requires an object at the relative path;
`MANY` requires an array and produces one auxiliary object per element.
Unknown properties and missing required fields are validated independently for
the primary and every extra data source.

### CSV source

```json
{
  "configCode": "import-patients-csv",
  "source": {
    "name": "patients.csv",
    "connector": "input-files",
    "csvDataSource": {
      "name": "patient",
      "alias": "csv_patient",
      "delimiter": ";",
      "hasHeader": true,
      "charset": "UTF-8",
      "quote": "\"",
      "escape": "\\",
      "fields": [
        {
          "name": "uuid",
          "dataType": "java.lang.String",
          "allowNull": false
        },
        {
          "name": "gender",
          "dataType": "java.lang.String"
        }
      ]
    }
  },
  "destinations": [
    {
      "name": "patient",
      "connector": "destination-db",
      "tableDataDestination": {}
    }
  ]
}
```

The resource owns the physical file name. The CSV variant owns delimiter, header, charset,
quoting and field metadata. Its connector must provide a compatible reader.

### Additional data sources

Additional sources are direct children of `source` and enrich the current
transformation context without replacing the primary record. Each additional
source may declare its own `resource`, including a `connector` from the root
`connectors` catalog:

```jsonc
"source": {
  "connector": "openmrs-source",
  "tableDataSource": {
    "tableName": "patient"
  },
  "extraTableDataSource": [
    {
      "tableName": "person",
      "resource": {
        "connector": "demographics-db",
        "name": "person"
      }
    }
  ],
  "extraQueryDataSource": [
    {
      "name": "latestVisit",
      "query": "select encounter_id, patient_id from encounter",
      "resource": {
        "connector": "clinical-reporting-db",
        "name": "latest-visit-query"
      }
    }
  ],
  "extraObjectDataSource": [
    {
      "name": "calculatedValues",
      "resource": {
        "connector": "rules-source",
        "name": "calculated-values"
      }
    }
  ],
  "extraJsonDataSource": [
    {
      "name": "demographics",
      "payload": "${demographics_payload}",
      "resource": {
        "connector": "event-source",
        "name": "demographics-payload"
      }
    }
  ]
}
```

The resource is resolved independently for each additional source:

- `resource.connector` selects an endpoint from `EtlConfiguration.connectors`;
- when `resource.connector` is omitted, the primary source connector is used;
- when `resource.name` is omitted, the additional source `name` is used;
- connector-neutral additional sources without `resource` inherit the complete
  primary resource;
- table and query additional sources without `resource` use their table/name on
  the primary connector.

For example, the following table remains on the primary connector but reads a
different physical resource:

```jsonc
"extraTableDataSource": [
  {
    "tableName": "person_address",
    "resource": {
      "name": "person_address"
    }
  }
]
```

`extraJsonRecordDataSource` normally omits `resource`: it describes a nested
record that is parsed together with, and therefore inherits the resource of,
the primary JSON record:

```jsonc
"extraJsonRecordDataSource": [
  {
    "name": "address",
    "path": "/address",
    "fields": [
      {
        "name": "id",
        "dataType": "java.lang.Integer"
      },
      {
        "name": "person_id",
        "dataType": "java.lang.Integer"
      }
    ]
  }
]
```

`extraObjectDataSource`, `extraJsonDataSource` and
`extraJsonRecordDataSource` are connector-neutral and can enrich JDBC, JSON or
CSV records. `extraTableDataSource` and `extraQueryDataSource` execute SQL, so
their resolved connector must be JDBC. It may be the primary connector or a
different JDBC connector declared specifically by the additional source.

## Destination configuration

The connector-neutral destination model is represented by
`EtlDestinationConfiguration`. It owns the transformation rules and logical
record model independently of JDBC:

- `resource` is the single configurable identity of the physical destination;
- `fields` and `primaryKey` describe the destination record;
- `mapping`, `patchFields`, mapping policies, conditions and transformers remain at the
  destination root;
- `tableDataDestination`, `jsonDataDestination` and `csvDataDestination` add
  only technology-specific capabilities.

The destination root currently exposes the following groups:

| Group | Properties |
|---|---|
| Physical identity | `name`, `alias`, `connector`, `connectorProperties`, `fields`, `primaryKey` |
| Mapping | `mapping`, `joinFields`, `excludedFields`, `ignorableFields`, `patchFields`, `preferredDataSource` |
| Mapping policies | `mappingResolutionStrategy`, `unmappedFieldBehavior`, `incompleteMappingBehavior`, `allowDuplicateDestinationMappings` |
| Source resolution | `includeAllFieldsFromDataSource`, `onMultipleDataSourceForSameMapping`, `onMultipleDataSourceWithSameName`, `onMissingRequiredSrcObject` |
| Transformation | `transformer`, `applyCondition`, `useAsDataSource`, `ignoreNoDstIssue` |
| Loading | `identifiedRecordAction`, `inconsistencyBehavior`, `primaryKeyInitialIncrementValue`, `disabled` |
| Physical adapter | `tableDataDestination`, `jsonDataDestination`, `csvDataDestination` |

These logical transformation and conflict-resolution properties belong to
`EtlDestinationConfiguration`, not to `tableDataDestination`. The JDBC adapter
only contributes relational metadata and persistence capabilities.

`name`, `alias`, `connector` and `connectorProperties` are configured at the destination root.
The setters populate the internal resource object. `connectorProperties` carries generic resource properties shared by
all destination technologies. `alias` provides the logical identity
used by mappings and data-source lookup while `name` continues to
identify the physical table, file, route, queue or topic. For JDBC destinations
the alias is propagated to `tableAlias`.

### JDBC destination

A JDBC adapter can be inferred entirely from the resolved connector:

```json
{
  "name": "patient",
  "alias": "destination_patient",
  "connector": "destination-db",
  "connectorProperties": {
    "schema": "openmrs"
  },
  "primaryKey": {
    "fields": [
      {
        "name": "patient_id"
      }
    ]
  },
  "patchFields": [
    "uuid",
    "date_changed"
  ],
  "mapping": [
    {
      "srcField": "uuid",
      "dstField": "uuid"
    }
  ]
}
```

When `primaryKey` or `fields` are explicitly configured at the destination
root, they take precedence. Otherwise the JDBC adapter may discover fields,
PKs, unique keys, parents and children during physical metadata loading. A
discovered PK is promoted to the root destination model.

`tableDataDestination` remains available when the JDBC adapter must be selected
explicitly, but it does not own another resource:

```json
{
  "name": "patient",
  "connector": "destination-db",
  "tableDataDestination": {}
}
```

### File destinations

JSON and CSV formats can be inferred from `connectorProperties.format` or the
resource filename extension. They may also be declared explicitly when
format-specific options are required:

```json
{
  "name": "daily/patients.csv",
  "connector": "file-output",
  "connectorProperties": {
    "format": "csv"
  },
  "fields": [
    {
      "name": "uuid",
      "dataType": "java.lang.String"
    },
    {
      "name": "birthdate",
      "dataType": "java.util.Date"
    }
  ],
  "csvDataDestination": {
    "delimiter": ";",
    "hasHeader": true,
    "charset": "UTF-8"
  }
}
```

Adapter resolution uses this precedence:

1. explicitly configured adapter;
2. `connectorProperties.format`;
3. `.json`, `.jsonl` or `.csv` resource extension;
4. resolved connector type, notably JDBC.

At most one adapter may be active. An explicit adapter must be compatible with
the resolved connector. A destination without `resource` may still perform its
logical `fullLoad`—loading data sources, mappings and transformers—but it has
no physical writer.

`EtlItemConfiguration.destinations` is the executable destination contract.
The former `dstConf` property is no longer part of the current configuration
model; its historical format and detailed relational options remain documented
in [README-legacy.md](README-legacy.md). The destination architecture is
detailed in [Destination architecture — T1](docs/destination-architecture-t1-contracts.md).

## Validation rules

Validation occurs before processing. In particular:

- `source` must define exactly one primary variant;
- JSON and CSV sources require a non-empty, valid `fields` list;
- JSON and CSV primary sources require `name`;
- non-JDBC primary sources require `source`;
- connector IDs and primary resource names must resolve unambiguously;
- table/query additional sources require their resolved connector to be JDBC;
- connector-neutral additional sources accept any primary source;
- the new destination model accepts at most one explicit adapter;
- `EtlDestinationConfiguration.resource` owns destination `name`, `connector`
  and generic properties;
- adapter-free, JSON and CSV destination models require root `fields`;
- an explicitly selected destination adapter must be compatible with its
  resolved connector;
- unknown JSON configuration properties are rejected.

### Validators

A validator is an expression evaluated when the configuration starts (and before the scripts of a
startup script list). It is written in one of two forms:

```json
{
  "validators": [
    {
      "name": "dst_location_is_smi_department",
      "connector": "migr-dst",
      "message": "The location ${smiDestinationLocationId} is not a valid smi department",
      "expression": "1872 = SQL(select service_concept_id from clinical_service where location_id = ${smiDestinationLocationId} and service_concept_id = 1872)"
    },
    {
      "name": "dst_location_is_smi_department_detailed",
      "connector": "migr-dst",
      "comparison": {
        "leftOperand": "SQL(select service_concept_id from clinical_service where location_id = ${smiDestinationLocationId} and service_concept_id = 1872)",
        "operator": "=",
        "rightOperand": 1872
      }
    },
    {
      "expression": "SQL[migr-dst](select count(*) from person) >= SQL[migr-src](select count(*) from person)",
      "behavior": "LOG"
    },
    {
      "expression": "SQL(validators/metadata_mapping_count.sql) > 0",
      "connector": "migr-src"
    }
  ]
}
```

- `expression`: `leftOperand operator rightOperand`, `operand IS [NOT] NULL`,
  `operand [NOT] IN (a, b, ...)` or `[NOT] EXISTS SQL(...)` (true if the query returns at least one
  row). Keywords are case insensitive;
- `comparison`: the same parts given separately (`leftOperand`, `operator`, `rightOperand`). The
  operands are written like in `expression` and can also be a JSON number, boolean or (for `IN` /
  `NOT IN`) a JSON list. `rightOperand` is not used with `IS [NOT] NULL` and `[NOT] EXISTS` (with
  `EXISTS` the query is the `leftOperand`). `expression` and `comparison` are exclusive;
- operators: `=`, `<>` (or `!=`), `>`, `>=`, `<`, `<=`, `IN`, `NOT IN`, `IS NULL`, `IS NOT NULL`,
  `EXISTS`, `NOT EXISTS`;
- an operand is a literal (a number, `'text'` or `"text"`, `NULL`, `TRUE`, `FALSE`, or a bare word
  taken as text) or a query `SQL(select ...)`. A query is worth the first column of its first row
  (no row means `NULL`). Parentheses and quotes inside the query are handled;
- `SQL(file.sql)`: like `FAST_SQL_TRANSFORMER` and `extraConditionForExtract`, the query can be a
  SQL file, relative to `<etlRootDirectory>/dump-scripts` (absolute paths are allowed). Its
  placeholders are resolved and a trailing `;` is ignored. A missing file aborts at startup;
- connections: `SQL[connector](select ...)` runs the query on that JDBC connector. Without it the
  query runs on the validator `connector` (a JDBC connector of `connectors` with read capability;
  the validator opens and closes its own connection); without both, on the ETL source connection
  (on startup scripts, the connector of the list);
- values are compared by type (numbers, booleans, otherwise text), so `1 = SQL(select count(*) ...)`
  and `'1' = ...` both work and no `dataType` is needed. As in SQL, `=`/`<>` with a `NULL` side is
  false (use `IS NULL`);
- `name` is optional (the expression is used in the messages when it is missing);
- `behavior`: `ABORT_PROCESS` (default), `LOG` (only a warning) or `IGNORE`;
- `message`: added to the failure message, which also shows the evaluated values, e.g.
  `Validator: mapping_loaded failed due:The metadata mapping is empty! (expression: SQL(select count(*) from sesp_sisrme_metadata_mapping) > 0; evaluated: 0 > 0)`;
- `disabled`: skips the validator;
- syntax errors abort when the configuration starts.

The validators run when the configuration starts; `phase` is accepted but not used yet.

## Operations and item selection

Operations may select root items through `etlItemConfigCodeWhiteList` and
`etlItemConfigCodeBlackList`. Manually assigned `configCode` values must be
unique. Child operations inherit omitted lists from their parent operation,
and references are validated before execution.

See the complete operation reference in
[README-legacy.md](README-legacy.md#the-operation-configuration).

### Resuming finished operations on new records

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

### Counting records with the extra data sources

By default the total of records of an ETL item (`total_records` on
`table_operation_progress_info`) is calculated only from the main extraction
query (main table, `auxExtractTable`, `extraConditionForExtract`). Records
later discarded by a required extra data source, or by the `applyCondition`
of the destinations, are still counted. Set `extraDataSourcesCountMode` on the
operation to change that:

```json
{
  "identifier": "etl_migration",
  "operationType": "ETL",
  "extraDataSourcesCountMode": "${extraDataSourcesCountMode}"
}
```

- `IGNORE` (default): current behavior, only the main query is counted;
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

An ETL item may override the operation value with its own
`extraDataSourcesCountMode`. The mode is also used to count the new records
added by `resumeFinishedOnNewRecords`.

In the OpenMRS module the value comes from the global property
`eptsetl.extraDataSourcesCountMode` (default `IGNORE`).

### Quick status check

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

#### Process level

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

### Intro mode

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

### OpenMRS search index processor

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

## Startup scripts

Startup scripts are never discovered from a directory: each configuration declares, on
`startupScripts`, the lists of scripts it needs, and each list is bound to one database.

```jsonc
"startupScripts": [
  {
    "name": "migr_src_metadata",
    "connector": "migr-src",
    "database": "${migrSrcDb}",
    "scripts": ["src/metadata_mapping.sql", "src/sesp_sisrme_drug.sql"]
  },
  {
    "name": "migr_dst_schema",
    "connector": "migr-dst",
    "database": "${migrDstDb}",
    "scripts": ["dst/prepare_schema.sql"],
    "validators": [
      {
        "name": "destination_location_exists",
        "expression": "EXISTS SQL(select 1 from location where location_id = ${hivDestinationLocationId})",
        "message": "The destination location does not exist"
      }
    ],
    "runPolicy": "ONCE"
  }
]
```

- `name` (required, unique on the configuration);
- `connector` (required): a JDBC connector of `connectors` (or `legacy-src`/`legacy-dst`);
- `database` (required): the database where the scripts run. Before executing anything the ETL
  checks that the connector is connected to that database, both on its URI and with
  `SELECT DATABASE()`. On mismatch the process is aborted and nothing is executed;
- `scripts`: executed in the declared order. Relative paths are resolved on
  `<etlRootDirectory>/dump-scripts/startup`; absolute paths are allowed. A missing file aborts the
  process before any script runs. It can be a list or a string, and each element can hold several
  paths separated by `;` or `,`, so the scripts can be injected by a placeholder
  (`"scripts": "${migrSrcStartupScripts}"` with `migrSrcStartupScripts=a.sql;b.sql`; prefer `;`
  when the value comes from a CSV file). A list with no scripts (empty placeholder) is skipped
  with a warning;
- `validators`: the same validators of the rest of the ETL (see [Validators](#validators)),
  executed before the scripts, only when at least one script has to run. A validator without
  `connector` runs on the connector of the list. Behaviors: `ABORT_PROCESS` (default) aborts the
  process; `IGNORE` skips the list with a warning; `LOG` only logs; the others are rejected. `phase` is not used.
  Useful to protect against a database with the right name on the wrong environment;
- `runPolicy`: `ONCE` (default, executed once per database), `ON_CHANGE` (executed again when the
  SHA-256 of the script changes) or `ALWAYS` (each start; only for idempotent scripts);
- `disabled`: skips the list.

Every configuration of a chain (`childConfigFilePath`) runs its own lists, so a script can be
declared where it is needed. Dynamic configurations do not run startup scripts.
`ignoreAllStartupScripts` still skips all of them. The lists can also come from fragments
(`include` with `target: "startupScripts"`, one list per file).

At start the ETL logs the plan of each list (what runs and why) and lists the files of the startup
directory that the configuration does not declare (they are never executed). A script with a `USE`
statement produces a warning: the database check covers the connection, not the statements of the
script, so a `USE` or a table qualified with another schema can still change another database.

Each execution is recorded on the database where the script ran, on the table
`etl_startup_script_execution` (created on the schema of the connection), keyed by the declared
path of the script, with the list, the SHA-256, the status (`SUCCESS`/`FAILED`), the error, the
process id and the date. A failed script is executed again on the next start. The records of the
previous versions (table `etl_executed_startup_script`) are only read: a script found there is recorded as executed
(`registered_from_legacy_record = 1`) without running again (the legacy records are matched by
the file name only). To force a script to run again on a
database, delete its row from `etl_startup_script_execution` (and from the legacy table, if
present).

## External data sources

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
    "resource": { "connector": "migr-dst" },
    "query": "select drug_id, concept_id, name, retired from drug",
    "materialization": {
      "table": "sesp_sisrme_drug",
      "primaryKey": ["drug_id"],
      "indexes": ["concept_id"]
    }
  },
  {
    "name": "dst_person",
    "resource": { "connector": "migr-dst" },
    "query": "select p.person_id, p.uuid, (select count(*) from patient pt where pt.patient_id = p.person_id) as is_patient from person p",
    "materialization": {
      "table": "${etlMgtDb}.ext_dst_person",
      "primaryKey": ["person_id"],
      "indexes": ["uuid"],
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

The refresh is atomic: the data is loaded on `<table>_ext_tmp` and then replaces the local table
with `RENAME TABLE`, so the items never see a half loaded table. If the refresh fails the process
fails and the previous copy is kept. Each refresh is recorded on the table `etl_external_ds_state`
(on the schema of the materialization connector) with the definition hash, the number of rows,
the process id and the refresh dates.

When the source result is MySQL, it is streamed, so large data sources are not kept in memory.

### Crossing the external data with local data

The external query runs on the external server, which cannot see the local data. Two options
restrict what is copied to what matters locally; they can be combined.

**`localKeys`**: a local query returns the keys; they are read in batches and each batch is sent
to the external query, where each `@column` (a column of the local query) is replaced by the list
of the values of the batch. Only the matching external rows travel through the network, and the
external query runs once per batch, not once per record.

```jsonc
{
  "name": "dst_person",
  "resource": { "connector": "migr-dst" },
  "localKeys": {
    "query": "select distinct uuid from person",
    "batchSize": 1000
  },
  "query": "select person_id, uuid from person where uuid in (@uuid)",
  "materialization": {
    "table": "${etlMgtDb}.ext_dst_person",
    "primaryKey": ["person_id"],
    "indexes": ["uuid"]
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

## Data model

The optional `dataModel` configuration controls precompiled POJOs and static
schema metadata independently for source and destination models. It also owns
the additional classpath and POJO source and binary directories.

See the complete property reference in
[README-legacy.md](README-legacy.md#the-data-model-configuration).

## Build and execution

```bash
git clone https://github.com/csaude/openmrs-module-epts-etl.git
cd openmrs-module-epts-etl
mvn clean install -DskipTests
```

Run the standalone API JAR with an ETL configuration:

```bash
java -Dlog.level=INFO -jar sisrme-etl-api-1.0.jar "path/to/configuration/file.json"
```

Supported log levels include `DEBUG`, `INFO`, `WARN` and `ERR`. Runnable
examples are available in [docs/demo](docs/demo/README.md).
