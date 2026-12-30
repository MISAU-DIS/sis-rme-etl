package org.openmrs.module.epts.etl.connector.messaging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;

class MessageRecordCodecTest {

	@Test
	void encodesTheRecordFieldsAndTheKey() {
		MessageRecordCodec codec = MessageRecordCodec
				.forWriter(this.resource(Collections.singletonMap("keyField", "patientUuid")));
		OutgoingMessage message;

		message = codec.encode(MessageTestSupport.record("patient-1"), MessageOperation.INSERT);

		assertEquals("{\"patientUuid\":\"patient-1\"}", message.getPayload());
		assertEquals("patient-1", message.getKey());
		assertEquals(MessageOperation.INSERT, message.getOperation());
	}

	@Test
	void encodesTheOperationInTheEnvelope() {
		MessageRecordCodec codec = MessageRecordCodec
				.forWriter(this.resource(Collections.singletonMap("envelope", true)));
		OutgoingMessage message;

		message = codec.encode(MessageTestSupport.record("patient-1"), MessageOperation.UPDATE);

		assertEquals("{\"operation\":\"UPDATE\",\"record\":{\"patientUuid\":\"patient-1\"}}", message.getPayload());
		assertNull(message.getKey());
	}

	@Test
	void rejectsPayloadsThatAreNotJson() {
		assertThrows(IllegalArgumentException.class,
				() -> MessageRecordCodec.forWriter(this.resource(Collections.singletonMap("format", "avro"))));
	}

	@Test
	void decodesTheRecordAndFillsTheDeclaredMetadata() throws Exception {
		MessageRecordCodec codec = MessageRecordCodec.forReader(this.resource(Collections.emptyMap()),
				MessageTestSupport.source("_topic", "_offset:java.lang.Long", "_operation"));
		Map<String, Object> metadata = new HashMap<>();
		EtlDatabaseObject record;

		metadata.put("_topic", "patient.events");
		metadata.put("_offset", 42L);
		metadata.put("_partition", 3);

		record = codec.decode("{\"patientUuid\":\"patient-1\"}", "UPDATE", metadata, "patient.events@42");

		assertEquals("patient-1", record.getFieldValue("patientUuid"));
		assertEquals("patient.events", record.getFieldValue("_topic"));
		assertEquals(42L, record.getFieldValue("_offset"));
		assertEquals("UPDATE", record.getFieldValue("_operation"));
	}

	@Test
	void decodesTheEnvelope() throws Exception {
		MessageRecordCodec codec = MessageRecordCodec.forReader(
				this.resource(Collections.singletonMap("envelope", "true")), MessageTestSupport.source("_operation"));
		EtlDatabaseObject record;

		record = codec.decode("{\"operation\":\"DELETE\",\"record\":{\"patientUuid\":\"patient-1\"}}", null, null,
				"message");

		assertEquals("patient-1", record.getFieldValue("patientUuid"));
		assertEquals("DELETE", record.getFieldValue("_operation"));
	}

	@Test
	void keepsTheTimeOfTheDates() throws Exception {
		MessageRecordCodec codec = MessageRecordCodec.forReader(this.resource(Collections.emptyMap()),
				MessageTestSupport.source("createdAt:java.util.Date"));
		EtlDatabaseObject record;

		record = codec.decode("{\"patientUuid\":\"patient-1\",\"createdAt\":\"2026-12-21T09:32:40.000+00:00\"}",
				null, null, "message");

		assertEquals(1797845560000L, ((java.util.Date) record.getFieldValue("createdAt")).getTime());
	}

	@Test
	void reportsInvalidMessages() throws Exception {
		MessageRecordCodec codec = MessageRecordCodec.forReader(this.resource(Collections.emptyMap()),
				MessageTestSupport.source());

		assertThrows(MessageConnectorReadException.class, () -> codec.decode("{not json", null, null, "message"));
		assertThrows(MessageConnectorReadException.class, () -> codec.decode("[1, 2]", null, null, "message"));
		assertThrows(RuntimeException.class, () -> codec.decode("{\"unknown\":1}", null, null, "message"));
	}

	private ConnectorResourceConfiguration resource(Map<String, Object> properties) {
		ConnectorResourceConfiguration resource = new ConnectorResourceConfiguration();

		resource.setName("patient.events");
		resource.setProperties(properties);

		return resource;
	}
}
