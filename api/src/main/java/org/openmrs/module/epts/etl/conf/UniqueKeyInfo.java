package org.openmrs.module.epts.etl.conf;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import org.openmrs.module.epts.etl.conf.interfaces.ParentTable;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.exceptions.MissingFieldException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.pojo.generic.EtlObjectConfiguration;
import org.openmrs.module.epts.etl.utilities.AttDefinedElements;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.db.DBUtilities;
import org.openmrs.module.epts.etl.utilities.db.SQLUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * @author jpboane
 */
public class UniqueKeyInfo implements Comparable<UniqueKeyInfo> {

	public static CommonUtilities utilities = CommonUtilities.getInstance();

	private String keyName;

	private List<Key> fields;

	private Boolean fieldValuesLoaded;

	private EtlObjectConfiguration objectConf;

	private Boolean manualConfigured;

	public UniqueKeyInfo() {
	}

	public UniqueKeyInfo(EtlObjectConfiguration tabConf) {
		this.objectConf = tabConf;
	}

	public static UniqueKeyInfo init(EtlObjectConfiguration tabConf, String keyName) {
		UniqueKeyInfo uk = new UniqueKeyInfo(tabConf);
		uk.keyName = keyName;

		return uk;
	}

	@JsonIgnore
	public Boolean isManualConfigured() {
		return manualConfigured != null && manualConfigured;
	}

	public void setManualConfigured(Boolean manualConfigured) {
		this.manualConfigured = manualConfigured;
	}

	@JsonIgnore
	public Boolean isFieldValuesLoaded() {
		return fieldValuesLoaded != null && fieldValuesLoaded;
	}

	public void setFieldValuesLoaded(Boolean fieldValuesLoaded) {
		this.fieldValuesLoaded = fieldValuesLoaded;
	}

	@JsonIgnore
	public Boolean isCompositeKey() {
		return utilities.arrayHasMoreThanOneElements(this.fields);
	}

	/**
	 * Retrieves this unique key as simple key
	 * 
	 * @return the simple key for this unique key
	 * @throws ForbiddenOperationException if this unique key is composite
	 */
	@JsonIgnore
	public Key retrieveSimpleKey() throws ForbiddenOperationException {
		if (isCompositeKey())
			throw new ForbiddenOperationException("The key is composite, you cannot retrive the SimpleKey");

		return this.fields.get(0);
	}

	@JsonIgnore
	public String retrieveSimpleKeyColumnName() {
		return retrieveSimpleKey().getName();
	}

	@JsonIgnore
	public String retrieveSimpleKeyColumnNameAsClassAtt() {
		return retrieveSimpleKey().getNameAsClassAtt();
	}

	@JsonIgnore
	public List<String> generateListFromFieldsNames() {
		List<String> fieldsAsName = new ArrayList<String>();

		for (Field field : this.fields) {
			fieldsAsName.add(field.getName());
		}

		return fieldsAsName;
	}

	public String getKeyName() {
		return keyName;
	}

	public void setKeyName(String keyName) {
		this.keyName = keyName;
	}

	public List<Key> getFields() {
		return fields;
	}

	public void setFields(List<Key> fields) {
		this.fields = fields;
	}

	public void loadValuesToFields(EtlDatabaseObject object) {

		for (Field field : this.fields) {
			Object value = null;

			try {

				try {
					value = object.getFieldValue(field.getName());
				} catch (MissingFieldException e) {

				}
			} catch (ForbiddenOperationException e) {
				value = object.getFieldValue(AttDefinedElements.convertTableAttNameToClassAttName(field.getName()));
			}

			if (value == null && object.hasSharedPkObj()) {

				try {
					value = object.getSharedPkObj().getFieldValue(field.getName());
				} catch (ForbiddenOperationException e1) {

					try {
						value = object.getSharedPkObj()
								.getFieldValue(AttDefinedElements.convertTableAttNameToClassAttName(field.getName()));
					} catch (MissingFieldException e) {
					}
				}
			}

			field.setValue(value);
		}

		this.fieldValuesLoaded = true;
	}

