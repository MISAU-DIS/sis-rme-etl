## ETL demos

The demos are small, self-contained ETL configurations that show the main features of the
application. They read from a MySQL/MariaDB server, and most of them also write to it; the
[database engines](#database-engines) demos write to PostgreSQL, SQL Server and Oracle.

### Setting up the demo home

The demo directory is the starting point: it is copied to a local folder, the *demo home*, from
which every demo runs.

**1. Copy the demo directory.** Copy the content of this directory to a folder on your computer,
for example `~/etl-demo`. That folder is the demo home and is used as the `etlRootDirectory` of
every configuration.

```
etl-demo/
├─ app/                    ETL API jar (sisrme-etl-api-1.0.jar) and connectors/ with the connector modules
├─ sh/run.sh               startup script
├─ env.template.properties environment template
├─ env.properties          your environment (copy of the template)
├─ logback.xml             logging configuration
├─ dump-scripts/startup/   SQL scripts run when a configuration starts
│  ├─ src/etl_demo_db.sql  source data shared by all demos
│  └─ dst/                 destination schema of each demo
├─ templates/              configuration templates (connectors demos)
├─ databases/              demos that write to PostgreSQL, SQL Server and Oracle
├─ quick-demo/ ...         one directory per demo, with its conf.json
└─ connectors/             connectors demos (conf/, CSV and JSON files, precompiled data model)
```

**2. Add the application.** Build the ETL API module and copy `sisrme-etl-api-1.0.jar` to the
`app/` directory of the demo home. The Kafka demo also needs the Kafka connector module: copy
`etl-connector-kafka.jar` to `app/connectors/` (see
[Connector modules](../guide/connectors.md#connector-modules)). The database engines demos need the
module of the driver of the engine in the same directory.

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
| [Templates](#reusing-configuration-with-templates) | `etl-conf-with-templates/conf_db.json` | `testing_templates_db` | `etl_demo_templates_db_dst` |
| [Templates with overrides](#reusing-configuration-with-templates) | `etl-conf-with-templates/conf_csv.json` | `testing_templates_csv` | none: writes `output/monthly_payslip_2024_07.csv` |
| [JDBC connector](#connectors) | `connectors/conf/jdbc_connector.json` | `testing_jdbc_connector` | `etl_demo_jdbc_connector_dst` |
| [JDBC connector with child items](#connectors) | `connectors/conf/jdbc_with_child_connector.json` | `testing_jdbc_with_child_connector` | `etl_demo_jdbc_with_child_connector_dst` |
| [CSV connector](#connectors) | `connectors/conf/csv_connector.json` | `testing_csv_connector` | `etl_demo_csv_connector_dst` |
| [JSON connector](#connectors) | `connectors/conf/json_connector.json` | `testing_json_connector` | `etl_demo_json_connector_dst` |
| [Kafka connector](#connectors) | `connectors/conf/kafka_connector.json` | `testing_kafka_connector` | `etl_demo_kafka_connector_dst` |
| [PostgreSQL](#database-engines) | `databases/postgresql.json` | `testing_database_postgresql` | `engineDbUri` |
| [SQL Server](#database-engines) | `databases/sqlserver.json` | `testing_database_sqlserver` | `engineDbUri` |
| [Oracle](#database-engines) | `databases/oracle.json` | `testing_database_oracle` | `engineDbUri` |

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

**To run this demo** set `startupFile="out-of-the-box-transformers/conf.json"` and run `sh/run.sh`. To run it again after changing the destination tables, drop the database `etl_demo_transformers_dst`, the stage database `etl_demo_stage` and the folder `process_status/`.

#### Reusing configuration with templates
A [template](../advanced/templates.md) is a reusable piece of configuration, kept in a file of its own and used by name from any configuration. A template may declare parameters, so that each configuration that uses it supplies only the values that vary. When a configuration needs something the template does not offer, it changes the result of the template with overrides instead of copying it.

In this demo, we will illustrate templates with the *Monthly Payslip* of the [field transformers demo](#exploring-objectdatasource-field-transformers). The source and the destination of the payslip become two templates, used by two configurations:

- [conf_db.json](etl-conf-with-templates/conf_db.json) generates the payslips of August 2024 and writes them to the database `etl_demo_templates_db_dst`, exactly like the transformers demo. It is the simplest use of a template: only the parameters change.
- [conf_csv.json](etl-conf-with-templates/conf_csv.json) generates the payslips of July 2024 and writes them to the CSV file `output/monthly_payslip_2024_07.csv` of the demo home. It uses the same templates, but with overrides: the salary parameters are read from the CSV file [data/salary_parameter.csv](etl-conf-with-templates/data_/salary_parameter.csv) instead of the database table, and the salary scale is written as a text such as `SCALE 5000 to 7500` instead of a key of the `salary_scale` table.

The templates are in [etl-conf-with-templates/templates](etl-conf-with-templates/templates). As the configurations do not set `templatesDir`, the ETL loads every `.json` file of the `templates` folder next to the configuration file.

The image below highlights the templates (1) and the way the first configuration uses them (2).

 ![etl-conf-with-templates](img/etl-conf-with-templates.png)

- (1) The templates [payslip_source](etl-conf-with-templates/templates/payslip_source.json) and [payslip_destination](etl-conf-with-templates/templates/payslip_destination.json). Each template definition has:
  - a) `name`: the name the configurations use to refer to the template; the file that holds it does not matter;
  - b) `parameters`: the names of the values that each configuration must supply. In the body, a parameter is written as `${name}`, and every occurrence is replaced by the value the configuration passes before the configuration element is built;
  - c) `template`: the body, that is, the configuration element itself. Its type is the type of the element that uses the template: the body of `payslip_source` is a `source`, and the body of `payslip_destination` is a destination;
  - d) in `payslip_source`, the parameters `year` and `month` select the month of work in the `joinExtraCondition` of `employer_work_info` (`year = ${year} and month = ${month}`) and feed the fields of `payslip_generator`: `pos` (`${year}*${month} + @id`), `full_month` (`${year}${month}`) and the first and last days of the month (`${year}-${month}-01`). The rest of the source is the one of the transformers demo: the employer, its work information, its salary parameter and the computed fields;
  - e) in `payslip_destination`, the parameters `table` and `connector` give the destination `name` (the table or the file to write) and its `connector`, and the parameter `data_source` names the data source from which the destination takes its values (`"preferredDataSource": ["${data_source}"]`). The body also maps `salary_scale_id` with the PARENT_ON_DEMAND_TRANSFORMER, which finds or creates the salary scale in the destination database; its conditions read the scale bounds from the same data source (`${data_source}.scale_min_value` and `${data_source}.scale_max_value`).
- (2) The item of `conf_db.json` uses the templates in place of a source and a destination:
  - a) `"source": { "template": { ... } }` builds the whole source from `payslip_source`, with `year` `2024` and `month` `08`;
  - b) the destination is built from `payslip_destination`, with `table` `monthly_payslip`, `connector` `dst-db` (the connector of the database `etl_demo_templates_db_dst`) and `data_source` `payslip_generator`, the extraObjectDataSource of the source template;
  - c) nothing else is needed: the configuration only declares its connectors, startup scripts and operations. The result is the payslip of August 2024 in `monthly_payslip`, with the salary scales created on demand in `salary_scale`.

The image below highlights the overrides of the second configuration (3).

 ![etl-conf-with-templates-overrides](img/etl-conf-with-templates-overrides.png)

- (3) The item of `conf_csv.json` uses the same templates with other values and with overrides. An override is declared in `override`, next to `name` and `parameters`, and changes the element built by the template: `path` names a property of that element, `type` says what to do (`OVERRIDE`, `EMPTY`, `ADD_TO_LIST`, `ADD_ALL_TO_LIST`, `UPDATE_ON_LIST` or `DELETE_ON_LIST`), `match` selects an element of a list and `value` is the new content:
  - a) the source template receives `year` `2024` and `month` `07`, so the payslips are those of July 2024;
  - b) the override `DELETE_ON_LIST` on `extraTableDataSource`, with `match` `{ "tableName": "salary_parameter" }`, removes the `salary_parameter` table from the source;
  - c) the override `ADD_TO_LIST` on `extraCsvDataSource` adds an [extraCsvDataSource](../guide/sources.md#extracsvdatasource) named `salary_parameter`, which reads `salary_parameter.csv` through the FILE connector `csv-in` and joins its `id` column with the `salary_scale_id` of the employer. The file has the same values and the same field names as the table, so `payslip_generator` (for example `@base`) and the mappings work unchanged;
  - d) the destination template receives `table` `monthly_payslip_2024_07.csv`, `connector` `csv-out` and the same `data_source`, `payslip_generator`. The connector `csv-out` is a FILE connector whose `uri` is the `output` folder of the demo home. The destination now writes a [CSV file](../guide/destinations.md#csv-files);
  - e) the override `UPDATE_ON_LIST` on `mapping`, with `match` `{ "dstField": "salary_scale_id" }`, replaces the PARENT_ON_DEMAND_TRANSFORMER, which needs the `salary_scale` table, by the column `salary_scale` with the value `SCALE @scale_min_value to @scale_max_value` (for example `SCALE 5000 to 7500`);
  - f) the destination also declares its `fields`, outside the template: a file has no table to take the columns from, so `fields` gives the columns of the CSV file and their order. The two dates are declared with `"dataType": "date"`, so they are written without time.

**To run these demos** set `startupFile="etl-conf-with-templates/conf_db.json"` or `startupFile="etl-conf-with-templates/conf_csv.json"` and run `sh/run.sh`. The CSV file is created in the `output` folder of the demo home; the rows are appended to it, so delete the file before running `conf_csv.json` again from the beginning.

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
- [kafka_connector.json](connectors/conf/kafka_connector.json): publishes the people of the source
  database to the Kafka topic `etl_demo.person` (one enveloped message per person, keyed by `uuid`)
  and, in a second item, receives the topic as a [message stream](../guide/connectors.md#message-streams)
  into `person_message`, keeping the operation, partition and offset of each message. It needs a
  Kafka broker at `localhost:9092` (change the `uri` of the `kafka` connector for another broker)
  and the Kafka connector module in `app/connectors/`. The stream ends after 10 seconds without new
  messages (`streamIdleTimeoutSeconds`). The consumer group `etl-demo-kafka-connector` keeps its
  position in the topic, so a new run only receives the messages published after the last one.

**To run one of these demos** set `startupFile` to its file (for example
`startupFile="connectors/conf/csv_connector.json"`) and run `sh/run.sh`.

#### Database engines
The configurations in [databases](databases) copy the tables of the [simple demo](#simple-etl-process)
from MySQL to another [database engine](../guide/connectors.md#database-engines):
[postgresql.json](databases/postgresql.json), [sqlserver.json](databases/sqlserver.json) and
[oracle.json](databases/oracle.json). Only the destination connector and its startup script change:
the items and the operations are the same as when both databases are MySQL.

**To run one of these demos**:

1. copy the driver module of the engine to `app/connectors/` (for example
   `etl-driver-postgresql.jar`);
2. create an empty database on the server or, on Oracle, a user that can create tables. The user of
   the connection must own the schema, because the startup script creates the tables;
3. in `env.properties`, uncomment the `engineDbUri` of the engine and fill in `engineDbName`,
   `engineDbUserName` and `engineDbUserPassword`;
4. set `startupFile` to the file of the engine (for example `startupFile="databases/postgresql.json"`)
   and run `sh/run.sh`.
