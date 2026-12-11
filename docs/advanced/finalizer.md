# Finalizer

The *finalizer* is an optional configuration element responsible for executing post-processing tasks after the ETL process has completed. It is typically used to perform cleanup operations, data adjustments, or any additional logic required once all ETL operations have finished.

A finalizer is implemented as a Java class. Currently, the only supported implementation is [SqlProcessFinalizer](../../api/src/main/java/org/openmrs/module/epts/etl/controller/SqlProcessFInalizer.java), which allows execution of SQL statements as part of the finalization step.

To use this finalizer, you must provide the *sqlFinalizerQuery*, which defines the SQL command to be executed. Optionally, you can specify the database connection to be used through the *connectionToUse* parameter.

Supported values for *connectionToUse* (see [legacy connections](../guide/connectors.md#legacy-connections-srcconninfo-dstconninfo-mainconninfo)):
- *mainConnInfo* – Uses the main application connection
- *srcConnInfo* – Uses the source database connection (default)
- *dstConnInfo* – Uses the destination database connection

If *connectionToUse* is not specified, the finalizer will default to using *srcConnInfo*.

```
{
   ...
   "finalizer":{
      "finalizerFullClassName":"",
      "sqlFinalizerQuery":"",
      "connectionToUse":""
   }
   ...
}
```
