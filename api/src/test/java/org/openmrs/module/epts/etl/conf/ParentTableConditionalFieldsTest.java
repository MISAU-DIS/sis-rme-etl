package org.openmrs.module.epts.etl.conf;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.model.Field;

class ParentTableConditionalFieldsTest {

	private final ParentTableImpl parent = new ParentTableImpl();

	@Test
	void shouldKeepSupportingASingleConditionalValue() {
		Field conditionalField = Field.fastCreateWithValue("type", "PATIENT");

		assertTrue(this.parent.matchesConditionalFieldValue(conditionalField, "PATIENT"));
		assertFalse(this.parent.matchesConditionalFieldValue(conditionalField, "PERSON"));
	}

	@Test
	void shouldMatchAnyCommaSeparatedConditionalValue() {
		Field conditionalField = Field.fastCreateWithValue("type", "PATIENT, PERSON,PROVIDER");

		assertTrue(this.parent.matchesConditionalFieldValue(conditionalField, "PATIENT"));
		assertTrue(this.parent.matchesConditionalFieldValue(conditionalField, "PERSON"));
		assertTrue(this.parent.matchesConditionalFieldValue(conditionalField, "PROVIDER"));
		assertFalse(this.parent.matchesConditionalFieldValue(conditionalField, "LOCATION"));
	}

	@Test
	void shouldNotMatchWhenConfiguredOrRecordValueIsNull() {
		Field conditionalField = Field.fastCreateWithValue("type", "PATIENT,PERSON");

		assertFalse(this.parent.matchesConditionalFieldValue(conditionalField, null));
		assertFalse(this.parent.matchesConditionalFieldValue(Field.fastCreateWithValue("type", null), "PATIENT"));
	}
}
