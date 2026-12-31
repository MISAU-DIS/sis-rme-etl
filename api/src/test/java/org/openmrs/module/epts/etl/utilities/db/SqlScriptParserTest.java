package org.openmrs.module.epts.etl.utilities.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.conf.types.DbmsType;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;

class SqlScriptParserTest {

	@Test
	void shouldIgnoreTheSemicolonsOfLiteralsAndComments() {
		String script = "-- a; b\nINSERT INTO t VALUES ('x;y'); /* c; */\nDELETE FROM t";

		for (DbmsType type : Arrays.asList(DbmsType.MYSQL, DbmsType.POSTGRESQL, DbmsType.ORACLE)) {
			List<SqlScriptParser.Command> commands = new SqlScriptParser(type).parse(script);

			assertEquals(2, commands.size(), type.name());
			assertTrue(commands.get(0).getSql().endsWith("VALUES ('x;y')"), type.name());
			assertEquals(2, commands.get(0).getLine());
			assertEquals(3, commands.get(1).getLine());
		}
	}

	@Test
	void shouldFollowTheDelimiterOfMySql() {
		assertEquals(Arrays.asList("CREATE TRIGGER a BEGIN SET @x = 1; END", "SELECT 'it\\'s;'"),
				this.parse(DbmsType.MYSQL,
						"DELIMITER $$\nCREATE TRIGGER a BEGIN SET @x = 1; END$$\nDELIMITER ;\n" + "SELECT 'it\\'s;';"));
	}

	@Test
	void shouldNotSplitTheBlocksOfPostgreSql() {
		assertEquals(Arrays.asList("DO $$ BEGIN PERFORM 1; END $$", "SELECT 1"),
				this.parse(DbmsType.POSTGRESQL, "DO $$ BEGIN PERFORM 1; END $$;\nSELECT 1;"));
	}

	@Test
	void shouldRefuseTheCommandsOfPsql() {
		assertThrows(ForbiddenOperationException.class, () -> this.parse(DbmsType.POSTGRESQL, "\\connect db\n"));
		assertThrows(ForbiddenOperationException.class,
				() -> this.parse(DbmsType.POSTGRESQL, "COPY t (a) FROM stdin;\n1\n\\.\n"));
	}

	@Test
	void shouldSplitOnTheGoLinesOfSqlServer() {
		assertEquals(Arrays.asList("SELECT 1; SELECT 2;", "SELECT 3"),
				this.parse(DbmsType.SQLSERVER, "SELECT 1; SELECT 2;\nGO\nSELECT 3\ngo\n"));
	}

	@Test
	void shouldEndTheBlocksOfOracleWithASlash() {
		assertEquals(Arrays.asList("BEGIN NULL; END;", "SELECT 1 FROM dual"),
				this.parse(DbmsType.ORACLE, "BEGIN NULL; END;\n/\nSELECT 1 FROM dual;\n"));
	}

	private List<String> parse(DbmsType type, String script) {
		return new SqlScriptParser(type).parse(script).stream().map(SqlScriptParser.Command::getSql)
				.collect(Collectors.toList());
	}
}
