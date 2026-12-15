## ETL demos

The demos are small, self-contained ETL configurations that show the main features of the
application. They all run against a MySQL/MariaDB server, but the configurations can be adapted to
any of the supported databases (PostgreSQL, Oracle, SQL Server).

### Setting up the demo home

The demo directory is the starting point: it is copied to a local folder, the *demo home*, from
which every demo runs.

**1. Copy the demo directory.** Copy the content of this directory to a folder on your computer,
for example `~/etl-demo`. That folder is the demo home and is used as the `etlRootDirectory` of
every configuration.

```
etl-demo/
├─ app/                    ETL API jar (sisrme-etl-api-1.0.jar)
├─ sh/run.sh               startup script
├─ env.template.properties environment template
├─ env.properties          your environment (copy of the template)
├─ logback.xml             logging configuration
├─ dump-scripts/startup/   SQL scripts run when a configuration starts
│  ├─ src/etl_demo_db.sql  source data shared by all demos
│  └─ dst/                 destination schema of each demo
├─ templates/              configuration templates (connectors demos)
├─ quick-demo/ ...         one directory per demo, with its conf.json
└─ connectors/             connectors demos (conf/, CSV and JSON files, precompiled data model)
```

**2. Add the application.** Build the ETL API module and copy `sisrme-etl-api-1.0.jar` to the
`app/` directory of the demo home.

**3. Create the environment.** Copy `env.template.properties` to `env.properties` and edit it:

- set `dbHost`, `dbPort`, `dbUserName` and `dbUserPassword` for your database server;
- choose the demo to run by uncommenting one `startupFile` line. All the available configurations
  are listed in the template, commented.

```properties
#startupFile="quick-demo/conf.json"
startupFile="etl-with-transformation/conf.json"
#startupFile="etl-with-query-data-source/conf.json"
```

