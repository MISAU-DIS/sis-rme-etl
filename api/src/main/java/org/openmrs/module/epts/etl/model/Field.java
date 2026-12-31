package org.openmrs.module.epts.etl.model;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.UUID;

import org.openmrs.module.epts.etl.conf.AbstractEtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.etl.processor.transformer.FieldTransformingInfo;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.utilities.AttDefinedElements;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.DateAndTimeUtilities;
import org.openmrs.module.epts.etl.utilities.db.dialect.SqlIdentifiers;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * Esta classe representa o field de um formulário. ATENCAO que o formField pode
 * representar também o file.
 * 
 * @author JP. Boane
 * @version 1.0 29/10/2012
 */
public class Field extends AbstractEtlDataConfiguration implements Serializable {

	public static final Integer DEFAULT_INT_VALUE = -1;

	public static final Date DEFAULT_DATE_VALUE = DateAndTimeUtilities.createDate("1975-01-01");

	public static final String DEFAULT_STRING_VALUE = "UNDEFINED";

	private static final Boolean DEFAULT_BOOLEAN_VALUE = false;

	private static final long serialVersionUID = 1L;

	public static CommonUtilities utilities = CommonUtilities.getInstance();

	private String name;

	private Object value;

	private String dataType;

	private AttDefinedElements attDefinedElements;

	private Boolean allowNull;

	private Boolean timeStamp;

	private TypePrecision precision;

	private Class<?> typeClass;

	private Boolean autoIncrement;

	private FieldTransformingInfo transformingInfo;

	public Field() {
	}

	public Field(String name) {
		this.name = name;
	}

	public String getName() {
		return this.name;
	}

	public void setName(String name) {

		if (utilities.containsSpace(name)) {
			throw new ForbiddenOperationException("Space found on field " + name);
		}

		this.name = name;
	}

	public Object getValue() {
		return this.value;
	}

	public void setValue(Object value) {

		if (this.hasDataType() && value instanceof Double && (this.isIntegerField() || this.isLongField())) {
			this.value = utilities.forcarAproximacaoPorExcesso((Double) value);
		} else {
			this.value = value;
		}

		this.tryToParseValue();
	}

	public String getDataType() {
		return this.dataType;
	}

	public void setDataType(String dataType) {
		this.dataType = dataType;

		this.determineTypeClass();
	}

	@JsonIgnore
	public AttDefinedElements getAttDefinedElements() {
		return this.attDefinedElements;
	}

	public void setAttDefinedElements(AttDefinedElements attDefinedElements) {
		this.attDefinedElements = attDefinedElements;
	}

	@JsonIgnore
	public Boolean isAllowNull() {
		return this.allowNull != null && this.allowNull;
	}

	public void setAllowNull(Boolean allowNull) {
		this.allowNull = allowNull;
	}

	@JsonIgnore
	public Boolean isTimeStamp() {
		return this.timeStamp != null && this.timeStamp;
	}

	@JsonIgnore
	public void setTimeStamp(Boolean timeStamp) {
		this.timeStamp = timeStamp;
	}

	@JsonIgnore
	public TypePrecision getPrecision() {
		return this.precision;
	}

	public void setPrecision(TypePrecision precision) {
		this.precision = precision;
	}

	public Class<?> getTypeClass() {
		return this.typeClass;
	}

	public void setTypeClass(Class<?> typeClass) {
		this.typeClass = typeClass;
	}

	public Boolean isAutoIncrement() {
		return this.autoIncrement != null && this.autoIncrement;
	}

	public void setAutoIncrement(Boolean autoIncrement) {
		this.autoIncrement = autoIncrement;
	}

	public FieldTransformingInfo getTransformingInfo() {
		return this.transformingInfo;
	}

	public void setTransformingInfo(FieldTransformingInfo transformingInfo) {
		this.transformingInfo = transformingInfo;
	}

	@JsonIgnore
	public String getNameAsClassAtt() {
		return AttDefinedElements.convertTableAttNameToClassAttName(this.name);
	}

	@JsonIgnore
	public Boolean isDateField() {
		return AttDefinedElements.isDateType(this.getDataType());
	}

	@JsonIgnore
	public Boolean isNumericColumnType() {
		return AttDefinedElements.isNumeric(this.getDataType());
	}

	@JsonIgnore
	public Boolean isBooleanColumnType() {
		return AttDefinedElements.isBooleanType(this.getDataType());
	}

