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
| `type` | `JDBC`, `FILE`, `CONSOLE`, `KAFKA`, `JMS`, `REST` or `CUSTOM`. |
| `uri` | Native endpoint address, such as a JDBC URL or filesystem root. |
| `userName` | Optional endpoint user name. |
| `password` | Optional endpoint password. |
| `properties` | Connector-specific properties. |

`KAFKA` and `JMS` are provided by optional modules, and `REST` and `CUSTOM` by custom
modules (see [Connector modules](#connector-modules)).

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

## FILE connector

`uri` is the root directory; the name of each resource is a path below it. A FILE destination
writes JSON lines, CSV or a SQL dump, according to the format of the resource (see
[File destinations](destinations.md#file-destinations)).

## CONSOLE connector

A `CONSOLE` connector writes the records of its destinations on the standard output (see
[Console destinations](destinations.md#console-destinations)). It only supports destinations and
needs no `uri`:

```json
{
  "id": "console",
  "type": "CONSOLE"
}
```

## Connector modules

The `JDBC`, `FILE` and `CONSOLE` connectors are part of the ETL. The `KAFKA` and `JMS` connectors
are optional modules, packaged as separate JARs, so that their client libraries are only installed
where they are used:

| Type | Module | JAR |
|---|---|---|
| `KAFKA` | `connector-kafka` | `etl-connector-kafka.jar` |
| `JMS` | `connector-jms` | `etl-connector-jms.jar` |

A module is installed by putting its JAR on the ETL classpath (see
[Installing connector modules](running.md#installing-connector-modules)). The ETL discovers the
installed modules when it starts. A configuration that uses a connector type whose module is not
installed is rejected before the process starts, and the error names the missing module.

### Custom connectors

A connector module implements `org.openmrs.module.epts.etl.connector.spi.ConnectorProvider` and
declares it in `META-INF/services/org.openmrs.module.epts.etl.connector.spi.ConnectorProvider`.
The provider states its connector type and its capabilities (`READ`, `BATCH_READ`, `WRITE`,
`BATCH_WRITE`, `STREAM`, `ACKNOWLEDGEMENT`, `TRANSACTIONS`, ...) and creates the readers and
writers of the resources that use it. `REST` and `CUSTOM` are the types reserved for these
modules.

## Message connectors

`KAFKA` and `JMS` connectors read and write records as JSON messages. A message destination
publishes one message per record; a message source receives the records of a topic or queue
as a [message stream](#message-streams).

### Message format

Each message carries one JSON object with the record fields. Dates are written in ISO-8601 with
the offset, for example `2024-05-01T00:00:00.000+02:00`.

```json
{
  "person_id": 15,
  "name": "Maria",
  "uuid": "6b1e0d4c-3f0e-11ef-9f4b-0242ac120002",
  "birthdate": "1990-03-12T00:00:00.000+02:00"
}
```

With the resource property `envelope` set to `true`, the record is wrapped together with the
write operation (`INSERT`, `UPDATE` or `DELETE`):

```json
{
  "operation": "UPDATE",
  "record": {
    "person_id": 15,
    "name": "Maria"
  }
}
```

The operation is also sent as message metadata (the Kafka header `etl-operation` or the JMS
property `etlOperation`). A source that receives enveloped messages also sets `envelope` to
`true`; each message is then unwrapped and a message without the envelope is treated as
unreadable. On both forms, the operation (from the envelope or from the metadata) fills the field
`_operation` when the `jsonDataSource` declares it.

The resource properties common to message sources and destinations are given in
`connectorProperties`:

| Property | Applies to | Meaning |
|---|---|---|
| `envelope` | source, destination | `true` wraps each record with its operation. Default `false`. |
| `format`, `payloadFormat` | source, destination | Payload format; only `json` is supported. |
| `keyField` | destination | Record field whose value is the message key. |
| `deadLetter` | source | Topic or queue that receives the messages that cannot be read. |

### Message destinations

A message destination needs `fields`, the record fields that each message carries. `name` is the
topic or queue:

```json
{
  "name": "people.out",
  "connector": "kafka",
  "connectorProperties": {
    "keyField": "uuid",
    "envelope": true
  },
  "fields": [
    {
      "name": "person_id",
      "dataType": "java.lang.Integer"
    },
    {
      "name": "name",
      "dataType": "java.lang.String"
    },
    {
      "name": "uuid",
      "dataType": "java.lang.String"
    }
  ]
}
```

The messages of a batch are confirmed by the broker before the batch is considered loaded; a
message that is not confirmed fails the batch.

### Message sources

A message source describes the message record with a `jsonDataSource`. `name` is the topic or
queue:

```json
{
  "configCode": "patient_from_kafka",
  "source": {
    "name": "patient.events",
    "connector": "kafka",
    "connectorProperties": {
      "deadLetter": "patient.events.dlt"
    },
    "jsonDataSource": {
      "name": "patient_event",
      "fields": [
        {
          "name": "patient_id",
          "dataType": "java.lang.Integer",
          "allowNull": false
        },
        {
          "name": "name",
          "dataType": "java.lang.String"
        },
        {
          "name": "_offset",
          "dataType": "java.lang.Long"
        }
      ],
      "primaryKey": {
        "fields": [
          {
            "name": "patient_id"
          }
        ]
      }
    }
  },
  "destinations": [
    {
      "name": "patient",
      "mapping": [
        {
          "srcField": "_offset",
          "dstField": "kafka_offset"
        }
      ]
    }
  ]
}
```

The metadata of each message (topic, offset, message id, ...) fills the fields of the same name
declared in the `jsonDataSource`; undeclared metadata is ignored. The metadata fields of each
connector are listed in its section.

A message that cannot be read (invalid JSON, a required field missing) is sent to the
`deadLetter` topic or queue, with the error, and the stream continues. Without `deadLetter`, such
a message stops the item.

Like the other JSON sources, a message source needs the ETL stage tables: run the `ETL` operation
as the `child` of a `DB_PREPARATION` operation.

### Message streams

A message source has no fixed total of records: the `ETL` operation processes it as a stream.
Each batch receives at most `processingBatch` messages, transforms and loads them, and only then
acknowledges them to the broker. When the batch fails, its messages are returned to the broker
and received again.

The delivery is *at least once*: a message whose batch was loaded but not yet acknowledged (for
example, when the process stops at that moment) is received again on the next run. Destinations
fed by message sources should use a unique key and an `onConflict` policy that tolerates
repeated records (see [Destinations](destinations.md)).

The stream ends:

- when the operation has `finishOnNoRemainRecordsToProcess` set to `true` and no message arrives
  during `streamIdleTimeoutSeconds` (default 60), see [Operations](operations.md#properties);
- otherwise, only when the process is stopped.

The progress of a stream item shows the number of processed messages. Other operations
(`DB_PREPARATION`, for example) do not consume the messages.

## KAFKA connector

`uri` holds the bootstrap servers. When `userName` is present, the connector authenticates with
SASL, using `userName` and `password`.

```json
{
  "id": "kafka",
  "type": "KAFKA",
  "uri": "kafka-1:9093,kafka-2:9093",
  "userName": "${kafka_user}",
  "password": "${kafka_password}",
  "properties": {
    "groupId": "sisrme-etl",
    "clientProperties": {
      "ssl.truststore.location": "/etc/etl/kafka.truststore.jks",
      "ssl.truststore.password": "${kafka_truststore_password}"
    }
  }
}
```

| `properties` entry | Meaning |
|---|---|
| `securityProtocol` | `security.protocol` of the clients. With `userName`, `SASL_SSL` (default) or `SASL_PLAINTEXT`. |
| `saslMechanism` | SASL mechanism: `SCRAM-SHA-512` (default), `SCRAM-SHA-256` or `PLAIN`. |
| `groupId` | Consumer group of the sources of this connector. |
| `pollTimeoutMillis` | How long a source waits for messages in each poll. Default 1000. |
| `confirmationTimeoutMillis` | How long a destination waits for the broker to confirm a batch. Default 120000. |
| `clientProperties` | Kafka client settings applied to producers and consumers, with their Kafka names. |
| `producerProperties` | Kafka settings applied only to producers. |
| `consumerProperties` | Kafka settings applied only to consumers. |

The connector always uses the settings that guarantee the delivery: the producer waits for all
in-sync replicas (`acks=all`) with idempotence enabled, and the consumer commits its offsets only
after the batch was loaded (`enable.auto.commit=false`). Consumers read only committed messages
(`isolation.level=read_committed`) unless `consumerProperties` says otherwise. The bootstrap
servers, serializers, group and JAAS settings are managed by the connector and cannot be given in
the client properties; Kafka transactions (`transactional.id`) are not supported. Unknown
Kafka properties are rejected.

### Kafka destinations

Each record is sent to the topic `name`, with the value of `keyField` as the message key, so that
the records with the same key keep their order in one partition. A `DELETE` without `envelope`
is sent as a tombstone (a message with the key and no value) and therefore requires `keyField`.

### Kafka sources

| `connectorProperties` entry | Meaning |
|---|---|
| `groupId` | Consumer group of this source; takes precedence over the connector `groupId`. One of them is required. |
| `startFrom` | Where a group without committed offsets starts: `earliest` (default) or `latest`. |

Tombstones are skipped. The messages sent to `deadLetter` carry the headers `etl-error` (the
error) and `etl-source` (topic, partition and offset of the original message).

| Metadata field | Content |
|---|---|
| `_topic` | Topic of the message. |
| `_partition` | Partition of the message. |
| `_offset` | Offset of the message. |
| `_key` | Message key. |
| `_timestamp` | Message timestamp. |
| `_operation` | Write operation of the message. |

## JMS connector

The JMS connector works with any broker that has a JMS 2.0 client. The client library of the
broker must be on the ETL classpath, next to the module JAR. The connection factory is created
from its class, or looked up in JNDI:

```json
{
  "id": "artemis",
  "type": "JMS",
  "uri": "tcp://broker:61616",
  "userName": "${jms_user}",
  "password": "${jms_password}",
  "properties": {
    "connectionFactoryClass": "org.apache.activemq.artemis.jms.client.ActiveMQConnectionFactory"
  }
}
```

```json
{
  "id": "jms-jndi",
  "type": "JMS",
  "uri": "tcp://broker:61616",
  "properties": {
    "connectionFactory": "ConnectionFactory",
    "jndiProperties": {
      "java.naming.factory.initial": "org.apache.activemq.artemis.jndi.ActiveMQInitialContextFactory"
    }
  }
}
```

| `properties` entry | Meaning |
|---|---|
| `connectionFactoryClass` | Connection factory class of the broker client. It is built with `uri` when it has a constructor that takes it. |
| `connectionFactoryProperties` | Properties set on the connection factory through its setters. |
| `connectionFactory` | JNDI name of the connection factory; `uri` is the JNDI provider URL. |
| `jndiProperties` | JNDI environment. |
| `clientId` | JMS client id; required by durable subscriptions. |
| `receiveTimeoutMillis` | How long a source waits for each message. Default 1000. |

Sources and destinations work in transacted sessions: the messages of a batch are sent, or
acknowledged, when the batch is committed.

| `connectorProperties` entry | Applies to | Meaning |
|---|---|---|
| `destinationType` | source, destination | `QUEUE` (default) or `TOPIC`. |
| `subscription` | source | Name of a durable subscription to the topic; requires `clientId`. |
| `selector` | source | JMS message selector. |

Destinations send persistent text messages. The value of `keyField` goes in the property `etlKey`
and in `JMSXGroupID`, so brokers that support message groups keep the order of the records with
the same key. The messages sent to `deadLetter` (always a queue) carry the properties `etlError`
and `etlSource`, and are sent in the same transaction that consumes the original message.

| Metadata field | Content |
|---|---|
| `_destination` | Queue or topic of the message. |
| `_messageId` | `JMSMessageID`. |
| `_correlationId` | `JMSCorrelationID`. |
| `_timestamp` | `JMSTimestamp`. |
| `_redelivered` | `JMSRedelivered`. |
| `_property_<name>` | Message property `<name>`. |
| `_operation` | Write operation of the message. |

## ETL state connection

The ETL keeps its own processing state (progress, skipped records, errors, generated keys) in the
database of the `defaultSourceConnector`. That connector is therefore required and must be a JDBC
connector. It is independent from the connector that reads the business records of each item, so
an item can read JSON or CSV while the ETL state remains in that database.

When the `defaultDestinationConnector` is a JDBC connector, it is the destination database of the
configuration: if that database does not exist when the process starts, it is created with the
`databaseSchemaPath` script of the connector.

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

At runtime the policy can be changed through `DBConnectionService#disableBinaryLogWriting()`,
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
