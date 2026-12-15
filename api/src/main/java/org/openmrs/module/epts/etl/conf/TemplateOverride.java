package org.openmrs.module.epts.etl.conf;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;

import org.openmrs.module.epts.etl.conf.interfaces.EtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.types.EtlTemplatOverrideType;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.ObjectMapperProvider;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

public class TemplateOverride extends AbstractEtlDataConfiguration {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	private String path;

	private JsonNode match;

	private JsonNode value;

	private EtlTemplatOverrideType type;

	private EtlTemplateInfo templateInfo;

	public String getPath() {
		return this.path;
	}

	public void setPath(String path) {
		this.path = path;
	}

	public JsonNode getMatch() {
		return this.match;
	}

	public void setMatch(JsonNode match) {
		this.match = match;
	}

	public JsonNode getValue() {
		return this.value;
	}

	public void setValue(JsonNode value) {
		this.value = value;
	}

	public EtlTemplatOverrideType getType() {
		return this.type;
	}

	public void setType(EtlTemplatOverrideType type) {
		this.type = type;
	}

	@Override
	public EtlConfiguration getRelatedEtlConf() {
		return this.templateInfo.getRelatedEtlConf();
	}

	@Override
	public EtlTemplateInfo getParentConf() {
		return this.templateInfo;
	}

	public void setParent(EtlTemplateInfo parent) {
		this.templateInfo = parent;
	}

	@SuppressWarnings({ "rawtypes", "unchecked" })
	public void apply(EtlDataConfiguration etlDataConfiguration) {

		if (etlDataConfiguration == null) {
			throw new EtlExceptionImpl("etlDataConfiguration cannot be null");
		}

		if (this.path == null || this.path.isBlank()) {
			throw new EtlExceptionImpl("Override path cannot be null or empty");
		}

		if (this.type == null) {
			throw new EtlExceptionImpl("Override type cannot be null");
		}

		try {
			ResolvedPath resolvedPath = this.resolveParentAndField(etlDataConfiguration, this.path);
			Object parentObject = resolvedPath.parentObject;
			Field targetField = resolvedPath.field;
			Object currentFieldValue;

			targetField.setAccessible(true);

			currentFieldValue = targetField.get(parentObject);

			if (!this.type.isOverride() && List.class.isAssignableFrom(targetField.getType())) {

				List targetList = (List) currentFieldValue;
				Class<?> itemType;
				int matchedIndex;

				if (targetList == null) {
					targetList = new ArrayList<>();
					targetField.set(parentObject, targetList);
				}

				itemType = this.resolveListItemType(targetField);

				if (this.type.isAddToList()) {

					Object itemValue;

					if (this.value == null || this.value.isNull()) {
						throw new EtlExceptionImpl(
								"ADD_TO_LIST override requires a non-null value for path: " + this.path);
					}

					itemValue = this.prepareValue(this.templateInfo, itemType);

					targetList.add(itemValue);

					return;
				}

				if (this.type.isAddAllToList()) {

					List<?> valuesToAdd = this.prepareListValue(this.templateInfo, targetField);

					if (valuesToAdd == null || valuesToAdd.isEmpty()) {
						return;
					}

					targetList.addAll(valuesToAdd);

					return;
				}

				matchedIndex = this.findMatchingElementIndex(targetList, this.match);

				if (matchedIndex < 0) {
					throw new EtlExceptionImpl("No matching element found in list '" + targetField.getName()
							+ "' for override path: '" + this.path + "' within the template " + this.getParentConf());
				}

				if (this.type.isUpdateOnList()) {

					Object itemValue;

					if (this.value == null || this.value.isNull()) {
						throw new EtlExceptionImpl("UPDATE override requires a non-null value for path: " + this.path);
					}

					itemValue = this.prepareValue(this.templateInfo, itemType);

					targetList.set(matchedIndex, itemValue);

					return;
				}

				if (this.type.isDeleteOnList()) {
					targetList.remove(matchedIndex);
					return;
				}

				throw new EtlExceptionImpl("Unsupported override type: " + this.type + " on List element.");
			} else if (this.type.isEmpty()) {
				targetField.set(parentObject, null);
			} else if (this.type.isOverride()) {
				Object newValue;

				if (this.value == null || this.value.isNull()) {
					throw new EtlExceptionImpl(
							this.type + " override type requires a non-null value for path: " + this.path);
				}

				newValue = this.prepareValue(this.templateInfo, targetField);

				targetField.set(parentObject, newValue);

				return;
			} else {
				throw new EtlConfException("Unsupported override type " + this.type + " for path: " + this.path);
			}

		} catch (EtlExceptionImpl e) {
			throw e;
		} catch (Exception e) {
			throw new EtlExceptionImpl("Error applying override on path '" + this.path + "'", e);
		}
	}