	@JsonIgnore
	public Boolean isIntegerField() {
		return AttDefinedElements.isInteger(this.getDataType());
	}

	@JsonIgnore
	public Boolean isLongField() {
		return AttDefinedElements.isLong(this.getDataType());
	}

	@JsonIgnore
	public Boolean isString() {
		return AttDefinedElements.isString(this.getDataType());
	}

	@JsonIgnore
	public Boolean isSmallIntType() {
		return AttDefinedElements.isSmallInt(this.getDataType());
	}

	public Boolean isTextField() {
		return utilities.isStringIn(this.getDataType(), "TEXT");
	}

	public Boolean isClob() {
		return AttDefinedElements.isClob(this.getDataType());
	}

	/**
	 * @return true if the column accepts integers and decimals
	 */
	@JsonIgnore
	public Boolean isNumberOfAnyScale() {
		return AttDefinedElements.isNumberOfAnyScale(this.getDataType());
	}

	public Boolean isDecimalField() {
		return AttDefinedElements.isDecimal(this.getDataType());
	}

	@Override
	public EtlDataConfiguration getParentConf() {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public EtlConfiguration getRelatedEtlConf() {
		return null;
	}

	@JsonIgnore
	public Boolean allowNull() {
		return this.isAllowNull();
	}

	@JsonIgnore
	public Boolean hasDataType() {
		return this.getDataType() != null;
	}

	private void tryToParseValue() {

		if (!this.hasDataType()) {
			return;
		}

		if (this.getTypeClass() == null) {
			this.determineTypeClass();
		}

		if (this.getValue() != null) {
			this.value = utilities.parseValue(this.getValue(), this.getTypeClass());
		}
	}

	@Override
	@JsonIgnore
	public String toString() {
		String toString = "[Name: " + this.getName();

		if (this.hasValue()) {
			toString += ", Value " + this.value + "]";
		} else {
			toString += "]";
		}

		return toString;
	}

	@Override
	public boolean equals(Object obj) {

		if (obj == null) {
			return false;
		}

		if (obj instanceof Field) {

			if (utilities.equalsFieldsName(this.name, ((Field) obj).name)) {
				return true;
			}
		}

		if (obj instanceof String) {
			return utilities.equalsFieldsName(this.name, obj.toString());
		}

		return super.equals(obj);
	}

	@JsonIgnore
	public Field createACopy() {
		Field f = new Field(this.name);

		f.setDataType(this.getDataType());
		f.setAllowNull(this.allowNull());

		return f;
	}

	public void copyFrom(Field f) {
		this.dataType = f.dataType;
		this.name = f.name;
		this.value = f.value;
		this.allowNull = f.allowNull;
		this.typeClass = f.typeClass;
		this.precision = f.precision;
		this.timeStamp = f.timeStamp;
		this.autoIncrement = f.autoIncrement;
		this.transformingInfo = f.transformingInfo;
	}

	@JsonIgnore
	public Field createACopyWithDefaultValue() {
		Field f = this.createACopy();

		if (f.isDateField()) {
			f.setValue(DEFAULT_DATE_VALUE);
		} else if (f.isNumericColumnType()) {
			f.setValue(DEFAULT_INT_VALUE);
		} else {
			f.setValue(DEFAULT_STRING_VALUE);
		}

		return f;
	}

	@JsonIgnore
	public Boolean hasValue() {
		return this.getValue() != null;
	}

	public void loadWithDefaultValue() {

		if (this.isDateField()) {
			this.setValue(DEFAULT_DATE_VALUE);
		} else if (this.isNumericColumnType()) {
			this.setValue(DEFAULT_INT_VALUE + 1);
		} else if (this.isBooleanColumnType()) {
			this.setValue(DEFAULT_BOOLEAN_VALUE);
		} else if (this.getName().equals("uuid")) {
			this.setValue(UUID.randomUUID().toString());
		} else {
			this.setValue(DEFAULT_STRING_VALUE);
		}
	}

	public String generateAliasedSelectColumn(TableConfiguration tabConf) {
		return tabConf.getTableAlias() + "." + SqlIdentifiers.quoteIfNeeded(this.name) + " "
				+ SqlIdentifiers.quoteIfNeeded(this.generateColumnLabel(tabConf));
	}

	/**
	 * @return the name of this field on the result of the queries generated for the
	 *         given table
	 */
	public String generateAliasedColumn(TableConfiguration tabConf) {
		return tabConf.hasAlias() ? this.generateColumnLabel(tabConf) : this.getName();
	}

	private String generateColumnLabel(TableConfiguration tabConf) {
		return SqlIdentifiers.shorten(tabConf.getTableAlias() + "_" + this.getName());
	}

	@JsonIgnore
	public String getValueAsSqlPart() {
		String v = "";

		String aspasAbrir = AttDefinedElements.aspasAbrir;
		String aspasFechar = AttDefinedElements.aspasFechar;

		if (this.getValue() == null) {
			v = "null";
		} else if (this.isNumericColumnType()) {
			v = this.getValue().toString();
		} else if (this.isDateField()) {
			v = aspasAbrir + DateAndTimeUtilities.formatToYYYYMMDD_HHMISS((Date) this.getValue()) + aspasFechar;
		} else if (this.isString()) {
			v = aspasAbrir + utilities.scapeQuotationMarks(this.getValue().toString()) + aspasFechar;
		} else {
			v = aspasAbrir + this.getValue().toString() + aspasFechar;
		}

		return v;
	}

	public String getFormatedValue() {

		if (this.getValue() instanceof Date) {
			return DateAndTimeUtilities.formatToYYYYMMDD_HHMISS((Date) this.getValue());
		}

		return this.getValue().toString();
	}

	public void determineTypeClass() {

		if (this.hasDataType()) {

			if (this.isNumberOfAnyScale()) {
				this.setTypeClass(Number.class);

				if (this.getPrecision() == null) {
					this.setPrecision(TypePrecision.init(20, 7));
				}
			} else if (this.isIntegerField()) {
				this.setTypeClass(Integer.class);

				if (this.getPrecision() == null) {
					this.setPrecision(TypePrecision.init(11, null));
				}
			} else if (this.isDateField()) {
				this.setTypeClass(Date.class);

			} else if (this.isLongField()) {
				this.setTypeClass(Long.class);

				if (this.getPrecision() == null) {
					this.setPrecision(TypePrecision.init(20, null));
				}
			} else if (this.isDecimalField()) {
				this.setTypeClass(Double.class);

				if (this.getPrecision() == null) {
					this.setPrecision(TypePrecision.init(20, 7));
				}
			} else if (this.isNumericColumnType()) {
				this.setTypeClass(Integer.class);

				if (this.getPrecision() == null) {
					this.setPrecision(TypePrecision.init(11, null));
				}
			} else if (this.isString()) {
				this.setTypeClass(String.class);

				if (this.getPrecision() == null) {
					this.setPrecision(TypePrecision.init(250, null));
				}
			} else if (this.isBooleanColumnType()) {
				this.setTypeClass(Boolean.class);
			}

			else {
				this.setTypeClass(Object.class);
			}
		} else {
			this.setTypeClass(null);
		}
	}

	@Override
	protected Object clone() throws CloneNotSupportedException {
		Field field = new Field();

		field.copyFrom(this);

		return field;
	}

	public Field cloneMe() {

		try {
			return (Field) this.clone();
		} catch (CloneNotSupportedException e) {
			throw new EtlExceptionImpl(e);
		}
	}

	public void tryToReplacePlaceholders(EtlDatabaseObject schemaInfoSrc) {
		this.setName(utilities.tryToReplacePlaceholders(this.getName(), schemaInfoSrc));

		if (this.hasValue() && this.getValue() instanceof String) {
			this.setValue(utilities.tryToReplacePlaceholders(this.getValue().toString(), schemaInfoSrc));
		}

		if (this.hasDataType()) {
			this.setValue(utilities.tryToReplacePlaceholders(this.getDataType(), schemaInfoSrc));
		}
	}

	public static Field fastCreateWithValue(String name, Object value) {
		Field f = new Field(name);

		f.setValue(value);

		return f;
	}

	public static Field fastCreateWithType(String name, String dataType) {
		Field f = new Field(name);

		f.setDataType(dataType);

		return f;
	}

	public static Field fastCreateField(String name) {
		Field f = new Field(name);

		return f;
	}

	public static Object getParameter(List<? extends Field> fields, String name) {
		Field field = CommonUtilities.getInstance().findOnArray(fields, new Field(name));

		return field != null ? field.value : null;
	}

	public static void printAll(List<? extends Field> fields) {
		for (Object field : fields)
			System.err.println(field);
	}

	/**
	 * Retorna o valor Integer correspondente ao valor do parametro identificado por
	 * 'paramName'; Se o parametro nao existir ou se o valor nao for compativel,
	 * retorna '0'
	 * 
	 * @param fields
	 * @param paramName
	 * @return
	 */
	public static Integer getInteger(List<? extends Field> fields, String paramName) {
		Object value = getParameter(fields, paramName);

		if (value == null) {
			return 0;
		}

		try {
			return Integer.parseInt((String) value);
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	/**
	 * Retorna o valor date correspondente ao valor do parametro identificado por
	 * 'paramName'; Se o parametro nao existir ou se o valor nao for compativel,
	 * retorna '0'
	 * 
	 * @param fields
	 * @param paramName
	 * @return
	 */
	public static Date getDate(List<? extends Field> fields, String paramName) {
		Object value = getParameter(fields, paramName);

		if (value == null) {
			return null;
		}

		try {
			return DateAndTimeUtilities.createDate((String) value, DateAndTimeUtilities.DATE_FORMAT);
		} catch (Exception e) {
			return null;
		}
	}

	/**
	 * Retorna o valor int correspondente ao valor do parametro identificado por
	 * 'paramName'; Se o parametro nao existir ou se o valor nao for compativel,
	 * retorna '0'
	 * 
	 * @param fields
	 * @param paramName
	 * @return
	 */
	public static int getInt(List<? extends Field> fields, String paramName) {
		Object value = getParameter(fields, paramName);

		if (value == null) {
			return 0;
		}

		try {
			return Integer.parseInt((String) value);
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	/**
	 * Retorna o valor double correspondente ao valor do parametro identificado por
	 * 'paramName'; Se o parametro nao existir ou se o valor nao for compativel,
	 * retorna '0'
	 * 
	 * @param fields
	 * @param paramName
	 * @return
	 */
	public static double getDouble(List<? extends Field> fields, String paramName) {
		Object value = getParameter(fields, paramName);

		if (value == null) {
			return 0;
		}

		try {
			return Double.parseDouble((String) value);
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	/**
	 * Retorna o valor String correspondente ao valor do parametro identificado por
	 * 'paramName'; Se o parametro nao existir ou se o valor nao for compativel,
	 * retorna '0'
	 * 
	 * @param fields
	 * @param paramName
	 * @return
	 */
	public static String getString(List<? extends Field> fields, String paramName) {
		Object value = getParameter(fields, paramName);

		if (value == null) {
			return "";
		}

		return (String) value;
	}

	public static String parseAllToCommaSeparatedName(List<Field> fields) {

		String commaSeparatedNames = "";

		if (!utilities.listHasElement(fields)) {
			return null;
		}

		for (Field f : fields) {

			if (!commaSeparatedNames.isEmpty()) {
				commaSeparatedNames += ", ";
			}

			commaSeparatedNames += f.getName();
		}

		return commaSeparatedNames;
	}

	public static List<String> parseAllToListOfName(List<Field> fields) {

		List<String> list;

		if (!utilities.listHasElement(fields)) {
			return null;
		}

		list = new ArrayList<>(fields.size());

		for (Field f : fields) {
			list.add(f.getName());
		}

		return list;
	}

	public static void tryToReplacePlaceholders(List<? extends Field> conditionalFields,
			EtlDatabaseObject schemaInfoSrc) {

		if (conditionalFields != null) {

			for (Field f : conditionalFields) {
				f.tryToReplacePlaceholders(schemaInfoSrc);
			}
		}
	}

	public static List<Field> cloneFields(List<Field> fields, EtlDatabaseObject originalObject) {
		List<Field> clonedFields = new ArrayList<>();

		if (utilities.listHasElement(fields)) {

			for (Field field : fields) {
				Field copy = field.createACopy();

				if (originalObject != null) {

					try {
						Object value = originalObject.getFieldValue(field.getName());

						copy.setValue(value);
					} catch (ForbiddenOperationException e) {
					}
				}

				clonedFields.add(copy);
			}
		}

		return clonedFields;
	}

	public static List<Field> parseFromNames(String[] fieldNames) {
		List<Field> fields;

		if (!utilities.arrayHasElement(fieldNames)) {
			return null;
		}

		fields = new ArrayList<>(fieldNames.length);

		for (String f : fieldNames) {
			fields.add(Field.fastCreateField(f));
		}

		return fields;
	}

}
