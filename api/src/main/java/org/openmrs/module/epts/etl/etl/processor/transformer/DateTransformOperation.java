package org.openmrs.module.epts.etl.etl.processor.transformer;

public enum DateTransformOperation {
	// @formatter:off
	PARSE,
	FORMAT,
	ADD,
	SUBTRACT,
	NOW,
	START_OF_DAY,
	END_OF_DAY,
	START_OF_MONTH,
	END_OF_MONTH,
	DATE_ONLY;
	// @formatter:on

	public boolean allowEmptyInput() {

		switch (this) {
		case NOW:
			return true;

		default:
			return false;
		}
	}
}