	private List<?> prepareListValue(EtlTemplateInfo templateInfo, Field targetField) throws IOException {

		String json;
		ObjectMapper mapper;
		Class<?> itemType;
		JavaType listType;

		if (this.value == null || this.value.isNull()) {
			return null;
		}

		if (!this.value.isArray()) {
			throw new EtlExceptionImpl(
					"ADD_ALL_TO_LIST override requires value to be a JSON array for path: " + this.path);
		}

		json = EtlDataConfiguration.resolvePlaceholders(this.value.toString(), null,
				templateInfo.getAllAvailableParameters(), true);

		mapper = new ObjectMapperProvider().getContext(targetField.getType());

		itemType = this.resolveListItemType(targetField);

		listType = mapper.getTypeFactory().constructCollectionType(List.class, itemType);

		return mapper.readValue(json, listType);
	}

	private Object prepareValue(EtlTemplateInfo templateInfo, Class<?> type) throws IOException {

		String json;

		if (this.value == null || this.value.isNull()) {
			return null;
		}

		json = EtlDataConfiguration.resolvePlaceholders(this.value.toString(), null,
				templateInfo.getAllAvailableParameters(), true);

		return new ObjectMapperProvider().getContext(type).readValue(json, type);
	}

	private Object prepareValue(EtlTemplateInfo templateInfo, Field targetField) throws IOException {

		String json;
		ObjectMapper mapper;

		if (this.value == null || this.value.isNull()) {
			return null;
		}

		json = EtlDataConfiguration.resolvePlaceholders(this.value.toString(), null,
				templateInfo.getAllAvailableParameters(), true);

		mapper = new ObjectMapperProvider().getContext(targetField.getType());

		if (List.class.isAssignableFrom(targetField.getType())) {
			Class<?> itemType = this.resolveListItemType(targetField);

			JavaType listType = mapper.getTypeFactory().constructCollectionType(List.class, itemType);

			return mapper.readValue(json, listType);
		}

		return mapper.readValue(json, targetField.getType());
	}

	private int findMatchingElementIndex(List<?> list, JsonNode matchNode) {

		if (matchNode == null || matchNode.isNull() || !matchNode.isObject()) {
			throw new EtlExceptionImpl("A valid match object is required for UPDATE/DELETE on list path: " + this.path);
		}

		for (int i = 0; i < list.size(); i++) {
			Object currentItem = list.get(i);

			if (this.matches(currentItem, matchNode)) {
				return i;
			}
		}

		return -1;
	}

	private boolean matches(Object candidate, JsonNode matchNode) {
		Iterator<String> fieldNames;

		if (candidate == null) {
			return false;
		}

		fieldNames = matchNode.fieldNames();

		while (fieldNames.hasNext()) {
			String fieldName = fieldNames.next();
			JsonNode expectedNode = matchNode.get(fieldName);

			Object actualValue = this.readFieldValue(candidate, fieldName);
			JsonNode actualNode = MAPPER.valueToTree(actualValue);

			if (!this.jsonValuesEqual(actualNode, expectedNode)) {
				return false;
			}
		}

		return true;
	}

	private boolean jsonValuesEqual(JsonNode actualNode, JsonNode expectedNode) {

		if (actualNode == null || actualNode.isNull()) {
			return expectedNode == null || expectedNode.isNull();
		}

		if (expectedNode == null || expectedNode.isNull()) {
			return actualNode.isNull();
		}

		if (actualNode.isNumber() && expectedNode.isNumber()) {
			return Objects.equals(actualNode.decimalValue(), expectedNode.decimalValue());
		}

		if (actualNode.isBoolean() && expectedNode.isBoolean()) {
			return actualNode.booleanValue() == expectedNode.booleanValue();
		}

		return actualNode.asText().equals(expectedNode.asText());
	}

	private Object readFieldValue(Object target, String fieldName) {

		try {
			Field field = this.findField(target.getClass(), fieldName);

			if (field == null) {
				throw new EtlExceptionImpl(
						"Field '" + fieldName + "' not found on class " + target.getClass().getName());
			}

			field.setAccessible(true);
			return field.get(target);
		} catch (IllegalAccessException e) {
			throw new EtlExceptionImpl(
					"Error reading field '" + fieldName + "' from class " + target.getClass().getName(), e);
		}
	}

