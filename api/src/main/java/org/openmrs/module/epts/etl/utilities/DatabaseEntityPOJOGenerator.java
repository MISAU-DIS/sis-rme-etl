
package org.openmrs.module.epts.etl.utilities;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import javax.tools.JavaCompiler;
import javax.tools.StandardJavaFileManager;
import javax.tools.StandardLocation;
import javax.tools.ToolProvider;

import org.openmrs.module.epts.etl.conf.AbstractTableConfiguration;
import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.Key;
import org.openmrs.module.epts.etl.conf.RefMapping;
import org.openmrs.module.epts.etl.conf.interfaces.JoinableEntity;
import org.openmrs.module.epts.etl.conf.interfaces.MainJoiningEntity;
import org.openmrs.module.epts.etl.conf.interfaces.ParentTable;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.databasemodelgeneration.model.DatabaseModelGenerationContext;
import org.openmrs.module.epts.etl.databasemodelgeneration.model.DatabaseModelGenerationContext.Side;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.pojo.generic.EtlObjectConfiguration;
import org.openmrs.module.epts.etl.utilities.db.dialect.SqlIdentifiers;
import org.openmrs.module.epts.etl.utilities.io.FileUtilities;

public class DatabaseEntityPOJOGenerator {

	private static final CommonUtilities utilities = CommonUtilities.getInstance();

	private static final String[] IGNORABLE_FIELDS = { "date_changed", "date_created", "date_voided", "uuid" };

	private static final ThreadLocal<Set<String>> DEPENDENCIES_BEING_GENERATED = ThreadLocal.withInitial(HashSet::new);

	private DatabaseEntityPOJOGenerator() {
		// Utility class.
	}

	public static Class<EtlDatabaseObject> generate(EtlObjectConfiguration pojoble, EtlSide side)
			throws IOException, SQLException, ClassNotFoundException {
		EtlConfiguration etl;
		Side legancySide;

		pojoble.setEtlSide(side);

		if (!pojoble.isFullLoaded()) {
			pojoble.fullLoad();
		}

		etl = pojoble.getRelatedEtlConf();

		legancySide = side.isDst() ? Side.DST : Side.SRC;

		return generate(pojoble, DatabaseModelGenerationContext.legacy(legancySide, etl.getDataModelId(side),
				etl.getPojoPackage(side), null));
	}

