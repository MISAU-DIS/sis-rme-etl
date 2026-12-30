package org.openmrs.module.epts.etl.exceptions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.SQLException;

import org.junit.jupiter.api.Test;

class EtlExceptionImplTest {

	@Test
	void describesTheCausesOfTheError() {
		ForbiddenOperationException root = new ForbiddenOperationException("The query returned more than one record");
		EtlConfException error = new EtlConfException("Error happened while processing transformer UUID_ON_DEMAND",
				root);

		assertEquals(
				"Error happened while processing transformer UUID_ON_DEMAND\n"
						+ "Caused by: The query returned more than one record",
				EtlExceptionImpl.describeWithCauses(error));
	}

	@Test
	void omitsCausesWhoseMessageIsRepeatedAndNamesOtherExceptions() {
		SQLException sql = new SQLException("Subquery returns more than 1 row");
		EtlExceptionImpl wrapper = new EtlExceptionImpl(sql);
		EtlConfException error = new EtlConfException("Error happened while processing transformer FAST_SQL", wrapper);

		assertEquals("Error happened while processing transformer FAST_SQL\n"
				+ "Caused by: Subquery returns more than 1 row", EtlExceptionImpl.describeWithCauses(error));
		assertEquals("SQLException: Subquery returns more than 1 row", EtlExceptionImpl.describeWithCauses(sql));
	}

	@Test
	void usesTheClassNameWhenThereIsNoMessageAndLimitsLongMessages() {
		StringBuilder longMessage = new StringBuilder();
		String description;

		for (int i = 0; i < EtlExceptionImpl.MAX_DESCRIBED_MESSAGE_LENGTH + 10; i++) {
			longMessage.append('x');
		}

		description = EtlExceptionImpl
				.describeWithCauses(new EtlExceptionImpl(longMessage.toString(), new NullPointerException()));

		assertTrue(description.endsWith("...\nCaused by: NullPointerException"));
		assertNull(EtlExceptionImpl.describeWithCauses(null));
	}

}
