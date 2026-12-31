package org.openmrs.module.epts.etl.utilities;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.openmrs.module.epts.etl.conf.Key;
import org.openmrs.module.epts.etl.conf.datasource.QueryDataSourceConfig;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.pojo.generic.EtlObjectConfiguration;

/**
 * Utilities class which help to define att elements for class like Att
 * definition, getter and setter definition, etc
 * 
 * @author jpboane
 */
public class AttDefinedElements {

	private static CommonUtilities utilities = CommonUtilities.getInstance();

	public static String aspasAbrir = "\"";

	public static String aspasFechar = "\"";

	private String attDefinition;

	private String setterDefinition;

	private String getterDefinition;

	private String resultSetLoadDefinition;

	private String sqlInsertFirstPartDefinition;

	private String sqlInsertLastEndPartDefinition;

	private String sqlUpdateDefinition;

	private String sqlInsertParamDefinifion;

	private String sqlUpdateParamDefinifion;

	private String sqlInsertValues;

	private String attName;

	private String attType;

	private String dbAttName;

	private String aliasedDbAttName;

	private String dbAttType;

	private boolean isPartOfObjectId;

	private boolean isLast;

	private boolean usesFieldWrapper;

	private EtlObjectConfiguration pojoble;

	private AttDefinedElements(String dbAttName, String dbAttType, boolean isLast, EtlObjectConfiguration pojoble,
			boolean usesFieldWrapper) {
		Key key;

		this.dbAttName = dbAttName;
		this.dbAttType = dbAttType;
		this.isLast = isLast;
		this.pojoble = pojoble;
		this.usesFieldWrapper = usesFieldWrapper;

		key = new Key(dbAttName);

		if (this.pojoble.getPrimaryKey() != null) {
			this.isPartOfObjectId = this.pojoble.getPrimaryKey().containsKey(key);
		}
	}

	public String getAttDefinition() {
		return this.attDefinition;
	}

	public String getSetterDefinition() {
		return this.setterDefinition;
	}

	public void setSetterDefinition(String setterDefinition) {
		this.setterDefinition = setterDefinition;
	}

	public String getGetterDefinition() {
		return this.getterDefinition;
	}

	public void setGetterDefinition(String getterDefinition) {
		this.getterDefinition = getterDefinition;
	}

	public String getResultSetLoadDefinition() {
		return this.resultSetLoadDefinition;
	}

	public String getSqlInsertFirstPartDefinition() {
		return this.sqlInsertFirstPartDefinition;
	}

	public void setSqlInsertFirstPartDefinition(String sqlInsertFirstPartDefinition) {
		this.sqlInsertFirstPartDefinition = sqlInsertFirstPartDefinition;
	}

	public String getSqlInsertLastEndPartDefinition() {
		return this.sqlInsertLastEndPartDefinition;
	}

	public void setSqlInsertLastEndPartDefinition(String sqlInsertLastEndPartDefinition) {
		this.sqlInsertLastEndPartDefinition = sqlInsertLastEndPartDefinition;
	}

	public String getSqlUpdateDefinition() {
		return this.sqlUpdateDefinition;
	}

	public void setSqlUpdateDefinition(String sqlUpdateDefinition) {
		this.sqlUpdateDefinition = sqlUpdateDefinition;
	}

	public String getSqlInsertParamDefinifion() {
		return this.sqlInsertParamDefinifion;
	}

	public void setSqlInsertParamDefinifion(String sqlInsertParamDefinifion) {
		this.sqlInsertParamDefinifion = sqlInsertParamDefinifion;
	}

	public String getSqlUpdateParamDefinifion() {
		return this.sqlUpdateParamDefinifion;
	}

	public void setSqlUpdateParamDefinifion(String sqlUpdateParamDefinifion) {
		this.sqlUpdateParamDefinifion = sqlUpdateParamDefinifion;
	}

	public String getSqlInsertValues() {
		return this.sqlInsertValues;
	}

	public String getAttName() {
		return this.attName;
	}

	public void setAttName(String attName) {
		this.attName = attName;
	}

	public String getAttType() {
		return this.attType;
	}

