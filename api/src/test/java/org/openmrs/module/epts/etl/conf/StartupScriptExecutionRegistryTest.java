package org.openmrs.module.epts.etl.conf;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.junit.Test;
import org.openmrs.module.epts.etl.conf.StartupScriptExecutionRegistry.Decision;
import org.openmrs.module.epts.etl.conf.StartupScriptExecutionRegistry.ExecutionRecord;
import org.openmrs.module.epts.etl.conf.types.DbmsType;
import org.openmrs.module.epts.etl.conf.types.StartupScriptRunPolicy;
import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseDialects;

public class StartupScriptExecutionRegistryTest {

	private static final ExecutionRecord OK = new ExecutionRecord(StartupScriptExecutionRegistry.STATUS_SUCCESS, "h");

	private static final ExecutionRecord FAILED = new ExecutionRecord(StartupScriptExecutionRegistry.STATUS_FAILED,
			"h");

	@Test
	public void onceExecutesOnlyWhenThereIsNoSuccessfulRecord() {
		StartupScriptRunPolicy once = StartupScriptRunPolicy.ONCE;

		assertEquals(Decision.EXECUTE_FIRST_TIME, StartupScriptExecutionRegistry.decide(once, null, false, "h"));
		assertEquals(Decision.REGISTER_LEGACY_EXECUTION, StartupScriptExecutionRegistry.decide(once, null, true, "h"));
		assertEquals(Decision.SKIP_ALREADY_EXECUTED, StartupScriptExecutionRegistry.decide(once, OK, false, "other"));
		assertEquals(Decision.EXECUTE_PREVIOUS_FAILED, StartupScriptExecutionRegistry.decide(once, FAILED, false, "h"));
	}

	@Test
	public void onChangeExecutesWhenTheChecksumChanges() {
		StartupScriptRunPolicy onChange = StartupScriptRunPolicy.ON_CHANGE;

		assertEquals(Decision.SKIP_ALREADY_EXECUTED, StartupScriptExecutionRegistry.decide(onChange, OK, false, "h"));
		assertEquals(Decision.EXECUTE_CHANGED, StartupScriptExecutionRegistry.decide(onChange, OK, false, "other"));
		assertEquals(Decision.REGISTER_LEGACY_EXECUTION,
				StartupScriptExecutionRegistry.decide(onChange, null, true, "h"));
	}

	@Test
	public void alwaysExecutes() {
		assertEquals(Decision.EXECUTE_ALWAYS,
				StartupScriptExecutionRegistry.decide(StartupScriptRunPolicy.ALWAYS, OK, true, "h"));
	}

	@Test
	public void tableIsCreatedOnTheSchemaOfTheConnection() {
		String sql = StartupScriptExecutionRegistry.generateCreateTableSql("sis_rme",
				DatabaseDialects.of(DbmsType.MYSQL));

		assertTrue(sql.startsWith("CREATE TABLE sis_rme.etl_startup_script_execution"));
		assertTrue(sql.contains("UNIQUE KEY etl_startup_script_execution_unq(script_path)"));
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
