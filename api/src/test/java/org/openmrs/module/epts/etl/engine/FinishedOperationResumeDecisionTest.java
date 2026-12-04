package org.openmrs.module.epts.etl.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.function.LongSupplier;

import org.junit.Test;

public class FinishedOperationResumeDecisionTest {

	private static final LongSupplier MUST_NOT_BE_CALLED = () -> {
		fail("The min record must not be queried when a min record was saved");
		return 0;
	};

	@Test
	public void noNewRecordsKeepsTheOperationFinished() {
		assertNull(FinishedOperationResumeDecision.decide(1, 100, MUST_NOT_BE_CALLED, () -> 100));
	}

	@Test
	public void maxBelowSavedMaxKeepsTheOperationFinished() {
		// e.g. the last records were deleted on the source
		assertNull(FinishedOperationResumeDecision.decide(1, 100, MUST_NOT_BE_CALLED, () -> 90));
	}

	@Test
	public void newRecordsReopenOnlyTheDelta() {
		FinishedOperationResumeDecision d = FinishedOperationResumeDecision.decide(5, 100, MUST_NOT_BE_CALLED,
				() -> 150);

		assertEquals(5, d.getMinRecordId());
		assertEquals(150, d.getMaxRecordId());
		assertEquals(101, d.getResumeFromRecordId());
	}

	@Test
	public void emptySourceStillEmptyKeepsTheOperationFinished() {
		assertNull(FinishedOperationResumeDecision.decide(0, 0, () -> 0, () -> {
			fail("The max record must not be queried when the source is still empty");
			return 0;
		}));
	}

	@Test
	public void sourceEmptyWhenFinishedIsProcessedFromItsNewMin() {
		FinishedOperationResumeDecision d = FinishedOperationResumeDecision.decide(0, 0, () -> 20, () -> 40);

		assertEquals(20, d.getMinRecordId());
		assertEquals(40, d.getMaxRecordId());
		assertEquals(20, d.getResumeFromRecordId());
	}

	@Test
	public void itemValueOverridesOperationValue() {
		assertTrue(FinishedOperationResumeDecision.isEnabled(null, true, true, false));
		assertFalse(FinishedOperationResumeDecision.isEnabled(Boolean.FALSE, true, true, false));
		assertTrue(FinishedOperationResumeDecision.isEnabled(Boolean.TRUE, false, true, false));
		assertFalse(FinishedOperationResumeDecision.isEnabled(null, false, true, false));
	}

	@Test
	public void disabledWithoutSavedProgressOrWithMustRestartInTheEnd() {
		assertFalse(FinishedOperationResumeDecision.isEnabled(Boolean.TRUE, true, false, false));
		assertFalse(FinishedOperationResumeDecision.isEnabled(Boolean.TRUE, true, true, true));
	}
}