	public static List<UniqueKeyInfo> loadUniqueKeysInfo(TableConfiguration tabConf, Connection conn)
			throws DBException {

		List<UniqueKeyInfo> uniqueKeysInfo = new ArrayList<UniqueKeyInfo>();

		ResultSet rs = null;

		try {

			String tableName = SQLUtilities.extractTableNameFromFullTableName(tabConf.getTableName());

			String catalog = conn.getCatalog();

			if (DBUtilities.isMySQLDB(conn)) {
				catalog = tabConf.getSchema();
			}

			rs = conn.getMetaData().getIndexInfo(catalog, tabConf.getSchema(), tableName, true, true);

			String prevIndexName = null;

			List<Key> keyElements = null;

			String indexName = "";

			while (rs.next()) {
				indexName = rs.getString("INDEX_NAME");

				if (!indexName.equals(prevIndexName)) {
					addUniqueKey(prevIndexName, keyElements, uniqueKeysInfo, tabConf, conn);

					prevIndexName = indexName;
					keyElements = new ArrayList<>();
				}

				if (!tabConf.isIgnorableField(Field.fastCreateField(rs.getString("COLUMN_NAME")))) {
					Field f = tabConf.getField(rs.getString("COLUMN_NAME"));

					if (keyElements != null) {
						keyElements.add(Key.fastCreateTyped(f.getName(), f.getDataType()));
					} else {
						throw new EtlConfException("keyElements cannot be null!");
					}
				}
			}

			addUniqueKey(prevIndexName, keyElements, uniqueKeysInfo, tabConf, conn);

			if (tabConf.useSharedPKKey()) {
				ParentTable p = tabConf.getSharedKeyRefInfo(conn);

				if (!p.isFullLoaded()) {
					p.loadFields(conn);
					p.loadPrimaryKeyInfo(conn);
					p.loadUniqueKeys(conn);
				}

				if (p.hasUniqueKeys()) {
					uniqueKeysInfo.addAll(p.getUniqueKeys());
				}
			}

			return uniqueKeysInfo;
		} catch (SQLException e) {

			if (rs != null) {

				try {
					rs.close();
				} catch (SQLException e1) {
				}
			}

			throw new DBException(e);
		}

	}

	private static Boolean addUniqueKey(String keyName, List<Key> keyElements, List<UniqueKeyInfo> uniqueKeys,
			TableConfiguration config, Connection conn) {

		if (keyElements == null || keyElements.isEmpty())
			return false;

		if (uniqueKeys == null)
			uniqueKeys = new ArrayList<>();

		UniqueKeyInfo uk = UniqueKeyInfo.init(config, keyName);
		uk.fields = keyElements;

		// Don't add PK as uniqueKey
		if (config.getPrimaryKey() != null && config.getPrimaryKey().equals(uk)) {
			return false;
		} else {

			if (!uk.isContained(uniqueKeys)) {
				uniqueKeys.add(uk);
			}

			return true;
		}
	}

	public Boolean isContained(List<UniqueKeyInfo> uniqueKeys) {

		if (!utilities.listHasElement(uniqueKeys)) {
			return false;
		}

		for (UniqueKeyInfo uk : uniqueKeys) {

			if (this.equals(uk)) {
				return true;
			}
		}

		return false;
	}

	@Override
	@JsonIgnore
	public boolean equals(Object obj) {
		if (obj == null)
			return false;
		if (!(obj instanceof UniqueKeyInfo))
			return false;

		UniqueKeyInfo other = (UniqueKeyInfo) obj;

		if (utilities.stringHasValue(this.keyName) && this.keyName.equals(other.keyName)) {
			return true;
		}

		if (this.hasSameFields(other)) {
			return true;
		}

		return false;
	}

	public Boolean hasSameValues(UniqueKeyInfo otherUniqueKey) {

		if (!this.hasSameFields(otherUniqueKey)) {
			throw new ForbiddenOperationException("The unique keys has diffents keys");
		}

		for (Key key : this.getFields()) {

			Key keyFromOtherUk = otherUniqueKey.getKey(key.getName());

			if (key.getValue() == null) {
				return false;
			}

			if (!key.getValue().equals(keyFromOtherUk.getValue())) {
				return false;
			}
		}

		return true;

	}

	public Boolean hasSameFields(UniqueKeyInfo other) {

		if (!this.hasFields() || !other.hasFields()) {
			return false;
		}

		for (Field field : this.getFields()) {
			if (!other.getFields().contains(field))
				return false;
		}

		for (Field field : other.getFields()) {
			if (!this.getFields().contains(field))
				return false;
		}

		return true;
	}

	@JsonIgnore
	public Boolean hasName() {
		return utilities.stringHasValue(getKeyName());
	}