	public static Class<EtlDatabaseObject> generate(EtlObjectConfiguration pojoble,
			DatabaseModelGenerationContext context) throws IOException, SQLException, ClassNotFoundException {
		String className;
		String pojoRootFolder;
		File sourceFile;
		String fullClassName;
		Class<EtlDatabaseObject> existingCLass;
		String attsDefinition = "";
		String gettersAndSetterDefinition = "";
		String resultSetLoadDefinition = "";
		String insertSQLFieldsWithoutObjectId = "";
		String insertSQLFieldsWithObjectId = "";
		String insertSQLQuestionMarksWithoutObjectId = "";
		String insertSQLQuestionMarksWithObjectId = "";
		String updateSQLDefinition;
		String insertParamsWithoutObjectId = "";
		String insertParamsWithObjectId = "";
		String updateParamsDefinition = "Object[] params = {";
		String insertValuesWithoutObjectIdDefinition = "";
		String insertValuesWithObjectIdDefinition = "";
		AttDefinedElements attElements;
		List<Field> pojoFields;
		int qtyAttrs;
		String insertSQLDefinitionWithoutObjectId;
		String insertSQLDefinitionWithObjectId;
		String insertParamsWithoutObjectIdDefinition;
		String insertParamsWithObjectIdDefinition;
		String methodFromSuperClass = "";
		String classDefinition;

		pojoble.setEtlSide(context.getSide() == Side.DST ? EtlSide.DST : EtlSide.SRC);

		if (!pojoble.isFullLoaded()) {
			pojoble.fullLoad(context.getConnection());
		}

		className = pojoble.generateClassName();

		pojoRootFolder = pojoble.getPOJOSourceFilesDirectory().getAbsolutePath();

		pojoRootFolder += "/org/openmrs/module/epts/etl/model/pojo/";

		sourceFile = new File(pojoRootFolder + pojoble.getClassPackageForForder(context) + "/" + className + ".java");

		fullClassName = pojoble.generateFullClassName(context);

		existingCLass = shouldOverrideExistingDataModelElement(pojoble) ? null
				: tryToGetExistingCLass(fullClassName, pojoble.getRelatedEtlConf());

		if (existingCLass != null && !shouldOverrideExistingDataModelElement(pojoble)) {
			return existingCLass;
		}

		generateCompileTimeDependencies(pojoble, context, fullClassName);

		updateSQLDefinition = "UPDATE " + quoteTableName(pojoble) + " SET ";

		pojoFields = resolvePojoFields(pojoble);

		for (Field pojoField : pojoFields) {

			AttDefinedElements additionalElements;

			if (isIgnorableField(pojoField.getName()) || containsField(pojoble.getFields(), pojoField.getName())) {
				continue;
			}

			additionalElements = AttDefinedElements.define(pojoField.getName(), pojoField.getDataType(), false, pojoble,
					true);
			attsDefinition = utilities.concatStringsWithSeparator(attsDefinition, additionalElements.getAttDefinition(),
					"\n");
			gettersAndSetterDefinition = utilities.concatStrings(gettersAndSetterDefinition,
					additionalElements.getSetterDefinition()) + "\n \n";
			gettersAndSetterDefinition = utilities.concatStrings(gettersAndSetterDefinition,
					additionalElements.getGetterDefinition()) + "\n \n";
			resultSetLoadDefinition += "\t\tif (getRelatedConfiguration().containsField(\"" + pojoField.getName()
					+ "\")) {\n\t" + additionalElements.getResultSetLoadDefinition() + "\t\t}\n\n";
		}

		qtyAttrs = pojoble.getFields().size();

		for (int i = 0; i < qtyAttrs - 1; i++) {
			Field field = pojoble.getFields().get(i);

			attElements = AttDefinedElements.define(field.getName(), field.getDataType(), false, pojoble,
					!isIgnorableField(field.getName()));

			if (!isIgnorableField(field.getName())) {
				attsDefinition = utilities.concatStringsWithSeparator(attsDefinition, attElements.getAttDefinition(),
						"\n");
				gettersAndSetterDefinition = utilities.concatStrings(gettersAndSetterDefinition,
						attElements.getSetterDefinition());

				gettersAndSetterDefinition += "\n \n";
				gettersAndSetterDefinition = utilities.concatStrings(gettersAndSetterDefinition,
						attElements.getGetterDefinition());

				gettersAndSetterDefinition += "\n \n";
			}

			if (!attElements.isPartOfObjectId()) {
				insertSQLFieldsWithoutObjectId = utilities.concatStrings(insertSQLFieldsWithoutObjectId,
						attElements.getSqlInsertFirstPartDefinition());

				insertSQLQuestionMarksWithoutObjectId = utilities.concatStrings(insertSQLQuestionMarksWithoutObjectId,
						attElements.getSqlInsertLastEndPartDefinition());

				insertValuesWithoutObjectIdDefinition = utilities.concatStrings(insertValuesWithoutObjectIdDefinition,
						attElements.getSqlInsertValues());

				insertParamsWithoutObjectId = utilities.concatStrings(insertParamsWithoutObjectId,
						attElements.getSqlInsertParamDefinifion());
			}

			insertSQLFieldsWithObjectId = utilities.concatStrings(insertSQLFieldsWithObjectId,
					attElements.getSqlInsertFirstPartDefinition());

			insertSQLQuestionMarksWithObjectId = utilities.concatStrings(insertSQLQuestionMarksWithObjectId,
					attElements.getSqlInsertLastEndPartDefinition());

			insertValuesWithObjectIdDefinition = utilities.concatStrings(insertValuesWithObjectIdDefinition,
					attElements.getSqlInsertValues());

			insertParamsWithObjectId = utilities.concatStrings(insertParamsWithObjectId,
					attElements.getSqlInsertParamDefinifion());

			updateSQLDefinition = utilities.concatStrings(updateSQLDefinition, attElements.getSqlUpdateDefinition());

			updateParamsDefinition = utilities.concatStrings(updateParamsDefinition,
					attElements.getSqlUpdateParamDefinifion());

			resultSetLoadDefinition = utilities.concatStrings(resultSetLoadDefinition,
					"		" + attElements.getResultSetLoadDefinition());

			resultSetLoadDefinition += "\n\n";
		}

		Field field = pojoble.getFields().get(qtyAttrs - 1);

		attElements = AttDefinedElements.define(field.getName(), field.getDataType(), true, pojoble,
				!isIgnorableField(field.getName()));

		if (!isIgnorableField(field.getName())) {
			attsDefinition = utilities.concatStringsWithSeparator(attsDefinition, attElements.getAttDefinition(), "\n");
			gettersAndSetterDefinition = utilities.concatStrings(gettersAndSetterDefinition,
					attElements.getSetterDefinition());

			gettersAndSetterDefinition += "\n\n";

			gettersAndSetterDefinition += "\n \n";
			gettersAndSetterDefinition = utilities.concatStrings(gettersAndSetterDefinition,
					attElements.getGetterDefinition());
		}

		// insertValuesWithoutObjectIdDefinition

		updateSQLDefinition += attElements.getSqlUpdateDefinition();

		updateParamsDefinition += attElements.getSqlUpdateParamDefinifion();

		resultSetLoadDefinition += attElements.getResultSetLoadDefinition();
		resultSetLoadDefinition += "\n";

		if (!attElements.isPartOfObjectId()) {
			insertParamsWithoutObjectId += attElements.getSqlInsertParamDefinifion();

			insertSQLFieldsWithoutObjectId = utilities.concatStrings(insertSQLFieldsWithoutObjectId,
					attElements.getSqlInsertFirstPartDefinition());
			insertSQLQuestionMarksWithoutObjectId = utilities.concatStrings(insertSQLQuestionMarksWithoutObjectId,
					attElements.getSqlInsertLastEndPartDefinition());

			insertValuesWithoutObjectIdDefinition += attElements.getSqlInsertValues();
		}

		insertParamsWithObjectId += attElements.getSqlInsertParamDefinifion();

		insertSQLFieldsWithObjectId = utilities.concatStrings(insertSQLFieldsWithObjectId,
				attElements.getSqlInsertFirstPartDefinition());

		insertSQLQuestionMarksWithObjectId = utilities.concatStrings(insertSQLQuestionMarksWithObjectId,
				attElements.getSqlInsertLastEndPartDefinition());

		insertValuesWithObjectIdDefinition += attElements.getSqlInsertValues();

		if (pojoble.getPrimaryKey() != null) {
			updateSQLDefinition += " WHERE " + pojoble.getPrimaryKey().parseToParametrizedStringConditionWithoutAlias();

			for (Key key : pojoble.getPrimaryKey().getFields()) {
				updateParamsDefinition += ", this." + key.getNameAsClassAtt() + ".getValue()";
			}

			updateParamsDefinition += "};";

		}

		insertSQLDefinitionWithoutObjectId = "INSERT INTO " + quoteTableName(pojoble) + "("
				+ insertSQLFieldsWithoutObjectId + ") VALUES( " + insertSQLQuestionMarksWithoutObjectId + ");";

		insertSQLDefinitionWithObjectId = "INSERT INTO " + quoteTableName(pojoble) + "(" + insertSQLFieldsWithObjectId
				+ ") VALUES( " + insertSQLQuestionMarksWithObjectId + ");";

		insertParamsWithoutObjectIdDefinition = "Object[] params = {" + insertParamsWithoutObjectId + "};";

		insertParamsWithObjectIdDefinition = "Object[] params = {" + insertParamsWithObjectId + "};";

		methodFromSuperClass += "	@Override\n";
		methodFromSuperClass += "	public void load(ResultSet rs) throws SQLException{ \n";
		methodFromSuperClass += "		super.load(rs);\n \n";
		methodFromSuperClass += generateSharedPkLoad(pojoble);
		methodFromSuperClass += resultSetLoadDefinition;
		methodFromSuperClass += generateSharedPkPostLoad(pojoble);
		methodFromSuperClass += "\t\tthis.loadedFromDb = true;\n";
		methodFromSuperClass += "	} \n \n";

		methodFromSuperClass += "	@JsonIgnore\n";
		methodFromSuperClass += "	@Override\n";
		methodFromSuperClass += "	public String getInsertSQLWithoutObjectId(){ \n ";
		methodFromSuperClass += "		return \"" + insertSQLDefinitionWithoutObjectId + "\"; \n";
		methodFromSuperClass += "	} \n \n";

		methodFromSuperClass += "	@JsonIgnore\n";
		methodFromSuperClass += "	@Override\n";
		methodFromSuperClass += "	public String getInsertSQLWithObjectId(){ \n ";
		methodFromSuperClass += "		return \"" + insertSQLDefinitionWithObjectId + "\"; \n";
		methodFromSuperClass += "	} \n \n";

		methodFromSuperClass += "	@JsonIgnore\n";
		methodFromSuperClass += "	@Override\n";
		methodFromSuperClass += "	public Object[]  getInsertParamsWithoutObjectId(){ \n ";
		methodFromSuperClass += "		" + insertParamsWithoutObjectIdDefinition + "\n";
		methodFromSuperClass += "		return params; \n";
		methodFromSuperClass += "	} \n \n";

		methodFromSuperClass += "	@JsonIgnore\n";
		methodFromSuperClass += "	@Override\n";
		methodFromSuperClass += "	public Object[]  getInsertParamsWithObjectId(){ \n ";
		methodFromSuperClass += "		" + insertParamsWithObjectIdDefinition + "\n";
		methodFromSuperClass += "		return params; \n";
		methodFromSuperClass += "	} \n \n";

		methodFromSuperClass += "	@JsonIgnore\n";
		methodFromSuperClass += "	@Override\n";
		methodFromSuperClass += "	public String getInsertSQLQuestionMarksWithoutObjectId(){ \n ";
		methodFromSuperClass += "		return \"" + insertSQLQuestionMarksWithoutObjectId + "\";\n";
		methodFromSuperClass += "	} \n \n";

		methodFromSuperClass += "	@JsonIgnore\n";
		methodFromSuperClass += "	@Override\n";
		methodFromSuperClass += "	public String getInsertSQLQuestionMarksWithObjectId(){ \n ";
		methodFromSuperClass += "		return \"" + insertSQLQuestionMarksWithObjectId + "\"; \n";
		methodFromSuperClass += "	} \n \n";

		methodFromSuperClass += "	@JsonIgnore\n";
		methodFromSuperClass += "	@Override\n";
		methodFromSuperClass += "	public Object[]  getUpdateParams(){ \n ";

		if (pojoble.getPrimaryKey() != null) {
			methodFromSuperClass += "		" + updateParamsDefinition + "\n";
			methodFromSuperClass += "		return params; \n";
		} else {
			methodFromSuperClass += "		throw new RuntimeException(\"Impossible auto update command! No primary key is defined for table object!\");";
		}

		methodFromSuperClass += "	} \n \n";

		methodFromSuperClass += "	@JsonIgnore\n";
		methodFromSuperClass += "	@Override\n";
		methodFromSuperClass += "	public String getUpdateSQL(){ \n ";

		if (pojoble.getPrimaryKey() != null) {
			methodFromSuperClass += "		return \"" + updateSQLDefinition + "\"; \n";
		} else {
			methodFromSuperClass += "		throw new RuntimeException(\"Impossible auto update command! No primary key is defined for table object!\");";
		}
		methodFromSuperClass += "	} \n \n";

		methodFromSuperClass += "	@JsonIgnore\n";
		methodFromSuperClass += "	@Override\n";
		methodFromSuperClass += "	public String generateInsertValuesWithoutObjectId(){ \n ";
		methodFromSuperClass += "		return \"\"+" + insertValuesWithoutObjectIdDefinition + "; \n";
		methodFromSuperClass += "	} \n \n";

		methodFromSuperClass += "	@JsonIgnore\n";
		methodFromSuperClass += "	@Override\n";
		methodFromSuperClass += "	public String generateInsertValuesWithObjectId(){ \n ";
		methodFromSuperClass += "		return \"\"+" + insertValuesWithObjectIdDefinition + "; \n";
		methodFromSuperClass += "	} \n \n";

		methodFromSuperClass += "	@JsonIgnore\n";
		methodFromSuperClass += "	@Override\n";
		methodFromSuperClass += "	public EtlDatabaseObject createACopy(){ \n ";
		methodFromSuperClass += "		" + className + " copy = new " + className + "();\n";
		methodFromSuperClass += "		copy.setRelatedConfiguration(getRelatedConfiguration());\n";
		methodFromSuperClass += "		if (getSharedPkObj() != null && copy.getSharedPkObj() != null) {\n";
		methodFromSuperClass += "			copy.getSharedPkObj().setRelatedConfiguration(getSharedPkObj().getRelatedConfiguration());\n";
		methodFromSuperClass += "		}\n";
		methodFromSuperClass += "		copy.copyFrom(this);\n";
		methodFromSuperClass += "		return copy; \n";
		methodFromSuperClass += "	} \n \n";

		methodFromSuperClass += "	@Override\n";
		methodFromSuperClass += "	public boolean hasParents() {\n";

		if (utilities.listHasElement(pojoble.getParentRefInfo())) {

			for (ParentTable refInfo : pojoble.getParentRefInfo()) {

				for (RefMapping map : refInfo.getRefMapping()) {

					methodFromSuperClass += "		if (this." + map.getChildFieldNameAsAttClass()
							+ ".getValue() != null) return true;\n\n";
				}
			}
		}

		methodFromSuperClass += "		return false;\n";

		methodFromSuperClass += "	}\n\n";

		methodFromSuperClass += "	@Override\n";
		methodFromSuperClass += "	public Object getParentValue(String parentAttName) {";

		if (utilities.listHasElement(pojoble.getParentRefInfo())) {

			for (ParentTable refInfo : pojoble.getParentRefInfo()) {
				methodFromSuperClass += "		\n		if (parentAttName.equals(\""
						+ refInfo.getChildColumnAsClassAttOnSimpleMapping() + "\")) return this."
						+ refInfo.getChildColumnAsClassAttOnSimpleMapping() + ".getValue();";
			}
		}

		methodFromSuperClass += "\n\n";

		methodFromSuperClass += "		throw new RuntimeException(\"No found parent for: \" + parentAttName);\n";

		methodFromSuperClass += "	}\n\n";

		methodFromSuperClass += "	@Override\n";
		methodFromSuperClass += "	public String generateTableName() {\n";
		methodFromSuperClass += "		return " + utilities.quote(pojoble.getObjectName()) + ";\n";
		methodFromSuperClass += "	}\n\n";

		classDefinition = "package " + pojoble.generateFullPackageName(context) + ";\n\n";

		classDefinition += "import org.openmrs.module.epts.etl.model.pojo.generic.*; \n \n";
		classDefinition += "import org.openmrs.module.epts.etl.model.EtlDatabaseObject; \n \n";
		classDefinition += "import org.openmrs.module.epts.etl.model.Field; \n \n";
		classDefinition += "import org.openmrs.module.epts.etl.conf.Key; \n \n";
		classDefinition += "import org.openmrs.module.epts.etl.model.base.BaseVO; \n \n";

		if (pojoble.hasDateFields()) {
			classDefinition += "import org.openmrs.module.epts.etl.utilities.DateAndTimeUtilities; \n \n";
		}

		if (methodFromSuperClass.contains("removeStrangeCharactersOnString")) {
			classDefinition += "import org.openmrs.module.epts.etl.utilities.AttDefinedElements; \n \n";
		}

		classDefinition += "import java.sql.SQLException; \n";
		classDefinition += "import java.sql.ResultSet; \n \n";
		classDefinition += "import java.sql.Connection; \n \n";
		classDefinition += "import org.openmrs.module.epts.etl.utilities.db.conn.DBException; \n \n";
		classDefinition += "import com.fasterxml.jackson.annotation.JsonIgnore; \n \n";

		classDefinition += "public class " + className + " extends AbstractGeneratedDatabaseObject{ \n";
		classDefinition += attsDefinition + "\n \n";
		classDefinition += generateCommonMethods(pojoble, context, pojoFields) + "\n";
		classDefinition += gettersAndSetterDefinition + "\n \n";
		classDefinition += methodFromSuperClass + "\n";

		classDefinition += "}";

		writeSourceFile(sourceFile, classDefinition, pojoble.getRelatedEtlConf());

		compile(sourceFile, pojoble, context);

		pojoble.getRelatedEtlConf().refreshDataModelClassLoader();

		existingCLass = tryToGetExistingCLass(fullClassName, pojoble.getRelatedEtlConf());

		if (existingCLass == null) {
			throw new EtlExceptionImpl("The class for " + pojoble.getObjectName() + " was not created!") {

				private static final long serialVersionUID = 1L;
			};
		}

		return existingCLass;
	}