	public void setAttType(String attType) {
		this.attType = attType;
	}

	public String getAliasedDbAttName() {
		return this.aliasedDbAttName;
	}

	public void setAliasedDbAttName(String aliasedDbAttName) {
		this.aliasedDbAttName = aliasedDbAttName;
	}

	public boolean isPartOfObjectId() {
		return this.isPartOfObjectId;
	}

	public boolean isLast() {
		return this.isLast;
	}

	public void setAttDefinigtion(String attDefinigtion) {
		this.attDefinition = attDefinigtion;
	}

	private boolean isDate() {
		return utilities.isStringIn(this.attType, "java.util.Date", "Date");
	}

	private boolean isString() {
		return utilities.isStringIn(this.attType, "java.lang.String", "String");
	}

	private boolean isNumeric() {
		return utilities.isStringIn(this.attType.toLowerCase(), "int", "integer", "long", "byte", "short", "double",
				"float");
	}

	public String getSqlUpdateDefinition(EtlDatabaseObject obj) {
		Object value = null;

		try {
			value = obj.getFieldValue(this.dbAttName);
		} catch (ForbiddenOperationException e) {
			value = obj.getFieldValue(this.attName);
		}

		if (value == null) {
			value = "null";
		} else if (this.isNumeric()) {
			value = value.toString();
		} else if (this.isDate()) {
			value = aspasAbrir + DateAndTimeUtilities.formatToYYYYMMDD_HHMISS((Date) value) + aspasFechar;
		} else if (this.isString()) {
			value = aspasAbrir + utilities.scapeQuotationMarks(value.toString()) + aspasFechar;
		} else {
			value = aspasAbrir + value.toString() + aspasFechar;
		}

		return this.sqlUpdateDefinition.replaceAll("\\?", value.toString());
	}

	private void generateElemets(boolean useAliasedDbAttName) {
		String aspasAbrir = "\"\\\"\"+";
		String aspasFechar = "+\"\\\"\"";
		String valueExpression;

		try {
			this.attType = convertDatabaseTypeTOJavaType(this.dbAttName, this.dbAttType);
		} catch (Exception e) {
			this.attType = "String";
		}

		this.attName = convertTableAttNameToClassAttName(this.dbAttName);

		if (useAliasedDbAttName) {
			this.aliasedDbAttName = this.defineAliasedDbAttName(this.dbAttName);
		}

		this.attDefinition = this.usesFieldWrapper ? defineAtt(this.attName, this.dbAttName, this.dbAttType)
				: defineAtt(this.attName, this.attType);
		this.setterDefinition = this.usesFieldWrapper ? defineSetterMethod(this.attName, this.attType)
				: defineLegacySetterMethod(this.attName, this.attType);
		this.getterDefinition = this.usesFieldWrapper ? defineGetterMethod(this.attName)
				: defineLegacyGetterMethod(this.attName, this.attType);
		this.resultSetLoadDefinition = this.defineResultSetLoadDefinition(useAliasedDbAttName);

		this.sqlInsertFirstPartDefinition = "`" + this.dbAttName + "`" + (this.isLast ? "" : ", ");
		this.sqlInsertLastEndPartDefinition = "?" + (this.isLast ? "" : ", ");
		this.sqlUpdateDefinition = "`" + this.dbAttName + "`" + " = ?" + (this.isLast ? "" : ", ");

		valueExpression = "this." + this.attName + (this.usesFieldWrapper ? ".getValue()" : "");
		this.sqlInsertParamDefinifion = valueExpression + (this.isLast ? "" : ", ");
		this.sqlUpdateParamDefinifion = valueExpression + (this.isLast ? "" : ", ");

		if (this.isNumeric()) {
			this.sqlInsertValues = valueExpression;
		} else if (this.isDate()) {
			this.sqlInsertValues = valueExpression + " != null ? " + aspasAbrir
					+ " DateAndTimeUtilities.formatToYYYYMMDD_HHMISS((java.util.Date) " + valueExpression + ")  "
					+ aspasFechar + " : null";
		} else if (this.isString()) {
			this.sqlInsertValues = valueExpression + " != null ? " + aspasAbrir + " utilities.scapeQuotationMarks("
					+ valueExpression + ".toString())  " + aspasFechar + " : null";
		} else {
			this.sqlInsertValues = valueExpression + " != null ? " + aspasAbrir + valueExpression + aspasFechar
					+ " : null";
		}

		this.sqlInsertValues = "(" + this.sqlInsertValues + (this.isLast ? ")" : ") + \",\" + ");
	}

