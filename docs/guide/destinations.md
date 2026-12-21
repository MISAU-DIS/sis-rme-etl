# Destinations

Each entry of `destinations` describes one target of an ETL item: where its records are written and
how each record is built from the source data sources. A destination has:

- an identity: `name`, `alias`, `connector` and `connectorProperties`;
- a record model: `fields` and `primaryKey`;
- transformation rules: `mapping`, `patchFields`, the mapping policies, conditions and transformers;
- optionally, a type block (`tableDataDestination`, `jsonDataDestination`, `csvDataDestination`,
  `sqlDataDestination` or `consoleDataDestination`) with the options specific to that technology.

The destination properties are organized in the following groups:

| Group | Properties |
|---|---|
| Identity and record model | `name`, `alias`, `connector`, `connectorProperties`, `fields`, `primaryKey` |
| Mapping | `mapping`, `joinFields`, `excludedFields`, `ignorableFields`, `patchFields`, `preferredDataSource` |
| Mapping policies | `mappingResolutionStrategy`, `unmappedFieldBehavior`, `incompleteMappingBehavior`, `allowDuplicateDestinationMappings` |
| Source resolution | `includeAllFieldsFromDataSource`, `onMultipleDataSourceForSameMapping`, `onMultipleDataSourceWithSameName`, `onMissingRequiredSrcObject` |
| Transformation | `transformer`, `applyCondition`, `useAsDataSource`, `ignoreNoDstIssue` |
| Loading | `identifiedRecordAction`, `inconsistencyBehavior`, `primaryKeyInitialIncrementValue`, `disabled` |
| Type block | `tableDataDestination`, `jsonDataDestination`, `csvDataDestination`, `sqlDataDestination`, `consoleDataDestination` |

The mapping, transformation and loading properties apply to every type of destination, so they are
always declared on the destination itself. A type block only holds options of its technology, such
as the relational options of `tableDataDestination` or the parsing options of `csvDataDestination`.

The identity properties are:

- **name**: the physical target inside the connector: a table, file, route, queue or topic;
- **connector**: the id of a connector of the [connector catalog](connectors.md). When omitted,
  `defaultDestinationConnector` is used;
- **alias**: the logical name of the destination, used by mappings and data-source lookups. It
  defaults to `name`. For JDBC destinations it is also the table alias;
- **connectorProperties**: generic properties passed to the connector, for example `schema`,
  `format` or `tableName`.

## JDBC destination

A destination bound to a JDBC connector writes into a table and needs no type block:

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

`fields` and `primaryKey` are optional for JDBC destinations. When they are declared, they are used
as given. Otherwise the fields, primary key, unique keys, parents and children are read from the
table metadata, and the primary key found there becomes the primary key of the destination.

Declare `tableDataDestination` to set relational options such as `autoIncrementHandlingType`,
`onConflict` or `winningRecordFieldsInfo`. The table is still identified by the destination `name`
and `connector`:

```json
{
  "name": "patient",
  "connector": "destination-db",
  "tableDataDestination": {}
}
```

## File destinations

A destination bound to a FILE connector writes JSON, CSV or SQL. The format comes from
`connectorProperties.format` or from the extension of `name`. Declare the type block when
format-specific options are needed:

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

### CSV files

A FILE destination whose `name` ends with `.csv`, whose `connectorProperties.format` is `csv` or that
declares a `csvDataDestination` receives one CSV row per record. The columns are the destination
`fields`, in their order. The rows are appended to the file, and a header with the field names is
written first when the file does not exist yet or is empty (and `hasHeader` is not `false`).

Values are written as they are, with these rules:

- `null` becomes an empty value;
- dates are written as `yyyy-MM-dd HH:mm:ss`, or as `yyyy-MM-dd` when the field is declared with
  `"dataType": "date"`;
- a value holding the delimiter, the quote, the escape character or a line break is written between
  quotes, with the quote doubled and the escape character escaped.

