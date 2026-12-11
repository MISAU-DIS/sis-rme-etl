package org.openmrs.module.epts.etl.model.pojo.generic;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import java.sql.Connection;

import org.openmrs.module.epts.etl.conf.AbstractTableConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.ParentTable;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * Common behaviour for database objects whose concrete classes are generated
 * from the data model.
 */
public abstract class AbstractGeneratedDatabaseObject extends AbstractDatabaseObject {
	private EtlObjectConfiguration relatedConfiguration;

	/**
	 * Stable collection containing the Field instances exposed by this generated
	 * object, including contextual wrappers for scalar fields inherited from
	 * BaseVO.
	 */
	protected final List<Field> fields = new ArrayList<>();
	private final List<Field> dynamicallyAttachedPhysicalFields = new ArrayList<>();
	private transient boolean regeneratingObjectId;

	private final Field dateCreatedField;
	private final Field dateChangedField;
	private final Field dateVoidedField;
	private final Field uuidField;

	protected AbstractGeneratedDatabaseObject() {
		this.dateCreatedField = Field.fastCreateWithType("date_created", "DATETIME");
		this.dateChangedField = Field.fastCreateWithType("date_changed", "DATETIME");
		this.dateVoidedField = Field.fastCreateWithType("date_voided", "DATETIME");
		this.uuidField = Field.fastCreateWithType("uuid", "VARCHAR");

		this.fields.add(this.dateCreatedField);
		this.fields.add(this.dateChangedField);
		this.fields.add(this.dateVoidedField);
		this.fields.add(this.uuidField);
	}

	@Override
	@JsonIgnore
	public EtlObjectConfiguration getRelatedConfiguration() {
		return this.relatedConfiguration;
	}

	@Override
	public void setRelatedConfiguration(EtlObjectConfiguration configuration) {
		this.relatedConfiguration = configuration;

		this.attachMissingPhysicalFields(configuration);
		super.enrichGeneratedFields(configuration);
		this.enrichInheritedFields(configuration);

		this.refreshFields();
	}

	@Override
	public List<Field> getFields() {
		this.refreshFields();

		return this.fields;
	}

	@Override
	public Object getFieldValue(String fieldName) {
		TableConfiguration tableConfiguration;

		if (utilities.equalsFieldsName(fieldName, "date_created")) {
			return this.dateCreated;
		}

		if (utilities.equalsFieldsName(fieldName, "date_changed")) {
			return this.dateChanged;
		}

		if (utilities.equalsFieldsName(fieldName, "date_voided")) {
			return this.dateVoided;
		}

		if (utilities.equalsFieldsName(fieldName, "uuid")) {
			return this.uuid;
		}

		for (Field field : this.dynamicallyAttachedPhysicalFields) {

			if (utilities.equalsFieldsName(fieldName, field.getName())) {
				return field.getValue();
			}
		}
		tableConfiguration = this.physicalTableConfiguration();

		if (tableConfiguration != null && tableConfiguration.useSharedPKKey()) {

			if (this.getSharedPkObj() == null) {
				throw new ForbiddenOperationException("The sharedPkObj pk is not loaded");
			}
			return this.getSharedPkObj().getFieldValue(fieldName);
		}

		return super.getFieldValue(fieldName);
	}

	private void attachMissingPhysicalFields(EtlObjectConfiguration configuration) {
		TableConfiguration physical = this.physicalTableConfiguration(configuration);
		AbstractTableConfiguration table;

		if (!(physical instanceof AbstractTableConfiguration)) {
			return;
		}

		table = (AbstractTableConfiguration) physical;

		if (table.getPhysicalTableConfiguration() == null || !table.getPhysicalTableConfiguration().hasFields()) {
			return;
		}

		for (Field physicalField : table.getPhysicalTableConfiguration().copyFields()) {
			Field attached;

			if (this.findField(this.fields, physicalField.getName()) != null) {
				continue;
			}
			attached = new Field();
			attached.copyFrom(physicalField);
			this.fields.add(attached);
			this.dynamicallyAttachedPhysicalFields.add(attached);
		}
	}

	private Field findField(List<Field> source, String fieldName) {

		for (Field field : source) {

			if (utilities.equalsFieldsName(field.getName(), fieldName)) {
				return field;
			}
		}
		return null;
	}

	@Override
	public void setFieldValue(String fieldName, Object value) {
		Field inheritedField = this.findInheritedField(fieldName);
		Field field;

		if (inheritedField != null) {
			this.setInheritedFieldValue(inheritedField, value instanceof Field ? ((Field) value).getValue() : value);
			this.regenerateObjectIdIfKeyField(fieldName);
			return;
		}

		try {
			super.setFieldValue(fieldName, value);
			this.regenerateObjectIdIfKeyField(fieldName);
			return;
		} catch (ForbiddenOperationException ignored) {
			// Compatibility path for POJOs compiled before this physical field was known.
		}

		field = this.findField(this.dynamicallyAttachedPhysicalFields, fieldName);

		if (field == null) {
			throw new ForbiddenOperationException(
					"The field " + fieldName + " was not found on entity " + this.getClass().getName());
		}
		field.setValue(value instanceof Field ? ((Field) value).getValue() : value);
		this.regenerateObjectIdIfKeyField(fieldName);
	}

