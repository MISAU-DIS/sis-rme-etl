package org.openmrs.module.epts.etl.model.base;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.exceptions.MissingFieldException;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;

import com.fasterxml.jackson.annotation.JsonIgnore;

public interface VO {

	public static final CommonUtilities utils = CommonUtilities.getInstance();

	boolean isExcluded();

	void setExcluded(boolean excluded);

	List<Field> getFields();

	@JsonIgnore
	default List<String> getFieldValuesAsString() {
		return this.getFieldValuesAsString(null);
	}

	@JsonIgnore
	default List<Object> getFieldValues() {
		return this.getFieldValues(null);
	}

	void load(ResultSet rs) throws SQLException;

	String generateTableName();

	/**
	 * Return a value of given field
	 * 
	 * @param fieldName of field to retrieve
	 * @return Return a value of given field
	 */
	default Object getFieldValue(String fieldName) throws MissingFieldException {
		return CommonUtilities.getInstance().getFieldValue(this, fieldName);
	}

	void setFieldValue(String fieldName, Object value);

	default List<Field> generateFields() {
		return utils.generateObjectFields(this);
	}

	@JsonIgnore
	default List<String> getFieldValuesAsString(List<String> fieldsNames) {

		List<String> fieldValues = new ArrayList<>();

		SimpleDateFormat sdf = new SimpleDateFormat("MM/dd/yyyy HH:mm:ss");

		for (Object o : this.getFieldValues(fieldsNames)) {

			if (o == null) {
				fieldValues.add("");
			} else if (o instanceof Date) {
				fieldValues.add(sdf.format((Date) o));
			} else {
				fieldValues.add(o.toString());
			}
		}

		return fieldValues;
	}

	@JsonIgnore
	default List<Object> getFieldValues(List<String> excludedFields) {
		List<Object> fieldsValues = new ArrayList<>(this.getFields().size());

		for (Field field : this.getFields()) {
			String fieldNameInSnakeCase;
			String fieldNameInCameCase;

			if (excludedFields != null && utils.containsAll(excludedFields, field.getName())) {
				continue;
			}

			fieldNameInSnakeCase = utils.parsetoSnakeCase(field.getName());
			fieldNameInCameCase = utils.parseToCamelCase(field.getName());

			try {
				fieldsValues.add(this.getFieldValue(fieldNameInSnakeCase));
			} catch (ForbiddenOperationException e) {
				fieldsValues.add(this.getFieldValue(fieldNameInCameCase));
			}
		}

		return fieldsValues;
	}

}
