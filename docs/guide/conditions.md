# Conditions

Several ETL configuration elements support conditional execution through the **applyCondition** propertie. These conditions allow the ETL engine to dynamically decide whether a configuration element should participate in the current transformation based on the available source data or the ETL configuration itself.

Conditional execution is supported by multiple configuration elements, including:

- **destinations[].applyCondition** – Determines whether a destination should process the current source object.
- **mapping[].applyCondition** – Determines whether a field mapping should be executed.
- **extraQueryDataSource[].applyCondition** – Determines whether an auxiliary query data source should be loaded for the current source object.
- Other configuration elements may also support conditional execution following the same rules.

## Condition Syntax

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

## ETL Configuration Checks

Conditions may also inspect ETL configuration metadata using the **ETL_CONF_CHECK(...)** function.

This function allows decisions to be based on the structure or state of ETL configuration elements instead of only the values contained in the current source object.

### Syntax

```
ETL_CONF_CHECK(
    conf:configurationName,
    operation:operationName,
    field:fieldName
)
```

### Parameters

- **conf** – Name or alias of the ETL configuration or data source to inspect.
- **operation** – Type of configuration check to perform.
- **field** – Field involved in the check (required only by operations that operate on fields).

### Supported operations

- **EXISTS** – Returns **true** if the specified configuration or data source exists.
- **DOES_NOT_EXIST** – Returns **true** if the specified configuration or data source does not exist.
- **HAS_FIELD** – Returns **true** if the specified configuration or data source exposes the given field.
- **COUNT_FIELDS** – Returns the number of available fields.
- **COUNT_RECORDS** – Returns the number of records available for the referenced configuration or data source.

### Examples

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

## Evaluation Rules

- Conditions are evaluated immediately before the corresponding configuration element is processed.
- If the condition evaluates to **true**, the element participates in the ETL execution.
- If the condition evaluates to **false**, the element is ignored without raising an error.
- Ignoring an element does not affect the processing of other configuration elements.

## Conditions vs. validators

`applyCondition` decides, record by record, whether an element participates in the
transformation. [Validators](../advanced/validators.md) check the state of the databases once,
when the configuration starts, and can abort the process.
