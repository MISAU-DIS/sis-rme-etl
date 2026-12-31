package org.openmrs.module.epts.etl.utilities.db.dialect;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.conf.types.DbmsType;

class SqlTranslatorTest {

	@Test
	void shouldQuoteTheNamesAsEachEngineExpects() {
		String sql = "SELECT `order` FROM `users`";

		assertEquals(sql, this.translate(DbmsType.MYSQL, sql));
		assertEquals("SELECT \"order\" FROM \"users\"", this.translate(DbmsType.POSTGRESQL, sql));
		assertEquals("SELECT [order] FROM [users]", this.translate(DbmsType.SQLSERVER, sql));
		assertEquals("SELECT \"ORDER\" FROM \"USERS\"", this.translate(DbmsType.ORACLE, sql));
	}

	@Test
	void shouldNotChangeLiteralsAndComments() {
		String sql = "SELECT '`a`', \"`b`\" /* `c` */ FROM t -- `d`\nWHERE x = 'it''s `e`'";

		assertEquals(sql, this.translate(DbmsType.POSTGRESQL, sql));
		assertEquals(sql, this.translate(DbmsType.ORACLE, sql));
	}

	@Test
	void shouldRemoveTheFinalSemicolonOnlyWhereItIsNotAccepted() {
		assertEquals("SELECT 1 FROM dual", this.translate(DbmsType.ORACLE, "SELECT 1 FROM dual;"));
		assertEquals("BEGIN NULL; END;", this.translate(DbmsType.ORACLE, "BEGIN NULL; END;"));
	}

	private String translate(DbmsType type, String sql) {
		return DatabaseDialects.of(type).translate(sql);
	}
}