	private static String generateCommonMethods(EtlObjectConfiguration pojoble, DatabaseModelGenerationContext context,
			List<Field> pojoFields) {
		String className = pojoble.generateClassName();

		String commonMethods = "";

		commonMethods += "	public " + className + "() { \n";
		commonMethods += "		this.metadata = " + pojoble.isMetadata() + ";\n";

		for (Field field : pojoFields) {

			if (!isIgnorableField(field.getName())) {
				commonMethods += "		this.fields.add(this." + field.getNameAsClassAtt() + ");\n";
			}
		}

		if (usesSharedPk(pojoble)) {
			ParentTable shared = resolveSharedPkConfiguration(pojoble.requireRelatedTableConf());

			commonMethods += "\t\tsetSharedPkObj(new " + shared.generateFullClassName(context) + "());\n";
		}
		commonMethods += "	} \n \n";

		commonMethods += "	@Override\n";
		commonMethods += "	public void tryToReplaceFieldValueWithKeyValue(Key k) {\n";

		if (pojoble.getPrimaryKey() != null) {

			for (Key key : pojoble.getPrimaryKey().getFields()) {
				commonMethods += "		if (utilities.equalsFieldsName(k.getName(), \"" + key.getName() + "\")) {\n";

				if (isIgnorableField(key.getName())) {
					commonMethods += generateInheritedKeyAssignment(key);
				} else {
					commonMethods += "			this." + key.getNameAsClassAtt() + ".setValue(k.getValue());\n";
				}
				commonMethods += "		}\n";
			}
		}
		commonMethods += "	}\n\n";

		commonMethods += "	@Override\n";
		commonMethods += "	public Object getFieldValue(String fieldName) {\n";

		for (Field field : pojoFields) {

			if (!isIgnorableField(field.getName())) {
				commonMethods += "		if (utilities.equalsFieldsName(fieldName, \"" + field.getName() + "\")) {\n";
				commonMethods += "			return this." + field.getNameAsClassAtt() + ".getValue();\n";
				commonMethods += "		}\n";
			}
		}
		commonMethods += "		return super.getFieldValue(fieldName);\n";
		commonMethods += "	}\n\n";

		commonMethods += "	@Override\n";
		commonMethods += "	public void setFieldValue(String fieldName, Object value) {\n";

		for (Field field : pojoFields) {

			if (!isIgnorableField(field.getName())) {
				commonMethods += "		if (utilities.equalsFieldsName(fieldName, \"" + field.getName() + "\")) {\n";
				commonMethods += "			this." + field.getNameAsClassAtt()
						+ ".setValue(value instanceof Field ? ((Field) value).getValue() : value);\n";
				commonMethods += "			regenerateObjectIdIfKeyField(fieldName);\n";
				commonMethods += "			return;\n";
				commonMethods += "		}\n";
			}
		}
		commonMethods += "		super.setFieldValue(fieldName, value);\n";
		commonMethods += "	}\n\n";

		if (usesSharedPk(pojoble)) {
			ParentTable shared = resolveSharedPkConfiguration(pojoble.requireRelatedTableConf());
			String sharedClass = shared.generateFullClassName(context);

			commonMethods += "\t@JsonIgnore\n";
			commonMethods += "\t@Override\n";
			commonMethods += "\tpublic " + sharedClass + " getSharedPkObj() {\n";
			commonMethods += "\t\treturn (" + sharedClass + ") super.getSharedPkObj();\n";
			commonMethods += "\t}\n\n";
		}

		commonMethods += "	@JsonIgnore\n";
		commonMethods += "	@Override\n";
		commonMethods += "	public String generateFullFilledUpdateSql(){ \n ";
		commonMethods += "		return null; \n";
		commonMethods += "	} \n \n";

		commonMethods += "	@JsonIgnore\n";
		commonMethods += "	@Override\n";
		commonMethods += "	public void setInsertSQLQuestionMarksWithObjectId(String insertQuestionMarks){ \n ";
		commonMethods += "	 \n";
		commonMethods += "	} \n \n";

		commonMethods += "	@JsonIgnore\n";
		commonMethods += "	@Override\n";
		commonMethods += "	public void setInsertSQLQuestionMarksWithoutObjectId(String insertQuestionMarks){ \n ";
		commonMethods += "	 \n";
		commonMethods += "	} \n \n";

		commonMethods += "	@Override\n";
		commonMethods += "	public void loadWithDefaultValues(Connection srcConn, Connection dstConn) throws DBException {\n";
		commonMethods += "		super.loadWithDefaultValues(srcConn, dstConn);\n";

		for (Field field : pojoFields) {

			if (!isIgnorableField(field.getName())) {
				commonMethods += "		loadGeneratedFieldWithDefaultValue(this." + field.getNameAsClassAtt()
						+ ", srcConn, dstConn);\n";
			}
		}
		commonMethods += "	}\n\n";

		return commonMethods;

	}