	protected final void regenerateObjectIdIfKeyField(String fieldName) {
		TableConfiguration tableConfiguration = this.physicalTableConfiguration();

		if (this.regeneratingObjectId || tableConfiguration == null) {
			return;
		}

		if (!Boolean.TRUE.equals(tableConfiguration.isPrimaryKeyInfoLoaded())) {
			return;
		}

		if (tableConfiguration.getPrimaryKey() == null || tableConfiguration.getPrimaryKey().getFields() == null) {
			return;
		}

		for (org.openmrs.module.epts.etl.conf.Key key : tableConfiguration.getPrimaryKey().getFields()) {

			if (utilities.equalsFieldsName(fieldName, key.getName())) {

				try {
					this.regeneratingObjectId = true;
					this.loadObjectIdData(tableConfiguration);
				} finally {
					this.regeneratingObjectId = false;
				}
				return;
			}
		}
	}

	private void refreshFields() {
		this.dateCreatedField.setValue(this.dateCreated);
		this.dateChangedField.setValue(this.dateChanged);
		this.dateVoidedField.setValue(this.dateVoided);
		this.uuidField.setValue(this.uuid);
	}

	private void enrichInheritedFields(EtlObjectConfiguration configuration) {

		if (configuration == null || configuration.getFields() == null) {
			return;
		}

		for (Field configured : configuration.getFields()) {
			Field inherited = this.findInheritedField(configured.getName());
			Object value;

			if (inherited == null) {
				continue;
			}
			value = inherited.getValue();
			inherited.copyFrom(configured);
			inherited.setValue(value);
		}
	}

	private Field findInheritedField(String name) {

		if (utilities.equalsFieldsName(name, "date_created")) {
			return this.dateCreatedField;
		}

		if (utilities.equalsFieldsName(name, "date_changed")) {
			return this.dateChangedField;
		}

		if (utilities.equalsFieldsName(name, "date_voided")) {
			return this.dateVoidedField;
		}

		if (utilities.equalsFieldsName(name, "uuid")) {
			return this.uuidField;
		}
		return null;
	}

	private void setInheritedFieldValue(Field field, Object value) {
		field.setValue(value);

		if (field == this.dateCreatedField) {
			this.dateCreated = (Date) value;
		} else if (field == this.dateChangedField) {
			this.dateChanged = (Date) value;
		} else if (field == this.dateVoidedField) {
			this.dateVoided = (Date) value;
		} else if (field == this.uuidField) {
			this.uuid = value == null ? null : value.toString();
		}
	}

	@Override
	public void loadWithDefaultValues(Connection srcConn, Connection dstConn) throws DBException {
		EtlObjectConfiguration configuration = this.requireRelatedConfiguration();

		this.loadInheritedFieldWithDefaultValue(configuration, this.dateCreatedField, srcConn, dstConn);
		this.loadInheritedFieldWithDefaultValue(configuration, this.dateChangedField, srcConn, dstConn);
		this.loadInheritedFieldWithDefaultValue(configuration, this.dateVoidedField, srcConn, dstConn);
		this.loadInheritedFieldWithDefaultValue(configuration, this.uuidField, srcConn, dstConn);

		for (Field field : this.dynamicallyAttachedPhysicalFields) {

			if (configuration.containsField(field.getName())) {
				this.loadGeneratedFieldWithDefaultValue(field, srcConn, dstConn);
			}
		}
	}

	protected final void loadGeneratedFieldWithDefaultValue(Field field, Connection srcConn, Connection dstConn)
			throws DBException {

		EtlObjectConfiguration configuration = this.requireRelatedConfiguration();

		TableConfiguration tableConfiguration = this.physicalTableConfiguration(configuration);

		if (tableConfiguration != null) {
			ParentTable parent = tableConfiguration.getFieldIsRelatedParent(field);

			if (parent != null) {
				this.loadDefaultParentValue(tableConfiguration, parent, srcConn, dstConn);
				return;
			}
		}

		if (this.applyKnownDefaultValue(field) || field.allowNull()) {
			return;
		}

		field.loadWithDefaultValue();
	}

	private EtlObjectConfiguration requireRelatedConfiguration() {

		if (this.relatedConfiguration == null) {
			throw new ForbiddenOperationException("The relatedConfiguration is not set");
		}
		return this.relatedConfiguration;
	}

	private void loadInheritedFieldWithDefaultValue(EtlObjectConfiguration configuration, Field field,
			Connection srcConn, Connection dstConn) throws DBException {

		if (configuration.getField(field.getName()) != null) {
			this.loadGeneratedFieldWithDefaultValue(field, srcConn, dstConn);
			this.setInheritedFieldValue(field, field.getValue());
		}
	}

