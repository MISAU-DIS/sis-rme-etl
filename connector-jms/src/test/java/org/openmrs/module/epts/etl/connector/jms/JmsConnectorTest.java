package org.openmrs.module.epts.etl.connector.jms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import javax.jms.Connection;
import javax.jms.MessageConsumer;
import javax.jms.MessageProducer;
import javax.jms.Session;
import javax.jms.TextMessage;

import org.apache.activemq.artemis.core.config.Configuration;
import org.apache.activemq.artemis.core.config.impl.ConfigurationImpl;
import org.apache.activemq.artemis.core.server.embedded.EmbeddedActiveMQ;
import org.apache.activemq.artemis.jms.client.ActiveMQConnectionFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.capability.ConnectorCapability;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorRecordWriterFactory;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorWriteMode;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorWriteRequest;
import org.openmrs.module.epts.etl.connector.conf.ConnectorEndpointConfiguration;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;
import org.openmrs.module.epts.etl.connector.messaging.ConnectorDeliveryBatch;
import org.openmrs.module.epts.etl.connector.messaging.MessageConnectorReadException;
import org.openmrs.module.epts.etl.connector.messaging.MessageRecordCodec;
import org.openmrs.module.epts.etl.connector.spi.ConnectorProviders;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.pojo.generic.GenericDatabaseObject;

class JmsConnectorTest {

	private static EmbeddedActiveMQ broker;

	private JmsConnections connections;

	private Connection client;

	private Session clientSession;

	@BeforeEach
	void connect() throws Exception {
		this.connections = new JmsConnections();
		this.client = new ActiveMQConnectionFactory("vm://0").createConnection();
		this.client.start();
		this.clientSession = this.client.createSession(false, Session.AUTO_ACKNOWLEDGE);
	}

	@AfterEach
	void disconnect() throws Exception {
		this.connections.closeAll();
		this.client.close();
	}

	@Test
	void publishesPersistentTextMessagesWithTheOperationAndTheKey() throws Exception {
		String queue = "writer.events";
		JmsConnectorRecordWriter<GenericDatabaseObject> writer = new JmsConnectorRecordWriter<>(
				this.resource(queue, EtlSide.DST, Collections.singletonMap("keyField", "patientUuid")), this.settings(),
				this.connections);
		MessageConsumer consumer = this.clientSession.createConsumer(this.clientSession.createQueue(queue));
		TextMessage received;

		writer.write(new ConnectorWriteRequest<>(ConnectorWriteMode.UPDATE,
				Collections.singletonList(JmsTestSupport.record("patient-1"))));
		writer.finalizeCapability(null);

		received = (TextMessage) consumer.receive(2000);

		assertEquals("{\"patientUuid\":\"patient-1\"}", received.getText());
		assertEquals("UPDATE", received.getStringProperty("etlOperation"));
		assertEquals("patient-1", received.getStringProperty("etlKey"));
		assertThrows(IllegalStateException.class,
				() -> writer.write(new ConnectorWriteRequest<>(ConnectorWriteMode.INSERT,
						Collections.singletonList(JmsTestSupport.record("patient-2")))));
	}

	@Test
	void readsTheMessagesAndRemovesThemOnAcknowledge() throws Exception {
		String queue = "reader.ack";
		JmsConnectorRecordReader<EtlDatabaseObject> reader = this.reader(queue, Collections.emptyMap(), "_destination",
				"_property_origin", "_operation");
		ConnectorDeliveryBatch<EtlDatabaseObject> batch;
		EtlDatabaseObject record;

		this.send(queue, "{\"patientUuid\":\"patient-1\"}", "INSERT");
		this.send(queue, "{\"patientUuid\":\"patient-2\"}", "DELETE");

		batch = reader.poll(10, 2000);

		assertEquals(2, batch.getRecords().size());
		record = batch.getRecords().get(1);
		assertEquals("patient-2", record.getFieldValue("patientUuid"));
		assertEquals(queue, record.getFieldValue("_destination"));
		assertEquals("test", record.getFieldValue("_property_origin"));
		assertEquals("DELETE", record.getFieldValue("_operation"));

		batch.acknowledge();
		reader.close();

		assertNull(this.clientSession.createConsumer(this.clientSession.createQueue(queue)).receive(300));
	}

	@Test
	void deliversAtMostTheRequestedRecords() throws Exception {
		String queue = "reader.max";
		JmsConnectorRecordReader<EtlDatabaseObject> reader = this.reader(queue, Collections.emptyMap());
		ConnectorDeliveryBatch<EtlDatabaseObject> batch;

		for (int i = 0; i < 3; i++) {
			this.send(queue, "{\"patientUuid\":\"patient-" + i + "\"}", null);
		}

		batch = reader.poll(2, 2000);
		assertEquals(2, batch.getRecords().size());
		batch.acknowledge();

		batch = reader.poll(2, 2000);
		assertEquals(1, batch.getRecords().size());
		batch.acknowledge();
		reader.close();
	}

