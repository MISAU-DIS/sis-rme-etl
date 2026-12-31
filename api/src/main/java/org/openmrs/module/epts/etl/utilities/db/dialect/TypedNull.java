package org.openmrs.module.epts.etl.utilities.db.dialect;

/**
 * A null value for a column whose type must be known by the driver
 */
public final class TypedNull {

	private final int sqlType;

	public TypedNull(int sqlType) {
		this.sqlType = sqlType;
	}

	public int getSqlType() {
		return this.sqlType;
	}

	@Override
	public String toString() {
		return "null";
	}
}
