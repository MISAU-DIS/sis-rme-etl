package org.openmrs.module.epts.etl.conf.datasource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.RecordSchemaConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.json.JsonRecordParser;
import org.openmrs.module.epts.etl.conf.interfaces.EtlAdditionalDataSource;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataSource;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;
import org.openmrs.module.epts.etl.etl.processor.EtlProcessor;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.pojo.generic.GenericDatabaseObject;
import org.openmrs.module.epts.etl.utilities.ObjectMapperProvider;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Logical ETL data source extracted from one node of a JSON document embedded in a record.
 * <p>
 * Without {@link #getPayload() payload}, the document is the primary JSON record itself and the data source is parsed
 * together with it. With a payload ({@code @field} or {@code @dataSource.field}), the document is the JSON text held
 * by that field of any record available in the transformation context (for instance a JDBC column); it is parsed once
 * per record, during the transformation. {@link #getPath() path} selects the node, {@link #getMatch() match} selects
 * one element of an array and {@link #getFormat() format} tells how the fields are laid out in the node.
 */
public class JsonRecordDataSourceConfiguration extends AbstractRecordPrimaryDataSourceConfiguration
		implements EtlAdditionalDataSource {

	private static final ThreadLocal<ParsedPayload> LAST_PARSED_PAYLOAD = new ThreadLocal<>();

	private ConnectorResourceConfiguration resource;

	private transient ConnectorResource resolvedResource;

	private String path;

	private JsonRecordCardinality cardinality;

	private Boolean required;

	private String condition;

	private List<Field> fields;

	private String payload;

	private JsonRecordFormat format;

	private Map<String, Object> match;

	private RecordSchemaConfiguration recordSchema;

	private transient PrimaryDataSourceConfiguration relatedPrimaryDataSource;

	private transient ObjectMapper mapper;

	@Override
	public ConnectorResourceConfiguration getResource() {
		return this.resource;
	}

	@Override
	public void setResource(ConnectorResourceConfiguration resource) {
		this.resource = resource;
	}

	@Override
	@JsonIgnore
	public ConnectorResource getResolvedResource() {
		return this.resolvedResource;
	}

	@Override
	@JsonIgnore
	public void setResolvedResource(ConnectorResource resolvedResource) {
		this.resolvedResource = resolvedResource;
	}

	public String getPath() {
		return this.path;
	}

	public void setPath(String path) {
		this.path = path;
	}

	public JsonRecordCardinality getCardinality() {
		return this.cardinality == null ? JsonRecordCardinality.ONE : this.cardinality;
	}

	public void setCardinality(JsonRecordCardinality cardinality) {
		this.cardinality = cardinality;
	}

	@Override
	public Boolean isRequired() {
		return isTrue(this.required);
	}

	public void setRequired(Boolean required) {
		this.required = required;
	}

	@Override
	public String getCondition() {
		return this.condition;
	}

	public void setCondition(String condition) {
		this.condition = condition;
	}

	@Override
	public List<Field> getFields() {

		if (this.fields == null && this.recordSchema != null) {
			this.fields = this.recordSchema.resolveFields("JSON data source '" + this.getName() + "'");
		}

		return this.fields;
	}

	@Override
	public void setFields(List<Field> fields) {
		this.fields = fields;
	}

	public String getPayload() {
		return this.payload;
	}

	public void setPayload(String payload) {
		this.payload = payload;
	}

	public JsonRecordFormat getFormat() {
		return this.format == null ? JsonRecordFormat.OBJECT : this.format;
	}

	public void setFormat(JsonRecordFormat format) {
		this.format = format;
	}

	public Map<String, Object> getMatch() {
		return this.match;
	}

	public void setMatch(Map<String, Object> match) {
		this.match = match;
	}

	public RecordSchemaConfiguration getRecordSchema() {
		return this.recordSchema;
	}

	public void setRecordSchema(RecordSchemaConfiguration recordSchema) {
		this.recordSchema = recordSchema;
	}

	@Override
	public PrimaryDataSourceConfiguration getRelatedPrimaryDataSource() {
		return this.relatedPrimaryDataSource;
	}

	@Override
	public void setRelatedPrimaryDataSource(PrimaryDataSourceConfiguration primaryDataSource) {
		this.relatedPrimaryDataSource = primaryDataSource;
		super.setParentSource(primaryDataSource == null ? null : primaryDataSource.getParentSource());
	}

	@Override
	protected String getSourceTypeName() {
		return "extraJsonRecordDataSource";
	}

	@Override
	public EtlDataConfiguration getParentConf() {
		return this.relatedPrimaryDataSource;
	}

	@Override
	public EtlConfiguration getRelatedEtlConf() {

		if (this.relatedPrimaryDataSource != null) {
			return this.relatedPrimaryDataSource.getRelatedEtlConf();
		}

		return super.getRelatedEtlConf();
	}

	@Override
	public void setParentConf(EtlDataConfiguration relatedParent) {

		if (!(relatedParent instanceof PrimaryDataSourceConfiguration)) {
			throw new org.openmrs.module.epts.etl.exceptions.EtlConfException(
					"An extra JSON record data source must belong to a primary data source");
		}
		this.setRelatedPrimaryDataSource((PrimaryDataSourceConfiguration) relatedParent);
	}

	@Override
	public EtlDatabaseObject loadRelatedSrcObject(EtlProcessor processor, EtlDatabaseObject srcObject,
			EtlDatabaseObject dstObject, List<EtlDatabaseObject> avaliableSrcObjects, ConnectorRecordReader<?> reader)
			throws DBException {

		if (this.hasPayload()) {
			return this.loadFromPayload(srcObject, avaliableSrcObjects);
		}

		if (avaliableSrcObjects != null) {

			for (EtlDatabaseObject object : avaliableSrcObjects) {

				if (object != null && object.getRelatedConfiguration() == this) {
					return object;
				}
			}
		}

		if (srcObject != null && srcObject.getAuxLoadObject() != null) {

			for (EtlDatabaseObject object : srcObject.getAuxLoadObject()) {

				if (object != null && object.getRelatedConfiguration() == this) {
					return object;
				}
			}
		}
		return null;
	}

	public boolean hasPayload() {
		return utilities.stringHasValue(this.payload);
	}

	public boolean hasMatch() {
		return this.match != null && !this.match.isEmpty();
	}

	@Override
	public void fullLoad(Connection conn) throws DBException {
		String description;

		description = "JSON data source '" + this.getName() + "'";

		if (this.hasPayload()) {

			if (!this.payload.trim().startsWith("@")) {
				throw new EtlConfException(description + ": the payload must reference a field (@field or "
						+ "@dataSource.field), found '" + this.payload + "'");
			}

			if (this.getCardinality() == JsonRecordCardinality.MANY) {
				throw new EtlConfException(description + ": a payload data source produces a single record; "
						+ "use cardinality ONE (with match to select an array element)");
			}
		} else {

			if (this.getFormat() != JsonRecordFormat.OBJECT) {
				throw new EtlConfException(description + ": format " + this.getFormat() + " requires a payload");
			}

			if (this.hasMatch()) {
				throw new EtlConfException(description + ": match requires a payload");
			}
		}

		super.fullLoad(conn);
	}

	@Override
	public Class<? extends EtlDatabaseObject> generateEtlRecordClass(EtlSide side) {

		if (this.hasPayload()) {
			this.setEtlRecordClass(GenericDatabaseObject.class);

			return GenericDatabaseObject.class;
		}

		return super.generateEtlRecordClass(side);
	}

	@Override
	public void generateRelatedPojoClass(EtlSide side, Boolean fullClass) {

		if (this.hasPayload()) {
			this.setEtlRecordClass(GenericDatabaseObject.class);

			return;
		}

		super.generateRelatedPojoClass(side, fullClass);
	}

	private EtlDatabaseObject loadFromPayload(EtlDatabaseObject srcObject, List<EtlDatabaseObject> availableObjects) {
		Object text;
		JsonNode root;
		JsonNode selected;

		text = this.resolvePayloadText(srcObject, availableObjects);

		if (text == null) {
			return null;
		}

		root = this.parsePayload(text instanceof byte[] ? new String((byte[]) text, StandardCharsets.UTF_8)
				: text.toString());

		selected = JsonRecordParser.select(root, utilities.stringHasValue(this.getPath()) ? this.getPath() : "");

		if (selected != null && selected.isArray()) {
			selected = this.selectMatchingElement(selected);
		} else if (selected != null && this.hasMatch() && !this.matches(selected)) {
			selected = null;
		}

		if (selected == null || selected.isMissingNode() || selected.isNull()) {
			return null;
		}

		if (!selected.isObject()) {
			throw new EtlConfException("JSON data source '" + this.getName() + "' expects an object at path '"
					+ this.getPath() + "' of the payload " + this.payload);
		}

		return this.getFormat() == JsonRecordFormat.COLUMN_LIST ? this.createFromColumnList(selected)
				: this.createFromObject(selected);
	}

	private Object resolvePayloadText(EtlDatabaseObject srcObject, List<EtlDatabaseObject> availableObjects) {
		String reference;
		String dataSourceName;
		String fieldName;
		List<EtlDatabaseObject> candidates;
		int separator;

		reference = this.payload.trim().substring(1);
		separator = reference.lastIndexOf('.');
		dataSourceName = separator > 0 ? reference.substring(0, separator) : null;
		fieldName = separator > 0 ? reference.substring(separator + 1) : reference;

		candidates = new ArrayList<>();

		if (srcObject != null) {
			candidates.add(srcObject);
		}

		if (availableObjects != null) {
			candidates.addAll(availableObjects);
		}

		for (EtlDatabaseObject candidate : candidates) {
			Object value;

			if (candidate == null || (dataSourceName != null && !this.belongsTo(candidate, dataSourceName))) {
				continue;
			}

			try {
				value = candidate.getFieldValue(fieldName);
			} catch (RuntimeException e) {
				continue;
			}

			if (value != null) {
				return value;
			}
		}

		return null;
	}

	private boolean belongsTo(EtlDatabaseObject candidate, String dataSourceName) {
		Object configuration;

		configuration = candidate.getRelatedConfiguration();

		if (!(configuration instanceof EtlDataSource)) {
			return false;
		}

		return dataSourceName.equalsIgnoreCase(
				((EtlDataSource) configuration).getName())
				|| dataSourceName.equalsIgnoreCase(
						((EtlDataSource) configuration).getAlias());
	}

	private JsonNode parsePayload(String text) {
		ParsedPayload last;
		JsonNode parsed;

		last = JsonRecordDataSourceConfiguration.LAST_PARSED_PAYLOAD.get();

		if (last != null && (last.text == text || last.text.equals(text))) {
			return last.root;
		}

		try {
			parsed = this.mapper().readTree(text);
		} catch (JsonProcessingException e) {
			throw new EtlConfException("The payload of the JSON data source '" + this.getName()
					+ "' is not valid JSON: " + e.getOriginalMessage(), e);
		} catch (IOException e) {
			throw new EtlConfException("The payload of the JSON data source '" + this.getName()
					+ "' could not be read: " + e.getMessage(), e);
		}

		JsonRecordDataSourceConfiguration.LAST_PARSED_PAYLOAD.set(new ParsedPayload(text, parsed));

		return parsed;
	}

	private JsonNode selectMatchingElement(JsonNode array) {

		for (JsonNode element : array) {

			if (!this.hasMatch() || this.matches(element)) {
				return element;
			}
		}

		return null;
	}

	private boolean matches(JsonNode element) {

		for (Map.Entry<String, Object> condition : this.match.entrySet()) {
			JsonNode value;

			value = element.get(condition.getKey());

			if (value == null || value.isNull()) {

				if (condition.getValue() != null) {
					return false;
				}
			} else if (condition.getValue() == null || !value.asText().equals(condition.getValue().toString())) {
				return false;
			}
		}

		return true;
	}

	private EtlDatabaseObject createFromObject(JsonNode node) {
		List<Field> recordFields;
		Iterator<Map.Entry<String, JsonNode>> properties;

		recordFields = new ArrayList<>();

		if (!utilities.listHasElement(this.getFields())) {

			properties = node.fields();

			while (properties.hasNext()) {
				Map.Entry<String, JsonNode> property;
				Field recordField;

				property = properties.next();

				recordField = Field.fastCreateWithType(property.getKey(), null);
				recordField.setValue(property.getValue().isNull() ? null
						: this.mapper().convertValue(property.getValue(), Object.class));

				recordFields.add(recordField);
			}

			return this.newRecord(recordFields);
		}

		for (Field field : this.getFields()) {
			JsonNode value;
			Field recordField;

			value = node.get(field.getName());
			recordField = Field.fastCreateWithType(field.getName(), field.getDataType());

			recordField.setValue(value == null || value.isNull() ? null
					: field.getTypeClass() == null ? this.mapper().convertValue(value, Object.class)
							: this.mapper().convertValue(value, field.getTypeClass()));

			recordFields.add(recordField);
		}

		return this.newRecord(recordFields);
	}

	private EtlDatabaseObject createFromColumnList(JsonNode node) {
		List<Field> recordFields;
		Set<String> names;
		JsonNode columns;

		recordFields = new ArrayList<>();
		names = new HashSet<>();
		columns = node.get("columns");

		if (columns != null && columns.isArray()) {

			for (JsonNode column : columns) {
				JsonNode name;
				JsonNode type;
				JsonNode value;
				Field recordField;

				name = column.get("name");

				if (name == null || name.isNull() || !names.add(name.asText().toLowerCase(Locale.ROOT))) {
					continue;
				}

				type = column.get("column_type");
				value = column.get("value");

				recordField = Field.fastCreateWithType(name.asText(), type == null || type.isNull() ? null
						: type.asText());
				recordField.setValue(
						value == null || value.isNull() ? null : this.mapper().convertValue(value, Object.class));

				recordFields.add(recordField);
			}
		}

		if (!utilities.listHasElement(this.getFields())) {
			return this.newRecord(recordFields);
		}

		for (Field field : this.getFields()) {

			if (names.add(field.getName().toLowerCase(Locale.ROOT))) {
				recordFields.add(Field.fastCreateWithType(field.getName(), field.getDataType()));
			}
		}

		return this.newRecord(recordFields);
	}

	private EtlDatabaseObject newRecord(List<Field> recordFields) {
		GenericDatabaseObject record;

		record = new GenericDatabaseObject(this);
		record.setFields(recordFields);

		return record;
	}

	private ObjectMapper mapper() {

		if (this.mapper == null) {
			this.mapper = new ObjectMapperProvider().getContext(EtlDatabaseObject.class);
		}

		return this.mapper;
	}

	@Override
	public TableConfiguration retrieveRelatedTableConf() {
		return null;
	}

	private static final class ParsedPayload {

		private final String text;

		private final JsonNode root;

		private ParsedPayload(String text, JsonNode root) {
			this.text = text;
			this.root = root;
		}
	}
}
