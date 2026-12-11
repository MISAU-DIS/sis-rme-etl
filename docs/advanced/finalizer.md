# Finalizer

The *finalizer* is an optional configuration element responsible for executing post-processing tasks after the ETL process has completed. It is typically used to perform cleanup operations, data adjustments, or any additional logic required once all ETL operations have finished.

A finalizer is implemented as a Java class. Currently, the only supported implementation is [SqlProcessFinalizer](../../api/src/main/java/org/openmrs/module/epts/etl/controller/SqlProcessFInalizer.java), which allows execution of SQL statements as part of the finalization step.

To use this finalizer, you must provide the *sqlFinalizerQuery*, which defines the SQL command to be executed. Optionally, you can specify the *connector* where the command runs: the id of a JDBC connector of the [connector catalog](../guide/connectors.md). When *connector* is omitted, the finalizer runs on the `defaultSourceConnector`.

```
{
   ...
   "finalizer":{
      "finalizerFullClassName":"",
      "sqlFinalizerQuery":"",
      "connector":""
   }
   ...
}
```