	@Override
	@JsonIgnore
	public String toString() {

		if (this.fields == null)
			return "";

		String toString = hasName() ? this.getKeyName() + " " : "";

		toString += "[";
		int i = 0;

		if (hasFields()) {
			List<Field> sortedFields = new ArrayList<>(this.getFields());

			sortedFields
					.sort(Comparator.comparing(Field::getName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)));

			for (Field field : sortedFields) {
				String fieldInfo = field.getName();

				fieldInfo += field.hasValue() ? ": " + field.getFormatedValue() : "";

				if (i > 0) {
					toString += ",";
				}

				toString += fieldInfo;
				i++;
			}
		}
		toString += "]";

		return toString;
	}

	public void addKey(Key key) {
		if (this.fields == null)
			this.fields = new ArrayList<Key>();

		if (!this.fields.contains(key)) {
			this.fields.add(key);
		}
	}

	public static UniqueKeyInfo generateFromFieldList(AbstractTableConfiguration tabConf, List<String> fields) {
		if (!utilities.listHasElement(fields))
			throw new ForbiddenOperationException("The list cannot be empty");

		UniqueKeyInfo uk = new UniqueKeyInfo(tabConf);

		for (String fieldName : fields) {
			uk.addKey(new Key(fieldName));
		}

		return uk;
	}

	@JsonIgnore
	public UniqueKeyInfo cloneMe() {
		UniqueKeyInfo uk = UniqueKeyInfo.init(this.objectConf, keyName);

		for (Field field : this.getFields()) {
			uk.addKey(Key.fastCreateTyped(field.getName(), field.getDataType()));
		}
		return uk;
	}

	public void copy(UniqueKeyInfo srcInfo) {

		if (srcInfo.hasFields()) {
			setFields(new ArrayList<>());

			for (Key key : srcInfo.getFields()) {
				addKey(key.createACopy());
			}
		} else {
			setFields(null);
		}
	}

	public static List<UniqueKeyInfo> cloneAllAndLoadValues(List<UniqueKeyInfo> uniqueKeysInfo, EtlDatabaseObject obj) {
		// Since this is usually for an object, null the keyName to avoid "equals" 2
		// object because they have same keyName
		return cloneAllAndLoadValues(uniqueKeysInfo, obj, false);

	}

	public static List<UniqueKeyInfo> cloneAllWithKeyNameAndLoadValues(List<UniqueKeyInfo> uniqueKeysInfo,
			EtlDatabaseObject obj) {
		return cloneAllAndLoadValues(uniqueKeysInfo, obj, true);
	}

	public static List<UniqueKeyInfo> cloneAllAndLoadValues(List<UniqueKeyInfo> uniqueKeysInfo, EtlDatabaseObject obj,
			Boolean keepUkName) {
		List<UniqueKeyInfo> uks = cloneAll_(uniqueKeysInfo);

		if (utilities.listHasElement(uks)) {

			for (UniqueKeyInfo uk : uks) {

				if (!keepUkName) {
					// Since this is usually for an object, null the keyName to avoid "equals" 2
					// object because they have same keyName
					uk.setKeyName(null);
				}

				uk.loadValuesToFields(obj);
			}
		}

		return uks;
	}

	public static List<UniqueKeyInfo> cloneAll_(List<UniqueKeyInfo> uniqueKeysInfo) {

		if (uniqueKeysInfo == null) {
			return null;
		}

		List<UniqueKeyInfo> cloned = new ArrayList<>(uniqueKeysInfo.size());

		for (UniqueKeyInfo uk : uniqueKeysInfo) {
			cloned.add(uk.cloneMe());
		}

		return cloned;
	}

	@JsonIgnore
	public String[] parseFieldNamesToArray() {
		String[] fields = new String[this.getFields().size()];

		for (int i = 0; i < this.getFields().size(); i++) {
			Key key = this.getFields().get(i);

			fields[i] = key.getName();
		}

		return fields;
	}

	@JsonIgnore
	public String[] parseFieldNamesToArray(String tableAlias) {
		String[] fields = new String[this.getFields().size()];

		for (int i = 0; i < this.getFields().size(); i++) {
			Key key = this.getFields().get(i);

			fields[i] = tableAlias + "." + key.getName();
		}

		return fields;
	}

	@JsonIgnore
	public String parseFieldNamesToCommaSeparatedString() {
		String fields = "";

		for (int i = 0; i < this.getFields().size(); i++) {
			Key key = this.getFields().get(i);

			if (utilities.stringHasValue(fields)) {
				fields += ", ";
			}

			fields += key.getName();
		}

		return fields;
	}

	@JsonIgnore
	public String generateInsertQuetionMark() {
		String fields = "";

		for (int i = 0; i < this.getFields().size(); i++) {

			if (utilities.stringHasValue(fields)) {
				fields += ", ";
			}

			fields += "?";
		}

		return fields;
	}

	@JsonIgnore
	public Object[] parseValuesToArray() {
		Object[] values = new Object[this.getFields().size()];

		for (int i = 0; i < this.getFields().size(); i++) {
			Key key = this.getFields().get(i);

			values[i] = key.getValue();
		}

		return values;
	}

	@JsonIgnore
	public String parseToFilledStringConditionWithAlias() {

		if (getObjectConf() == null) {
			throw new ForbiddenOperationException("The tabConf is needed");
		}

		if (!getObjectConf().hasAlias()) {
			throw new ForbiddenOperationException("The table " + getObjectConf().getObjectName() + " has no alias!");
		}

		return parseToFilledStringCondition(getObjectConf().getAlias());
	}

	@JsonIgnore
	public String parseToFilledStringConditionWithoutAlias() {
		return parseToFilledStringCondition("");
	}

	@JsonIgnore
	public String parseToParametrizedStringConditionWithAlias() {

		if (getObjectConf() == null) {
			throw new ForbiddenOperationException("The tabConf is needed");
		}

		if (!getObjectConf().hasAlias()) {
			throw new ForbiddenOperationException("The table " + getObjectConf().getObjectName() + " has no alias!");
		}

		return parseToParametrizedStringCondition(getObjectConf().getAlias());
	}

	@JsonIgnore
	public String parseToParametrizedStringConditionWithoutAlias() {
		return parseToParametrizedStringCondition("");
	}

	private String parseToFilledStringCondition(String alias) {

		String fields = "";

		String fullAlias;

		for (int i = 0; i < this.getFields().size(); i++) {
			Key key = this.getFields().get(i);

			if (utilities.stringHasValue(fields)) {
				fields += " AND ";
			}

			fullAlias = alias;

			if (utilities.stringHasValue(alias)) {
				fullAlias += ".";
			}

			fields += fullAlias + key.getName() + " = " + key.getValueAsSqlPart();
		}

		return fields;
	}

	private String parseToParametrizedStringCondition(String alias) {

		String fields = "";

		String fullAlias;

		for (int i = 0; i < this.getFields().size(); i++) {
			Key key = this.getFields().get(i);

			if (utilities.stringHasValue(fields)) {
				fields += " AND ";
			}

			fullAlias = alias;

			if (utilities.stringHasValue(alias)) {
				fullAlias += ".";
			}

			fields += fullAlias + key.getName() + " = ? ";
		}

		return fields;
	}

	public static String parseToFilledStringConditionToAllWithAlias(List<UniqueKeyInfo> uks) {
		return parseToFilledStringConditionToAll(uks, uks.get(0).getObjectConf().getAlias());
	}

	public static String parseToFilledStringConditionToAllWithoutAlias(List<UniqueKeyInfo> uks) {
		return parseToFilledStringConditionToAll(uks, null);
	}

	private static String parseToFilledStringConditionToAll(List<UniqueKeyInfo> uks, String alias) {
		String fields = "";

		for (UniqueKeyInfo uk : uks) {

			if (utilities.stringHasValue(fields)) {
				fields += " AND ";
			}

			if (utilities.stringHasValue(alias)) {
				fields += uk.parseToFilledStringConditionWithAlias();
			} else {
				fields += uk.parseToFilledStringConditionWithoutAlias();
			}
		}

		return fields;
	}

	public static String parseToParametrizedStringConditionToAllWithAlias(List<UniqueKeyInfo> uks) {
		return parseToParametrizedStringConditionToAll(uks, uks.get(0).getObjectConf().getAlias());
	}

	public static String parseToParametrizedStringConditionToAllWithoutAlias(List<UniqueKeyInfo> uks) {
		return parseToParametrizedStringConditionToAll(uks, null);
	}

	private static String parseToParametrizedStringConditionToAll(List<UniqueKeyInfo> uks, String alias) {
		String fields = "";

		for (UniqueKeyInfo uk : uks) {

			if (utilities.stringHasValue(fields)) {
				fields += " AND ";
			}

			if (utilities.stringHasValue(alias)) {
				fields += uk.parseToParametrizedStringConditionWithAlias();
			} else {
				fields += uk.parseToParametrizedStringConditionWithoutAlias();
			}
		}

		return fields;
	}

	@JsonIgnore
	public EtlObjectConfiguration getObjectConf() {
		return objectConf;
	}

	public void setTabConf(EtlObjectConfiguration tabConf) {
		setTabConf(tabConf, true);
	}

	public void setTabConf(EtlObjectConfiguration conf, Boolean checkFields) {

		if (!checkFields) {
			this.objectConf = conf;
		} else {

			if (!conf.containsAllFields(utilities.parseList(this.getFields(), Field.class),
					conf.getIgnorableFields())) {

				TableConfiguration tabConf = conf.retrieveRelatedTableConf();

				if (tabConf != null) {

					if (tabConf.useSharedPKKey()) {
						conf = tabConf.getSharedKeyRefInfo(null);
					}
				}
			}

			if (conf.containsAllFields(utilities.parseList(this.getFields(), Field.class), conf.getIgnorableFields())) {
				this.objectConf = conf;
			} else {
				throw new ForbiddenOperationException("The table [" + conf.getObjectName()
						+ "] you a setting for this UniqueKeyInfo does not contain one or more fields contained by the UniqueKeyInfo");
			}
		}
	}

	@JsonIgnore
	public String generateSqlNullCheckWithDisjunction() {

		if (objectConf == null)
			throw new ForbiddenOperationException("The tabConf is not set");

		String fields = "";

		for (int i = 0; i < this.getFields().size(); i++) {
			Key key = this.getFields().get(i);

			if (utilities.stringHasValue(fields)) {
				fields += " OR ";
			}

			fields += this.objectConf.getAlias() + "." + key.getName() + " is null ";
		}

		return fields;
	}

	@JsonIgnore
	public String generateSqlNotNullCheckWithDisjunction() {

		if (objectConf == null)
			throw new ForbiddenOperationException("The tabConf is not set");

		String fields = "";

		for (int i = 0; i < this.getFields().size(); i++) {
			Key key = this.getFields().get(i);

			if (utilities.stringHasValue(fields)) {
				fields += " OR ";
			}

			fields += this.objectConf.getAlias() + "." + key.getName() + " is not null ";
		}

		return fields;
	}

	@JsonIgnore
	public String generateSqlNotNullCheckWithIntersetion() {
		String fields = "";

		for (int i = 0; i < this.getFields().size(); i++) {
			Key key = this.getFields().get(i);

			if (utilities.stringHasValue(fields)) {
				fields += " AND ";
			}

			fields += this.objectConf.getAlias() + "." + key.getName() + " is not null ";
		}

		return fields;
	}

	public Key getKey(String name) {

		if (!utilities.listHasElement(this.fields)) {
			return null;
		}

		for (Key key : this.fields) {

			if (key.getName().equals(name)) {
				return key;
			}
		}

		return null;
	}

	public Boolean containsKey(Key key) {
		return getKey(key.getName()) != null;
	}

	@JsonIgnore
	public Boolean hasFields() {
		return utilities.listHasElement(this.fields);
	}

	@JsonIgnore
	public Boolean hasNullFields() {
		if (!isFieldValuesLoaded())
			throw new ForbiddenOperationException(
					"The values for the fields was not loaded. Please call loadValuesToFields(EtlDatabaseObject object) before you try to call this method");

		for (Key k : this.fields) {

			if (k.getValue() == null) {
				return true;
			}
		}

		return false;
	}

	@JsonIgnore
	public Key asSimpleKey() {
		return retrieveSimpleKey();
	}

	@Override
	public int compareTo(UniqueKeyInfo o) {
		return this.getKeyName().compareTo(o.getKeyName());
	}

	@JsonIgnore
	public String parseToJson() {

		if (hasFields()) {
			Collections.sort(this.getFields());
		}

		return utilities.parseToJSON(this);
	}

	@JsonIgnore
	public String generateCompactedObject() {
		return toString();
	}

	public static String compactAll(List<UniqueKeyInfo> uks) {
		String compacted = "";

		for (UniqueKeyInfo uk : uks) {

			if (!compacted.isEmpty()) {
				compacted += ",";
			}

			compacted += uk.generateCompactedObject();
		}

		return compacted;
	}

	public void tryToReplacePlaceholders(EtlDatabaseObject schemaInfoSrc) {

		if (hasFields()) {

			for (Key k : getFields()) {
				k.tryToReplacePlaceholders(schemaInfoSrc);
			}
		}
	}

	public static void tryToReplacePlaceholders(List<UniqueKeyInfo> uniqueKeys, EtlDatabaseObject schemaInfoSrc) {

		if (uniqueKeys != null) {

			for (UniqueKeyInfo r : uniqueKeys) {
				r.tryToReplacePlaceholders(schemaInfoSrc);
			}
		}
	}

}