	private static List<Field> resolvePojoFields(EtlObjectConfiguration configuration) {

		if (configuration instanceof AbstractTableConfiguration) {
			AbstractTableConfiguration table = (AbstractTableConfiguration) configuration;

			if (table.getPhysicalTableConfiguration() != null && table.getPhysicalTableConfiguration().hasFields()) {
				return table.getPhysicalTableConfiguration().copyFields();
			}
		}
		return configuration.getFields();
	}

	private static boolean containsField(List<? extends Field> fields, String fieldName) {

		if (fields == null) {
			return false;
		}

		for (Field field : fields) {

			if (utilities.equalsFieldsName(field.getName(), fieldName)) {
				return true;
			}
		}
		return false;
	}

	private static String generateInheritedKeyAssignment(Key key) {

		if (utilities.equalsFieldsName(key.getName(), "uuid")) {
			return "			this.uuid = k.getValue() == null ? null : k.getValue().toString();\n";
		}
		return "			this." + key.getNameAsClassAtt() + " = (java.util.Date) k.getValue();\n";
	}

	private static boolean usesSharedPk(EtlObjectConfiguration configuration) {
		TableConfiguration tableConfiguration = physicalTableConfiguration(configuration);

		return tableConfiguration != null && tableConfiguration.useSharedPKKey();
	}

