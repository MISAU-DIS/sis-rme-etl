# Startup scripts

Startup scripts are never discovered from a directory: each configuration declares, on
`startupScripts`, the lists of scripts it needs, and each list is bound to one database.

```jsonc
"startupScripts": [
  {
    "name": "migr_src_metadata",
    "connector": "migr-src",
    "database": "${migrSrcDb}",
    "scripts": [
      "src/metadata_mapping.sql",
      "src/sesp_sisrme_drug.sql"
    ]
  },
  {
    "name": "migr_dst_schema",
    "connector": "migr-dst",
    "database": "${migrDstDb}",
    "scripts": [
      "dst/prepare_schema.sql"
    ],
    "validators": [
      {
        "name": "destination_location_exists",
        "expression": "EXISTS SQL(select 1 from location where location_id = ${hivDestinationLocationId})",
        "message": "The destination location does not exist"
      }
    ],
    "runPolicy": "ONCE"
  }
]
```

- `name` (required, unique on the configuration);
- `connector` (required): a JDBC connector of `connectors`;
- `database` (required): the database where the scripts run. Before executing anything the ETL
  checks that the connector is connected to that database, both on its URI and on the open
  connection. On Oracle it is the schema of the connector (by default, the user). On mismatch the
  process is aborted and nothing is executed;
- `scripts`: executed in the declared order. Relative paths are resolved on
  `<etlRootDirectory>/dump-scripts/startup`; absolute paths are allowed. A missing file aborts the
  process before any script runs. It can be a list or a string, and each element can hold several
  paths separated by `;` or `,`, so the scripts can be injected by a placeholder
  (`"scripts": "${migrSrcStartupScripts}"` with `migrSrcStartupScripts=a.sql;b.sql`; prefer `;`
  when the value comes from a CSV file). A list with no scripts (empty placeholder) is skipped
  with a warning;
- `validators`: the same validators of the rest of the ETL (see [Validators](validators.md)),
  executed before the scripts, only when at least one script has to run. A validator without
  `connector` runs on the connector of the list. Behaviors: `ABORT_PROCESS` (default) aborts the
  process; `IGNORE` skips the list with a warning; `LOG` only logs; the others are rejected. `phase` is not used.
  Useful to protect against a database with the right name on the wrong environment;
- `runPolicy`: `ONCE` (default, executed once per database), `ON_CHANGE` (executed again when the
  SHA-256 of the script changes) or `ALWAYS` (each start; only for idempotent scripts);
- `disabled`: skips the list.

The commands of a script end as on the command line program of each engine:

| Engine | End of a command |
|---|---|
| MySQL | `;`, or the delimiter defined with `DELIMITER` |
| PostgreSQL | `;`. The blocks between `$$` are not split |
| SQL Server | a line with only `GO` |
| Oracle | `;`. Blocks, triggers and procedures end with a line with only `/` |

A script stops on its first error, which tells the line of the command. The commands which only exist
on the command line programs are refused or fail: on PostgreSQL, for example, the commands that start
with `\` and `COPY ... FROM stdin` (generate the script with `pg_dump --inserts`).

Every configuration of a chain (`childConfigFilePath`) runs its own lists, so a script can be
declared where it is needed. Dynamic configurations do not run startup scripts.
`ignoreAllStartupScripts` skips all of them. The lists can also come from fragments
(`include` with `target: "startupScripts"`, one list per file).

At start the ETL logs the plan of each list (what runs and why) and lists the files of the startup
directory that the configuration does not declare (they are never executed). A script with a `USE`
statement produces a warning: the database check covers the connection, not the statements of the
script, so a `USE` or a table qualified with another schema can still change another database.

Each execution is recorded on the database where the script ran, on the table
`etl_startup_script_execution` (created on the schema of the connection), keyed by the declared
path of the script, with the list, the SHA-256, the status (`SUCCESS`/`FAILED`), the error, the
process id and the date. A failed script is executed again on the next start. The table `etl_executed_startup_script`,
when present on that database, is also read: a script found there (matched by the file name only)
is recorded as executed (`registered_from_legacy_record = 1`) without running again. To force a
script to run again on a database, delete its row from `etl_startup_script_execution` (and from
`etl_executed_startup_script`, if present).
