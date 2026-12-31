package org.openmrs.module.epts.etl.utilities.db.dialect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SqlIdentifiersTest {

	@Test
	void shouldQuoteOnlyReservedAndSpecialNames() {
		assertEquals("person_id", SqlIdentifiers.quoteIfNeeded("person_id"));
		assertEquals("`order`", SqlIdentifiers.quoteIfNeeded("order"));
		assertEquals("`Name`", SqlIdentifiers.quoteIfNeeded("Name"));
		assertEquals("`a b`", SqlIdentifiers.quoteIfNeeded("a b"));
		assertEquals("`order`", SqlIdentifiers.quoteIfNeeded("`order`"));
	}

	@Test
	void shouldNotQuoteExpressions() {
		assertEquals("lower(name)", SqlIdentifiers.quoteColumn("lower(name)"));
		assertEquals("t.order", SqlIdentifiers.quoteColumn("t.order"));
	}

	@Test
	void shouldShortenLongNamesWithoutRepeatingThem() {
		String base = "a_table_name_which_is_longer_than_the_limit_of_some_of_the_engines_";
		String first = SqlIdentifiers.shorten(base + "1");
		String withSuffix = SqlIdentifiers.shorten(base, "_unq");

		assertEquals(DatabaseDialect.MAX_IDENTIFIER_LENGTH, first.length());
		assertEquals(first, SqlIdentifiers.shorten(base + "1"));
		assertNotEquals(first, SqlIdentifiers.shorten(base + "2"));
		assertTrue(withSuffix.endsWith("_unq"));
		assertEquals("short", SqlIdentifiers.shorten("short"));
	}
}