	private static TableConfiguration physicalTableConfiguration(EtlObjectConfiguration configuration) {
		return configuration != null ? configuration.retrieveRelatedTableConf() : null;
	}

	private static void generateCompileTimeDependencies(EtlObjectConfiguration configuration,
			DatabaseModelGenerationContext context, String currentClassName)
			throws IOException, SQLException, ClassNotFoundException {
		Set<String> resolving = DEPENDENCIES_BEING_GENERATED.get();

		if (!resolving.add(currentClassName)) {
			throw new EtlExceptionImpl("Cyclic generated POJO dependency detected at " + currentClassName);
		}

		try {

			if (usesSharedPk(configuration)) {
				generate(resolveSharedPkConfiguration(configuration.requireRelatedTableConf()), context);
			}

			if (configuration instanceof MainJoiningEntity) {
				MainJoiningEntity joining = (MainJoiningEntity) configuration;

				if (joining.hasAuxExtractTable()) {

					for (JoinableEntity auxiliary : joining.getJoiningTable()) {

						if (!auxiliary.doNotUseAsDatasource()) {
							generate(auxiliary, context);
						}
					}
				}
			}
		} finally {
			resolving.remove(currentClassName);

			if (resolving.isEmpty()) {
				DEPENDENCIES_BEING_GENERATED.remove();
			}
		}
	}