	private String defineAliasedDbAttName(String dbAttName) {
		return "utilities.concatStringsWithSeparator(this.getRelatedConfiguration().getAlias(), \"" + dbAttName
				+ "\", \"_\" )";
	}

	public String defineSqlInsertValue(EtlDatabaseObject obj) {
		String sqlInsertValues = "";

		Object value = null;

		try {
			value = obj.getFieldValue(this.dbAttName);
		} catch (ForbiddenOperationException e) {
			value = obj.getFieldValue(this.attName);
		}

		if (value == null) {
			sqlInsertValues = "null";
		} else if (this.isNumeric()) {
			sqlInsertValues = value.toString();
		} else if (this.isDate()) {
			sqlInsertValues = aspasAbrir + DateAndTimeUtilities.formatToYYYYMMDD_HHMISS((Date) value) + aspasFechar;
		} else if (this.isString()) {
			sqlInsertValues = aspasAbrir + utilities.scapeQuotationMarks(value.toString()) + aspasFechar;
		} else {
			sqlInsertValues = aspasAbrir + value.toString() + aspasFechar;
		}

		sqlInsertValues = "(" + sqlInsertValues + (this.isLast ? ")" : ")" + ",");

		return sqlInsertValues;
	}

	private String defineResultSetLoadDefinition(boolean useAlias) {

		String attDefinition = utilities.parseToCamelCase(this.dbAttName) + "AttName";

		String loadStr = "String " + attDefinition + " = "
				+ (useAlias ? this.aliasedDbAttName : "\"" + this.dbAttName + "\"") + ";\n\n";

		String retrieveExpression = "BaseVO.retrieveFieldValue(" + attDefinition + ", \""
				+ removeStrangeCharactersOnString(this.dbAttType) + "\", rs)";

		if (this.usesFieldWrapper) {
			loadStr += "\t\tthis." + this.attName + ".setValue(" + retrieveExpression + ");";
		} else if (this.attType.equals("String")) {
			loadStr += "\t\tthis." + this.attName + " = AttDefinedElements.removeStrangeCharactersOnString((String) "
					+ retrieveExpression + ");";
		} else {
			loadStr += "\t\tthis." + this.attName + " = (" + this.attType + ") " + retrieveExpression + ";";
		}

		return loadStr;
	}

	public String generateCopyToOtherCommand(String otheObjectIdentifier) {
		return otheObjectIdentifier + "." + this.getAttName() + " = "
				+ (this.usesFieldWrapper ? "copyGeneratedField(this." + this.getAttName() + ")"
						: "this." + this.getAttName())
				+ ";";
	}

	public String generateCopyToThisCommand(String toCopyFromObjectIdentifier) {
		return "this." + this.getAttName() + " = "
				+ (this.usesFieldWrapper
						? "copyGeneratedField(" + toCopyFromObjectIdentifier + "." + this.getAttName() + ")"
						: toCopyFromObjectIdentifier + "." + this.getAttName())
				+ ";";
	}

	public static String removeStrangeCharactersOnString(String str) {

		if (!utilities.stringHasValue(str)) {
			return str;
		}

		return utilities.removeCharactersOnString(str, "\\\\");
	}

	public static String defineSqlAtribuitionString(String attName, Object attValue) {
		String sqlAtribuitionString = "";

		if (attValue instanceof String && ((String) attValue).startsWith("@")) {
			sqlAtribuitionString = attName + " = " + attValue;
		} else if (utilities.isNumeric(attValue.toString())) {
			sqlAtribuitionString = attName + " = " + attValue;
		} else if (attValue instanceof Date) {
			sqlAtribuitionString = attName + " = " + aspasAbrir
					+ DateAndTimeUtilities.formatToYYYYMMDD_HHMISS((Date) attValue) + aspasFechar;
		} else if (attValue instanceof String) {
			sqlAtribuitionString = attName + " = " + aspasAbrir + utilities.scapeQuotationMarks(attValue.toString())
					+ aspasFechar;
		} else {
			sqlAtribuitionString = attName + " = " + aspasAbrir + attName + aspasFechar;
		}

		return sqlAtribuitionString;
	}

