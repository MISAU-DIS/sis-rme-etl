package org.openmrs.module.epts.etl.etl.model.stage;

public enum EtlStageTableType {
	// @formatter:off
	SRC,
	DST,
	PROCESSED_RECORD;
	// @formatter:on

	public boolean isSrc() {
		return this.equals(SRC);
	}

	public boolean isDst() {
		return this.equals(DST);
	}

	public boolean isProcessedRecord() {
		return this.equals(PROCESSED_RECORD);
	}

}
