package org.openmrs.module.epts.etl.reconciliation.model;

public enum ConciliationReasonType {
	// @formatter:off
	MISSING,
	OUTDATED,
	PHANTOM,
	WRONG_RELATIONSHIPS;
	// @formatter:on

	public boolean isMissing() {
		return this.equals(MISSING);
	}

	public boolean isOutdate() {
		return this.equals(OUTDATED);
	}

	public boolean isPhantom() {
		return this.equals(PHANTOM);
	}

	public boolean isWrongRelationships() {
		return this.equals(WRONG_RELATIONSHIPS);
	}

}
