# Templates

Defines a reusable configuration template that can be applied to an ETL item or any of its nested configuration elements. Templates allow common configurations to be reused across different ETL processes, reducing duplication and improving maintainability by parameterizing only the parts that vary, such as extraction conditions, table names, mappings, or filters.

A template is referenced by its **name** and may optionally receive parameters:

```json
{
   "template":{
      "name":"template_name",
      "parameters":{
         "param1":"paramValue1",
         "param2":"paramValue2"
      }
   }
}
```

Templates are defined externally in JSON files and loaded from the configured templates directory.

A template definition follows the structure:

```json
{
   "name":"template_name",
   "parameters":[
      "param1",
      "param2"
   ],
   "template":{
      ...
   }
}
```

Multiple template definitions may be distributed across different JSON files within the templates directory. This allows templates to be organized by purpose or functional area instead of requiring all templates to be maintained in a single file.

For example:

```text
config/
├── migration.json
├── templates/
│   ├── encounter-templates.json
│   ├── obs-templates.json
│   ├── patient-templates.json
│   └── synchronization/
│       └── sync-templates.json
└── sync-child/
    └── ...
```

## Template Storage

The directory from which template files are loaded is controlled by the global **templatesDir** configuration.

```json
{
   "etlConfDir":"/opt/etl/config",
   "templatesDir":"templates"
}
```

The **templatesDir** may be specified as either a relative or absolute filesystem path.

When a relative path is provided, it is resolved relative to **etlConfDir**.

For example:

```json
{
   "etlConfDir":"/opt/etl/config",
   "templatesDir":"shared/templates"
}
```

resolves the templates directory to:

```text
/opt/etl/config/shared/templates
```

When **templatesDir** is an absolute path, that path is used directly.

For example:

```json
{
   "templatesDir":"/opt/shared/etl-templates"
}
```

uses:

```text
/opt/shared/etl-templates
```

regardless of the configured **etlConfDir**.

### Default Template Directory

If **templatesDir** is not specified, the ETL engine uses:

```text
templates
```

as the default templates directory relative to **etlConfDir**.

Therefore:

```json
{
   "etlConfDir":"/opt/etl/config"
}
```

implicitly resolves the templates directory to:

```text
/opt/etl/config/templates
```

If **etlConfDir** is also omitted, the directory containing the main ETL configuration file is used as the configuration root.

For example, given:

```text
/opt/my-etl/
├── migration.json
└── templates/
    ├── common.json
    └── encounters.json
```

and no explicit **etlConfDir** or **templatesDir**, the ETL engine resolves the templates directory as:

```text
/opt/my-etl/templates
```

The effective templates directory can therefore be summarized as:

```text
templatesDir is absolute
        ↓
Use templatesDir directly

templatesDir is relative
        ↓
Resolve from etlConfDir

templatesDir is omitted
        ↓
Use <etlConfDir>/templates

etlConfDir is also omitted
        ↓
Use <main configuration directory>/templates
```

## Template Discovery

During configuration loading, the ETL engine discovers template definitions from the configured templates directory and makes them available by their **name**.

Once loaded, templates are referenced from ETL configurations only by name:

```json
{
   "template":{
      "name":"encounter_to_encounter"
   }
}
```

The configuration using the template does not need to know which physical JSON file contains its definition.

This separation allows template files to be reorganized without requiring changes to every ETL configuration that uses them.

Templates can be applied to any supported configuration element, including but not limited to:

* the root `EtlItemConfiguration`;
* `source` and its data sources;
* each entry of `destinations`;
* `childItemConf`;
* data source configurations;
* mappings;
* other nested configuration elements that support templates.

When a template is applied, its configuration is used to construct the target element and any supplied template parameters are resolved according to the template parameter rules.

## Templates vs. include fragments

Templates and **include fragments** both allow ETL configurations to be distributed across multiple files, but they serve different purposes.

**Templates** provide reusable and optionally parameterized configuration definitions. A template may be referenced multiple times from different parts of one or more ETL configurations.

**include fragments**, on the other hand, is intended to physically split a large ETL configuration into smaller configuration fragments that are assembled during configuration loading.

In general:

* use **templates** when a configuration block is intended to be **reused**;
* use **include fragments** when a configuration is being **split into independently maintained parts**.

Both mechanisms resolve their files from the ETL configuration structure, allowing large ETL processes to remain modular and easier to maintain.

Include fragments are described in [Configuration](../guide/configuration.md#include-fragments).
