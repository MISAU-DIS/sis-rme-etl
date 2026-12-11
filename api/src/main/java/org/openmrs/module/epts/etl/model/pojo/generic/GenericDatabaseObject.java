package org.openmrs.module.epts.etl.model.pojo.generic;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Date;
import java.util.List;

import org.openmrs.module.epts.etl.common.model.EtlStageRecordVO;
import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.GenericTableConfiguration;
import org.openmrs.module.epts.etl.conf.Key;
import org.openmrs.module.epts.etl.conf.ParentTableImpl;
import org.openmrs.module.epts.etl.conf.RefMapping;
import org.openmrs.module.epts.etl.conf.interfaces.ParentTable;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.exceptions.MissingFieldException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

import com.fasterxml.jackson.annotation.JsonIgnore;

public class GenericDatabaseObject extends AbstractDatabaseObject {

	private EtlObjectConfiguration relatedConfiguration;

	private List<Field> fields;

	public GenericDatabaseObject() {
	}

	public GenericDatabaseObject(EtlObjectConfiguration relatedConfiguration) {
		this.setRelatedConfiguration(relatedConfiguration);
	}

	@Override
	@JsonIgnore
	public EtlObjectConfiguration getRelatedConfiguration() {
		return this.relatedConfiguration;
	}

	@Override
	public void setRelatedConfiguration(EtlObjectConfiguration tableConfiguration) {
		TableConfiguration tabConf;

		this.relatedConfiguration = tableConfiguration;

		this.fields = this.getRelatedConfiguration().cloneFields(this);

		tabConf = this.physicalTableConfiguration();

		if (tabConf != null) {

			if (tabConf.getSharePkWith() != null) {
				this.setSharedPkObj(new GenericDatabaseObject(tabConf.getSharedKeyRefInfo(null)));
			}
		}
	}

	@Override
	public List<Field> getFields() {
		return this.fields;
	}

	public void setFields(List<Field> fields) {
		this.fields = fields;
	}

	@Override
	@JsonIgnore
	public Oid getObjectId() {
		return super.getObjectId();
	}

	@Override
	@JsonIgnore
	public String getUuid() {
		return super.getUuid();
	}

	@Override
	@JsonIgnore
	public String getObjectName() {
		return this.generateTableName();
	}

	@Override
	public void setParentToNull(ParentTableImpl refInfo) {

		for (RefMapping map : refInfo.getRefMapping()) {
			this.setFieldValue(map.getChildFieldName(), null);
		}
	}

	@Override
	@JsonIgnore
	public Date getDateChanged() {
		return super.getDateChanged();
	}

	@Override
	@JsonIgnore
	public Date getDateCreated() {
		return super.getDateCreated();
	}

	@Override
	@JsonIgnore
	public Date getDateVoided() {
		return super.getDateVoided();
	}

	@Override
	public Object getFieldValue(String fieldName) {
		String fieldNameInSnakeCase = utilities.parsetoSnakeCase(fieldName);
		String fieldNameInCameCase = utilities.parseToCamelCase(fieldName);

		try {
			return utilities.getFieldValueOnFieldList(utilities.parseList(this.fields, Field.class),
					fieldNameInSnakeCase);
		} catch (ForbiddenOperationException e) {

			try {
				return utilities.getFieldValueOnFieldList(utilities.parseList(this.fields, Field.class),
						fieldNameInCameCase);
			} catch (ForbiddenOperationException e1) {
				TableConfiguration tableConfiguration = this.physicalTableConfiguration();

				if (tableConfiguration != null) {

					if (tableConfiguration.useSharedPKKey()) {

						if (this.getSharedPkObj() == null) {
							throw new ForbiddenOperationException("The sharedPkObj pk is not loaded");
						}

						return this.getSharedPkObj().getFieldValue(fieldName);
					}
				}
				return super.getFieldValue(fieldName);

			}
		}

	}

	private boolean applyKnownDefaultValue(Field field) {

		String fieldName;
		Object defaultValue;

		if (field == null || field.getName() == null) {
			return false;
		}

		fieldName = field.getName().toLowerCase();

		if (!this.getRelatedConfiguration().getRelatedEtlConf().hasDefaultFieldsValues()
				|| !this.getRelatedConfiguration().getRelatedEtlConf().getDefaultFieldValues().containsKey(fieldName)) {
			return false;
		}

		defaultValue = this.getRelatedConfiguration().getRelatedEtlConf().getDefaultFieldValues().get(fieldName);

		field.setValue(utilities.parseValue(defaultValue, field.getTypeClass()));

		return true;
	}