	private boolean applyKnownDefaultValue(Field field) {
		String fieldName;
		Object defaultValue;

		if (field == null || field.getName() == null || this.getRelatedConfiguration().getRelatedEtlConf() == null
				|| !this.getRelatedConfiguration().getRelatedEtlConf().hasDefaultFieldsValues()) {
			return false;
		}

		fieldName = field.getName().toLowerCase();

		if (!this.getRelatedConfiguration().getRelatedEtlConf().getDefaultFieldValues().containsKey(fieldName)) {
			return false;
		}

		defaultValue = this.getRelatedConfiguration().getRelatedEtlConf().getDefaultFieldValues().get(fieldName);

		field.setValue(utilities.parseValue(defaultValue, field.getTypeClass()));

		return true;
	}

	private void loadDefaultParentValue(TableConfiguration configuration, ParentTable parent, Connection srcConn,
			Connection dstConn) throws DBException {

		EtlDatabaseObject defaultParent;

		try {

			if (!parent.hasAlias()) {
				parent.tryToGenerateTableAlias(configuration.getRelatedEtlConf());
			}

			if (!parent.isFullLoaded()) {
				parent.fullLoad(dstConn);
			}

			defaultParent = parent.getDefaultObject(dstConn);
		} catch (Exception exception) {
			throw new EtlExceptionImpl(exception);
		}

		if (defaultParent == null) {
			defaultParent = this.generateDefaultParent(configuration, parent, srcConn, dstConn);
		}

		this.changeParentValue(parent, defaultParent);
	}

	private EtlDatabaseObject generateDefaultParent(TableConfiguration configuration, ParentTable parent,
			Connection srcConn, Connection dstConn) throws DBException {

		try {
			EtlDatabaseObject defaultParent = configuration.getEtlRecordClass().getDeclaredConstructor().newInstance();

			defaultParent.setRelatedConfiguration(parent);

			if (defaultParent.checkIfAllRelationshipCanBeresolved(configuration, dstConn)) {
				return parent.generateAndSaveDefaultObject(srcConn, dstConn);
			}

			throw new ForbiddenOperationException("There are recursive relationships between "
					+ configuration.getTableName() + " and " + parent.getTableName()
					+ " which cannot be automatically resolved. Please manually create default dstRecord "
					+ "for one of these tables using id '-1'.");
		} catch (ReflectiveOperationException exception) {
			throw new EtlExceptionImpl(exception);
		}
	}

	@Override
	public void copyFrom(EtlDatabaseObject source) {
		TableConfiguration destinationConfiguration;

		if (source == null) {
			throw new ForbiddenOperationException("You cannot copy from empty record!!!");
		}

		destinationConfiguration = this.getDestinationTableConfiguration();

		for (Field destinationField : this.getFields()) {

			if (this.isIgnorableField(destinationField, destinationConfiguration)) {
				continue;
			}

			this.copyCompatibleFieldValue(source, destinationField);
		}

		this.setUuid(source.getUuid());

		this.loadUniqueKeyValues(destinationConfiguration);
		this.copySharedPkFrom(source);
	}

	private TableConfiguration getDestinationTableConfiguration() {
		TableConfiguration configuration;

		if (!this.hasRelatedConfiguration()) {
			throw new ForbiddenOperationException("The relatedConfiguration is not set for dstRecord [" + this + "]");
		}
		configuration = this.physicalTableConfiguration();

		if (configuration == null) {
			throw new ForbiddenOperationException(
					"The relatedConfiguration does not provide a physical table configuration");
		}

		if (!this.getRelatedConfiguration().isFullLoaded()) {
			throw new ForbiddenOperationException("The relatedConfiguration is not full loaded");
		}
		return configuration;
	}

	private boolean isIgnorableField(Field field, TableConfiguration tableConfiguration) {

		if (this.getRelatedConfiguration() instanceof EtlDestinationConfiguration) {
			return ((EtlDestinationConfiguration) this.getRelatedConfiguration()).isIgnorableField(field);
		}

		return tableConfiguration.isIgnorableField(field);
	}

	private TableConfiguration physicalTableConfiguration() {
		return this.physicalTableConfiguration(this.getRelatedConfiguration());
	}

	private TableConfiguration physicalTableConfiguration(EtlObjectConfiguration configuration) {
		return configuration != null ? configuration.retrieveRelatedTableConf() : null;
	}

	private void copyCompatibleFieldValue(EtlDatabaseObject source, Field destinationField) {

		try {
			this.setFieldValue(destinationField.getName(), source.getFieldValue(destinationField.getName()));
		} catch (ForbiddenOperationException noPhysicalNameMatch) {

			try {
				this.setFieldValue(destinationField.getName(),
						source.getFieldValue(destinationField.getNameAsClassAtt()));
			} catch (ForbiddenOperationException noClassAttributeMatch) {
				// Source and destination models need not expose exactly the same fields.
			}
		}
	}

	private void copySharedPkFrom(EtlDatabaseObject source) {

		if (super.getSharedPkObj() != null && source.getSharedPkObj() != null) {
			super.getSharedPkObj().copyFrom(source.getSharedPkObj());
		}
	}
}