Every configuration reads its values (server, credentials, databases, processing settings) from
this file through `${...}` [placeholders](../guide/configuration.md#placeholders-).

**4. Run.** Start the selected demo with the startup script:

```bash
sh ~/etl-demo/sh/run.sh
```

The script reads `env.properties`, uses the folder that contains `sh/` as the demo home and runs the
configuration named by `startupFile`. To move to another demo, change `startupFile` and run the
script again. When running from an IDE, pass the same values as JVM options:
`-Detl.env.file=<home>/env.properties -DetlRootDir=<home>` and the configuration file as argument.

### Databases used by the demos

- **Source**: all the demos read from the same database, `etl_demo_db` (`srcDb` in the
  environment). It is created and filled by
  [dump-scripts/startup/src/etl_demo_db.sql](dump-scripts/startup/src/etl_demo_db.sql), declared in
  the `startupScripts` of every configuration. The script only creates what is missing, so the data
  already present is kept on each run.
- **Stage**: all the demos share the stage database `etl_demo_stage` (`stageDb`). Each configuration
  has its own `originAppLocationCode` (for example `testing_etl_with_transformation`), which keeps
  the stage records of the demos apart.
- **Destination**: each configuration writes to a database of its own, created by the connection
  (`createDatabaseIfNotExist=true` in `dbUrlOptions`) and prepared by its script in
  `dump-scripts/startup/dst/`. Running one demo never touches the results of another.

| Demo | Configuration | originAppLocationCode | Destination database |
|---|---|---|---|
| [Simple ETL process](#simple-etl-process) | `quick-demo/conf.json` | `testing_quick_demo` | `etl_demo_quick_dst` |
| [ETL with transformation](#etl-with-transformation-denormalization-example) | `etl-with-transformation/conf.json` | `testing_etl_with_transformation` | `etl_demo_transformation_dst` |
| [Query data source](#etl-with-transformation-using-query-datasource) | `etl-with-query-data-source/conf.json` | `testing_etl_with_query_data_source` | `etl_demo_query_data_source_dst` |
| [Extraction rules](#using-complex-extraction-queries) | `extraction-rules/conf.json` | `testing_etl_with_extraction_rules` | `etl_demo_extraction_rules_dst` |
| [The power of parameters](#the-power-of-parameters) | `the-power-of-parameters/conf.json` | `testing_etl_with_parameters` | `etl_demo_parameters_dst` |
| [Field transformers](#exploring-objectdatasource-field-transformers) | `out-of-the-box-transformers/conf.json` | `testing_etl_with_transformers` | `etl_demo_transformers_dst` |
| [JDBC connector](#connectors) | `connectors/conf/jdbc_connector.json` | `testing_jdbc_connector` | `etl_demo_jdbc_connector_dst` |
| [JDBC connector with child items](#connectors) | `connectors/conf/jdbc_with_child_connector.json` | `testing_jdbc_with_child_connector` | `etl_demo_jdbc_with_child_connector_dst` |
| [CSV connector](#connectors) | `connectors/conf/csv_connector.json` | `testing_csv_connector` | `etl_demo_csv_connector_dst` |
| [JSON connector](#connectors) | `connectors/conf/json_connector.json` | `testing_json_connector` | `etl_demo_json_connector_dst` |

The progress of each run is kept in the stage database and in `process_status/` in the demo home.
A demo that has finished is not processed again. To run the demos again from the beginning, drop
the destination databases and `etl_demo_stage`, and empty `process_status/`; the source database
can be kept.

#### Simple ETL process
This example shows the basic ETL process where the records from one database are copied to the destination database. There is no transformation between the two sides: the source and destination structures are the same. The process is based on [this configuration file](quick-demo/conf.json), which copies the tables `office_type`, `office`, `person` and `address`.

![quick-demo-data-model](img/datamodel.png)

**To run this demo** set `startupFile="quick-demo/conf.json"` and run `sh/run.sh`.

#### ETL with transformation (Denormalization example)
This example demonstrates how to perform a transformation on the ETL process. The transformation is needed when there are differences between the source table and destination table or if there are multiple data sources to one destination. We want to bring together data from two tables. The process is based on [this configuration file](etl-with-transformation/conf.json). This is a basic example showing the denormalization process of two related tables into one table.
Let's take a look at the configuration file. We will be focused on "etlItemConfiguration". In below image we represent in the left the data model of source and destination database.

 ![etl-transformation](img/transformation_configuration.png)

- (1) In this configuration we defined the **person** table as the main source table. Because we also want data from the **address** table, we added it to the list of "extraTableDataSource". Note the use of "INNER" on joinType. This means that only "person" with "address" will be picked up.
- (2) In the "destinations" we highlighted the "mapping". Here we map only the fields on the destination table which cannot be automatically mapped, namely: "person_uuid", "person_creation_date", "address_uuid" and "address_creation_date". There is no need to map the other fields since they can be automatically mapped.
- (3) Note that for each mapping there is "srcField" and "dstField". Each mapping is associated with a datasource which can be specified using "dataSourceName" field; note that we have two data sources, "person" and "address" and we map their fields accordingly.
- (4) It's possible to omit the "dataSourceName" field as long as it is specified next to the "srcField" field, like **srcField="address.uuid"**.
- (5) Note that we added the field "creation_date" on the "ignorableFields" because we do not want to include it on the transformation as it has default value on destination table which is CURRENT_TIMESTAMP.

**To run this demo** set `startupFile="etl-with-transformation/conf.json"` and run `sh/run.sh`.

#### ETL with transformation (Using query datasource)
This example demonstrates how to perform a transformation on the ETL process using a sql query as additional data source. This example is similar to the previous one since the data models are the same, but in this case we will be using "extraQueryDataSource" instead of "extraTableDataSource". Note that sometimes we can use both in some cases. The process is based on [this configuration file](etl-with-query-data-source/conf.json).
Let's take a look at the configuration file. We will be focused on "etlItemConfiguration".

 ![etl-transformation](img/transformation_with_query.png)

- (1) In this configuration we defined the **person** table as the main source table. Because we need additional data from another table, we added an "extraQueryDataSource" to allow the querying of address data. Note that in some cases we may need to use multiple queries and in that case we can add as many "extraQueryDataSource" as we need.
- (2) The query we are using here is a very simple one, as it only queries from one table. Note that we are using a parameter called "id" for person_id; this parameter will be picked up from the main src object, in this case the person table.
- (3) In the "destinations" we highlighted the "mapping". Here we map only the fields on the destination table which cannot be automatically mapped, namely: "person_uuid", "person_creation_date". There is no need to map the other fields since they can be automatically mapped. Note that here we put the datasource name next to the srcField instead of using the "dataSourceName" attribute. This is merely illustrative, as there was no need to specify the datasource since the fields *uuid* and *creation_date* appear only in one datasource, which is *person*.

**NOTE** that for complex and huge queries you can use "script" instead of "query" attribute on "extraQueryDataSource". The scripts must be placed on "$etlRootDirectory/dump-scripts".

**To run this demo** set `startupFile="etl-with-query-data-source/conf.json"` and run `sh/run.sh`.

#### Using complex extraction queries
Sometimes there is a need to use complex queries to define extraction rules. The below example illustrates the ETL configuration where additional rules are used for extraction. It is based on [this configuration file](extraction-rules/conf.json). Let's take a look at the database model and the complex extraction configuration. Take a look at the img below.

 ![etl-transformation](img/extraction_rules.png)

Here the extra extraction rules are defined by two elements: the "auxExtractTable" and "extraConditionForExtract".

- (1) The "auxExtractTable" is a list of tables which helps to add conditions from other tables related to the main table. In this example, the main table is "person" and we want to add an extra extract condition from the table "office". So we listed it as a "auxExtractTable". Note that from the data model there is "joinFields" between the two tables as the "person" table has foreign reference to the "office" table. In case there is no relationship defined from the data model the "joinFields" could be specified manually (see [auxExtractTable configuration](../guide/sources.md#auxiliary-extraction-tables-auxextracttable)).
- (2) Within the "auxExtractTable" we can include additional joining conditions using the attribute "joinExtraCondition". In our example we want to extract only people which are allocated to an annexed office.
- (3) We can also add extra extract condition which does not use auxiliary extracting tables; the attribute "extraConditionForExtract" allows a generic way to include extra condition for extraction in an ETL process. In our example we want to extract only people which are not present in the destination table, which is etl_demo_extraction_rules_dst.person_data.

**To run this demo** set `startupFile="extraction-rules/conf.json"` and run `sh/run.sh`.

#### The power of parameters
Parameters allow users to pass dynamic values to queries within the ETL item configuration. As detailed [here](../guide/sources.md#parameters-in-sql-param), parameters can be utilized in four contexts: (1) as a SELECT field, (2) in a COMPARISON clause, (3) in an "IN" clause, and (4) as a DB RESOURCE.

In this demo, we will illustrate the versatility of parameters with an example that covers nearly all the contexts mentioned above.

Imagine we want to compare the record counts between tables from two databases, the demo source database and the destination database of this demo. Both contain three tables: "office", "person" and "address". The image below depicts the data model for these databases.

 ![data-model](img/power_of_parameters_data_model.png)

To iterate through all the tables in the data model, the source database has an auxiliary table called "system_table". This table lists all the tables we want to check and specifies the unique identifier field for each table, which serves as the join field between the source and destination tables. This example assumes a simple scenario where the unique key is composed of a single field. If the unique key comprised multiple fields, we might need to include additional columns for the unique key fields.

Additionally, the destination database has a table ("table_info") to store the verification results. Its startup script loads the destination tables with fewer records than the source, so that the counts differ.

Now, let's define the transformation rules. Our main source table is "system_table", and the destination table is "table_info". The image below highlights the use of parameters.

 ![etl-conf-file](img/etl_with_parameters.png)

In this ETL we have "system_table" as the main source table. Our destination table is "table_info". We are using two "extraQueryDataSource" to extract the count from the source table and destination table. Note that for each record from the "system_table" we use the field "table_name" as parameter to "extraQueryDataSource". Let's explain each parameter present on the queries:
- (1) originAppLocationCode: here we use a parameter as a SELECT field; the value for this parameter is present on the configuration fields (highlighted field);
- (2) table_name: here the parameter is used again as a SELECT field; the value will be picked up from the main source table. We intentionally put this field here in the "extraQueryDataSource" just for illustration, since this field is present on the main source table and will be automatically mapped.
- (3) table_name: here the parameter is used in a context of DB_RESOURCE which is a table resource;
- (4) table_name: again here the parameter is used in a context of DB_RESOURCE, qualified by the destination database;
- (5) and (6) unique_key_field: here the parameter is used as DB_RESOURCE of type field.

**To run this demo** set `startupFile="the-power-of-parameters/conf.json"` and run `sh/run.sh`.

#### Exploring ObjectDataSource Field Transformers
As explained [here](../guide/sources.md#extraobjectdatasource), an ObjectDataSource adds an object as an extra data source. This demo uses a simple ObjectDataSource without a custom object fields generator: the value of each field is fixed and computed with a [field transformer](../guide/transformers.md). Every transformer is written in its compact form, `TRANSFORMER_NAME(parameters)`. The demo uses these out-of-the-box transformers:
 - [ARITHMETIC_TRANSFORMER](../guide/transformers.md#arithmetic_transformer), which evaluates arithmetic expressions;
 - [STRING_TRANSFORMER](../guide/transformers.md#string_transformer), which transforms values with string methods;
 - [DATE_TRANSFORMER](../guide/transformers.md#date_transformer), which parses, formats and shifts dates;
 - [FAST_SQL_TRANSFORMER](../guide/transformers.md#fast_sql_transformer), which takes the value from a SQL query;
 - [PARENT_ON_DEMAND_TRANSFORMER](../guide/transformers.md#parent_on_demand_transformer), which finds a parent record in the destination, creating it when it does not exist, and returns its key;
 - [SIMPLE_VALUE_TRANSFORMER](../guide/transformers.md#simple_value_transformer), which assigns a value directly; it is used by default when no transformer is given.

The demo generates a *Monthly Payslip* from the source tables `employer`, `employer_work_info` and `salary_parameter`. Each payslip is linked to a *salary scale*, a band of 2500 that contains the salary earned that month. The destination tables are:
- `salary_scale` (`id`, `min_value`, `max_value`), filled on demand;
- `monthly_payslip` (`pos`, `full_month`, `salary_month_start`, `salary_month_end`, `full_name`, `scale`, `base`, `worked_days`, `salary`, `salary_scale_id`, `uuid`).

The image below shows the involved tables and the result we want to accomplish.

![img](img/payslip.png)

We will be using [this configuration file](out-of-the-box-transformers/conf.json). The items below describe its "source" and "destinations".

![transformation-with-transformers](img/out-of-box-transformers.png)

The source adds an "extraObjectDataSource" named "payslip_generator", and the destination `monthly_payslip` takes its values from it (`preferredDataSource`). Each field of the object has a transformer:

```json
{
  "name": "payslip_generator",
  "objectFields": [
    {
      "name": "pos",
      "transformer": "ARITHMETIC_TRANSFORMER(input:@year*@month + @id,on_error:ABORT_PROCESS)",
      "dataType": "int"
    },
    {
      "name": "full_month",
      "value": "@year@month"
    },
    {
      "name": "salary_month_start",
      "value": "@year-@month-01",
      "transformer": "DATE_TRANSFORMER(operation:START_OF_MONTH,input_format:yyyy-MM-dd)",
      "dataType": "date"
    },
    {
      "name": "salary_month_end",
      "value": "@year-@month-01",
      "transformer": "DATE_TRANSFORMER(operation:END_OF_MONTH,input_format:yyyy-MM-dd)",
      "dataType": "date"
    },
    {
      "name": "full_name",
      "transformer": "STRING_TRANSFORMER(input:(full_name).toUpperCase())"
    },
    {
      "name": "salary",
      "transformer": "ARITHMETIC_TRANSFORMER(@worked_days*@base)"
    },
    {
      "name": "scale_min_value",
      "transformer": "ARITHMETIC_TRANSFORMER(input:floor(@worked_days*@base/2500)*2500,on_error:USE_DEFAULT,default_value:0)"
    },
    {
      "name": "scale_max_value",
      "transformer": "ARITHMETIC_TRANSFORMER(floor(@worked_days*@base/2500)*2500+2500)"
    },
    {
      "name": "uuid",
      "transformer": "FAST_SQL_TRANSFORMER(select uuid())"
    }
  ]
}
```

- **pos**: **ARITHMETIC_TRANSFORMER** with named parameters. The expression `@year*@month + @id` is given in `input`, and `on_error:ABORT_PROCESS` stops the process if it cannot be evaluated. `@year` and `@month` come from the configuration params and `@id` from the main source record. `dataType` converts the result to an integer. As "pos" is the primary key of the destination, the computed value is kept as the key of the record.
- **full_month**: **SIMPLE_VALUE_TRANSFORMER**. The transformer is omitted because it is detected automatically. It assigns constant values or values from parameters, here `@year@month` (for example `202408`).
- **salary_month_start** and **salary_month_end**: **DATE_TRANSFORMER**. The value `@year-@month-01` is parsed with `input_format:yyyy-MM-dd`, and the operations `START_OF_MONTH` and `END_OF_MONTH` return the first and the last day of the salary month (for example `2024-08-01` and `2024-08-31`).
- **full_name**: **STRING_TRANSFORMER** changes the name to upper case: `STRING_TRANSFORMER(input:(full_name).toUpperCase())`. The value to transform goes within "()", and the expression must call a method that returns a value; otherwise, an exception occurs.
- **salary**: **ARITHMETIC_TRANSFORMER** with a single parameter, which is the expression (`@worked_days*@base`).
- **scale_min_value** and **scale_max_value**: the bounds of the salary scale, computed with **ARITHMETIC_TRANSFORMER**. The lower bound uses named parameters with `on_error:USE_DEFAULT,default_value:0`, so it falls back to 0 when the expression cannot be evaluated. The upper bound uses the single-parameter form. These fields are not written to `monthly_payslip`; they are used to find the salary scale.
- **uuid**: **FAST_SQL_TRANSFORMER** runs `select uuid()` and keeps the first column of the first row. As no connector is given, the query runs on the connector of the record being read.

The destination `monthly_payslip` adds one mapping for `salary_scale_id`:

```json
{
  "name": "monthly_payslip",
  "preferredDataSource": [
    "payslip_generator"
  ],
  "mapping": [
    {
      "dstField": "salary_scale_id",
      "transformer": "PARENT_ON_DEMAND_TRANSFORMER(salary_scale,source_connector:dst-db,on_demand_check_condition:min_value = payslip_generator.scale_min_value and max_value = payslip_generator.scale_max_value,min_value:payslip_generator.scale_min_value,max_value:payslip_generator.scale_max_value)"
    }
  ]
}
```

**PARENT_ON_DEMAND_TRANSFORMER** looks in `salary_scale` for the scale whose bounds match `scale_min_value` and `scale_max_value` (`on_demand_check_condition`). When no scale matches, it creates one with `min_value` and `max_value` taken from the object, and returns its `id`. `source_connector:dst-db` makes the lookup use the destination database, where `salary_scale` lives. This transformer is placed in the destination mapping because it creates a record in the destination.

##### Using the same transformers in destination mappings
This demo applies the transformers to the fields of an ObjectDataSource, but the same transformers can be used directly in the `mapping` of a destination, without the ObjectDataSource. The destination below fills the same fields of `monthly_payslip`, taking the values straight from the source records and the configuration params:

```json
{
  "name": "monthly_payslip",
  "mapping": [
    {
      "dstField": "pos",
      "transformer": "ARITHMETIC_TRANSFORMER(input:@year*@month + @id,on_error:ABORT_PROCESS)"
    },
    {
      "dstField": "full_month",
      "srcValue": "@year@month"
    },
    {
      "dstField": "salary_month_start",
      "srcValue": "@year-@month-01",
      "transformer": "DATE_TRANSFORMER(operation:START_OF_MONTH,input_format:yyyy-MM-dd)"
    },
    {
      "dstField": "salary_month_end",
      "srcValue": "@year-@month-01",
      "transformer": "DATE_TRANSFORMER(operation:END_OF_MONTH,input_format:yyyy-MM-dd)"
    },
    {
      "dstField": "full_name",
      "transformer": "STRING_TRANSFORMER(input:(full_name).toUpperCase())"
    },
    {
      "dstField": "salary",
      "transformer": "ARITHMETIC_TRANSFORMER(@worked_days*@base)"
    },
    {
      "dstField": "uuid",
      "transformer": "FAST_SQL_TRANSFORMER(select uuid())"
    },
    { ... }
  ]
}
```

In a mapping, the value that a transformer receives when it has no `input` is `srcValue`, and the destination field type defines the type of the result, so `dataType` is not needed. The `salary_scale_id` mapping (`{ ... }`) works the same way as in the demo; its conditions must then reference fields of a data source that holds the scale bounds, such as a source field or an ObjectDataSource.

**To run this demo** set `startupFile="out-of-the-box-transformers/conf.json"` and run `sh/run.sh`. To run it again after changing the destination tables, drop the database `etl_demo_transformers_dst`, the stage database `etl_demo_stage` and the folder `process_status/`.

#### Connectors
The configurations in [connectors/conf](connectors/conf) show reading from and writing to different
[connectors](../guide/connectors.md). They use the operation templates in [templates](templates)
(selected by `dataModelType`) and the precompiled data model in `connectors/database-model`
(see [Data model](../advanced/data-model.md)).

- [jdbc_connector.json](connectors/conf/jdbc_connector.json): joins `person` and `address` from the
  source database into `person_data`.
- [jdbc_with_child_connector.json](connectors/conf/jdbc_with_child_connector.json): copies `person`,
  creating the referenced `office` on demand (`PARENT_ON_DEMAND_LOAD_WITH_DEFAULTS_TRANSFORMER`), and
  fills `person_data`; a child item copies each person's `address` and patches the `person_data`
  record with the address (`identifiedRecordAction: PATCH_UPDATE`).
- [csv_connector.json](connectors/conf/csv_connector.json): reads people and addresses from the CSV
  files in `connectors/data_/csv` and builds `person_data`, the second item patching the record
  created by the first.
- [json_connector.json](connectors/conf/json_connector.json): reads people with their nested address
  from `connectors/data_/json/person_data.json`, creating each office on demand from the name in the
  file.

**To run one of these demos** set `startupFile` to its file (for example
`startupFile="connectors/conf/csv_connector.json"`) and run `sh/run.sh`.
