# Templates

Defines a reusable configuration template that can be applied to an ETL item or any of its nested configuration elements. Templates allow common configurations to be reused across different ETL processes, reducing duplication and improving maintainability by parameterizing only the parts that vary, such as extraction conditions, table names, mappings, or filters.

A template is referenced by its **name** and may optionally receive parameters:

```json
{
  "template": {
    "name": "template_name",
    "parameters": {
      "param1": "paramValue1",
      "param2": "paramValue2"
    }
  }
}
```

Templates are defined externally in JSON files and loaded from the configured templates directory.

A template definition follows the structure:

```json
{
  "name": "template_name",
  "parameters": [
    "param1",
    "param2"
  ],
  "template": { ... }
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
  "etlConfDir": "/opt/etl/config",
  "templatesDir": "templates"
}
```

The **templatesDir** may be specified as either a relative or absolute filesystem path.

When a relative path is provided, it is resolved relative to **etlConfDir**.

For example:

```json
{
  "etlConfDir": "/opt/etl/config",
  "templatesDir": "shared/templates"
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
  "templatesDir": "/opt/shared/etl-templates"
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
  "etlConfDir": "/opt/etl/config"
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
  "template": {
    "name": "encounter_to_encounter"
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

## Template overrides

A template reference may change the element built by the template with `override`, a list declared
next to `name` and `parameters`. Each override has:

- `path`: the property to change, relative to the element built by the template (for example
  `extraTableDataSource` or `source.tableDataSource.extraConditionForExtract`). A list in the
  middle of the path must hold a single element;
- `type`: what to do:
  - `OVERRIDE`: replaces the property with `value`;
  - `EMPTY`: sets the property to `null`;
  - `ADD_TO_LIST`: adds `value` to a list property;
  - `ADD_ALL_TO_LIST`: adds every element of the array `value` to a list property;
  - `UPDATE_ON_LIST`: replaces the element of a list selected by `match` with `value`;
  - `DELETE_ON_LIST`: removes the element of a list selected by `match`;
- `match`: the properties and values that select an element of a list;
- `value`: the new content, written like the configuration element it replaces or adds. It may use
  the parameters of the template (`${name}`).

For example, the reference below builds a source from `payslip_source`, removes its
`salary_parameter` table and adds a CSV data source in its place:

```json
"source": {
  "template": {
    "name": "payslip_source",
    "parameters": {
      "year": "2024",
      "month": "07"
    },
    "override": [
      {
        "path": "extraTableDataSource",
        "type": "DELETE_ON_LIST",
        "match": {
          "tableName": "salary_parameter"
        }
      },
      {
        "path": "extraCsvDataSource",
        "type": "ADD_TO_LIST",
        "value": { ... }
      }
    ]
  }
}
```

The overrides are applied after the template, and after the base template it extends (see below),
has been built.

## Extending templates

A template may extend another template with `extends`. The extending template reuses the whole
content of the base template and declares only what it adds, so that a family of similar
configurations shares one definition.

```json
{
  "name": "template_name",
  "extends": {
    "name": "base_template_name",
    "parameters": {
      "base_param1": "${param1}",
      "base_param2": "fixedValue"
    },
    "override": [ ... ]
  },
  "parameters": [
    "param1",
    "param2"
  ],
  "template": { ... }
}
```

- `extends.name`: the base template.
- `extends.parameters`: the values passed to the base template. They are written like the values of
  any template reference and may use the parameters of the extending template (`${param1}`), which
  are replaced with the values received from the configuration. Every parameter of the base
  template must receive a value, and only its parameters are accepted.
- `extends.override`: optional [overrides](#template-overrides) applied to the element built by the
  base template, before it is combined with the extending template.
- `parameters`: the parameters of the extending template, the only ones a configuration may pass
  to it. A parameter the base template needs is declared here when its value must come from the
  configuration.
- `template`: the content added by the extending template. It may be omitted when the extending
  template only passes values or overrides to the base template.

A configuration uses an extending template like any other template, by its name and with its own
parameters. The ETL engine then:

1. builds the element of the base template, with the values of `extends.parameters`, and applies
   `extends.override`;
2. builds the element of the extending template from its `template`;
3. combines them: a property defined only by the base template is copied to the result, and a list
   defined by both keeps the elements of the extending template followed by the elements of the
   base template. A single-valued property defined by both templates is an error: change it with an
   override instead;
4. applies the overrides of the configuration's template reference.

A base template may itself extend another template, so extensions can be chained.

### Example

In the data migration, the template `encounter_joined_with_obs_to_person_complex_attribute_and_person_attribute`
reads the encounters of a list of concepts and creates, for each one, a `person_complex_attribute`
and, in a child item, the `person_attribute` that points to it:

```json
{
  "name": "encounter_joined_with_obs_to_person_complex_attribute_and_person_attribute",
  "parameters": [
    "aliases_prefix",
    "concept_list",
    "location_list",
    "src_encounter_type_id",
    "person_attribute_type_id",
    "extra_condition"
  ],
  "template": {
    "source": { ... },
    "destinations": [
      {
        "name": "person_complex_attribute",
        ...
      }
    ],
    "childItemConf": [
      {
        "source": { ... },
        "destinations": [
          {
            "name": "person_attribute",
            ...
          }
        ]
      }
    ]
  }
}
```

The templates `encounter_joined_with_obs_to_key_pop` and `encounter_joined_with_obs_target_groups`
extend it. Each one passes its parameters to the base template and adds a child item that writes
the details of its attribute (the key population or the target group) from the observations of the
encounter:

```json
{
  "name": "encounter_joined_with_obs_to_key_pop",
  "extends": {
    "name": "encounter_joined_with_obs_to_person_complex_attribute_and_person_attribute",
    "parameters": {
      "aliases_prefix": "${aliases_prefix}",
      "concept_list": "${concept_list}",
      "location_list": "${location_list}",
      "src_encounter_type_id": "${src_encounter_type_id}",
      "person_attribute_type_id": "${person_attribute_type_id}",
      "extra_condition": "${extra_condition}"
    }
  },
  "parameters": [
    "aliases_prefix",
    "concept_list",
    "location_list",
    "src_encounter_type_id",
    "person_attribute_type_id",
    "extra_condition"
  ],
  "template": {
    "childItemConf": [
      {
        "source": {
          "name": "obs",
          "alias": "${aliases_prefix}_concept_obs_src_ds",
          "connector": "migr-src",
          "tableDataSource": {
            "tableName": "obs",
            "tableAlias": "${aliases_prefix}_concept_obs_src_ds",
            "extraConditionForExtract": "concept_id in (23703) and voided = 0"
          }
        },
        "destinations": [ ... ]
      }
    ]
  }
}
```

The item built from `encounter_joined_with_obs_to_key_pop` has the source and the
`person_complex_attribute` destination of the base template, and two child items: the key
population child item of the extending template, followed by the `person_attribute` child item of
the base template.

An extension may also fix values of the base template and change it with overrides. The template
`on_demand_encounter` extends `encounter_joined_with_obs_to_encounter` to load a single encounter on
demand: it passes fixed values to most parameters of the base template (for example
`"limitToOneResult": true`) and uses `extends.override` to clear the extraction condition and to
add the `creator` and `encounter_datetime` mappings:

```json
{
  "name": "on_demand_encounter",
  "extends": {
    "name": "encounter_joined_with_obs_to_encounter",
    "parameters": {
      "aliases_prefix": "${aliases_prefix}_on_demand",
      "patient_id": "${patient_id}",
      "limitToOneResult": true,
      ...
    },
    "override": [
      {
        "path": "source.tableDataSource.extraConditionForExtract",
        "type": "OVERRIDE",
        "value": ""
      },
      {
        "path": "destinations.mapping",
        "type": "ADD_TO_LIST",
        "value": {
          "srcField": "${creator}",
          "dstField": "creator"
        }
      }
    ]
  },
  "parameters": [ ... ]
}
```

## Templates vs. include fragments

Templates and **include fragments** both allow ETL configurations to be distributed across multiple files, but they serve different purposes.

**Templates** provide reusable and optionally parameterized configuration definitions. A template may be referenced multiple times from different parts of one or more ETL configurations.

**include fragments**, on the other hand, is intended to physically split a large ETL configuration into smaller configuration fragments that are assembled during configuration loading.

In general:

* use **templates** when a configuration block is intended to be **reused**;
* use **include fragments** when a configuration is being **split into independently maintained parts**.

Both mechanisms resolve their files from the ETL configuration structure, allowing large ETL processes to remain modular and easier to maintain.

Include fragments are described in [Configuration](../guide/configuration.md#include-fragments).
