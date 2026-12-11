package org.openmrs.module.epts.etl.conf;

public enum RefType {
	// @formatter:off
	IMPORTED,
	EXPORTED;
	// @formatter:on

	public boolean isImported() {
		return this.equals(IMPORTED);
	}

	public boolean isExported() {
		return this.equals(EXPORTED);
	}

	public boolean isChild() {
		return this.isImported();
	}

	public boolean isParent() {
		return this.isExported();
	}

}