	@Override
	public void loadWithDefaultValues(Connection srcConn, Connection dstConn) throws DBException {

		TableConfiguration conf;

		if (this.relatedConfiguration == null) {
			throw new ForbiddenOperationException("The relatedConfiguration is not set");
		}

		conf = this.physicalTableConfiguration();

		for (Field f : this.fields) {

			ParentTable parent = conf == null ? null : conf.getFieldIsRelatedParent(f);

			if (parent != null) {
				this.loadDefaultParentValue(conf, parent, srcConn, dstConn);

				continue;
			}

			if (this.applyKnownDefaultValue(f)) {
				continue;
			}

			if (f.allowNull()) {
				continue;
			}

			f.loadWithDefaultValue();
		}
	}

	private void loadDefaultParentValue(TableConfiguration conf, ParentTable parent, Connection srcConn,
			Connection dstConn) throws DBException {

		EtlDatabaseObject defaultParent = null;

		try {

			if (!parent.hasAlias()) {
				parent.tryToGenerateTableAlias(conf.getRelatedEtlConf());
			}

			if (!parent.isFullLoaded()) {
				parent.fullLoad(dstConn);
			}

			defaultParent = parent.getDefaultObject(dstConn);

		} catch (Exception e) {
			throw new EtlExceptionImpl(e);
		}

		if (defaultParent == null) {
			defaultParent = this.generateDefaultParent(conf, parent, srcConn, dstConn);
		}

		this.changeParentValue(parent, defaultParent);
	}

	private EtlDatabaseObject generateDefaultParent(TableConfiguration conf, ParentTable parent, Connection srcConn,
			Connection dstConn) throws DBException {

		try {
			EtlDatabaseObject defaultParent = conf.getEtlRecordClass().getDeclaredConstructor().newInstance();

			defaultParent.setRelatedConfiguration(parent);

			if (defaultParent.checkIfAllRelationshipCanBeresolved(conf, dstConn)) {
				return parent.generateAndSaveDefaultObject(srcConn, dstConn);
			}

			throw new ForbiddenOperationException("There are recursive relationships between " + conf.getTableName()
					+ " and " + parent.getTableName() + " which cannot be automatically resolved. "
					+ "Please manually create default dstRecord for one of these tables using id '-1'.");

		} catch (ReflectiveOperationException e) {
			throw new EtlExceptionImpl(e);
		}
	}

	@Override
	public void setFieldValue(String fieldName, Object value) {

		try {
			super.setFieldValue(fieldName, value);
		} catch (ForbiddenOperationException e) {
		}

		for (Field field : this.fields) {

			if (field.getName().equals(fieldName) || field.getNameAsClassAtt().equals(fieldName)) {
				field.setValue(value);

				return;
			}
		}

		throw new MissingFieldException(fieldName, this.getRelatedConfiguration());
	}

	@Override
	public void load(ResultSet rs) throws SQLException {

		super.load(rs);

		if (!this.hasRelatedConfiguration()) {
			throw new ForbiddenOperationException("The relatedConfiguration  is not set");
		}

		for (Field field : this.fields) {

			try {
				TableConfiguration tableConfiguration = this.physicalTableConfiguration();

				if (tableConfiguration != null) {
					field.setValue(retrieveFieldValue(field.generateAliasedColumn(tableConfiguration),
							field.getDataType(), rs));
				} else {
					field.setValue(retrieveFieldValue(field.getName(), field.getDataType(), rs));
				}
			} catch (SQLException e) {
			}

			try {
				super.setFieldValue(field.getNameAsClassAtt(), field.getValue());
			} catch (IllegalArgumentException e) {

				// ignore if field is objectId as there is name clash with super.objectId
				if (!field.getNameAsClassAtt().equals("objectId")) {
					throw e;
				}

			} catch (ForbiddenOperationException e) {
			}

		}

		if (this.getSharedPkObj() != null && !this.getSharedPkObj().isLoadedFromDb()) {
			this.getSharedPkObj().load(rs);
		}

		this.loadObjectIdData(this.getRelatedConfiguration());

		super.loadedFromDb = true;
	}

	@Override
	@JsonIgnore
	public Object[] getInsertParamsWithoutObjectId() {
		TableConfiguration tableConfiguration = this.physicalTableConfiguration();

		if (tableConfiguration != null) {
			return tableConfiguration.generateInsertParamsWithoutObjectId(this);
		}

		return null;
	}