	static String generateSharedPkLoad(EtlObjectConfiguration configuration) {

		String code;

		if (!usesSharedPk(configuration)) {
			return "";
		}
		code = "\t\tif (!hasRelatedConfiguration()) throw new "
				+ "org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException("
				+ "\"The relatedConfiguration is not set\");\n";
		code += "\t\tif (!getSharedPkObj().isLoadedFromDb()) getSharedPkObj().load(rs);\n";
		return code;
	}

	static String generateSharedPkPostLoad(EtlObjectConfiguration configuration) {

		String code = "\n";

		if (!usesSharedPk(configuration)) {
			return "";
		}
		code += "\t\tif (!utilities.stringHasValue(getUuid()) && getSharedPkObj() != null "
				+ "&& utilities.stringHasValue(getSharedPkObj().getUuid())) {\n";
		code += "\t\t\tsetUuid(getSharedPkObj().getUuid());\n";
		code += "\t\t}\n";
		code += "\t\tloadObjectIdData(getRelatedConfiguration());\n";
		return code;
	}

	private static ParentTable resolveSharedPkConfiguration(TableConfiguration configuration) {

		if (configuration.hasParentRefInfo()) {

			for (ParentTable parent : configuration.getParentRefInfo()) {

				if (parent.getTableName().equalsIgnoreCase(configuration.getSharePkWith())) {
					return parent;
				}
			}
		}
		throw new EtlExceptionImpl("The shared PK table " + configuration.getSharePkWith() + " of "
				+ configuration.getTableName() + " is not present in the loaded parent relationships");
	}

