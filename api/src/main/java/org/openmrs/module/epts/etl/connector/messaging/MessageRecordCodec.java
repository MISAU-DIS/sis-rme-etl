package org.openmrs.module.epts.etl.connector.messaging;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;

import org.openmrs.module.epts.etl.conf.datasource.JsonPrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.JsonRecordDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.PrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.json.JsonRecordParser;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.util.StdDateFormat;

/**
 * Converts records to JSON messages and back.
 * <p>
 * A message holds one JSON object: the record fields, or, when the resource
 * property {@code envelope} is true, {@code {"operation": "UPDATE", "record":
 * {...}}}. Dates are written in ISO-8601 with offset. On reading, the record is
 * parsed with the {@code jsonDataSource} of the source; the metadata of the
 * message (topic, offset, properties, ...) fills the fields of the same name
 * declared in the {@code jsonDataSource}.
 */
public final class MessageRecordCodec {

	public static final String PROPERTY_FORMAT = "format";

	public static final String PROPERTY_PAYLOAD_FORMAT = "payloadFormat";

	public static final String PROPERTY_KEY_FIELD = "keyField";

	public static final String PROPERTY_ENVELOPE = "envelope";

	public static final String PROPERTY_DEAD_LETTER = "deadLetter";

	/**
	 * Resource properties understood by every message connector, as source or
	 * destination.
	 */
	public static final Set<String> COMMON_RESOURCE_PROPERTIES = Collections.unmodifiableSet(
			new HashSet<>(java.util.Arrays.asList(PROPERTY_FORMAT, PROPERTY_PAYLOAD_FORMAT, PROPERTY_ENVELOPE)));

	/** Resource properties understood by every message destination. */
	public static final Set<String> DESTINATION_RESOURCE_PROPERTIES = Collections
			.unmodifiableSet(new HashSet<>(java.util.Arrays.asList(PROPERTY_KEY_FIELD)));

	/** Resource properties understood by every message source. */
	public static final Set<String> SOURCE_RESOURCE_PROPERTIES = Collections
			.unmodifiableSet(new HashSet<>(java.util.Arrays.asList(PROPERTY_DEAD_LETTER)));

	public static final String ENVELOPE_OPERATION = "operation";

	public static final String ENVELOPE_RECORD = "record";

	/** Metadata field with the operation of the message. */
	public static final String OPERATION_FIELD = "_operation";

	private final ObjectMapper mapper;

	private final boolean envelope;

	private final String keyField;

	private final JsonRecordParser parser;

	private final Set<String> declaredFields;

	private MessageRecordCodec(ConnectorResourceConfiguration resource, PrimaryDataSourceConfiguration source) {
		Object format;

		this.mapper = createMapper();

		for (String name : java.util.Arrays.asList(PROPERTY_FORMAT, PROPERTY_PAYLOAD_FORMAT)) {
			format = resource.getProperties().get(name);

			if (format != null && !"json".equalsIgnoreCase(String.valueOf(format))) {
				throw new IllegalArgumentException("Message connectors support only JSON payloads");
			}
		}

		this.envelope = Boolean.parseBoolean(String.valueOf(resource.getProperties().get(PROPERTY_ENVELOPE)));
		this.keyField = resource.getProperties().get(PROPERTY_KEY_FIELD) == null ? null
				: String.valueOf(resource.getProperties().get(PROPERTY_KEY_FIELD));
		this.declaredFields = new HashSet<>();

		if (source == null) {
			this.parser = null;
		} else {

			if (!(source instanceof JsonPrimaryDataSourceConfiguration)) {
				throw new IllegalArgumentException(
						"A message source requires a jsonDataSource describing the message record");
			}

			this.parser = createParser((JsonPrimaryDataSourceConfiguration) source, this.mapper);

			for (Field field : ((JsonPrimaryDataSourceConfiguration) source).getFields()) {
				this.declaredFields.add(field.getName());
			}
		}
	}

	public ObjectMapper getMapper() {
		return this.mapper;
	}

	public boolean isEnvelope() {
		return this.envelope;
	}

	public String getKeyField() {
		return this.keyField;
	}

	/**
	 * @return the record fields, by name, in their declaration order
	 */
	public Map<String, Object> document(EtlDatabaseObject record) {
		Map<String, Object> document;

		if (record == null) {
			throw new IllegalArgumentException("record cannot be null");
		}

		document = new LinkedHashMap<>();

		if (record.getFields() != null) {

			for (Field field : record.getFields()) {

				if (field != null && field.getName() != null) {
					document.put(field.getName(), field.getValue());
				}
			}
		}

		return document;
	}

