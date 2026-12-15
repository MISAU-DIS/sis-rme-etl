package org.openmrs.module.epts.etl.conf.datasource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.pojo.generic.GenericDatabaseObject;
import org.openmrs.module.epts.etl.utilities.ObjectMapperProvider;

class JsonRecordPayloadDataSourceTest {

	private static final String SYNC_PAYLOAD = "{"
			+ "\"table_name\":\"obs\",\"type\":\"INSERT\",\"timestamp\":1765700000000,"
			+ "\"columns\":["
			+ "{\"name\":\"obs_id\",\"column_type\":\"java.lang.Integer\",\"value\":501},"
			+ "{\"name\":\"person_id\",\"column_type\":\"java.lang.Integer\",\"value\":77},"
			+ "{\"name\":\"value_text\",\"column_type\":\"java.lang.String\",\"value\":\"ok\"},"
			+ "{\"name\":\"creator\",\"column_type\":\"java.lang.Integer\",\"value\":1}],"
			+ "\"parents\":["
			+ "{\"child_field\":\"person_id\",\"table_name\":\"person\",\"columns\":["
			+ "{\"name\":\"person_id\",\"column_type\":\"java.lang.Integer\",\"value\":77},"
			+ "{\"name\":\"uuid\",\"column_type\":\"java.lang.String\",\"value\":\"p-77\"}]},"
			+ "{\"child_field\":\"creator\",\"table_name\":\"users\",\"columns\":["
			+ "{\"name\":\"user_id\",\"column_type\":\"java.lang.Integer\",\"value\":1},"
			+ "{\"name\":\"uuid\",\"column_type\":\"java.lang.String\",\"value\":\"u-1\"}]}]}";

	@Test
	void shouldReadTheMainRecordFromAColumnListPayload() throws Exception {
		JsonRecordDataSourceConfiguration ds;
		EtlDatabaseObject record;

		ds = this.read("{\"name\":\"obs_src\",\"payload\":\"@entity_payload\",\"format\":\"COLUMN_LIST\"}");

		record = ds.loadRelatedSrcObject(null, this.message(SYNC_PAYLOAD), null, null, null);

		assertEquals(501, ((Number) record.getFieldValue("obs_id")).intValue());
		assertEquals("ok", record.getFieldValue("value_text"));
		assertEquals("java.lang.Integer", this.field(record, "person_id").getDataType());
		assertTrue(record.getRelatedConfiguration() == ds);
	}

	@Test
	void shouldSelectTheParentMatchingTheChildField() throws Exception {
		JsonRecordDataSourceConfiguration person;
		JsonRecordDataSourceConfiguration users;
		JsonRecordDataSourceConfiguration missing;
		EtlDatabaseObject message;

		person = this.read("{\"name\":\"person_src\",\"payload\":\"@entity_payload\",\"format\":\"COLUMN_LIST\","
				+ "\"path\":\"/parents\",\"match\":{\"child_field\":\"person_id\"}}");
		users = this.read("{\"name\":\"creator_src\",\"payload\":\"@entity_payload\",\"format\":\"COLUMN_LIST\","
				+ "\"path\":\"/parents\",\"match\":{\"child_field\":\"creator\"}}");
		missing = this.read("{\"name\":\"voided_by_src\",\"payload\":\"@entity_payload\",\"format\":\"COLUMN_LIST\","
				+ "\"path\":\"/parents\",\"match\":{\"child_field\":\"voided_by\"}}");

		message = this.message(SYNC_PAYLOAD);

		assertEquals("p-77", person.loadRelatedSrcObject(null, message, null, null, null).getFieldValue("uuid"));
		assertEquals("u-1", users.loadRelatedSrcObject(null, message, null, null, null).getFieldValue("uuid"));
		assertNull(missing.loadRelatedSrcObject(null, message, null, null, null));
	}