	private ResolvedPath resolveParentAndField(Object root, String path) {

		String[] parts;
		Object currentObject;
		Field targetField;

		if (root == null) {
			throw new EtlExceptionImpl("Root object cannot be null while resolving path '" + path + "'");
		}

		if (path == null || path.isBlank()) {
			throw new EtlExceptionImpl("Invalid override path: " + path);
		}

		parts = path.split("\\.");

		if (parts.length == 0) {
			throw new EtlExceptionImpl("Invalid override path: " + path);
		}

		currentObject = root;

		for (int i = 0; i < parts.length - 1; i++) {

			String part = parts[i];

			Field field = this.findField(currentObject.getClass(), part);

			if (field == null) {
				throw new EtlExceptionImpl("Field '" + part + "' not found while resolving path '" + path
						+ "' on class " + currentObject.getClass().getName());
			}

			try {
				field.setAccessible(true);
				currentObject = field.get(currentObject);
			} catch (IllegalAccessException e) {
				throw new EtlExceptionImpl("Error accessing field '" + part + "' on path '" + path + "'", e);
			}

			if (currentObject == null) {
				throw new EtlExceptionImpl(
						"Intermediate object '" + part + "' is null while resolving path '" + path + "'");
			}

			if (currentObject instanceof List<?>) {

				List<?> list = (List<?>) currentObject;

				if (list.size() == 1) {
					currentObject = list.get(0);

					if (currentObject == null) {
						throw new EtlExceptionImpl(
								"The only element of list '" + part + "' is null while resolving path '" + path + "'");
					}

				} else {
					throw new EtlExceptionImpl(
							"Field '" + part + "' is a List with " + list.size() + " elements while resolving path '"
									+ path + "'. " + "Only Lists with exactly one element are supported "
									+ "when the List is not the last element of the path.");
				}
			}
		}

		targetField = this.findField(currentObject.getClass(), parts[parts.length - 1]);

		if (targetField == null) {
			throw new EtlExceptionImpl("Target field '" + parts[parts.length - 1] + "' not found on path '" + path
					+ "' on class " + currentObject.getClass().getName());
		}

		return new ResolvedPath(currentObject, targetField);
	}

	private Field findField(Class<?> clazz, String fieldName) {
		Class<?> current = clazz;

		while (current != null && current != Object.class) {

			try {
				return current.getDeclaredField(fieldName);
			} catch (NoSuchFieldException e) {
				current = current.getSuperclass();
			}
		}

		return null;
	}

	private Class<?> resolveListItemType(Field field) {
		Type genericType = field.getGenericType();
		Type[] args;
		Type itemType;

		if (!(genericType instanceof ParameterizedType)) {
			throw new EtlExceptionImpl("List field '" + field.getName() + "' does not declare a generic item type");
		}

		args = ((ParameterizedType) genericType).getActualTypeArguments();

		if (args.length != 1) {
			throw new EtlExceptionImpl("Unable to resolve item type for list field '" + field.getName() + "'");
		}

		itemType = args[0];

		if (itemType instanceof Class<?>) {
			return (Class<?>) itemType;
		}

		if (itemType instanceof ParameterizedType) {
			return (Class<?>) ((ParameterizedType) itemType).getRawType();
		}

		throw new EtlExceptionImpl(
				"Unsupported generic item type for list field '" + field.getName() + "': " + itemType);
	}

	@Override
	public void tryToReplacePlaceholders(EtlDatabaseObject schemaInfoSrc) {
	}

	@Override
	public String toString() {
		return this.getParentConf().getName() + " " + this.path;
	}

	@Override
	public TemplateOverride clone() {
		TemplateOverride clone = new TemplateOverride();

		clone.setPath(this.path);

		clone.setMatch(this.match != null ? this.match.deepCopy() : null);
		clone.setValue(this.value != null ? this.value.deepCopy() : null);

		clone.setType(this.type);

		return clone;
	}

	private static class ResolvedPath {

		private final Object parentObject;

		private final Field field;

		private ResolvedPath(Object parentObject, Field field) {
			this.parentObject = parentObject;
			this.field = field;
		}

		@Override
		public String toString() {
			return this.parentObject + " > " + this.field.getName();
		}
	}
}
