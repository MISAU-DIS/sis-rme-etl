# SIS-RME ETL

SIS-RME ETL (`sisrme-etl`) is a generic and extensible ETL (Extract, Transform, Load) engine. It
provides a configurable framework for data migration, transformation and synchronization
workflows across different data sources: relational databases (JDBC), JSON and CSV files, and
other connectors.

The engine can run inside an OpenMRS instance, as an OpenMRS module, or as a stand-alone Java
application.

This project is under active development: some features may be incomplete or change.

## Quick start

Build the project and run a configuration:

```bash
git clone git@github.com:MISAU-DIS/sis-rme-etl.git
cd sis-rme-etl
mvn clean install -DskipTests
java -Dlog.level=INFO -jar api/target/sisrme-etl-api-1.0.jar "path/to/configuration/file.json"
```

A minimal configuration copies a table from one database to another:

```json
{
  "etlRootDirectory": "/var/lib/sisrme-etl",
  "originAppLocationCode": "central",
  "connectors": [
    {
      "id": "source-db",
      "type": "JDBC",
      "uri": "jdbc:mysql://localhost:3306/openmrs",
      "userName": "etl",
      "password": "${sourcePassword}",
      "properties": { "driverClassName": "com.mysql.cj.jdbc.Driver" }
    },
    {
      "id": "destination-db",
      "type": "JDBC",
      "uri": "jdbc:mysql://localhost:3306/openmrs_copy",
      "userName": "etl",
      "password": "${destinationPassword}",
      "properties": { "driverClassName": "com.mysql.cj.jdbc.Driver" }
    }
  ],
  "defaultSourceConnector": "source-db",
  "defaultDestinationConnector": "destination-db",
  "operations": [
    { "operationType": "ETL", "processingBatch": 1000 }
  ],
  "etlItemConfiguration": [
    {
      "configCode": "location",
      "source": { "tableDataSource": { "tableName": "location" } },
      "destinations": [ { "name": "location" } ]
    }
  ]
}
```

