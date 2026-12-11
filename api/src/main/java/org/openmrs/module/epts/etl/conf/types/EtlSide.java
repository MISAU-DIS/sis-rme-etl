package org.openmrs.module.epts.etl.conf.types;

public enum EtlSide {
	// @formatter:off
	SRC,
	DST;
	// @formatter:on

	public boolean isDst() {
		return this == DST;
	}

	public boolean isSrc() {
		return this == SRC;
	}

	public boolean isDestination() {
		return this.isDst();
	}

	public boolean isSource() {
		return this.isSrc();
	}

	@Override
	public String toString() {
		return this.name().toLowerCase();
	}
}
