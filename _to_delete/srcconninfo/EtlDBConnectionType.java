package org.openmrs.module.epts.etl.conf.types;

public enum EtlDBConnectionType {
	// @formatter:off
	srcConnInfo,
	dstConnInfo;
	// @formatter:on

	public boolean isDst() {
		return this.equals(dstConnInfo);
	}

	public boolean isSrc() {
		return this.equals(srcConnInfo);
	}
}
