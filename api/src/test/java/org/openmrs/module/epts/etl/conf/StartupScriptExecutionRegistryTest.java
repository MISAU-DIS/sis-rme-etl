package org.openmrs.module.epts.etl.conf;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.junit.Test;
import org.openmrs.module.epts.etl.conf.StartupScriptExecutionRegistry.Decision;

public class StartupScriptExecutionRegistryTest {

	@Test
	public void ignorableScriptsAreAlwaysSkipped() {
		assertEquals(Decision.SKIP_IGNORED, StartupScriptExecutionRegistry.decide(true, false, false));
		assertEquals(Decision.SKIP_IGNORED, StartupScriptExecutionRegistry.decide(true, true, true));
	}

	@Test
	public void scriptRecordedOnTheDatabaseIsNotExecutedAgain() {
		assertEquals(Decision.SKIP_ALREADY_EXECUTED, StartupScriptExecutionRegistry.decide(false, true, false));
		assertEquals(Decision.SKIP_ALREADY_EXECUTED, StartupScriptExecutionRegistry.decide(false, true, true));
	}

	@Test
	public void legacyMarkerIsRegisteredInsteadOfExecutingAgain() {
		assertEquals(Decision.REGISTER_LEGACY_EXECUTION, StartupScriptExecutionRegistry.decide(false, false, true));
	}

	@Test
	public void databaseWithoutRecordReceivesTheScript() {
		assertEquals(Decision.EXECUTE, StartupScriptExecutionRegistry.decide(false, false, false));
	}

	@Test
	public void tableIsCreatedOnTheSchemaOfTheConnection() {
		String sql = StartupScriptExecutionRegistry.generateCreateTableSql("sis_rme");

		assertTrue(sql.startsWith("CREATE TABLE IF NOT EXISTS `sis_rme`.etl_executed_startup_script"));
		assertTrue(sql.contains("UNIQUE KEY etl_executed_startup_script_unq (etl_side, script_name)"));
	}

	@Test
	public void checksumIsTheSha256OfTheScript() throws Exception {
		File script = File.createTempFile("startup", ".sql");
		script.deleteOnExit();

		Files.write(script.toPath(), "abc".getBytes(StandardCharsets.UTF_8));

		assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
				StartupScriptExecutionRegistry.checksum(script));
		assertNull(StartupScriptExecutionRegistry.checksum(new File(script.getAbsolutePath() + ".missing")));
	}
}
