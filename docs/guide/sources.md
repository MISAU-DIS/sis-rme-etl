# ETL items and sources

## ETL items

An ETL item is a unit of work: one primary source, its additional data sources and the
destinations it produces. Each operation applies its logic to the configured ETL items
(`EtlConfiguration.etlItemConfiguration`).

```json
{
  "configCode": "patient",
  "source": {
    "connector": "openmrs-source",
    "tableDataSource": {
      "tableName": "patient",
      "extraConditionForExtract": "voided = 0"
    }
  },
  "destinations": [
    {
      "name": "patient",
      "connector": "destination-db"
    }
  ],
  "childItemConf": [],
  "template": {
    "name": "template_name",
    "parameters": {
      "param1": "paramValue1"
    }
  }
}
```

In simple scenarios where no transformation is required, the destination mappings may be omitted
and the ETL engine maps the destination fields automatically from the source data. Items can also
be built from [templates](../advanced/templates.md).

Item properties:

- *configCode*: Optional explicit identity of a root ETL item. When omitted, the source table name is used. Explicit codes are preserved when templates are applied and all effective root-item codes must be unique within the ETL configuration. Operations use these codes in `etlItemConfigCodeWhiteList` and `etlItemConfigCodeBlackList`.
- *source*: the [source](#the-source) of the item.
- *destinations*: the destinations of the item; see [Destinations](destinations.md).
- *childItemConf*: related items processed together with the main record; see
  [Child items](#child-items-childitemconf).
- *manualMapPrimaryKeyOnField*: if present, the value from this field will be mapped as a primary key for all tables that don't have a primary key but have a field with a name matching this field. This value is overridden by the same property of the source or destination, when present.
- *autoIncrementHandlingType*: define how the schema defined auto-increment will be handled. The possible values: (1) AS_SCHEMA_DEFINED meaning that the Etl process will respect the Auto-Increment as defined on table Schema definition. This is the default behavior of the Etl Configuration (2) IGNORE_SCHEMA_DEFINITION meaning that the auto-increment defined by table schema will be ignored and the application itself will handle the key values. It can be overridden by the same property of `tableDataDestination`.
- *createDstTableIfNotExists*: if true, the destination table is created automatically when it does not exist.
- *disabled*: if true, the item is ignored by the ETL process.
- *primaryKeyInitialIncrementValue*: overrides the same property defined on the configuration.
- *resumeFinishedOnNewRecords*, *extraDataSourcesCountMode*: override the operation settings for
  this item; see [Operation tuning](../advanced/operation-tuning.md).
- *etlItemSrcConf*: a dynamic source that expands the item once per record. It is configured like
  the [source](#the-source) (table, JSON or CSV) with an explicit `connector`; see
  [Dynamic configuration](../advanced/dynamic-src-conf.md#dynamic-items-etlitemsrcconf).
- *template*: the [template](../advanced/templates.md) used to build the item.

### Child items (`childItemConf`)

The childItemConf represents a list of ETL configuration items used to process records that are related to the main records defined in the etlItemConf. These typically correspond to records stored in related tables and must often be processed within the same transaction as the main record.

For example, when migrating a person, it may also be necessary to migrate related records such as person_name and person_attribute. In this case, the person entity would be defined in the main etlItemConf, while the related entities (person_name, person_attribute) would be defined inside childItemConf.

```json
{
  "childItemConf": [
    {
      "relatedParentDstConfName": "",
      "source": {
        "tableDataSource": {
          "tableName": ""
        }
      },
      "destinations": [],
      "childItemConf": []
    }
  ]
}
```

As shown above, a child item has the same structure as a root ETL item. The main difference is the
optional attribute *relatedParentDstConfName*.

This attribute specifies the destination of the parent item the child item is associated with. It
becomes mandatory when the parent item defines more than one destination, so that the ETL engine can
correctly determine the relationship between the parent and child items.

Since *childItemConf* supports nested *childItemConf*, it is possible to define multiple levels of
related entities, allowing the ETL process to handle complex hierarchical data structures.

## The source

`source` is the connector-neutral aggregate for all inputs of one ETL item. It
selects the connector and owns one inferred primary source, optional
additional sources and source processing policies.

## Connector and resource identity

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
`defaultSourceConnector` is used. For JDBC sources, the root resource identity is optional because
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
| `expansion` | Expands each source record into one transformation context per related record; see [Expansion](#expansion). |
| `processingPolicy` | Source policies such as result limiting and processing-state tracking. |
| `missingRequiredObjectBehavior` | Behaviour when a required source object is absent. `processingPolicy.missingRequiredObjectBehavior` takes precedence. If both are omitted, JDBC uses its primary-source setting when available. |

All primary variants expose `name`, `alias`, `fields` where applicable and the
common ETL record-model capabilities. JDBC retains its relational properties
such as `tableName`, joins and extraction conditions. JSON owns its logical
fields. CSV additionally owns `delimiter`, `hasHeader`, `charset`, `quote` and
`escape`.

## JDBC table source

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

### Table data source properties

The following properties are declared on `source.tableDataSource`:

- *tableName*: The name of the primary source table.
- *parents*: A list of parent table configurations. If no additional configuration is required for parent tables, this property can be omitted, as parent relationships are automatically inferred from the database schema.
- *metadata*: An optional boolean indicating whether the table should be treated as a metadata table.
- *removeForbidden*: An optional boolean indicating whether records from this table can be automatically removed when inconsistencies are detected.
- *observationDateFields*: An optional list of date fields used to identify records affected within a specific time range (e.g., records created or updated within a given period).
- *extraConditionForExtract*: An optional SQL condition appended to the extraction query to filter the records to be processed.
- *uniqueKeys*: An optional list defining unique key constraints. This is not required if the table already defines explicit unique keys at the database level.
- *auxExtractTable*: An optional list of auxiliary tables used to enrich or filter the extraction process; see [Auxiliary extraction tables](#auxiliary-extraction-tables-auxextracttable).
- *queryOrderingInfo*: The ordering used when querying the source table: `fields` lists the ordering fields and `type` is `ASC` or `DSC`.
- *onConflict*: How conflicts are handled; see [onConflict](destinations.md#conflicts-onconflict).
- *alias*: The logical name of the table (the JDBC `tableAlias`).

### Processing policy

`source.processingPolicy` groups the source processing policies:

- *limitToOneResult*: Limits the extraction to one result.
- *missingRequiredObjectBehavior*: Behaviour when a required source object is absent (takes
  precedence over `source.missingRequiredObjectBehavior`).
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

```json
"source": {
  "tableDataSource": {
    "tableName": "sync_msg"
  },
  "processingPolicy": {
    "trackProcessingState": true
  }
}
```

### Unique keys

The *"uniqueKeys"* property allows explicit configuration of unique key constraints for the source table.

If the table already defines unique keys at the database level, this configuration is not required, as the ETL engine will automatically detect and use them. However, in cases where the database metadata is incomplete, unavailable, or needs to be overridden, unique keys can be manually defined using this property.

When specified, the unique keys must follow the structure shown below.

```json
{
  "tableDataSource": {
    "uniqueKeys": [
      {
        "fields": [
          {
            "name": ""
          }
        ]
      }
    ]
  }
}
```

### Parents

A parent is defined as an object representing a relationship between the current source table and another table (typically via a foreign key).

In most cases, it is not necessary to explicitly configure parents, as the ETL engine automatically detects and resolves parent relationships using the database schema metadata. However, when additional customization is required, parents can be explicitly defined in the configuration.

A parent can include additional properties to control how the relationship is handled during the ETL process. When no extra configuration is needed, the parent entry can be omitted entirely.

When explicitly defined, a parent configuration should follow the structure shown below:

```
{
  "tableDataSource": {
    "parents": [
      {
        "tableName": "",
        "refMapping": [
          {
            "childFieldName": "",
            "parentFieldName": "",
            "defaultValueDueInconsistency": "",
            "setNullDueInconsistency": "",
            "ignorable": ""
          }
        ],
        "conditionalFields": [
          {
            "name": "person_attribute_type_id",
            "value": "7, 8, 9"
          }
        ],
        "defaultValueDueInconsistency": "",
        "setNullDueInconsistency": ""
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

### Auxiliary extraction tables (`auxExtractTable`)

The **"auxExtractTable"** element allows the definition of additional tables to be joined with the main source table during data extraction.

These tables serve two main purposes:
- Enable the inclusion of additional filtering conditions based on related tables
- Act as supplementary data sources for the ETL item during transformation

By configuring *auxExtractTable*, it is possible to enrich the extraction logic with more complex joins and conditions, without modifying the main source table definition. This is particularly useful when the required filtering or data depends on related tables rather than the primary source table alone.

```
{
  "tableDataSource": {
    "auxExtractTable": [
      {
        "tableName": "",
        "joinExtraCondition": "",
        "joinExtraConditionScope": "",
        "joinFields": [
          {
            "srcField": "",
            "srcValue": "",
            "dstField": "",
            "dstValue": ""
          }
        ],
        "joinType": "",
        "doNotUseAsDatasource": "",
        "auxExtractTable": []
      }
    ]
  }
}
```	 

As shown in the configuration above, each *auxExtractTable* entry supports the following properties:

- **tableName** – The name of the table to be joined with the main source table.
- **joinExtraCondition** – An additional SQL condition to be applied during the join operation.
- **joinFields** – Optional fields defining how the join should be performed. These should only be specified when the relationship between tables is not defined in the data model or when custom/static join conditions are required.
- **joinType** – The type of join to be performed. Supported values are: *INNER*, *LEFT*, and *RIGHT*.
- **joinExtraConditionScope** – Defines where the *joinExtraCondition* will be applied:
  - *JOIN_CLAUSE* – The condition is applied directly within the JOIN statement.
  - *WHERE_CLAUSE* – The condition is applied in the main query WHERE clause.
- **doNotUseAsDatasource** – When set to true, the auxiliary table will not be used as a data source during transformation. By default, every *auxExtractTable* is also considered an available data source.

**NOTE**: It is possible to define nested *auxExtractTable* elements. Each auxiliary table can itself include additional auxiliary tables, allowing the construction of complex join hierarchies and advanced extraction conditions.

#### Join fields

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

## JSON source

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

## CSV source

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

## Expansion

The **expansion** turns a single source record into several independent transformation contexts: one for each related record it finds.

Unlike the **extra*** data sources, which enrich the current transformation context without changing the number of records being transformed, an expansion may return many records. Each returned record creates a new transformation context that is processed independently and may therefore produce a separate destination record. The source record remains available in every generated context, and each context may still be enriched by the **extra*** data sources.

```
Source record
        │
        ├──────────────► extra*DataSource
        │                    │
        │                    ▼
        │            One enriched transformation context
        │
        └──────────────► expansion
                             │
                             ├────────► Transformation context #1
                             ├────────► Transformation context #2
                             └────────► Transformation context #N
```

If the expansion returns no record, the source record produces no transformation context (a warning is logged unless `doNotWarnOnNoDstObjectFound` is set).

### Configuration

`source.expansion` is configured exactly like a source: a connector, a resource and one record model (`tableDataSource`, `jsonDataSource` or `csvDataSource`). Any record model supported by the source is supported by the expansion, and the expansion does not need to use the same connector type as the source (for example, a CSV source may be expanded with a JDBC table, or a JDBC source with a JSON file).

| `expansion` property | Meaning |
|---|---|
| `connector` | Endpoint ID. When omitted, the connector of the source is used. |
| `resource`, `name`, `alias`, `connectorProperties`, `layout`, `recordPath` | Resource identity, as in the source. |
| `tableDataSource` / `jsonDataSource` / `csvDataSource` | The record model of the expansion. |
| `joinFields` | Relates the expansion records to the source record, with the same convention as the [join fields](#join-fields) of an *auxExtractTable*: `srcField` is a field of the expansion and `dstField` a field of the source record. |

Only one expansion may be defined per source. The expansion cannot declare **extra*** data sources nor another expansion; the transformation context it creates is enriched by the **extra*** data sources of the source.

The name (or alias) of the expansion record model identifies the expansion records in mappings, exactly like any other data source.

Each entry of `joinFields` takes one of the following forms:

- `srcField` + `dstField` – the expansion field must be equal to the field of the source record;
- `srcField` + `srcValue` – the expansion field must be equal to a static value;
- `dstField` + `dstValue` – the source record is only expanded when its field is equal to a static value (otherwise it produces no transformation context).

### How the related records are found

- **JDBC expansion (`tableDataSource`)**: queried once for each source record, through a connection of the expansion connector. Each join field on the expansion side becomes a condition of the query (`<expansion alias>.<srcField> = <value of dstField>` or `= <srcValue>`). The `extraConditionForExtract` of the table may also use `@field` placeholders, which are resolved from the source record (and from the other objects available in the transformation context), so relationships more complex than equality can be expressed in SQL.
- **File expansion (`jsonDataSource` / `csvDataSource`)**: the file is read once and its records are indexed by the join fields; each source record receives the records whose join fields match. Values are compared as text (integral numbers are compared without decimals). Without `srcField`/`dstField` pairs, every record of the file (that matches the static `srcValue` conditions) is used for every source record.

### Examples

JDBC table expanding a JDBC source:

```
{
  "source": {
    "connector": "migr-src",
    "tableDataSource": {
      "tableName": "patient",
      "alias": "patient_src_ds"
    },
    "expansion": {
      "tableDataSource": {
        "tableName": "encounter",
        "alias": "encounter_src_ds",
        "extraConditionForExtract": "encounter_src_ds.voided = 0"
      },
      "joinFields": [
        { "srcField": "patient_id", "dstField": "patient_id" }
      ]
    }
  }
}
```

Each **patient** record becomes one transformation context per non-voided **encounter** of that patient. If a patient has three encounters, the ETL engine generates three independent transformation contexts, each containing the patient record and one encounter record.

CSV file expanding a CSV source:

```
{
  "source": {
    "connector": "files",
    "resource": { "name": "patients.csv" },
    "csvDataSource": {
      "name": "patient",
      "hasHeader": true,
      "fields": [ { "name": "code" }, { "name": "name" } ]
    },
    "expansion": {
      "resource": { "name": "visits.csv" },
      "csvDataSource": {
        "name": "visit",
        "hasHeader": true,
        "fields": [ { "name": "patient_code" }, { "name": "visit_date" } ]
      },
      "joinFields": [
        { "srcField": "patient_code", "dstField": "code" }
      ]
    }
  }
}
```

## Additional data sources (`extra*DataSource`)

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

### Common behaviour

Extra data sources provide additional information required during the transformation process. Unlike the primary source defined by the primary source, they do not create new transformation contexts or produce additional destination records. Instead, they enrich the current transformation context with supplementary data that may be required by mappings, conditions, or transformers.

Each extra data source is executed within the context of the current source record, making its result available to the transformation through a unique data source name.

The ETL engine currently supports the following types of extra data sources:

- **extraQueryDataSource** – Retrieves additional data by executing a SQL query.
- **extraTableDataSource** – Retrieves additional data directly from a database table.
- **extraJsonDataSource** – Loads additional data from a JSON document.
- **extraJsonRecordDataSource** – Exposes records nested in the primary JSON record (see [JSON source](#json-source)).
- **extraObjectDataSource** – Loads additional data from a Java object.

Although each data source type has its own configuration, they all share a common set of concepts and behaviors described in this section. These include properties such as whether the data source is required, how missing required objects are handled, and other common configuration options.

If additional records must generate independent transformation contexts, an **Expansion Data Source** should be used instead of an extra data source.

### extraTableDataSource

The **"extraTableDataSource"** element allows the definition of additional tables to be used as data sources alongside the main source table defined in the ETL configuration.

These auxiliary tables are typically joined with the main table to enrich the extracted dataset with additional attributes or to enable more advanced filtering conditions during the extraction phase. Unlike *auxExtractTable*, which focuses primarily on join conditions, *extraTableDataSource* explicitly introduces new data sources that can be referenced during transformation.

The relevant configuration for an extra table data source is illustrated below.

```
{
  "source": {
    "extraTableDataSource": [
      {
        "tableName": "",
        "joinExtraCondition": "",
        "joinExtraConditionScope": "",
        "joinFields": [
          {
            "srcField": "",
            "srcValue": "",
            "dstField": "",
            "dstValue": ""
          }
        ],
        "joinType": "",
        "auxExtractTable": []
      }
    ]
  }
}
```

As shown in the configuration above, each **extraTableDataSource** may define the following properties:

- **tableName** – Specifies the name of the additional table that will be used as an auxiliary data source during extraction.

- **joinExtraCondition** – Defines an additional SQL condition applied when joining this table with the main data source. This condition can be used to further restrict or refine the joined records beyond the default join logic.

- **joinFields** – Defines optional join fields used to establish the relationship between the main table and the extra table. These should only be specified when the relationship cannot be automatically inferred from the data model or when custom join logic is required. (See [The Joining Fields](#join-fields))

- **joinType** – Defines the type of SQL join used to connect the extra table with the main table. Supported values are *INNER*, *LEFT*, and *RIGHT*. If not specified, the default join type is *LEFT*. When set to *INNER*, the ETL process will skip the main record if no matching record exists in the extra table.

- **joinExtraConditionScope** – Specifies where the **joinExtraCondition** will be applied within the generated SQL statement:
  - *JOIN_CLAUSE* – The condition is applied within the JOIN clause
  - *WHERE_CLAUSE* – The condition is applied in the main WHERE clause

- **auxExtractTable** – Allows the definition of nested auxiliary tables to be joined with the **extraTableDataSource**. These tables can be used to introduce additional filtering conditions or provide supplementary data for the extraction logic. (See [AuxExtractTable](#auxiliary-extraction-tables-auxextracttable))
- 

### extraQueryDataSource

The **"extraQueryDataSource"** element allows the definition of additional queries to be used as data sources alongside the main table. These queries can provide complementary data required during transformation or enable more advanced extraction logic.

The configuration structure is shown below:

```
{
  "source": {
    "extraQueryDataSource": [
      {
        "name": "",
        "query": "",
        "script": "",
        "required": "",
        "applyCondition": ""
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
- **applyCondition**: Optional SQL-like condition that determines whether this data source should be loaded during the transformation phase. The data source is loaded only when the condition evaluates to **true**. For the supported condition syntax and examples, see [Conditions](conditions.md).

### extraObjectDataSource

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
"extraObjectDataSource": [
  {
    "name": "",
    "objectFields": [
      {
        "name": "",
        "value": "",
        "defaultValue": "",
        "transformer": "",
        "dataType": "",
        "overrideTriggerValue": ""
      }
    ],
    "objectLanguage": "",
    "fieldsValuesGenerator": ""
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
  
  - (4) *transformer*: a transformation applied to the evaluated field value; see
    [Field transformers](transformers.md).
  - (5) *dataType*: an optional attribute used to explicitly define the data type of the field value. When not specified, the system will infer the type from the transformation result. Supported data types include: *int*, *long*, *double*, *string*, *date*, and *boolean*.
  - (6) *overrideTriggerValue*: specifies a value that triggers the override mechanism. If the transformed field value equals this value, the final value will be replaced by the configured defaultValue.
- **objectLanguage**: defines the scripting or expression language used to process field generation when custom logic is required. This property can be omitted if no custom field generator is used.
- **fieldsValuesGenerator**: specifies the fully qualified class name of a custom field value generator responsible for dynamically producing the values of the fields defined in objectFields.

For demo see [exploring-objectdatasource-field-transformers](../demo/README.md#exploring-objectdatasource-field-transformers) session.

### extraJsonDataSource

The **extraJsonDataSource** extracts one or more structured business objects from a JSON document and exposes them as additional ETL data sources.

Unlike **extraQueryDataSource** and **extraTableDataSource**, which retrieve data from external relational databases, an **extraJsonDataSource** parses a JSON payload that is already available within the current transformation context. Once parsed, the JSON objects behave exactly like any other ETL data source and may be referenced by mappings, transformers, conditions, lookup operations, and parent loading configurations.

This configuration is particularly useful when integrating with systems that exchange complex business entities as JSON documents instead of normalized database tables.

#### How it works

The **extraJsonDataSource** reads a JSON document from the configured **payload** property and transforms it into one or more independent ETL data sources.

The JSON document always produces:

- one **primary output data source**, representing the main business object contained in the JSON document; and
- zero or more **related output data sources**, representing additional business objects referenced by the primary object.

Once the JSON document has been parsed, the ETL engine no longer works directly with the JSON structure. Instead, every generated output data source behaves exactly like any other ETL data source available during the transformation.

#### Configuration properties

- **name** – Unique name assigned to the JSON data source.

- **payload** – Field or expression containing the JSON document to be parsed. The value is resolved from the current transformation context and must evaluate to a valid JSON document.

- **outputDataSource** – Defines the primary business object extracted from the JSON document.

- **relatedOutputDataSources** – Defines additional business objects contained in the same JSON document that should be exposed as independent ETL data sources.

#### The outputDataSource configuration

The **outputDataSource** defines the primary object extracted from the JSON document.

Its configuration contains the following properties:

- **name** – Name assigned to the generated ETL data source.
- **fields** – List of fields exposed by the generated data source.

Only the configured fields become available for mappings, transformers, conditions, and other ETL operations.

#### The relatedOutputDataSources configuration

Business objects contained in a JSON document often reference additional related objects such as patients, users, visits, providers, locations, or other domain entities.

The **relatedOutputDataSources** configuration allows these related objects to be exposed as independent ETL data sources.

Each related output data source defines:

- **name** – Name assigned to the generated ETL data source.
- **childField** – Field in the primary output object that identifies the related object.
- **fields** – List of fields exposed by the generated data source.

The ETL engine automatically resolves each related object referenced by the primary object using the configured **childField**. Each resolved object becomes an independent data source available throughout the remainder of the transformation.

#### Example

```
{
  "extraJsonDataSource": [
    {
      "name": "encounter_sisrme_event",
      "payload": "sync_msg.entity_payload",
      "outputDataSource": {
        "name": "encounter_src_ds",
        "fields": [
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
      "relatedOutputDataSources": [
        {
          "name": "encounter_patient_src_ds",
          "childField": "patient_id",
          "fields": [
            "patient_id",
            "creator",
            "date_created",
            "allergy_status",
            "uuid"
          ]
        },
        {
          "name": "visit_src_ds",
          "childField": "visit_id",
          "fields": [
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
          "name": "creator_user_src_ds",
          "childField": "creator",
          "fields": [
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

#### Processing flow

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

#### Relationship resolution

The **childField** property specifies which field in the primary output object identifies a related object contained in the JSON document.

For example:

```
{
  "childField": "patient_id"
}
```

indicates that the **patient_id** field of the primary object references another business object representing the patient.

Likewise:

- **visit_id** resolves the related visit object.
- **creator** resolves the related user object.

The ETL engine automatically performs these associations while constructing the transformation context.

#### Generated data sources

After processing the previous example, the following ETL data sources become available:

```
sync_msg
encounter_src_ds
encounter_patient_src_ds
visit_src_ds
creator_user_src_ds
```

These generated data sources can be referenced exactly like any other source or extra data source throughout the remaining ETL configuration.

#### Typical use cases

The **extraJsonDataSource** is particularly useful when integrating with messaging systems, event-driven architectures, REST APIs, or synchronization platforms where complete business entities are exchanged as JSON documents.

Instead of manually parsing JSON values through mappings or transformers, the ETL engine converts the document into a collection of strongly defined ETL data sources, allowing the remainder of the transformation to use a consistent and uniform data access model regardless of whether the source data originated from a relational database or a JSON document.

## Parameters in SQL (`@param`)

The source supports the use of dynamic parameters in queries and configuration fields. These parameters allow flexible and reusable configurations by enabling values to be injected at runtime.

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

For a practical example, see [the-power-of-parameters](../demo/README.md#the-power-of-parameters).

`@param` parameters are resolved while the records are processed. They are different from the
`${...}` [placeholders](configuration.md#placeholders-), which are replaced when the configuration is loaded.
