package org.openmrs.module.epts.etl.conf;

import static org.junit.jupiter.api.Assertions.*;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DumpScriptConditionTest {
	@Test
	void shouldRecognizeOnlyRegularScriptFiles(@TempDir Path directory) throws Exception {
		EtlConfiguration conf = this.configuration(directory);

		Files.createDirectory(directory.resolve("startup"));
		Files.write(directory.resolve("filter.sql"), "voided = 0".getBytes(StandardCharsets.UTF_8));
		assertFalse(conf.checkIfIsValidDumpScript(null));
		assertFalse(conf.checkIfIsValidDumpScript(""));
		assertFalse(conf.checkIfIsValidDumpScript("   "));
		assertFalse(conf.checkIfIsValidDumpScript("."));
		assertFalse(conf.checkIfIsValidDumpScript("startup"));
		assertFalse(conf.checkIfIsValidDumpScript("missing.sql"));
		assertFalse(conf.checkIfIsValidDumpScript("voided = 0"));
		assertTrue(conf.checkIfIsValidDumpScript("filter.sql"));
		assertEquals("voided = 0", conf.readDumpScriptContent("filter.sql"));
	}

	@Test
	void shouldLeaveOptionalEmptyConditionsUnchangedWithoutReadingDirectoryOrUsingJdbc(@TempDir Path directory)
			throws Exception {
		GenericTableConfiguration table = new GenericTableConfiguration("encounter");

		table.setParentConf(this.configuration(directory));

		for (String condition : new String[] { "", " \t " }) {
			table.setExtraConditionForExtract(condition);
			table.tryToLoadDumpScriptContentToFieldAndValidate("extraConditionForExtract", null, null);
			assertEquals(condition, table.getExtraConditionForExtract());
		}
	}

	private EtlConfiguration configuration(Path directory) {
		return new EtlConfiguration() {
			@Override
			public File getSqlScriptsDirectory() {
				return directory.toFile();
			}
		};
	}
}