	@Override
	@JsonIgnore
	public String getInsertSQLWithoutObjectId() {
		TableConfiguration tableConfiguration = this.physicalTableConfiguration();

		if (tableConfiguration != null) {
			return tableConfiguration.getInsertSQLWithoutObjectId();
		}

		return null;
	}

	@Override
	@JsonIgnore
	public Object[] getInsertParamsWithObjectId() {
		TableConfiguration tableConfiguration = this.physicalTableConfiguration();

		if (tableConfiguration != null) {
			return tableConfiguration.generateInsertParamsWithObjectId(this);
		}

		return null;
	}

	@Override
	@JsonIgnore
	public String getInsertSQLWithObjectId() {
		TableConfiguration tableConfiguration = this.physicalTableConfiguration();

		if (tableConfiguration != null) {
			return tableConfiguration.getInsertSQLWithObjectId();
		}

		return null;
	}

	@Override
	@JsonIgnore
	public String getUpdateSQL() {
		TableConfiguration tableConfiguration = this.physicalTableConfiguration();

		if (tableConfiguration != null) {
			return tableConfiguration.getUpdateSql();
		}

		return null;
	}

	@Override
	@JsonIgnore
	public Object[] getUpdateParams() {
		TableConfiguration tableConfiguration = this.physicalTableConfiguration();

		if (tableConfiguration != null) {
			return tableConfiguration.generateUpdateParams(this);
		}

		return null;
	}

	@Override
	@JsonIgnore
	public String generateInsertValuesWithoutObjectId() {
		TableConfiguration tableConfiguration = this.physicalTableConfiguration();

		if (tableConfiguration != null) {
			return tableConfiguration.generateInsertValuesWithoutObjectId(this);
		}

		return null;
	}

	@Override
	@JsonIgnore
	public String generateInsertValuesWithObjectId() {
		TableConfiguration tableConfiguration = this.physicalTableConfiguration();

		if (tableConfiguration != null) {
			return tableConfiguration.generateInsertValuesWithObjectId(this);
		}

		return null;
	}

	@Override
	public void setInsertSQLQuestionMarksWithObjectId(String insertQuestionMarks) {
		TableConfiguration tableConfiguration = this.physicalTableConfiguration();

		if (tableConfiguration != null) {
			tableConfiguration.setInsertSQLQuestionMarksWithObjectId(insertQuestionMarks);
		}
	}

	@Override
	@JsonIgnore
	public String getInsertSQLQuestionMarksWithObjectId() {
		TableConfiguration tableConfiguration = this.physicalTableConfiguration();

		if (tableConfiguration != null) {
			return tableConfiguration.getInsertSQLQuestionMarksWithObjectId();
		}

		return null;
	}

	@Override
	public void setInsertSQLQuestionMarksWithoutObjectId(String insertQuestionMarks) {
		TableConfiguration tableConfiguration = this.physicalTableConfiguration();

		if (tableConfiguration != null) {
			tableConfiguration.setInsertSQLQuestionMarksWithoutObjectId(insertQuestionMarks);
		}
	}

	@Override
	@JsonIgnore
	public String getInsertSQLQuestionMarksWithoutObjectId() {
		TableConfiguration tableConfiguration = this.physicalTableConfiguration();

		if (tableConfiguration != null) {
			return tableConfiguration.getInsertSQLQuestionMarksWithoutObjectId();
		}

		return null;
	}

	@Override
	@JsonIgnore
	public String generateFullFilledUpdateSql() {
		TableConfiguration tableConfiguration = this.physicalTableConfiguration();

		if (tableConfiguration != null) {
			return tableConfiguration.generateFullFilledUpdateSql(this);
		}

		return null;
	}

	@Override
	@JsonIgnore
	public boolean hasParents() {

		if (utilities.listHasElement(this.relatedConfiguration.getParentRefInfo())) {

			for (ParentTable refInfo : this.relatedConfiguration.getParentRefInfo()) {

				for (RefMapping map : refInfo.getRefMapping()) {

					if (this.getFieldValue(map.getChildFieldName()) != null) {
						return true;
					}
				}
			}
		}

		return false;
	}

	@Override
	public Object getParentValue(String parentFieldName) {
		return this.getFieldValue(parentFieldName);
	}

	@Override
	@JsonIgnore
	public String generateTableName() {

		if (this.relatedConfiguration == null) {
			throw new ForbiddenOperationException("The relatedConfiguration  is not set for dstRecord [" + this + "]");
		}

		return this.relatedConfiguration.getObjectName();
	}