	public static boolean isNumeric(String attType) {
		return utilities.isStringIn(attType.toLowerCase(), "int", "integer", "long", "byte", "short", "double", "float",
				"tinyint", "smallint", "mediumint", "bigint", "bigint unsigned", "int unsigned", "decimal", "numeric",
				"real", "number");
	}

	public static boolean isString(String attType) {
		return utilities.isStringIn(attType.toLowerCase(), "java.lang.string", "string", "varchar", "char", "text",
				"mediumtext", "longtext");
	}

	public static AttDefinedElements define(String dbAttName, String dbAttType, boolean isLast,
			EtlObjectConfiguration pojoble) {
		return define(dbAttName, dbAttType, isLast, pojoble, true);
	}

	public static AttDefinedElements define(String dbAttName, String dbAttType, boolean isLast,
			EtlObjectConfiguration pojoble, boolean usesFieldWrapper) {

		AttDefinedElements elements = new AttDefinedElements(dbAttName, dbAttType, isLast, pojoble, usesFieldWrapper);

		elements.generateElemets(!(pojoble instanceof QueryDataSourceConfig));

		return elements;
	}

	public static String defineAtt(String attName, String dbAttName, String dbAttType) {
		return "	private Field " + attName + " = Field.fastCreateWithType(\""
				+ removeStrangeCharactersOnString(dbAttName) + "\", \"" + removeStrangeCharactersOnString(dbAttType)
				+ "\");";
	}

	public static String defineAtt(String attName, String attType) {
		return "	private " + attType + " " + attName + ";";
	}

	public static String defineGetterMethod(String attName) {
		String cAttName = attName.toUpperCase().charAt(0) + attName.substring(1);

		return "	public Field get" + cAttName + "(){ \n" + "		return this." + attName + ";\n" + "	}";

	}

	public static String defineSetterMethod(String attName, String attType) {
		String cAttName = attName.toUpperCase().charAt(0) + attName.substring(1);

		return "	public void set" + cAttName + "(Field " + attName + "){ \n" + "	 	this." + attName + " = "
				+ attName + ";\n" + "	}\n\n" + "	public void set" + cAttName + "Value(" + attType
				+ " value){ \n		this." + attName + ".setValue(value);\n	}";
	}

	private static String defineLegacyGetterMethod(String attName, String attType) {
		String cAttName = attName.toUpperCase().charAt(0) + attName.substring(1);

		return "	public " + attType + " get" + cAttName + "(){ \n" + "		return this." + attName + ";\n" + "	}";
	}

	private static String defineLegacySetterMethod(String attName, String attType) {
		String cAttName = attName.toUpperCase().charAt(0) + attName.substring(1);

		return "	public void set" + cAttName + "(" + attType + " " + attName + "){ \n" + "	 	this." + attName
				+ " = " + attName + ";\n" + "	}";
	}

	public static String defineDefaultGetterMethod(String attName, String attType) {
		String cAttName = attName.toUpperCase().charAt(0) + attName.substring(1);

		if (isNumeric(attType)) {
			return "	public " + attType + " get" + cAttName + "(){ \n" + "		return 0;\n" + "	}";
		}

		return "	public " + attType + " get" + cAttName + "(){ \n" + "		return null;\n" + "	}";

	}

	public static String defineDefaultSetterMethod(String attName, String attType) {
		String cAttName = attName.toUpperCase().charAt(0) + attName.substring(1);

		return "	public void set" + cAttName + "(" + attType + " " + attName + "){ }";
	}

	public static String convertTableAttNameToClassAttName(String tableAttName) {
		return utilities.convertTableAttNameToClassAttName(tableAttName);
	}