	@Test
	void aRejectedBatchIsDeliveredAgain() throws Exception {
		String queue = "reader.reject";
		JmsConnectorRecordReader<EtlDatabaseObject> reader = this.reader(queue, Collections.emptyMap(),
				"_redelivered:java.lang.Boolean");
		ConnectorDeliveryBatch<EtlDatabaseObject> batch;

		this.send(queue, "{\"patientUuid\":\"patient-1\"}", null);

		batch = reader.poll(10, 2000);
		batch.reject();
		batch = reader.poll(10, 2000);

		assertEquals(1, batch.getRecords().size());
		assertEquals(Boolean.TRUE, batch.getRecords().get(0).getFieldValue("_redelivered"));

		batch.acknowledge();
		reader.close();
	}

	@Test
	void anUnreadableMessageStopsTheReadingOrGoesToTheDeadLetterQueue() throws Exception {
		String queue = "reader.invalid";
		JmsConnectorRecordReader<EtlDatabaseObject> strict = this.reader(queue, Collections.emptyMap());
		JmsConnectorRecordReader<EtlDatabaseObject> tolerant;
		ConnectorDeliveryBatch<EtlDatabaseObject> batch;
		TextMessage deadLetter;

		this.send(queue, "{not json", null);

		assertThrows(MessageConnectorReadException.class, () -> strict.poll(10, 2000));
		strict.close();

		tolerant = this.reader(queue, Collections.singletonMap("deadLetter", "reader.invalid.dlq"));
		batch = tolerant.poll(10, 2000);
		batch.acknowledge();
		tolerant.close();

		assertTrue(batch.getRecords().isEmpty());
		deadLetter = (TextMessage) this.clientSession
				.createConsumer(this.clientSession.createQueue("reader.invalid.dlq")).receive(2000);
		assertEquals("{not json", deadLetter.getText());
		assertNotNull(deadLetter.getStringProperty("etlError"));
	}

	@Test
	void aDurableSubscriptionRequiresTheClientId() {
		Map<String, Object> properties = new HashMap<>();

		properties.put("destinationType", "TOPIC");
		properties.put("subscription", "etl");

		assertThrows(MessageConnectorReadException.class, () -> this.reader("topic.events", properties));
	}

	@Test
	void isDiscoveredFromTheClasspathAndExplainsAMissingClientLibrary() {
		ConnectorEndpointConfiguration endpoint = JmsTestSupport.endpoint(JmsTestSupport.properties());
		ConnectorResource resource = JmsTestSupport.resource(endpoint, EtlSide.DST, Collections.emptyMap());
		Map<String, Object> missing = new HashMap<>();

		assertTrue(ConnectorProviders.require(ConnectorType.JMS) instanceof JmsConnectorProvider);
		assertTrue(resource.getEndpoint().supports(ConnectorCapability.STREAM));
		assertTrue(ConnectorRecordWriterFactory.create(resource, null) instanceof JmsConnectorRecordWriter);

		missing.put("connectionFactoryClass", "com.example.MissingFactory");

		assertTrue(assertThrows(IllegalArgumentException.class,
				() -> new JmsClientSettings(JmsTestSupport.endpoint(missing)).createConnectionFactory()).getMessage()
				.contains("client library"));

		ConnectorProviders.closeAll();
	}

	private JmsClientSettings settings() {
		return new JmsClientSettings(JmsTestSupport.endpoint(JmsTestSupport.properties()));
	}

	private ConnectorResource resource(String name, EtlSide side, Map<String, Object> properties) {
		ConnectorEndpointConfiguration endpoint = JmsTestSupport.endpoint(JmsTestSupport.properties());
		ConnectorResourceConfiguration configuration = new ConnectorResourceConfiguration();

		configuration.setName(name);
		configuration.setProperties(properties);

		return org.openmrs.module.epts.etl.connector.conf.ConnectorConfigurationResolver.resolveResource(configuration,
				null, side,
				org.openmrs.module.epts.etl.connector.conf.ConnectorConfigurationResolver.resolveEndpoint(endpoint));
	}

	private JmsConnectorRecordReader<EtlDatabaseObject> reader(String queue, Map<String, Object> properties,
			String... metadataFields) throws Exception {
		ConnectorResource resource = this.resource(queue, EtlSide.SRC, properties);

		return new JmsConnectorRecordReader<>(resource,
				MessageRecordCodec.forReader(resource.unwrap(ConnectorResourceConfiguration.class),
						JmsTestSupport.source(metadataFields)),
				this.settings(), this.connections);
	}

	private void send(String queue, String text, String operation) throws Exception {
		MessageProducer producer = this.clientSession.createProducer(this.clientSession.createQueue(queue));
		TextMessage message = this.clientSession.createTextMessage(text);

		message.setStringProperty("origin", "test");

		if (operation != null) {
			message.setStringProperty("etlOperation", operation);
		}

		producer.send(message);
		producer.close();
	}

	@BeforeAll
	static void startBroker() throws Exception {
		Configuration configuration = new ConfigurationImpl();

		configuration.setPersistenceEnabled(false);
		configuration.setSecurityEnabled(false);
		configuration.addAcceptorConfiguration("in-vm", "vm://0");

		broker = new EmbeddedActiveMQ();
		broker.setConfiguration(configuration);
		broker.start();
	}

	@AfterAll
	static void stopBroker() throws Exception {
		broker.stop();
	}
}
