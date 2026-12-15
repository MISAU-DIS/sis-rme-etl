package org.openmrs.module.epts.etl.conf.datasource;

import java.sql.Connection;

import org.openmrs.module.epts.etl.conf.interfaces.EtlTransformTarget;
import org.openmrs.module.epts.etl.controller.conf.tablemapping.FieldsMapping;
import org.openmrs.module.epts.etl.exceptions.FieldAvaliableInMultipleDataSources;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

public class SqlConditionElement {

	private FieldsMapping mappig;

	private String field;

	private String operator;

	private String value;

	public SqlConditionElement(String field, String operator, String value) {
		this.field = field;
		this.operator = operator;
		this.value = value;
	}

	public FieldsMapping getMappig() {
		return this.mappig;
	}

	public String getField() {
		return this.field;
	}

	public String getOperator() {
		return this.operator;
	}

	public String getValue() {
		return this.value;
	}

	@Override
	public String toString() {
		return this.field + " " + this.operator + " " + this.value;
	}

	public void fullLoad(EtlTransformTarget transformTarget, Connection conn)
			throws FieldAvaliableInMultipleDataSources, DBException {
		this.mappig = FieldsMapping.fastCreate(transformTarget, this.value, this.field, conn);
	}

	public String parseToQuestionMarked() {
		return this.field + " " + this.operator + (this.value != null ? " ?" : "");
	}

	@Override
	public boolean equals(Object obj) {

		if (!(obj instanceof SqlConditionElement)) {
			return false;
		}

		return this.field.equals(((SqlConditionElement) obj).getField());
	}
}