	@Test
	void shouldAddSchemaFieldsMissingFromTheColumnList() throws Exception {
		JsonRecordDataSourceConfiguration ds;
		EtlDatabaseObject record;

		ds = this.read("{\"name\":\"obs_src\",\"payload\":\"@entity_payload\",\"format\":\"COLUMN_LIST\","
				+ "\"recordSchema\":{\"format\":\"JSON\",\"fields\":[{\"name\":\"obs_id\"},{\"name\":\"voided\"}]}}");

		record = ds.loadRelatedSrcObject(null, this.message(SYNC_PAYLOAD), null, null, null);

		assertEquals(5, ((GenericDatabaseObject) record).getFields().size());
		assertNull(record.getFieldValue("voided"));
	}

	@Test
	void shouldReadAnObjectPayloadFromAnotherDataSourceField() throws Exception {
		JsonRecordDataSourceConfiguration ds;
		EtlDatabaseObject other;
		EtlDatabaseObject record;
		List<EtlDatabaseObject> available;

		ds = this.read("{\"name\":\"address\",\"payload\":\"@api_call.body\",\"path\":\"/address\","
				+ "\"fields\":[{\"name\":\"city\"},{\"name\":\"zip\",\"dataType\":\"java.lang.Integer\"}]}");

		other = this.record("api_call", "body",
				"{\"address\":{\"city\":\"Maputo\",\"zip\":\"1100\",\"ignored\":true}}".getBytes(StandardCharsets.UTF_8));
		available = new ArrayList<>();
		available.add(other);

		record = ds.loadRelatedSrcObject(null, this.record("sync_msg", "body", "{}"), null, available, null);

		assertEquals("Maputo", record.getFieldValue("city"));
		assertEquals(1100, record.getFieldValue("zip"));
		assertEquals(2, ((GenericDatabaseObject) record).getFields().size());
	}

	@Test
	void shouldReturnNullWhenThePayloadIsEmpty() throws Exception {
		JsonRecordDataSourceConfiguration ds;

		ds = this.read("{\"name\":\"obs_src\",\"payload\":\"@entity_payload\",\"format\":\"COLUMN_LIST\"}");

		assertNull(ds.loadRelatedSrcObject(null, this.message(null), null, null, null));
	}

	@Test
	void shouldRejectInvalidPayloadConfigurations() throws Exception {
		assertThrows(EtlConfException.class,
				() -> this.read("{\"name\":\"a\",\"payload\":\"entity_payload\"}").fullLoad(null));
		assertThrows(EtlConfException.class,
				() -> this.read("{\"name\":\"a\",\"payload\":\"@p\",\"cardinality\":\"MANY\"}").fullLoad(null));
		assertThrows(EtlConfException.class,
				() -> this.read("{\"name\":\"a\",\"path\":\"/x\",\"format\":\"COLUMN_LIST\"}").fullLoad(null));
		assertThrows(EtlConfException.class,
				() -> this.read("{\"name\":\"a\",\"path\":\"/x\",\"match\":{\"k\":\"v\"}}").fullLoad(null));
		assertThrows(EtlConfException.class, () -> this.read("{\"name\":\"a\",\"payload\":\"@entity_payload\"}")
				.loadRelatedSrcObject(null, this.message("{not json"), null, null, null));
	}

	private EtlDatabaseObject message(String payload) throws Exception {
		return this.record("sis_rme_sync_msg", "entity_payload", payload);
	}

	private EtlDatabaseObject record(String dataSourceName, String fieldName, Object value) throws Exception {
		JsonRecordDataSourceConfiguration configuration;
		GenericDatabaseObject record;
		Field field;

		configuration = this.read("{\"name\":\"" + dataSourceName + "\"}");
		field = Field.fastCreateWithType(fieldName, value instanceof byte[] ? null : "java.lang.String");
		field.setValue(value);

		record = new GenericDatabaseObject(configuration);
		record.setFields(new ArrayList<>(Collections.singletonList(field)));

		return record;
	}

	private Field field(EtlDatabaseObject record, String name) {

		for (Field field : ((GenericDatabaseObject) record).getFields()) {

			if (field.getName().equals(name)) {
				return field;
			}
		}

		return null;
	}

	private JsonRecordDataSourceConfiguration read(String json) throws Exception {
		return new ObjectMapperProvider().getContext(JsonRecordDataSourceConfiguration.class).readValue(json,
				JsonRecordDataSourceConfiguration.class);
	}
}