	@Override
	public void changeParentValue(ParentTable refInfo, EtlDatabaseObject newParent) {

		for (RefMapping map : refInfo.getRefMapping()) {
			String parentFieldName = map.getParentFieldName();
			String childFieldName = map.getChildFieldName();

			Object parentValue = newParent.getFieldValue(parentFieldName);

			this.setFieldValue(childFieldName, parentValue);
		}

	}

	@Override
	public void copyFrom(EtlDatabaseObject copyFrom) {

		TableConfiguration tableConfiguration;

		if (copyFrom == null) {
			throw new ForbiddenOperationException("You cannot copy from empty record!!!");
		}

		if (!this.hasRelatedConfiguration()) {
			throw new ForbiddenOperationException("The relatedConfiguration  is not set for dstRecord [" + this + "]");
		}

		if (!this.getRelatedConfiguration().isFullLoaded()) {
			throw new ForbiddenOperationException("The relatedConfiguration  is not full loaded");
		}

		tableConfiguration = this.physicalTableConfiguration();

		for (Field f : this.fields) {

			if (this.isIgnorableField(f, tableConfiguration)) {
				continue;
			}

			try {
				f.setValue(copyFrom.getFieldValue(f.getName()));
			} catch (ForbiddenOperationException e) {

				try {
					f.setValue(copyFrom.getFieldValue(f.getNameAsClassAtt()));
				} catch (ForbiddenOperationException e1) {
					// Ignore no matching fields
				}
			}
		}

		this.loadUniqueKeyValues(this.getRelatedConfiguration());

		if (this.hasSharedPkObj()) {
			this.getSharedPkObj().copyFrom(copyFrom.getSharedPkObj());
		}

	}

	private TableConfiguration physicalTableConfiguration() {
		return this.relatedConfiguration != null ? this.relatedConfiguration.retrieveRelatedTableConf() : null;
	}

	private boolean isIgnorableField(Field field, TableConfiguration tableConfiguration) {

		if (this.relatedConfiguration instanceof EtlDestinationConfiguration) {
			return ((EtlDestinationConfiguration) this.relatedConfiguration).isIgnorableField(field);
		}

		return tableConfiguration != null && tableConfiguration.isIgnorableField(field);
	}

	@Override
	public List<Field> generateFields() {

		if (this.relatedConfiguration == null) {
			throw new ForbiddenOperationException("The relatedConfiguration  is not set");
		}

		if (this.fields == null) {
			throw new ForbiddenOperationException(
					"Unkown object state, the field should not be empty as the relatedConfiguration is not empty");
		}

		return this.fields;
	}

	@Override
	public void setObjectId(Oid objectId) {
		super.setObjectId(objectId);

		for (Key key : objectId.getFields()) {
			this.setFieldValue(key.getName(), key.getValue());
		}

	}

	@Override
	public EtlDatabaseObject createACopy() {
		GenericDatabaseObject copy = new GenericDatabaseObject(this.relatedConfiguration);

		copy.setSharedPkObj(this.getSharedPkObj());
		copy.setAuxLoadObject(this.getAuxLoadObject());
		copy.loadedFromDb = this.loadedFromDb;

		copy.copyFrom(this);

		return copy;
	}

	public static GenericDatabaseObject fastCreate(EtlStageRecordVO syncImportInfo, TableConfiguration tableConf) {
		GenericDatabaseObject obj = new GenericDatabaseObject();

		obj.setRelatedConfiguration(tableConf);

		obj.setObjectId(Oid.fastCreate("", syncImportInfo.getRecordOriginId()));

		return obj;
	}

	public static GenericDatabaseObject fastCreate(String tableName, List<Field> fields, EtlConfiguration etlConf) {
		TableConfiguration tabConf = new GenericTableConfiguration(tableName);
		GenericDatabaseObject obj;

		tabConf.tryToGenerateTableAlias(etlConf);

		tabConf.setFields(Field.cloneFields(fields, null));

		obj = new GenericDatabaseObject(tabConf);

		obj.setFields(fields);
		obj.setRelatedConfiguration(tabConf);

		return obj;
	}

	public static List<EtlDatabaseObject> createDefaultObjectListUsingConfParams(EtlConfiguration etlConf) {
		GenericDatabaseObject g = new GenericDatabaseObject();

		return utilities.parseToList(g);
	}
}