The `delimiter`, `hasHeader`, `charset`, `quote` and `escape` of the `csvDataDestination` are used
when declared; otherwise the defaults are `,`, `true`, `UTF-8`, `"` and `\`.

Like a table, a file destination takes its values from the mappings, the `preferredDataSource` and
the extra data sources of the source. A file has no primary key, so the destination does not need
one: each record is written with the values of its fields.

### SQL dump

A FILE destination whose `name` ends with `.sql`, or whose `connectorProperties.format` is `sql`,
receives one SQL `INSERT` statement per record (a dump that can be loaded into a database). The
table of the statements is `connectorProperties.tableName` or, when it is omitted, the destination `name`
without its extension:

```json
{
  "name": "dump/person.sql",
  "connector": "file-output",
  "fields": [
    {
      "name": "person_id"
    },
    {
      "name": "uuid"
    }
  ]
}
```

```sql
INSERT INTO person (person_id, uuid) VALUES (1, 'a1b2...');
```

Values are written as SQL literals: `NULL`, numbers as they are, booleans as `1`/`0`, dates as
`'yyyy-MM-dd'` or `'yyyy-MM-dd HH:mm:ss'`, binary values as `X'...'` and text between single
quotes, with `'` and `\` escaped.

## Console destinations

A destination bound to a `CONSOLE` connector (see [Connectors](connectors.md#console-connector))
prints its records on the standard output. For each batch it shows a table with the destination
name, a header with the field names and one line per record, with the values separated by tabs:

```json
{
  "name": "person",
  "connector": "console",
  "fields": [
    {
      "name": "person_id"
    },
    {
      "name": "uuid"
    }
  ]
}
```

Use it to preview the result of a configuration. Combine it with the operation property
`doNotSaveOperationProgress` when the run must not record its progress.

## Destination type

The type of a destination is determined in this order:

1. the type block declared on the destination;
2. `connectorProperties.format`;
3. the extension of `name`: `.json`, `.jsonl`, `.csv` or `.sql`;
4. the connector type: `tableDataDestination` for JDBC, `consoleDataDestination` for CONSOLE.

A destination has at most one type block, and it must be compatible with the connector. A
destination that resolves no connector still loads its data sources, mappings and transformers,
but writes no records.

## Mapping

A destination can be omitted when its fields can be mapped automatically from the available data
sources. When there are several destinations, or when the mapping cannot be done automatically, the
mapping is configured on each entry of `destinations`:

```json
{
  "destinations": [
    {
      "name": "obs",
      "connector": "destination-db",
      "preferredDataSource": [
        "obs_src_ds"
      ],
      "mappingResolutionStrategy": "MANUAL_THEN_AUTO",
      "unmappedFieldBehavior": "IGNORE",
      "applyCondition": "obs_src_ds.voided = 0",
      "mapping": [
        {
          "dataSourceName": "obs_src_ds",
          "srcField": "obs_datetime",
          "dstField": "obs_datetime"
        }
      ]
    }
  ]
}
```

### Mapping properties

- **preferredDataSource**: the names of the source data sources, in order of preference.  This is important when it comes to auto-mapping, if a certain dst field is present in multiple datasources. If there is only one datasource or if each field in the dst table appears only in one datasource, then this element could be omitted.
- **unmappedFieldBehavior**: Defines the behavior to be applied when a destination field cannot be populated because no explicit mapping exists and the ETL engine is unable to automatically determine a suitable source field.

  This setting is evaluated during the transformation phase whenever a destination field remains unmapped after all configured mappings and automatic field resolution rules have been applied.

  Supported values:

  - *ABORT_PROCESS* – The ETL process is interrupted and an exception is raised. This option is recommended when all destination fields are considered mandatory and any missing mapping should be treated as a configuration error.

  - *IGNORE* – The unmapped field is ignored. No value is assigned to the field and the ETL process continues normally.

  - *USE_DEFAULT* – The ETL engine attempts to populate the field using the values defined in the global *defaultFieldValues* configuration. If a matching default value exists for the destination field, that value will be used; otherwise the field will remain unset.
- **applyCondition**: Optional SQL-like condition that determines whether this destination configuration should process the current source object. Only source objects satisfying the condition will be transformed by this destination configuration. For the supported condition syntax and examples, see [Conditions](conditions.md).
- **includeAllFieldsFromDataSource**: If true, all the fields from all the data sources in the source will be included on the destination table (if it is automatically generated by the application); in contrast, only the mapped fields will be included on the destination table.
- **allowDuplicateDestinationMappings**: Allows multiple mappings to be defined for the same destination field.
  
    By default, each destination field can only have one mapping. This prevents ambiguous transformations and avoids accidentally assigning multiple values to the same field.

    When this property is set to true, multiple mappings for the same destination field are allowed, but each duplicated mapping must define an *applyCondition*. These conditions must be mutually exclusive, ensuring that only one mapping can be applied for a given source record.
    This is useful when the value of a destination field depends on different source conditions.
- **inconsistencyBehavior**: Overrides the global *defaultInconsistencyBehavior*.
- **identifiedRecordAction** / **patchFields**: see [Updating identified records](#updating-identified-records).
- **incompleteMappingBehavior** – Defines the default behavior to apply when one or more mappings within this destination configuration become incomplete after template parameter resolution. This behavior is inherited by all mappings in the destination, unless explicitly overridden by the mapping itself. Supported values are:
  - **ABORT_PROCESS** – Treat incomplete mappings as configuration errors and abort the ETL configuration loading process.
  - **DISCARD_MAPPING** – Automatically remove incomplete mappings and continue processing the remaining mappings.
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
- **joinFields**: the joining fields between the destination and the source. Usually the joining fields can be automatically generated if the src and dst use the same unique keys. The joining fields are important when it comes to determining if all the src records were processed. If the joining fields are not present then the final verification of the process will be skipped for that specific table. (See [The Joining Fields](sources.md#join-fields)) 

### Field mappings (`mapping`)

The `mapping` list defines explicit field mappings between one or more source data sources and the destination table. Manual mappings are typically required when a destination field cannot be automatically resolved by the configured mapping strategy.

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

- **(11) applyCondition** – Optional SQL-like condition that determines whether the mapping should be executed. If the condition evaluates to `false`, the mapping is skipped and the destination field remains unmapped. The final value is then determined by the configured **mappingResolutionStrategy** and any applicable default values. For the supported syntax and examples, see [Conditions](conditions.md).

  When a mapping is skipped:

  - the source value is not evaluated;
  - transformers are not executed;
  - the destination field remains unmapped;
  - the final field value is determined by the configured mapping resolution strategy.

  Example:

  ```json
  {
    "srcField": "void_user_dst.user_id",
    "dstField": "voided_by",
    "applyCondition": "main_src_ds.voided = 1"
  }
  ```

  In this example, the **voided_by** field is populated only when the source record is marked as voided.

- **(12) transformer** – Defines an additional transformation applied to the evaluated value before it is assigned to the destination field. Transformers support operations such as expression evaluation, string manipulation, value conversion, database lookups, and custom business logic. See [Field transformers](transformers.md) for more details.

- **(13) incompleteMappingBehavior** – Defines how the ETL should handle mappings that become incomplete after template parameter resolution. By default, incomplete mappings are treated as configuration errors. Supported values are:
  - **ABORT_PROCESS** – Treat the incomplete mapping as a configuration error and abort the ETL configuration loading process.
  - **DISCARD_MAPPING** – Remove the incomplete mapping from the configuration and continue processing the remaining mappings.

## Primary keys

- **primaryKey** / **fields** (destination root): the destination record model. For JDBC
  destinations they are optional and read from the table metadata when omitted (see
  [JDBC destination](#jdbc-destination)).
- **primaryKeyInitialIncrementValue** (destination root): overrides the same property of the ETL item
  and of the configuration.
- **autoIncrementHandlingType** (`tableDataDestination`): defines how the schema defined auto-increment will be handled. The possible values: (1) AS_SCHEMA_DEFINED meaning that the Etl process will respect the Auto-Increment as defined on table Schema definition. This is the default behavior of the Etl Configuration (2) IGNORE_SCHEMA_DEFINITION meaning that the auto-increment defined by table schema will be ignored and the application itself will handle the key values.

See also *doNotTransformsPrimaryKeys* and *manualMapPrimaryKeyOnField* in
[Configuration](configuration.md#root-properties).

## Conflicts (`onConflict`)

These properties are declared on `tableDataDestination`. When `onConflict` is omitted, the
`onConflict` of the source table is used.

- **onConflict**: Defines how conflicts should be resolved during the ETL process. A conflict occurs when an incoming record clashes with an existing one in the destination. The supported resolution strategies are:
  - `KEEP_EXISTING`: Retains the existing record unchanged, ignoring the incoming data.
  - `UPDATE_EXISTING`: Replaces the existing record with the incoming one.
- **winningRecordFieldsInfo**: optional list indicating the fields to be checked when there is conflict between an record with existing one on the etl process. When merge existing record, the incoming dstRecord will win if the listed fields have the specified values. Below is an example of winningRecordFieldsInfo.
  
```json
{
  "tableDataDestination": {
    "winningRecordFieldsInfo": [
      [
        {
          "name": "is_selected",
          "value": "1"
        },
        {
          "name": "voided",
          "value": "0"
        }
      ],
      [
        {
          "name": "fullProcessed",
          "value": "true"
        }
      ]
    ]
  }
}
```

As can be seen the "winningRecordFieldsInfo" is a list of lists, listing the fields which will be used to determine which record will win when there are conflicts between an incoming record and existing one. In the above example, if the incoming record has value 1 on field "is_selected" AND has value 0 on field "voided" OR  if the "fullProcessed" field has value true, then the incoming record will win.  Note that for the outer list the join condition will be "OR" and for the inner list the join condition will be "AND".

## Updating identified records

By default, every transformed record is treated as a new record and is inserted into the destination table.

However, some migration and synchronization scenarios require the ETL to update an existing destination record instead of creating a new one. This is typically achieved by resolving the destination record identifier (primary key) during the transformation process.

For example, a mapping may resolve the destination record identifier using a database lookup:

```json
{
  "dstField": "obs_id",
  "transformer": "FAST_SQL_TRANSFORMER(select obs_id from ${dst_db}.obs where uuid = person_complex_attribute_detail_src_ds.uuid)"
}
```

A destination record is considered **identified** whenever the destination primary key field is assigned a non-null value during the transformation process.

No additional configuration is required to identify a destination record. The ETL automatically detects when the destination primary key has been populated and switches from the normal insertion workflow to the identified record workflow.

The action to perform on an identified record is controlled by the **identifiedRecordAction** property.

### identifiedRecordAction

Defines how the ETL should persist a record whose destination primary key has been resolved during the transformation process.

Supported values are:

| Value | Description |
|--------|-------------|
| **UPDATE** | Updates all destination fields that were materialized during the transformation. |
| **PATCH_EXISTING** | Updates only the destination fields listed in **patchFields**. |

If the destination primary key is not resolved, the ETL follows the normal insertion workflow.

### Example

```json
{
  "destinations": [
    {
      "name": "obs",
      "identifiedRecordAction": "PATCH_EXISTING",
      "patchFields": [
        "obs_datetime",
        "value_text",
        "date_changed"
      ],
      "mapping": [
        {
          "dstField": "obs_id",
          "transformer": "COALESCE_TRANSFORMER(
            FAST_SQL_TRANSFORMER(select obs_id from ${dst_db}.obs ob where ob.uuid = person_complex_attribute_detail_src_ds.uuid),
            FAST_SQL_TRANSFORMER(select obs_id from ${dst_db}.obs ob where ob.encounter_id = tarv_transferred_in_obs_dst_ds.encounter_id and ob.concept_id = 1369 limit 1)
          )",
          "nullValueBehavior": "IGNORE"
        }
      ]
    }
  ]
}
```

In this example, the ETL first attempts to resolve the destination **obs_id**.

- If no identifier is found, a new record is inserted.
- If an identifier is found, the corresponding destination record is considered identified and the configured **identifiedRecordAction** is applied.

### Processing flow

```text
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

### Relationship with conflict resolution

The **identifiedRecordAction** mechanism is independent from **onConflict**.

An identified record is intentionally selected during the transformation by resolving its primary key before persistence.

A conflict, on the other hand, occurs when the ETL attempts to insert a new record and a uniqueness constraint (such as a UUID or another unique field) is violated.

Therefore:

- **identifiedRecordAction** handles records that are explicitly identified before persistence.
- **onConflict** handles unexpected uniqueness conflicts detected during persistence.

Both mechanisms are independent and may coexist within the same destination configuration.
