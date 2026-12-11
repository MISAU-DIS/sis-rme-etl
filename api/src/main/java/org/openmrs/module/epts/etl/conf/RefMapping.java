package org.openmrs.module.epts.etl.conf;

import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.AttDefinedElements;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;

import com.fasterxml.jackson.annotation.JsonIgnore;

public class RefMapping {

	private CommonUtilities utilities = CommonUtilities.getInstance();

	private Key childField;

	private Key parentField;

	private String childFieldName;

	private String parentFieldName;

	private Object defaultValueDueInconsistency;

	private ParentTableImpl parentTabConf;

	private ChildTable childTabConf;

	private Boolean setNullDueInconsistency;

	/*
	 * Indicate if this parent can be ignored if not found in referenced table
	 */
	private Boolean ignorable;

	public Key getChildField() {
		return this.childField;
	}

	public void setChildField(Key childField) {
		this.childField = childField;

		if (childField != null) {

			this.childFieldName = childField.getName();
		} else {
			this.childFieldName = null;
		}
	}

	public Key getParentField() {
		return this.parentField;
	}

	public void setParentField(Key parentField) {
		this.parentField = parentField;

		if (parentField != null) {
			this.parentFieldName = parentField.getName();
		} else {
			this.parentFieldName = null;
		}
	}

	public String getChildFieldName() {
		return this.childFieldName;
	}

	public void setChildFieldName(String childFieldName) {
		this.childFieldName = childFieldName;

		if (this.childField == null) {
			this.childField = new Key(this.childFieldName);
		}

	}

	public String getParentFieldName() {
		return this.parentFieldName;
	}

	public void setParentFieldName(String parentFieldName) {
		this.parentFieldName = parentFieldName;

		if (this.parentField == null) {
			this.parentField = new Key(this.parentFieldName);
		}
	}

	public Object getDefaultValueDueInconsistency() {
		return this.defaultValueDueInconsistency;
	}

	public void setDefaultValueDueInconsistency(Object defaultValueDueInconsistency) {
		this.defaultValueDueInconsistency = defaultValueDueInconsistency;
	}

	public ParentTableImpl getParentTabConf() {
		return this.parentTabConf;
	}

	public void setParentTabConf(ParentTableImpl parentTabConf) {
		this.parentTabConf = parentTabConf;
	}

	public ChildTable getChildTabConf() {
		return this.childTabConf;
	}

	public void setChildTabConf(ChildTable childTabConf) {
		this.childTabConf = childTabConf;
	}

	public Boolean isSetNullDueInconsistency() {
		return this.setNullDueInconsistency != null && this.setNullDueInconsistency;
	}

	public void setSetNullDueInconsistency(Boolean setNullDueInconsistency) {
		this.setNullDueInconsistency = setNullDueInconsistency;
	}

	public Boolean isIgnorable() {
		return this.ignorable != null && this.ignorable;
	}

	public void setIgnorable(Boolean ignorable) {
		this.ignorable = ignorable;
	}

	public Integer getDefaultValueDueInconsistencyAsInt() {
		return Integer.parseInt(this.defaultValueDueInconsistency.toString());
	}

	public String getChildFieldNameAsAttClass() {
		return this.childField.getNameAsClassAtt();
	}

	public String getParentFieldNameAsAttClass() {
		return this.parentField.getNameAsClassAtt();
	}

	@JsonIgnore
	public Boolean isNumericRefColumn() {
		return AttDefinedElements.isNumeric(this.childField.getDataType());
	}

	@JsonIgnore
	public Boolean isPrimitieveRefColumn() {
		return AttDefinedElements.isPrimitive(this.childField.getDataType());
	}

	@Override
	public String toString() {
		String str = "";

		String referencingTableName = "";
		String referencedTableName = "";

		if (this.childTabConf != null) {
			referencingTableName = this.childTabConf.getTableName() + ".";
		}

		if (this.parentTabConf != null) {
			referencedTableName = this.parentTabConf.getTableName() + ".";
		}

		str += referencingTableName + this.childField.getName() + ">";
		str += referencedTableName + this.parentField.getName();

		return str;
	}

	@Override
	public boolean equals(Object obj) {
		RefMapping otherObj;

		if (!(obj instanceof RefMapping)) {
			return false;
		}

		otherObj = (RefMapping) obj;

		return this.childField.equals(otherObj.childField) && this.parentField.equals(otherObj.parentField);
	}

	public RefMapping clone() {
		RefMapping ref = new RefMapping();

		ref.childField = this.childField;

		ref.parentField = this.parentField;

		ref.childFieldName = this.childFieldName;

		ref.parentFieldName = this.parentFieldName;

		ref.defaultValueDueInconsistency = this.defaultValueDueInconsistency;

		ref.parentTabConf = this.parentTabConf;

		ref.childTabConf = this.childTabConf;

		ref.setNullDueInconsistency = this.setNullDueInconsistency;

		return ref;
	}

	public void tryToReplacePlaceholders(EtlDatabaseObject schemaInfoSrc) {

		if (this.getChildField() != null) {
			this.getChildField().tryToReplacePlaceholders(schemaInfoSrc);
		}

		if (this.getParentField() != null) {
			this.getParentField().tryToReplacePlaceholders(schemaInfoSrc);
		}

		this.utilities.tryToReplacePlaceholders(this.getChildFieldName(), schemaInfoSrc);
		this.utilities.tryToReplacePlaceholders(this.getParentFieldName(), schemaInfoSrc);

	}

	public static RefMapping fastCreate(String childFieldName, String parentFieldName) {
		RefMapping ref = new RefMapping();

		ref.childField = new Key(childFieldName);
		ref.parentField = new Key(parentFieldName);

		ref.childFieldName = childFieldName;
		ref.parentFieldName = parentFieldName;

		return ref;
	}

}
