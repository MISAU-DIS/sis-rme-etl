package org.openmrs.module.epts.etl.engine;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class IntroModeLimitTest {

	@Test
	public void finishesWhenThePercentageOfTheTotalIsProcessed() {
		assertFalse(IntroModeLimit.isReached(10, 1000, 99, 1, 5000, 400));
		assertTrue(IntroModeLimit.isReached(10, 1000, 100, 1, 5000, 400));
		assertTrue(IntroModeLimit.isReached(10, 1000, 2000, 1, 5000, 400));
	}

	@Test
	public void roundsTheTargetUpAndProcessesAtLeastOneRecord() {
		assertFalse(IntroModeLimit.isReached(10, 15, 1, 1, 15, 1));
		assertTrue(IntroModeLimit.isReached(10, 15, 2, 1, 15, 2));
		assertFalse(IntroModeLimit.isReached(10, 3, 0, 1, 3, 0));
		assertTrue(IntroModeLimit.isReached(10, 3, 1, 1, 3, 1));
	}

	@Test
	public void usesTheAnalyzedRangeWhenTheTotalIsUnknown() {
		assertFalse(IntroModeLimit.isReached(10, 0, 0, 101, 1100, 0));
		assertFalse(IntroModeLimit.isReached(10, 0, 0, 101, 1100, 199));
		assertTrue(IntroModeLimit.isReached(10, 0, 0, 101, 1100, 200));
	}

	@Test
	public void hundredPercentNeverStopsEarly() {
		assertFalse(IntroModeLimit.isReached(100, 10, 10, 1, 10, 10));
	}
}