	private static boolean isIgnorableField(String columnName) {

		for (String field : IGNORABLE_FIELDS) {

			if (field.equals(columnName)) {
				return true;
			}
		}

		return false;
	}

	private static boolean shouldOverrideExistingDataModelElement(EtlObjectConfiguration configuration) {
		return configuration.getRelatedEtlConf() != null
				&& configuration.getRelatedEtlConf().shouldOverrideExistingDataModelElement();
	}

	public static Class<EtlDatabaseObject> generateSkeleton(EtlObjectConfiguration pojoable, EtlSide side)
			throws IOException, SQLException, ClassNotFoundException {

		String pojoRootPackage;
		File sourceFile;
		String fullClassName = "org.openmrs.module.epts.etl.model.pojo";
		Class<EtlDatabaseObject> existingCLass;
		String classDefinition = "package org.openmrs.module.epts.etl.model.pojo.";

		if (!pojoable.isFullLoaded()) {
			pojoable.fullLoad();
		}

		pojoRootPackage = pojoable.getPOJOSourceFilesDirectory().getAbsolutePath();

		pojoRootPackage += pojoable.isDestinationInstallationType() ? "/org/openmrs/module/epts.etl/model/pojo/"
				: "/org/openmrs/module/epts.etl/model/pojo/source/";

		sourceFile = new File(
				pojoRootPackage + pojoable.getClassPackage(side) + "/" + pojoable.generateClassName() + ".java");

		fullClassName += pojoable.isDestinationInstallationType() ? "." : fullClassName + "source.";

		fullClassName += pojoable.getClassPackage(side) + "."
				+ FileUtilities.generateFileNameFromRealPathWithoutExtension(sourceFile.getName());

		existingCLass = shouldOverrideExistingDataModelElement(pojoable) ? null
				: tryToGetExistingCLass(fullClassName, pojoable.getRelatedEtlConf());

		if (existingCLass != null && !shouldOverrideExistingDataModelElement(pojoable)) {
			return existingCLass;
		}

		classDefinition += pojoable.isDestinationInstallationType() ? "" : "source.";

		classDefinition += pojoable.getClassPackage(side) + "; \n \n";

		classDefinition += "import org.openmrs.module.epts.etl.model.pojo.generic.*; \n \n";

		classDefinition += "public abstract class " + pojoable.generateClassName()
				+ " extends AbstractGeneratedDatabaseObject implements EtlDatabaseObject { \n";
		classDefinition += "	public " + pojoable.generateClassName() + "() { \n";
		classDefinition += "	} \n \n";
		classDefinition += "}";

		writeSourceFile(sourceFile, classDefinition, pojoable.getRelatedEtlConf());

		compile(sourceFile, pojoable, side);
		pojoable.getRelatedEtlConf().refreshDataModelClassLoader();

		return tryToGetExistingCLass(fullClassName, pojoable.getRelatedEtlConf());
	}

	private static void writeSourceFile(File sourceFile, String classDefinition, EtlConfiguration etlConfiguration)
			throws IOException {
		File formatterProfile;
		String source;

		FileUtilities.tryToCreateDirectoryStructureForFile(sourceFile.getAbsolutePath());
		formatterProfile = resolveFormatterProfile(etlConfiguration);
		source = EclipseJavaSourceFormatter.format(classDefinition, formatterProfile);
		Files.write(sourceFile.toPath(), source.getBytes(StandardCharsets.UTF_8));
	}

	private static File resolveFormatterProfile(EtlConfiguration etlConfiguration) {

		File configuredFile;

		if (etlConfiguration == null
				|| !utilities.stringHasValue(etlConfiguration.getDataModel().getJavaFormatterConfigurationFile())) {
			return null;
		}

		configuredFile = new File(etlConfiguration.getDataModel().getJavaFormatterConfigurationFile());

		if (configuredFile.isAbsolute()) {
			return configuredFile;
		}

		return new File(etlConfiguration.getEtlRootDirectory(), configuredFile.getPath());
	}

	@SuppressWarnings("unchecked")
	public static Class<EtlDatabaseObject> tryToGetExistingCLass(String fullClassName,
			EtlConfiguration etlConfiguration) {

		if (etlConfiguration == null) {
			return tryToLoadFromOpenMRSClassLoader(fullClassName);
		}

		try {
			return (Class<EtlDatabaseObject>) etlConfiguration.loadDataModelClass(fullClassName);
		} catch (ClassNotFoundException exception) {
			return null;
		}
	}

