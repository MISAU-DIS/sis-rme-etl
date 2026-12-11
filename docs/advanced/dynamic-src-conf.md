# Dynamic configuration (`dynamicSrcConf`)

This parameter enables dynamic generation of the *EtlConfiguration*. In this context, "dynamic" refers to the ability to derive configuration parameters from records stored in a database table, allowing multiple configurations to be produced from a single JSON definition.

With this approach, the configuration file acts as a template, which is expanded at runtime using data retrieved from the specified table. This is particularly useful when working with multiple source databases or environments, where the same ETL logic must be executed repeatedly with different input parameters.

For example, database connection details can be stored in a table (e.g., *src_database*), and each record can be used to generate and execute a distinct ETL configuration.

The basic structure of this parameter is shown below:

```
{
...
	"dynamicSrcConf":{
		"tableName":"",
		"extraConditionForExtract":"",
		"auxExtractTable":[
		
		  ]
		}
...
}
```

- *tableName*: The name of the database table that serves as the source for dynamic configuration generation.
- *extraConditionForExtract*: An optional SQL condition appended to the extraction query when retrieving records from the dynamic source table.
- *auxExtractTable*: An optional list of additional tables used to enrich or filter the extraction process (see [auxExtractTable](../guide/sources.md#auxiliary-extraction-tables-auxextracttable)). These tables can be joined to introduce extra conditions or act as supplementary data sources.
