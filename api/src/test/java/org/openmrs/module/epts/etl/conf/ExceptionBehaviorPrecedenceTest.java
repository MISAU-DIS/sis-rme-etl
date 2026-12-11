package org.openmrs.module.epts.etl.conf;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;
import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;

import com.fasterxml.jackson.databind.ObjectMapper;

public class ExceptionBehaviorPrecedenceTest {

	@Test
	public void behaviorCarriedByExceptionWinsOverDefault() {
		EtlConfiguration conf = new EtlConfiguration();
		conf.setDefaultExceptionBehavior(ActionOnEtlIssue.ABORT_PROCESS);

		assertEquals(ActionOnEtlIssue.MARK_RECORD_AS_FAILED,
		    conf.resolveExceptionBehavior(ActionOnEtlIssue.MARK_RECORD_AS_FAILED));

		conf.setDefaultExceptionBehavior(ActionOnEtlIssue.LOG);

		assertEquals(ActionOnEtlIssue.ABORT_PROCESS, conf.resolveExceptionBehavior(ActionOnEtlIssue.ABORT_PROCESS));
	}

	@Test
	public void defaultAppliesWhenExceptionCarriesNoHandlingBehavior() {
		EtlConfiguration conf = new EtlConfiguration();
		conf.setDefaultExceptionBehavior(ActionOnEtlIssue.LOG);

		assertEquals(ActionOnEtlIssue.LOG, conf.resolveExceptionBehavior(null));
		assertEquals(ActionOnEtlIssue.LOG, conf.resolveExceptionBehavior(ActionOnEtlIssue.SET_TO_NULL));
	}

	@Test
	public void defaultIsAbortProcess() {
		assertEquals(ActionOnEtlIssue.ABORT_PROCESS, new EtlConfiguration().resolveExceptionBehavior(null));
	}

	@Test
	public void forcedBehaviorOverridesEverything() {
		EtlConfiguration conf = new EtlConfiguration();
		conf.setDefaultExceptionBehavior(ActionOnEtlIssue.ABORT_PROCESS);
		conf.setForceExceptionBehavior(ActionOnEtlIssue.LOG);

		assertEquals(ActionOnEtlIssue.LOG, conf.resolveExceptionBehavior(ActionOnEtlIssue.ABORT_PROCESS));
		assertEquals(ActionOnEtlIssue.LOG, conf.resolveExceptionBehavior(null));
		assertEquals(ActionOnEtlIssue.LOG, conf.getGeneralBehaviourOnEtlException());
	}

	@Test
	public void onlyAbortLogAndMarkCanBeForced() {
		assertTrue(ActionOnEtlIssue.ABORT_PROCESS.allowedAsForcedExceptionBehavior());
		assertTrue(ActionOnEtlIssue.LOG.allowedAsForcedExceptionBehavior());
		assertTrue(ActionOnEtlIssue.MARK_RECORD_AS_FAILED.allowedAsForcedExceptionBehavior());
		assertFalse(ActionOnEtlIssue.IGNORE.allowedAsForcedExceptionBehavior());
	}

	@Test
	public void removedUseExceptionBehaviorIsRejectedWithClearMessage() throws Exception {
		ObjectMapper mapper = new ObjectMapper();

		assertEquals(ActionOnEtlIssue.LOG, mapper.readValue("\"LOG\"", ActionOnEtlIssue.class));

		try {
			mapper.readValue("\"USE_EXCEPTION_BEHAVIOR\"", ActionOnEtlIssue.class);
			fail("USE_EXCEPTION_BEHAVIOR should be rejected");
		}
		catch (Exception e) {
			assertTrue(e.getMessage(), e.getMessage().contains("USE_EXCEPTION_BEHAVIOR was removed"));
		}
	}
}
