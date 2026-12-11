# Connectors

Connectors are declared once in `EtlConfiguration.connectors`. A connector is
not intrinsically a source or destination; the source or destination that
references it determines the required read or write capability.

```json
{
  "connectors": [
    {
      "id": "openmrs-source",
      "type": "JDBC",
      "uri": "jdbc:mysql://source-host/openmrs",
      "userName": "etl_reader",
      "password": "${source_password}",
      "properties": {
        "driverClassName": "com.mysql.cj.jdbc.Driver",
        "schema": "openmrs"
      }
    },
    {
      "id": "input-files",
      "type": "FILE",
      "uri": "/var/lib/sis-rme-etl/input"
    },
    {
      "id": "jsonl-output",
      "type": "FILE",
      "uri": "/var/lib/sis-rme-etl/output"
    }
  ],
  "defaultSourceConnector": "openmrs-source",
  "defaultDestinationConnector": "jsonl-output"
}
```

| Property | Meaning |
|---|---|
| `id` | Unique connector identifier. |
| `type` | `JDBC`, `FILE`, `REST`, `MESSAGE_QUEUE` or `CUSTOM`. |
| `uri` | Native endpoint address, such as a JDBC URL or filesystem root. |
| `userName` | Optional endpoint user name. |
| `password` | Optional endpoint password. |
| `properties` | Connector-specific properties. |

`REST`, `MESSAGE_QUEUE` and `CUSTOM` are extension points and require a
concrete reader or writer implementation before use.

## JDBC connectors

For a `JDBC` connector, `uri` is the JDBC URL and `userName`/`password` the database
credentials. The following entries of `properties` are recognised:

| Property | Meaning |
|---|---|
| `driverClassName` | Fully qualified JDBC driver class (`driveClassName` is also accepted). |
| `schema` | Database schema associated with the connection. |
| `maxActiveConnections` | Maximum number of active connections of the pool. |
| `maxIdleConnections` | Maximum number of idle connections kept in the pool. |
| `minIdleConnections` | Minimum number of idle connections kept in the pool. |
| `isolationLevel` | `TRANSACTION_NONE`, `TRANSACTION_READ_UNCOMMITTED`, `TRANSACTION_READ_COMMITTED`, `TRANSACTION_REPEATABLE_READ` (default) or `TRANSACTION_SERIALIZABLE`. |
| `defaultAutoCommit` | Auto commit of the connections (default `false`). |
| `databaseSchemaPath` | Optional path to a schema script. When the database does not exist it is created with this script. |
| `binaryLogWriting` | MySQL only: see [Binary log writing](#binary-log-writing-mysql). |

```json
{
  "id": "migr-dst",
  "type": "JDBC",
  "uri": "jdbc:mysql://localhost:3306/sisrme",
  "userName": "${migrDstUserName}",
  "password": "${migrDstUserPassword}",
  "properties": {
    "driverClassName": "com.mysql.cj.jdbc.Driver",
    "maxActiveConnections": 50,
    "isolationLevel": "TRANSACTION_READ_COMMITTED",
    "binaryLogWriting": "${binaryLogWriting}"
  }
}
```

One connection pool is shared by every configuration that uses the same connection URI.

## ETL state connection

The runtime currently persists its own processing state through a JDBC source
connection. This connection is independent from the connector that reads the
business records:

1. an explicit `srcConnInfo` supplies the state connection;
2. otherwise, a JDBC `defaultSourceConnector` supplies it;
3. if neither is available, or the default connector is not JDBC,
   `srcConnInfo` is required.

An item can therefore read JSON or CSV while ETL state remains in a database.

## Binary log writing (MySQL)

A JDBC connector can decide whether the changes it makes are written to the
MySQL binary log, without disabling the binary log on the server. Set the
connector property `binaryLogWriting`:

| Value | Effect on each session obtained from the pool |
|---|---|
| omitted, empty or `DEFAULT` | Nothing is changed; the server default applies. |
| `false` | `SET SESSION sql_log_bin = 0`: changes are not written to the binary log. |
| `true` | `SET SESSION sql_log_bin = 1`: changes are written to the binary log. |

```json
{
  "id": "migr-dst",
  "type": "JDBC",
  "uri": "jdbc:mysql://localhost:3306/sisrme",
  "properties": {
    "binaryLogWriting": "${binaryLogWriting}"
  }
}
```

The same field (`binaryLogWriting`) is accepted on the legacy `srcConnInfo` and
`dstConnInfo` objects. At runtime the policy can be changed
through `DBConnectionService#disableBinaryLogWriting()`,
`enableBinaryLogWriting()` and `useServerDefaultBinaryLogWriting()`.

Notes:

- the database user needs `SESSION_VARIABLES_ADMIN` (or
  `SYSTEM_VARIABLES_ADMIN`/`SUPER`); otherwise obtaining a connection fails
  with a clear error;
- the value is applied when a connection is taken from the pool and only when
  that pooled session does not have it yet; connections already open keep their
  value until they are returned;
- one pool is shared by every configuration that uses the same connection URI,
  so the first configuration defines the policy and conflicting values are
  logged as warnings;
- changes that skip the binary log do not reach replicas or binlog-based
  tools (CDC, Debezium, point-in-time recovery). Use `false` only for data that
  must stay local to that server;
- only MySQL connections support this property.

## Legacy connections (`srcConnInfo`, `dstConnInfo`)

Before the `connectors` catalog, the connections were declared directly on the configuration
root. They are still accepted:

- `srcConnInfo` – the source database; also the [ETL state connection](#etl-state-connection);
- `dstConnInfo` – the destination database.

`mainConnInfo` was removed. A [dynamic source](../advanced/dynamic-src-conf.md), which was its
main use, is now read through a connector of the catalog.

```json
{
  "srcConnInfo": {
    "dataBaseUserName": "root",
    "dataBaseUserPassword": "${srcPassword}",
    "connectionURI": "jdbc:mysql://localhost:3306/openmrs",
    "driveClassName": "com.mysql.cj.jdbc.Driver",
    "maxActiveConnections": 50,
    "maxIdleConnections": 30,
    "minIdleConnections": 10,
    "isolationLevel": "TRANSACTION_READ_COMMITTED",
    "defaultAutoCommit": false,
    "binaryLogWriting": "${binaryLogWriting}"
  }
}
```

Each of these elements accepts:

- `dataBaseUserName` / `dataBaseUserPassword` – the database credentials;
- `connectionURI` – the JDBC URL;
- `driveClassName` – the fully qualified JDBC driver class;
- `databaseSchemaPath`, `maxActiveConnections`, `maxIdleConnections`, `minIdleConnections`,
  `isolationLevel`, `defaultAutoCommit` and `binaryLogWriting`, with the same meaning as the
  [JDBC connector properties](#jdbc-connectors).

`srcConnInfo` and `dstConnInfo` are exposed in the connector registry under the reserved ids
`legacy-src` and `legacy-dst`, so they can be referenced wherever a connector id is expected.
These ids cannot be used by the connectors of the `connectors` catalog.

New configurations should prefer the `connectors` catalog; keep `srcConnInfo` when a JDBC state
connection is needed and the default source connector is not JDBC.