	public static String convertDatabaseTypeTOJavaType(String fieldName, String databaseType) {
		databaseType = databaseType.toUpperCase();

		/*
		 * NOTE: Temporary Convert INT8 and SERIAL as Integer as Postgres use INT8 for
		 * serial columns (PK) Which is INT8. note that this type should be converted to
		 * LONG but as if the core of Epts-Etl use Integer for PK for now we are forcing
		 * INT8 to be Integer
		 */
		if (utilities.isStringIn(databaseType, "INT", "MEDIUMINT", "INT8", "BIGINT", "SERIAL", "SERIAL4",
				"INT UNSIGNED")) {
			return "Integer";
		}

		if (utilities.isStringIn(databaseType, "TINYINT")) {
			return "Byte";
		}

		if (utilities.isStringIn(databaseType, "BIT")) {
			return "Boolean";
		}

		if (utilities.isStringIn(databaseType, "YEAR", "SMALLINT", "SMALLINT UNSIGNED")) {
			return "Short";
		}

		if (utilities.isStringIn(databaseType, "BIGINT", "INT8", "SERIAL", "BIGINT UNSIGNED")) {
			return "Long";
		}

		if (utilities.isStringIn(databaseType, "DECIMAL", "NUMERIC", "REAL", "DOUBLE")) {
			return "Double";
		}

		if (isNumberOfAnyScale(databaseType)) {
			return "Number";
		}

		if (utilities.isStringIn(databaseType, "FLOAT", "NUMERIC")) {
			return "Float";
		}

		if (utilities.isStringIn(databaseType, "VARCHAR", "CHAR", "TEXT", "MEDIUMTEXT", "LONGTEXT")) {
			return "String";
		}

		if (utilities.isStringIn(databaseType, "MEDIUMBLOB", "VARBINARY", "BLOB", "LONGBLOB")) {
			return "byte[]";
		}

		if (utilities.isStringIn(databaseType, "DATE", "DATETIME", "TIME", "TIMESTAMP")) {
			return "java.util.Date";
		}

		throw new ForbiddenOperationException("Unknown data type for field " + fieldName + " [" + databaseType + "]");
	}

	public static boolean isClob(String type) {
		return utilities.isStringIn(type, "java.io.InputStream", "[B", "MEDIUMBLOB", "VARBINARY", "BLOB", "LONGBLOB");
	}

	public static boolean isDateType(String type) {
		boolean isDatabaseDateType = utilities.isStringIn(type.toUpperCase(), "DATE", "DATETIME", "TIME", "TIMESTAMP");
		boolean isJavaDateType = utilities.isStringIn(type.toUpperCase(), "JAVA.UTIL.DATE");

		return isDatabaseDateType || isJavaDateType;
	}

	public static boolean isBooleanType(String type) {
		return utilities.isStringIn(type.toLowerCase(), "boolean", "java.lang.boolean", "bit");
	}

	public static String[] convertTableAttNameToClassAttName(String[] dbAtts) {
		List<String> atts = new ArrayList<String>();

		for (String att : dbAtts) {
			atts.add(convertTableAttNameToClassAttName(att));
		}

		return utilities.parseListToArray(atts);
	}

	public static boolean isPrimitive(String type) {
		return isNumeric(type) || utilities.isStringIn(type, "char", "boolean");
	}

	public static boolean isSmallInt(String type) {
		return utilities.isStringIn(type.toLowerCase(), "tinyint");
	}

	public static boolean isInteger(String type) {
		return utilities.isStringIn(type.toLowerCase(), "int", "integer", "java.lang.integer");
	}

	public static boolean isLong(String type) {
		return utilities.isStringIn(type.toLowerCase(), "long", "java.lang.long");
	}

	/**
	 * @return true if the column accepts integers and decimals, as the NUMBER of
	 *         Oracle without precision
	 */
	public static boolean isNumberOfAnyScale(String type) {
		return "NUMBER".equalsIgnoreCase(type);
	}

	public static boolean isDecimal(String type) {
		return utilities.isStringIn(type.toUpperCase(), "JAVA.LANG.DOUBLE", "FLOAT", "JAVA.LANG.FLOAT", "DECIMAL",
				"NUMERIC", "REAL", "DOUBLE");
	}

}
