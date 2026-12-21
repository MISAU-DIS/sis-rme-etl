# Field transformers

A transformer computes a value during the transformation. Transformers are used in the `transformer`
property of destination mappings and of the fields of an `extraObjectDataSource`, and some
properties (for example `srcField` and `srcValue` of a mapping) also accept a transformer
expression. Transformers can be nested: the `input` of a transformer may be another transformer.

Values inside a transformer may reference fields of the available data sources
(`data_source_name.field`), configuration parameters (`@param`) and constants.

| Transformer | Purpose |
|---|---|
| [`ARITHMETIC_TRANSFORMER`](#arithmetic_transformer) | Evaluates arithmetic expressions defined in the field value |
| [`STRING_TRANSFORMER`](#string_transformer) | Evaluates string expressions and applies string manipulation operations using standard Java `String` methods |
| [`MAPPING_TRANSFORMER`](#mapping_transformer) | Transforms a value using a lookup table stored in the database |
| [`FUNCTION_TRANSFORMER`](#function_transformer) | Executes a general-purpose utility function and returns its result as the transformed value |
| [`FAST_SQL_TRANSFORMER`](#fast_sql_transformer) | Retrieves the value with a SQL query (first column of the first row) |
| [`COALESCE_TRANSFORMER`](#coalesce_transformer) | Returns the first non-null value obtained from a sequence of candidate inputs |
| [`SIMPLE_VALUE_TRANSFORMER`](#simple_value_transformer) | Performs a direct assignment to the destination field |
| [`NULL_VALUE_TRANSFORMER`](#null_value_transformer) | Explicitly maps the destination field to `null` |
| [`PARENT_ON_DEMAND_TRANSFORMER`](#parent_on_demand_transformer) | Ensures that a related parent record exists in the destination table and returns its primary key as the transformed value |
| [`PARENT_ON_DEMAND_LOAD_WITH_DEFAULTS_TRANSFORMER`](#parent_on_demand_load_with_defaults_transformer) | Specialized version of **PARENT_ON_DEMAND_TRANSFORMER** that enables the use of default values when creating parent records on demand |
| [`UUID_ON_DEMAND_TRANSFORMER`](#uuid_on_demand_transformer) | Retrieves the UUID of an existing destination record or generates a new UUID when no matching record is found |
| [`DATE_TRANSFORMER`](#date_transformer) | Performs date and datetime transformations |

## ARITHMETIC_TRANSFORMER

```
ARITHMETIC_TRANSFORMER
ARITHMETIC_TRANSFORMER(expression)
ARITHMETIC_TRANSFORMER(input:expression,on_error:behavior,default_value:number)
```

Evaluates an arithmetic expression. The expression may contain numeric literals, arithmetic operators,
functions supported by the exp4j expression engine (such as `floor`, `ceil`, `abs` or `sqrt`) and dynamic
parameters (`@param`) resolved from the configuration parameters or from the fields of the source records.
The parameters are resolved first and the resulting expression is then evaluated. The result is a number
(`double`); set the `dataType` of the field (for example `int`) to convert it.

The expression can be given in three ways:
- Without parameters, the field value (`value` of an object field, `srcValue` of a mapping) is the expression.
- With a single parameter, that parameter is the expression.
- With named parameters, the expression is given in `input` and other parameters control how errors are handled.

Supported parameters:
- *input:expression* – The expression to evaluate. When omitted, the field value is used.
- *on_error:behavior* – What to do when the expression cannot be evaluated (for example, a missing
  parameter or an invalid expression):
  - *ABORT_PROCESS* (default) – Stops the process.
  - *MARK_RECORD_AS_FAILED* – Marks the record as failed and continues with the next records.
  - *LOG* – Logs the error and skips the record.
  - *SET_TO_NULL* – Sets the field to `null`.
  - *USE_DEFAULT* – Sets the field to `default_value`.
- *default_value:number* – The value used with `on_error:USE_DEFAULT`. Required in that case.

Examples:

```json
{
  "name": "salary",
  "transformer": "ARITHMETIC_TRANSFORMER(@worked_days*@base)"
}
```

```json
{
  "name": "scale_min_value",
  "transformer": "ARITHMETIC_TRANSFORMER(input:floor(@worked_days*@base/2500)*2500,on_error:USE_DEFAULT,default_value:0)"
}
```

```json
{
  "name": "pos",
  "value": "@year*@month + @id",
  "transformer": "ARITHMETIC_TRANSFORMER",
  "dataType": "int"
}
```

## STRING_TRANSFORMER

```
STRING_TRANSFORMER(input:expression,null_operand_behavior:behavior)
```

Evaluates string expressions and applies string manipulation operations using standard Java `String` methods.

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
  ```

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

```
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
  "dstField": "display_name",
  "transformer": "STRING_TRANSFORMER(input:(person_name_src_ds.given_name).concat(FUNCTION_TRANSFORMER(type:SPACE)).concat(person_name_src_ds.family_name),null_operand_behavior:RETURN_NULL)",
  "nullValueBehavior": "IGNORE"
}
```

In this example, if any operand resolves to `null`, the transformer stops evaluating the expression and returns `null`. The mapping-level **nullValueBehavior** then determines how the returned value should be handled.

The **null_operand_behavior** parameter controls only null values encountered while evaluating the string expression. It is different from **nullValueBehavior**, which is evaluated after the transformer has produced its final result.

The transformer evaluates expressions using Java reflection, dynamically identifying and invoking the appropriate `String` methods at runtime.

If the expression is invalid, a method cannot be resolved, an argument cannot be converted to the required type, or a null operand violates the configured **null_operand_behavior**, an exception is raised according to the ETL error-handling configuration.

## MAPPING_TRANSFORMER

```
MAPPING_TRANSFORMER(mapping_table,mapping_src_field,mapping_dst_field,extra_condition:extra_condition_value,on_missing:on_missing_value,input:valueOrTransformer)
```

performs value transformation using a lookup table stored in the database.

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

## FUNCTION_TRANSFORMER

```
FUNCTION_TRANSFORMER(type:functionType,input:inputValue)
```

Executes a general-purpose utility function and returns its result as the transformed value.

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

## FAST_SQL_TRANSFORMER

```
FAST_SQL_TRANSFORMER(sqlQuery)
```

or **FAST_SQL_TRANSFORMER(query:sqlQuery, connector:connectorId)** retrieves the field value by executing a SQL query. The query must return at least one column. The transformer uses the first column of the first row as the destination field value. If the query returns no rows or the resulting value is null, the transformer will:

- apply the destination field default value if defined, or
- raise an ETL transformation exception otherwise.

The optional `connector` parameter names the connector, declared in `connectors`, on which the query runs. It must be a JDBC connector. When it is omitted, including when the SQL query is supplied as the only argument, the query runs on the connector of the record being transformed if that connector is JDBC, and on the `defaultSourceConnector` otherwise.

The connection is shared with the batch being processed: when the connector is the one of the record being transformed, the record's own connection is used; otherwise one connection to that connector is opened for the batch and closed with it.

To run the query on another connector, use the named `query` parameter together with `connector`.

```text
FAST_SQL_TRANSFORMER(query:select name from location where location_id = 25, connector:jdbc-dst-connector)
```

Other optional parameters: `name` (a name for the query, used in logs and errors), `onNullTransformedValue` and `onMultipleSrcObjectsFound`.

## COALESCE_TRANSFORMER

```
COALESCE_TRANSFORMER(fieldOrValue1, ..., fieldOrValuen)
```

Returns the first non-null value obtained from a sequence of candidate inputs. Each parameter is evaluated in order and transformed into a value; if the result of the first parameter is null, the transformer evaluates the second, and so on until a non-null value is found. If all evaluated parameters result in null, the final result is null.

Parameters may represent fixed values, dynamic parameters, or fields from available data sources. When referencing a field, it can be specified using the simple form "field" or the qualified form "dataSourceName.field" when disambiguation between data sources is required.

## SIMPLE_VALUE_TRANSFORMER

```
SIMPLE_VALUE_TRANSFORMER(input:inputValue)
```

Performs a direct assignment to the destination field. When **input** is provided, the resolved input value is assigned. Otherwise, the resolved mapping **srcValue** is used. This transformer is applied automatically when no explicit transformer is defined..

## NULL_VALUE_TRANSFORMER

```
NULL_VALUE_TRANSFORMER()
```

Explicitly maps the destination field to `null`.

This transformer does not require any parameters and always returns `null` as the transformed value. It is useful when a destination field must intentionally be left empty or cleared during transformation.

Example:

```
{
  "dstField": "date_stopped",
  "transformer": "NULL_VALUE_TRANSFORMER()"
}
```

In this example, the field *date_stopped* will be explicitly assigned `null`.

This transformer is different from an unmapped field. An unmapped field may still be handled by the configured *mappingResolutionStrategy* or default values, while **NULL_VALUE_TRANSFORMER()** explicitly produces a `null` value for the field.

The destination field must be allowed to receive null values. If the field is not configured to accept null, the ETL engine will apply the configured null-handling behavior.

## PARENT_ON_DEMAND_TRANSFORMER

```
PARENT_ON_DEMAND_TRANSFORMER(parentTable,source_connector:connectorId,source_resource_name:resourceName,source_resource_alias:alias,parent_field_oin_datasource_object:srcField,on_demand_check_condition:conditionOrSqlFile,template:templateName,template_param_paramName:srcFieldOrValue,...,dstField₁:srcFieldOrValue₁,...,dstFieldₙ:srcFieldOrValueₙ, override_fields:field1,field2,...,skip_relationship_resolution_for_fields:field1,field2,...)
```

Ensures that a related parent record exists in the destination table and returns its primary key as the transformed value. The transformer may resolve the parent from the source database, reuse an already existing parent previously created on demand in the destination database, or create the parent on demand when necessary. `source_connector` selects the JDBC connector used to inspect and read the parent source independently of the ETL item's primary source. `source_resource_name` defaults to `parentTable`. When `source_connector` is omitted, the ETL `defaultSourceConnector` is used. The generated destination resource keeps the connector of the principal destination and replaces only its resource name with `parentTable`. The parent source is read on the connection of the record being transformed when `source_connector` points to the same database; otherwise one connection to that connector is opened for the batch and closed with it. The parent is looked up and created on the connection of the destination that the transformer belongs to.

The transformer requires the parent table name and at least one of the following parameters:

- *parent_field_oin_datasource_object:srcField* – the source field used to resolve the parent
  record from the source database.
- *on_demand_check_condition:conditionOrSqlFile* – how to find a parent record previously created on
  demand in the destination database. It is either an inline condition (for example
  `patient_id=patient_id and date_started=encounter_datetime`) or the name of a SQL file under
  `@etlRootDirectory/dump-scripts/` (for example `on_demand_order_group_check_condition.sql`).

  ⚠️ The condition is always evaluated against the **destination database**, so the fields it
  references are destination fields. A value that comes from the source (or another data source) is
  translated into its destination value whenever possible, which requires the field to be part of
  the data available to the on-demand creation (template parameters or mappings).

Optional parameters:

- *source_connector:connectorId*, *source_resource_name:resourceName*,
  *source_resource_alias:alias* – the JDBC connector and resource used to read the parent source
  (see above).
- *template:templateName* – the [template](../advanced/templates.md) used to initialize the
  `EtlItemConfiguration` that creates or loads the parent on demand.
- *template_param_&lt;paramName&gt;:srcFieldOrValue* – injects a parameter into that template. The value
  may be a field of the available data sources (e.g. *@patient_id*), a constant (e.g. *42*), an ETL
  parameter starting with *@* (e.g. *@migration_location_id*), or *null*/empty for a null value.
- *dstField:srcFieldOrValue* – populates a field of the parent record when it is created. The value
  may be a field of the available data sources (*date_started:encounter_datetime*), a constant
  (*visit_type_id:42*), an ETL parameter (*location_id:@migration_location_id*), the literal *null*
  (*date_stopped:null*) or nothing after the colon (*indication_concept_id:*), both meaning null.
- *override_fields:field1,field2,...* – fields recomputed and overwritten when an existing parent
  is reused. By default an existing parent is reused as is. Only the listed fields are updated,
  with the same mappings and transformation rules used to create the parent.
- *skip_relationship_resolution_for_fields:field1,field2,...* – fields whose transformed values are
  kept as they are instead of being resolved to the corresponding destination identifiers. Use it
  when those values are already suitable for the destination lookup or condition.

**Example**

```
PARENT_ON_DEMAND_TRANSFORMER(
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

## PARENT_ON_DEMAND_LOAD_WITH_DEFAULTS_TRANSFORMER

```
PARENT_ON_DEMAND_LOAD_WITH_DEFAULTS_TRANSFORMER(...)
```

Specialized version of **PARENT_ON_DEMAND_TRANSFORMER** that enables the use of default values when creating parent records on demand.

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

No automatic field mapping is performed for unmapped fields. This transformer is especially useful
when creating default or placeholder parent records, where only a subset of fields is explicitly
defined.

For full parameter details, refer to **PARENT_ON_DEMAND_TRANSFORMER**.

## UUID_ON_DEMAND_TRANSFORMER

```
UUID_ON_DEMAND_TRANSFORMER(table_name:tableName,lookup_condition:condition,skip_relationship_resolution_for_fields:field1,field2,...)
```

Retrieves the UUID of an existing destination record or generates a new UUID when no matching record is found.

The transformer searches the specified **destination table** using the configured *lookup_condition*. If a matching record exists, the UUID of that record is returned. Otherwise, a new UUID is generated and returned.

The lookup runs on the connection of the destination being written. Values that come from the source are read on the connection of the record being transformed when its connector is JDBC, and on the `defaultSourceConnector` otherwise.

Because the lookup is always performed against the **destination database**, every value used in the *lookup_condition* must represent the corresponding value in the destination database. However, the ETL engine automatically attempts to resolve values originating from source data sources into their corresponding destination values before executing the lookup. If a referenced value requires relationship resolution and cannot be resolved, the transformer throws an exception. Fields listed in *skip_relationship_resolution_for_fields* bypass this resolution and retain their already transformed values.

**Required parameters:**
- *table_name:tableName* – Destination table where the lookup should be performed.
- *lookup_condition:condition* – Condition used to search for an existing destination record. The condition may be provided either as an inline expression or as the name of a SQL script located under **dump-scripts**.

  When a SQL script is used, dynamic placeholders may be declared using the syntax `${parameter_name}`. Their values are supplied through additional transformer parameters.

**Optional parameters:**

- *skip_relationship_resolution_for_fields:field1,field2,...* – Comma-separated list of field names to exclude from automatic relationship resolution before the lookup. The listed fields retain their already transformed values, which must be suitable for the destination lookup. If omitted, the normal relationship resolution rules apply.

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

## DATE_TRANSFORMER

```
DATE_TRANSFORMER(input:valueOrTransformer,operation:operationName,input_format:format,output_format:format,amount:number,unit:unitName,on_invalid:behavior)
```

Performs date and datetime transformations. It can parse string values into dates, format dates as strings, and apply basic date operations such as adding or subtracting days, months, years, hours, minutes, or seconds.

Supported parameters:
- *input:valueOrTransformer* – Defines the value to be transformed. It may be a field, fixed value, dynamic parameter, or another transformer.
- *operation:operationName* – Defines the operation to apply.
- *input_format:format* – Format used to parse the input value when it is a string.
- *output_format:format* – Format used to format the resulting date as a string.
- *amount:number* – Numeric value used by date arithmetic operations.
- *unit:unitName* – Unit used by arithmetic operations. Supported values may include *DAYS*, *MONTHS*, *YEARS*, *HOURS*, *MINUTES*, and *SECONDS*.
- *on_invalid:behavior* – Optional behavior when the date cannot be parsed or transformed.

Supported operations:
- *PARSE* – Converts a string into a date/datetime.
- *FORMAT* – Formats a date/datetime into a string.
- *ADD* – Adds time to a date/datetime.
- *SUBTRACT* – Subtracts time from a date/datetime.
- *NOW* – Returns the current date/datetime.
- *START_OF_DAY* – Returns the date at the beginning of the day.
- *END_OF_DAY* – Returns the date at the end of the day.
- *START_OF_MONTH* – Returns the first day of the month, at the beginning of the day.
- *END_OF_MONTH* – Returns the last day of the month, at the end of the day.

Examples:
- DATE_TRANSFORMER(input:encounter_datetime,operation:FORMAT,output_format:yyyy-MM-dd)
- DATE_TRANSFORMER(input:birthdate,operation:ADD,amount:1,unit:YEARS)
- DATE_TRANSFORMER(input:@migration_date,operation:PARSE,input_format:yyyy-MM-dd)
- DATE_TRANSFORMER(input:COALESCE_TRANSFORMER(obs_datetime,encounter_datetime),operation:FORMAT,output_format:yyyy-MM-dd HH:mm:ss)

When `input` is omitted, the field value is transformed. The example below returns the last day of the
month given by the `@year` and `@month` parameters:

```json
{
  "name": "salary_month_end",
  "value": "@year-@month-01",
  "transformer": "DATE_TRANSFORMER(operation:END_OF_MONTH,input_format:yyyy-MM-dd)",
  "dataType": "date"
}
```
