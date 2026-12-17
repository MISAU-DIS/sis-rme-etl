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
A field transformer computes the value of a field during the transformation. As detailed [here](../guide/transformers.md), the transformers are written in the compact form `TRANSFORMER_NAME(parameters)`, and several of them are available out of the box. Transformers can appear in two places of an ETL item configuration: in the fields of an [extraObjectDataSource](../guide/sources.md#extraobjectdatasource), where each field value is computed by a transformer, and in the `mapping` of a destination, where the value of a destination field is computed by a transformer.

In this demo, we will illustrate both places: an "extraObjectDataSource" whose field values are computed with transformers, and a destination mapping that uses a transformer.

Imagine we want to generate a *Monthly Payslip* from the data in the source tables "employer", "employer_work_info" and "salary_parameter". Each payslip must also be linked to a *salary scale*, a band of 2500 that contains the salary earned that month. The destination database has two tables: "monthly_payslip", which stores the payslips, and "salary_scale" (id, min_value, max_value), which stores the scales and is filled on demand. The image below shows the involved tables and the result we want to accomplish.

 ![img](img/payslip.png)

Now, let's define the transformation rules. Our main source table is "employer", and the destination table is "monthly_payslip". The image below highlights the relevant aspects of the transformers: (1) to (6) are fields of the "extraObjectDataSource" named "payslip_generator", from which "monthly_payslip" takes its values, and (7) is a mapping of the destination. The [configuration file](out-of-the-box-transformers/conf.json) uses the same transformers to produce the other values the payslip needs, such as the last day of the salary month (`salary_month_end`) and the bounds of the salary scale (`scale_min_value` and `scale_max_value`).

 ![transformation-with-transformers](img/out-of-box-transformers.png)

Let's explain each transformer present on the configuration:
- (1) pos: here we use the **ARITHMETIC_TRANSFORMER**, which evaluates arithmetic expressions, with named parameters. The expression `@year*@month + @id` is given in `input`, and `on_error:ABORT_PROCESS` stops the process if the expression cannot be evaluated. The parameters @year and @month are picked from the configuration params and @id from the main source table. As "pos" is the primary key of the destination, the computed value is kept as the key of the record. Other values for `on_error` are MARK_RECORD_AS_FAILED, LOG, SET_TO_NULL and USE_DEFAULT (with `default_value`), as used by `scale_min_value` in the configuration file;
- (2) full_month: here we use the **SIMPLE_VALUE_TRANSFORMER**, which assigns constant values or values from parameters. Note that the transformer is omitted, since it is used by default; the value `@year@month` gives, for example, `202408`;
- (3) salary_month_start: here we use the **DATE_TRANSFORMER**, which parses, formats and shifts dates. The input `@year-@month-01` is parsed with `input_format:yyyy-MM-dd`, and the operation START_OF_MONTH returns the first day of the salary month. The field `salary_month_end` uses END_OF_MONTH to get the last day;
- (4) full_name: here we use the **STRING_TRANSFORMER**, which transforms values with string methods, to change the name to upper case. Note that the value we want to transform is put within the "()", and the expression must invoke a method that returns a value; otherwise, an exception will occur;
- (5) salary: here we use the **ARITHMETIC_TRANSFORMER** again, now with a single parameter, which is the expression (`@worked_days*@base`);
- (6) uuid: here we use the **FAST_SQL_TRANSFORMER**, which takes the value from a SQL query (first column of the first row). The query `select uuid()` generates a unique identifier for the payslip. As no connector is given, the query runs on the connector of the record being read;
- (7) salary_scale_id: here the transformer is used in a destination mapping. The **PARENT_ON_DEMAND_TRANSFORMER** finds a parent record in the destination and returns its key, creating the record when it does not exist. It looks in "salary_scale" for the scale whose bounds match `payslip_generator.scale_min_value` and `payslip_generator.scale_max_value` (`on_demand_check_condition`), creates it with `min_value` and `max_value` when no scale matches, and returns its id. `source_connector:dst-db` makes the lookup use the destination database, where "salary_scale" lives. The transformers (1) to (6) can also be used in destination mappings, as shown in the next section.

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
