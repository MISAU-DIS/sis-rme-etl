package org.openmrs.module.epts.etl.conf.datasource;

import org.openmrs.module.epts.etl.conf.AbstractEtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataConfiguration;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;

/**
 * Relates a field of the expansion records to a field of the record being
 * expanded: an expansion record is used for a source record when, for every
 * join field, {@link #getField()} of the expansion record is equal to
 * {@link #getSourceField()} of the source record.
 */
public class ExpansionJoinField extends AbstractEtlDataConfiguration {

	private String field;

	private String sourceField;

	private ExpansionSourceConfiguration parent;

	public ExpansionJoinField() {
	}

	public ExpansionJoinField(String field, String sourceField) {
		this.field = field;
		this.sourceField = sourceField;
	}

	public String getField() {
		return this.field;
	}

	public void setField(String field) {
		this.field = field;
	}

	public String getSourceField() {
		return this.sourceField;
	}

	public void setSourceField(String sourceField) {
		this.sourceField = sourceField;
	}

	@Override
	public String toString() {
		return this.field + " = " + this.sourceField;
	}

	@Override
	public EtlConfiguration getRelatedEtlConf() {
		return this.parent != null ? this.parent.getRelatedEtlConf() : null;
	}

	public void setParent(ExpansionSourceConfiguration parent) {
		this.parent = parent;
	}

	@Override
	public EtlDataConfiguration getParentConf() {
		return this.parent;
	}

	@Override
	public void tryToReplacePlaceholders(EtlDatabaseObject schemaInfoSrc) {
	}
}
