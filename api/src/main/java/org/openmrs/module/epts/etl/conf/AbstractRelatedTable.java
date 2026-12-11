package org.openmrs.module.epts.etl.conf;

import java.util.List;

import org.openmrs.module.epts.etl.conf.interfaces.RelatedTable;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;

/**
 * Represents an related table, to an {@link AbstractTableConfiguration}
 */
public abstract class AbstractRelatedTable extends AbstractTableConfiguration implements RelatedTable {

	public static final String PARENT_REF_TYPE = "PARENT";

	public static final String CHILD_REF_TYPE = "CHILD";

	private String refCode;

	private List<RefMapping> refMapping;

	private Boolean manualyConfigured;

	public AbstractRelatedTable() {
	}

	public AbstractRelatedTable(String tableName, String refCode) {
		super(tableName);

		this.refCode = refCode;
	}

	public String getRefCode() {
		return this.refCode;
	}

	@Override
	public void setRefCode(String refCode) {
		this.refCode = refCode;
	}

	@Override
	public List<RefMapping> getRefMapping() {
		return this.refMapping;
	}

	@Override
	public void setRefMapping(List<RefMapping> refMapping) {
		this.refMapping = refMapping;
	}

	@Override
	public Boolean isManualyConfigured() {
		return isTrue(this.manualyConfigured);
	}

	@Override
	public void setManualyConfigured(Boolean manualyConfigured) {
		this.manualyConfigured = manualyConfigured;
	}

	@Override
	public String getName() {
		return this.getTableAlias() != null ? this.getTableAlias() : this.getTableName();
	}

	@Override
	public boolean equals(Object obj) {
		AbstractRelatedTable other;

		if (obj == null) {
			return false;
		}

		if (obj instanceof String) {
			return this.refCode.equals(obj);
		}

		if (!(obj instanceof AbstractRelatedTable)) {
			return false;
		}

		other = (AbstractRelatedTable) obj;

		if (utilities.stringHasValue(this.refCode) && utilities.stringHasValue(other.refCode)) {

			if (this.refCode.equals(other.refCode)) {
				return true;
			}
		}

		if (!this.getRelatedTabConf().equals(other.getRelatedTabConf())) {
			return false;
		}

		for (RefMapping map : this.refMapping) {

			if (!other.refMapping.contains(map)) {
				return false;
			}
		}

		for (RefMapping map : other.refMapping) {

			if (!this.refMapping.contains(map)) {
				return false;
			}
		}

		return true;

	}

	@Override
	public void tryToReplacePlaceholders(EtlDatabaseObject schemaInfoSrc) {

		if (this.refMapping != null) {

			for (RefMapping ref : this.getRefMapping()) {
				ref.tryToReplacePlaceholders(schemaInfoSrc);
			}
		}
	}

	public String getQuery() {
		String condition = super.generateConditionsFields(null, null, null);

		return this.generateSelectFromQuery() + " WHERE " + condition;
	}
}
