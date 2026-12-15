# Validators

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

Validators can be declared on the configuration root and on each list of [startup scripts](startup-scripts.md).