`${sourcePassword}` and `${destinationPassword}` are [placeholders](docs/guide/configuration.md#placeholders-),
resolved from the environment. More examples are available in [docs/demo](docs/demo/README.md).

## Core concepts

- An **ETL configuration** (a JSON file) describes one process: the connectors, the operations and
  the ETL items. Configurations can be chained with `childConfigFilePath`.
- An **operation** (for example `ETL`) is a task applied to the ETL items.
- An **ETL item** reads records from one primary **source**, enriches them with additional data
  sources, transforms them and writes them to one or more **destinations**.
- **Connectors** are the endpoints (databases, folders, ...) used by sources and destinations.

## Architecture

SIS-RME ETL is implemented in Java and follows the OpenMRS module architecture. Its core functionality resides at the API level, enabling it to run both as part of an OpenMRS instance or as a stand-alone application.

At the highest level of the sisrme-etl architecture is the **ETL execution**, which represents a collection of operations executed together to achieve a specific objective.

![eptssync_arquitecture](docs/Eptssync_Arquitecture.png)

From a code perspective, the execution starts in the
[ProcessStarter](api/src/main/java/org/openmrs/module/epts/etl/controller/ProcessStarter.java). It receives
one or more configuration files (the command-line arguments, or the comma-separated list in the global property
`eptsetl.startupFile` when the ETL runs inside OpenMRS) and creates one
[ProcessController](api/src/main/java/org/openmrs/module/epts/etl/controller/ProcessController.java) for each of
them. Every ProcessController is started on its own thread pool, so **several processes run in parallel**, for
example a migration and a synchronization. The ProcessStarter waits until all of them finish, and a stop request
is passed to every running process.

A process can name the next one with `childConfigFilePath`. When it finishes, the ProcessStarter loads that
configuration and starts a new ProcessController for it, so the processes of a chain run in sequence while other
chains keep running in parallel. A dynamic configuration is started by the
[DynamicProcessStarter](api/src/main/java/org/openmrs/module/epts/etl/controller/DynamicProcessStarter.java), which
runs one process for each source it discovers, one after the other (see
[Dynamic source configuration](docs/advanced/dynamic-src-conf.md)). Static and dynamic configurations cannot be
started together.

The ETL execution and its operations are defined through a JSON configuration file. This file contains all the information required to execute the workflow.

The process configuration is mapped to the [EtlConfiguration](api/src/main/java/org/openmrs/module/epts/etl/conf/EtlConfiguration.java) class, while each operation is mapped to the [EtlOperationConfig](api/src/main/java/org/openmrs/module/epts/etl/conf/EtlOperationConfig.java) class.

Inside a process, each operation is handled by an
[OperationController](api/src/main/java/org/openmrs/module/epts/etl/controller/OperationController.java). The
operations listed in the configuration start in parallel, and an operation declared as `child` of another starts
when its parent finishes.

By default, each operation is applied to all configured root items. An operation can restrict that scope through an ETL-item whitelist and/or blacklist. The items are defined using the [EtlItemConfiguration](api/src/main/java/org/openmrs/module/epts/etl/conf/EtlItemConfiguration.java), which specifies the rules for extraction, transformation, and loading.

For each item, the OperationController creates an [Engine](api/src/main/java/org/openmrs/module/epts/etl/engine/Engine.java); the items are processed in sequence or in parallel according to the operation `processingMode`. The Engine manages the execution lifecycle of the item and monitors one or more [TaskProcessor](api/src/main/java/org/openmrs/module/epts/etl/processor/TaskProcessor.java)s, which perform the extraction, transformation and loading on the threads defined by the operation `parallelProcessingStrategy`.

The interaction between these core components is illustrated in the diagram below.

![how-the-process-is-performed](docs/how-the-process-is-performed.png)

The editable source of the diagram is [how-the-process-is-performed.svg](docs/how-the-process-is-performed.svg).

## Documentation

### Guide

| Document | Content |
|---|---|
| [Configuration](docs/guide/configuration.md) | Structure of the configuration file, root properties, placeholders, default field values, include fragments, validation at startup |
| [Connectors](docs/guide/connectors.md) | Connector catalog, JDBC settings and connection pool, binary log, ETL state connection, legacy connections |
| [Operations](docs/guide/operations.md) | Operation types and properties, item selection, parallel processing |
| [ETL items and sources](docs/guide/sources.md) | ETL items and child items; JDBC, JSON and CSV sources; parents, unique keys, auxiliary tables; expansion and additional data sources; `@param` parameters |
| [Destinations](docs/guide/destinations.md) | Destination model, JDBC and file destinations, mappings, primary keys, conflicts, updating identified records |
| [Field transformers](docs/guide/transformers.md) | Reference of the transformers (`FAST_SQL_TRANSFORMER`, `MAPPING_TRANSFORMER`, `PARENT_ON_DEMAND_TRANSFORMER`, ...) |
| [Conditions](docs/guide/conditions.md) | `applyCondition` syntax and `ETL_CONF_CHECK` |
| [Running the ETL](docs/guide/running.md) | Build, standalone execution, OpenMRS module and global properties, root directory, process templates |

### Advanced topics

| Document | Content |
|---|---|
| [Templates](docs/advanced/templates.md) | Reusable, parameterized configuration blocks |
| [Validators](docs/advanced/validators.md) | Checks executed when the configuration starts |
| [Startup scripts](docs/advanced/startup-scripts.md) | SQL scripts executed when the configuration starts, bound to one database |
| [External data sources](docs/advanced/external-data-sources.md) | Remote data copied into local tables |
| [Data model](docs/advanced/data-model.md) | Precompiled POJOs and schema metadata |
| [Operation tuning](docs/advanced/operation-tuning.md) | Resuming finished items, counting with extra data sources, quick status check, intro mode, OpenMRS index processor |
| [Dynamic configuration](docs/advanced/dynamic-src-conf.md) | Expanding one configuration per record of a table (`dynamicSrcConf`) |
| [Finalizer](docs/advanced/finalizer.md) | Tasks executed after the process completes |

### Other

- [Migration from the legacy format](docs/migration-from-legacy.md) – `srcConf`/`dstConf` and the
  other renamed elements.
- [Design notes](docs/design/) – architecture decisions of the connector, resource and destination
  models.
