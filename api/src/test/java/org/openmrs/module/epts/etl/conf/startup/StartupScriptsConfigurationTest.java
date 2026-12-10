package org.openmrs.module.epts.etl.conf.startup;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;

import org.junit.Test;
import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.conf.types.StartupScriptRunPolicy;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;

import com.fasterxml.jackson.databind.ObjectMapper;

public class StartupScriptsConfigurationTest {

	private static File startupDir() throws Exception {
		File dir = Files.createTempDirectory("startup").toFile();
		new File(dir, "src").mkdirs();
		Files.write(new File(dir, "src/a.sql").toPath(), "select 1;".getBytes());
		Files.write(new File(dir, "src/b.sql").toPath(), "select 2;".getBytes());
		dir.deleteOnExit();
		return dir;
	}

	private static StartupScriptsConfiguration list(String name, String... scripts) {
		StartupScriptsConfiguration l = new StartupScriptsConfiguration();
		l.setName(name);
		l.setConnector("migr-src");
		l.setDatabase("sesp");
		l.setScripts(Arrays.asList(scripts));
		return l;
	}

	@Test
	public void validListHasNoIssues() throws Exception {
		File dir = startupDir();

		StartupScriptsConfiguration l = list("src", "src/a.sql", "./src\\b.sql");

		assertTrue(l.validate(dir).toString(), l.validate(dir).isEmpty());
		assertEquals(StartupScriptRunPolicy.ONCE, l.resolveRunPolicy());
		assertEquals("src/b.sql", StartupScriptsConfiguration.normalizePath("./src\\b.sql"));
	}

	@Test
	public void missingFieldsAndFilesAreReported() throws Exception {
		File dir = startupDir();

		StartupScriptsConfiguration l = list("src", "src/a.sql", "src/missing.sql", "src/a.sql");
		l.setDatabase(null);
		l.setConnector(" ");

		assertEquals(l.validate(dir).toString(), 4, l.validate(dir).size());

		StartupScriptsConfiguration empty = list("x");
		empty.setScripts(Collections.emptyList());
		assertTrue(empty.validate(dir).isEmpty());
		assertTrue(empty.hasNoScripts());
	}

	@Test
	public void duplicatedListNamesAreRejected() throws Exception {
		File dir = startupDir();

		try {
			StartupScriptsExecutor.validate(Arrays.asList(list("a", "src/a.sql"), list("A", "src/b.sql")), dir);
			fail();
		}
		catch (EtlConfException e) {
			assertTrue(e.getMessage().contains("duplicated"));
		}
	}

	@Test
	public void useStatements() {
		assertTrue(StartupScriptsExecutor.containsUseStatement("select 1;\n  use other_db;\nselect 2;"));
		assertFalse(StartupScriptsExecutor.containsUseStatement("update t set used = 1; -- because x"));
	}

	@Test
	public void scriptsAreExpandedFromStringsAndPlaceholders() throws Exception {
		ObjectMapper mapper = new ObjectMapper();

		StartupScriptsConfiguration fromString = mapper.readValue(
				"{\"name\":\"a\",\"scripts\":\" migr/src/a.sql; migr/src/b.sql ,\"}", StartupScriptsConfiguration.class);
		assertEquals(Arrays.asList("migr/src/a.sql", "migr/src/b.sql"), fromString.getScripts());

		StartupScriptsConfiguration mixed = mapper.readValue(
				"{\"name\":\"a\",\"scripts\":[\"x.sql\",\"y.sql;z.sql\",\"\"]}", StartupScriptsConfiguration.class);
		assertEquals(Arrays.asList("x.sql", "y.sql", "z.sql"), mixed.getScripts());

		StartupScriptsConfiguration empty = mapper.readValue("{\"name\":\"a\",\"scripts\":\"\"}",
				StartupScriptsConfiguration.class);
		assertTrue(empty.hasNoScripts());
	}

	@Test
	public void absoluteAndRelativePathsAreResolved() throws Exception {
		File dir = startupDir();

		assertEquals(new File(dir, "src/a.sql"), StartupScriptsConfiguration.resolveScriptFile(dir, "src/a.sql"));

		File abs = new File(dir, "src/b.sql").getAbsoluteFile();
		assertEquals(abs, StartupScriptsConfiguration.resolveScriptFile(new File("/other"), abs.getPath()));

		StartupScriptsConfiguration l = list("abs", abs.getPath());
		assertTrue(l.validate(new File("/other")).isEmpty());
	}

	@Test
	public void deserializesFromJson() throws Exception {
		String json = "{\"name\":\"dst\",\"connector\":\"migr-dst\",\"database\":\"sisrme\","
				+ "\"scripts\":[\"dst/prepare_schema.sql\"],\"validators\":[{\"name\":\"loc\",\"value\":{\"name\":\"location_id\","
				+ "\"dataType\":\"int\",\"transformer\":\"FAST_SQL_TRANSFORMER(select 1)\"},"
				+ "\"rule\":{\"type\":\"EQUALS\",\"expectedValue\":\"1\"},\"behavior\":\"IGNORE\"}],"
				+ "\"runPolicy\":\"ON_CHANGE\",\"disabled\":true}";

		StartupScriptsConfiguration l = new ObjectMapper().readValue(json, StartupScriptsConfiguration.class);

		assertEquals(StartupScriptRunPolicy.ON_CHANGE, l.resolveRunPolicy());
		assertTrue(l.mustBeIgnored());
		assertTrue(l.hasValidators());
		assertEquals(ActionOnEtlIssue.IGNORE, l.getValidators().get(0).getBehavior());
		assertTrue(l.validate(new File("/nowhere")).toString(), l.validate(new File("/nowhere")).size() == 1);

		l.getValidators().get(0).setBehavior(ActionOnEtlIssue.MARK_RECORD_AS_FAILED);
		assertEquals(2, l.validate(new File("/nowhere")).size());

		l.getValidators().get(0).setRule(null);
		assertEquals(3, l.validate(new File("/nowhere")).size());
	}
}