	public static Class<EtlDatabaseObject> tryToGetExistingCLass(String fullClassName) {
		return tryToLoadFromOpenMRSClassLoader(fullClassName);
	}

	@SuppressWarnings({ "unchecked" })
	private static Class<EtlDatabaseObject> tryToLoadFromOpenMRSClassLoader(String fullClassName) {

		try {
			return (Class<EtlDatabaseObject>) EtlDatabaseObject.class.getClassLoader().loadClass(fullClassName);
		} catch (ClassNotFoundException e) {
			return null;
		}
	}

	static void addAllToClassPath(List<File> classPath, File file) {

		File normalizedFile;

		if (file == null) {
			return;
		}

		normalizedFile = file.toPath().toAbsolutePath().normalize().toFile();

		addClassPathEntry(classPath, normalizedFile);

		if (normalizedFile.isDirectory()) {
			addArchivesToClassPath(classPath, normalizedFile);
		}
	}

	private static void addClassPathEntry(List<File> classPath, File file) {

		File normalizedFile;

		if (file == null) {
			return;
		}

		normalizedFile = file.toPath().toAbsolutePath().normalize().toFile();

		if (!classPath.contains(normalizedFile)) {
			classPath.add(normalizedFile);
		}
	}

	private static void addArchivesToClassPath(List<File> classPath, File directory) {
		File[] children = directory.listFiles();

		if (children != null) {

			for (File child : children) {

				if (child.isDirectory()) {
					addArchivesToClassPath(classPath, child);
				} else if (isArchive(child)) {
					File normalizedArchive = child.toPath().toAbsolutePath().normalize().toFile();

					if (!classPath.contains(normalizedArchive)) {
						classPath.add(normalizedArchive);
					}
				}
			}
		}
	}

	private static boolean isArchive(File file) {
		String name = file.getName().toLowerCase(Locale.ROOT);

		return name.endsWith(".jar") || name.endsWith(".zip");
	}

	static List<File> resolveCompilationClassPath(StandardJavaFileManager fileManager, File destinationFile,
			List<File> configuredClassPath) {
		List<File> classPath = new ArrayList<>();
		Iterable<? extends File> runtimeClassPath;

		addClassPathEntry(classPath, destinationFile);

		if (configuredClassPath != null) {

			for (File entry : configuredClassPath) {
				addAllToClassPath(classPath, entry);
			}
		}

		runtimeClassPath = fileManager.getLocation(StandardLocation.CLASS_PATH);

		if (runtimeClassPath != null) {

			for (File entry : runtimeClassPath) {
				addClassPathEntry(classPath, entry);
			}
		}

		return classPath;
	}

	public static void compile(File sourceFile, EtlObjectConfiguration pojoble, EtlSide side) throws IOException {
		compileInternal(sourceFile, pojoble);
		ClassPathUtilities.addClassToClassPath(pojoble, side);
	}

	public static void compile(File sourceFile, EtlObjectConfiguration pojoble, DatabaseModelGenerationContext context)
			throws IOException {

		compileInternal(sourceFile, pojoble);

		ClassPathUtilities.addClassToClassPath(pojoble, context.getPojoPackageName());
	}

	private static void compileInternal(File sourceFile, EtlObjectConfiguration pojoble) throws IOException {
		File destinationFile = pojoble.getPOJOCopiledFilesDirectory();
		JavaCompiler compiler;

		if (!destinationFile.exists()) {
			FileUtilities.tryToCreateDirectoryStructure(destinationFile.getAbsolutePath());
		}

		compiler = ToolProvider.getSystemJavaCompiler();

		if (compiler == null) {
			throw new IOException("A JDK is required to compile generated POJO classes.");
		}

		try (StandardJavaFileManager fileManager = compiler.getStandardFileManager(null, null, null)) {
			List<File> classPathFiles;
			Boolean compiled;

			fileManager.setLocation(StandardLocation.CLASS_OUTPUT, Arrays.asList(destinationFile));

			classPathFiles = resolveCompilationClassPath(fileManager, destinationFile, pojoble.getClassPath());

			fileManager.setLocation(StandardLocation.CLASS_PATH, classPathFiles);

			compiled = compiler.getTask(null, fileManager, null, null, null,
					fileManager.getJavaFileObjectsFromFiles(Arrays.asList(sourceFile))).call();

			if (!Boolean.TRUE.equals(compiled)) {
				throw new IOException("Could not compile generated POJO source: " + sourceFile.getAbsolutePath());
			}
		}

	}

	/**
	 * The name goes inside a Java text, where the quote used by the ETL needs no
	 * escape
	 */
	private static String quoteTableName(EtlObjectConfiguration pojoble) {
		return SqlIdentifiers.quoteIfNeeded(pojoble.getObjectName());
	}
}