	/**
	 * @return the value of the key field of the record; null when no key field is
	 *         configured
	 */
	public String key(EtlDatabaseObject record) {
		Object key;

		if (this.keyField == null) {
			return null;
		}

		key = this.document(record).get(this.keyField);

		if (key == null) {
			throw new IllegalArgumentException("The keyField '" + this.keyField + "' is missing or null in " + record);
		}

		return String.valueOf(key);
	}

	public OutgoingMessage encode(EtlDatabaseObject record, MessageOperation operation) {
		Map<String, Object> document = this.document(record);
		Object body;

		if (this.envelope) {
			Map<String, Object> wrapper = new LinkedHashMap<>();

			wrapper.put(ENVELOPE_OPERATION, operation.name());
			wrapper.put(ENVELOPE_RECORD, document);
			body = wrapper;
		} else {
			body = document;
		}

		try {
			return new OutgoingMessage(record, operation, this.key(record), this.mapper.writeValueAsString(body));
		} catch (IOException e) {
			throw new MessageConnectorWriteException("Unable to encode the JSON message of " + record, e);
		}
	}

	/**
	 * @param payload     the JSON text of the message
	 * @param operation   the operation carried outside the payload (a header or a
	 *                    message property); may be null
	 * @param metadata    the message metadata, by field name
	 * @param description where the message comes from, used in error messages
	 */
	public EtlDatabaseObject decode(String payload, String operation, Map<String, Object> metadata,
			String description) {
		JsonNode document;
		JsonNode recordNode;
		ObjectNode record;
		String effectiveOperation;

		if (this.parser == null) {
			throw new IllegalStateException("This codec was not created for reading");
		}

		try {
			document = this.mapper.readTree(payload);
		} catch (IOException e) {
			throw new MessageConnectorReadException("Invalid JSON message at " + description, e);
		}

		effectiveOperation = operation;
		recordNode = document;

		if (this.envelope) {

			if (document == null || !document.isObject() || !document.has(ENVELOPE_RECORD)) {
				throw new MessageConnectorReadException(
						"Expected an envelope {\"operation\": ..., \"record\": {...}} at " + description);
			}

			recordNode = document.get(ENVELOPE_RECORD);

			if (document.hasNonNull(ENVELOPE_OPERATION)) {
				effectiveOperation = document.get(ENVELOPE_OPERATION).asText();
			}
		}

		if (recordNode == null || !recordNode.isObject()) {
			throw new MessageConnectorReadException("Expected one JSON object at " + description);
		}

		record = ((ObjectNode) recordNode).deepCopy();

		this.addMetadata(record, OPERATION_FIELD, MessageOperation.parse(effectiveOperation).name());

		if (metadata != null) {

			for (Map.Entry<String, Object> entry : metadata.entrySet()) {
				this.addMetadata(record, entry.getKey(), entry.getValue());
			}
		}

		return this.parser.parse(record, description);
	}

	private void addMetadata(ObjectNode record, String name, Object value) {

		if (this.declaredFields.contains(name) && !record.has(name)) {
			record.set(name, this.mapper.valueToTree(value));
		}
	}

	public static MessageRecordCodec forWriter(ConnectorResourceConfiguration resource) {
		return new MessageRecordCodec(resource, null);
	}

	public static MessageRecordCodec forReader(ConnectorResourceConfiguration resource,
			PrimaryDataSourceConfiguration source) {

		if (source == null) {
			throw new IllegalArgumentException("A message source requires its jsonDataSource");
		}

		return new MessageRecordCodec(resource, source);
	}

	private static ObjectMapper createMapper() {
		ObjectMapper mapper = new ObjectMapper();

		mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
		mapper.disable(SerializationFeature.INDENT_OUTPUT);
		mapper.setDateFormat(new StdDateFormat().withColonInTimeZone(true));
		mapper.setTimeZone(TimeZone.getDefault());

		return mapper;
	}

	private static JsonRecordParser createParser(JsonPrimaryDataSourceConfiguration configuration,
			ObjectMapper mapper) {
		List<JsonRecordDataSourceConfiguration> extras = new ArrayList<>();

		if (configuration.getParentSource() != null
				&& configuration.getParentSource().getExtraJsonRecordDataSource() != null) {

			for (JsonRecordDataSourceConfiguration extra : configuration.getParentSource()
					.getExtraJsonRecordDataSource()) {

				// Payload data sources are parsed during the transformation, from a field of
				// the record
				if (!extra.hasPayload()) {
					extras.add(extra);
				}
			}
		}

		return new JsonRecordParser(configuration, extras, mapper);
	}
}
