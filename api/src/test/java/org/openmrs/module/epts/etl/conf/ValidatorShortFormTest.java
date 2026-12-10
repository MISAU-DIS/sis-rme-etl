package org.openmrs.module.epts.etl.conf;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.HashMap;
import java.util.Map;

import org.junit.Test;
import org.openmrs.module.epts.etl.conf.ValidatorCheckExpression.Operator;
import org.openmrs.module.epts.etl.conf.ValidatorCheckExpression.QueryResult;
import org.openmrs.module.epts.etl.conf.types.ValidationRuleType;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;

import com.fasterxml.jackson.databind.ObjectMapper;

public class ValidatorShortFormTest {

	private static boolean eval(String expr, Map<String, Object> results) throws Exception {
		return ValidatorCheckExpression.parse(expr).evaluate((c, sql) -> {
			String key = (c == null ? "" : c + ":") + sql;

			return results.containsKey(key) ? new QueryResult(true, results.get(key)) : new QueryResult(false, null);
		}).isValid();
	}

	private static Map<String, Object> rows(Object... kv) {
		Map<String, Object> m = new HashMap<>();

		for (int i = 0; i < kv.length; i += 2) {
			m.put((String) kv[i], kv[i + 1]);
		}

		return m;
	}

	@Test
	public void parsesQueriesWithNestedParenthesesAndQuotes() {
		ValidatorCheckExpression e = ValidatorCheckExpression
				.parse("1 = SQL(select count(*) from location where name in ('a)', \"(b\") and location_id = 1234)");

		assertEquals(Operator.EQ, e.getOperator());
		assertFalse(e.getLeft().isQuery());
		assertEquals(new BigDecimal("1"), e.getLeft().getLiteral());
		assertTrue(e.getRight().isQuery());
		assertNull(e.getRight().getConnector());
		assertEquals("select count(*) from location where name in ('a)', \"(b\") and location_id = 1234",
				e.getRight().getSql());

		ValidatorCheckExpression c = ValidatorCheckExpression
				.parse("sql[migr-dst] (select 1) >= SQL[ migr-src ](select 2)");
		assertEquals("migr-dst", c.getLeft().getConnector());
		assertEquals("migr-src", c.getRight().getConnector());
		assertEquals(Operator.GE, c.getOperator());
		assertEquals(2, c.getReferencedConnectors().size());
	}

	@Test
	public void evaluatesComparisons() throws Exception {
		Map<String, Object> r = rows("select a", 1L, "select b", 3L, "select s", "X", "select t", true);

		assertTrue(eval("1 = SQL(select a)", r));
		assertTrue(eval("SQL(select a) = '1'", r));
		assertFalse(eval("SQL(select a) = 2", r));
		assertTrue(eval("SQL(select b) > SQL(select a)", r));
		assertTrue(eval("SQL(select a)<=1", r));
		assertTrue(eval("SQL(select a) <> 2", r));
		assertTrue(eval("SQL(select a) != 2", r));
		assertTrue(eval("SQL(select s) = X", r));
		assertTrue(eval("SQL(select s) = 'X'", r));
		assertTrue(eval("SQL(select t) = TRUE", r));
		assertTrue(eval("SQL(select t) = 1", r));
		assertTrue(eval("SQL(select b) IN (1, 2, 3)", r));
		assertTrue(eval("SQL(select b) not in (1,2)", r));
		assertTrue(eval("SQL(select s) NOT IN ('a', \"b\")", r));
		assertTrue(eval("SQL(select none) IS NULL", r));
		assertTrue(eval("SQL(select a) is not null", r));
		assertFalse(eval("SQL(select none) = 0", r));
		assertFalse(eval("SQL(select none) <> 0", r));
		assertTrue(eval("EXISTS SQL(select a)", r));
		assertTrue(eval("not   exists SQL(select none)", r));
	}

	@Test
	public void rejectsInvalidExpressions() {
		String[] invalid = { "", "select count(*) from x", "SQL(select 1)", "SQL(select 1) bigger 3", "1 = SQL(select (1)",
				"1 = SQL()", "SQL(select 1) IN 3", "EXISTS 1", "(1,2) = 1", "1 = SQL(select 1) extra",
				"1 = SQL[](select 1)", "1 = 'abc" };

		for (String expr : invalid) {
			try {
				ValidatorCheckExpression.parse(expr);
				fail("Should be invalid: " + expr);
			}
			catch (EtlConfException e) {
				assertTrue(e.getMessage(), e.getMessage().startsWith("Invalid check"));
			}
		}
	}

	@Test
	public void longFormRuleComparesExpectedTextWithObtainedNumbers() {
		assertTrue(new DefaultValidationRule(ValidationRuleType.EQUALS, "5").evaluate(5));
		assertTrue(new DefaultValidationRule(ValidationRuleType.GREATER_THAN, "5").evaluate(6L));
		assertFalse(new DefaultValidationRule(ValidationRuleType.NOT_EQUALS, "5").evaluate(5));
	}

	@Test
	public void definitionIsValidated() throws Exception {
		DefaultEtlValidator v = new ObjectMapper().readValue(
				"{\"check\":\"SQL(select count(*) from   location\\n where 1=1) > 0\",\"behavior\":\"LOG\"}",
				DefaultEtlValidator.class);

		assertTrue(v.validateDefinition().isEmpty());
		assertTrue(v.isShortForm());
		assertEquals("SQL(select count(*) from location where 1=1) > 0", v.getName());

		v.setCheck("select count(*) from location");
		assertEquals(1, v.validateDefinition().size());

		v.setCheck("1 = SQL(select 1)");
		v.setRule(new DefaultValidationRule());
		assertEquals(1, v.validateDefinition().size());

		assertEquals(1, new DefaultEtlValidator().validateDefinition().size());

		try {
			new ObjectMapper().readValue("{\"check\":\"1 = 1\",\"expect\":\"> 0\"}", DefaultEtlValidator.class);
			fail("expect no longer exists");
		}
		catch (Exception e) {
			assertTrue(e.getMessage(), e.getMessage().contains("expect"));
		}
	}

	@Test
	public void shortFormRunsTheQueriesAndReportsTheEvaluatedValues() throws Exception {
		DefaultEtlValidator v = new DefaultEtlValidator();
		v.setName("no_duplicates");
		v.setCheck("SQL(select count(*) from dup) = 0");
		v.init(null, null);

		assertTrue(v.evaluate(null, null, null, null, connection(0L), null).isValid());

		DefaultEtlValidator.ValidationOutcome bad = v.evaluate(null, null, null, null, connection(3L), null);
		assertFalse(bad.isValid());
		assertEquals("3 = 0", bad.getObtainedValue());

		String msg = v.generateFailureMessage(bad.getObtainedValue());
		assertTrue(msg, msg.contains("(check: SQL(select count(*) from dup) = 0; evaluated: 3 = 0)"));

		assertFalse(v.evaluate(null, null, null, null, connection(null), null).isValid());

		try {
			v.validate(null, null, null, null, connection(3L), null);
			fail();
		}
		catch (EtlExceptionImpl e) {
			assertTrue(e.getMessage().contains("no_duplicates"));
		}

		DefaultEtlValidator exists = new DefaultEtlValidator();
		exists.setCheck("EXISTS SQL(select 1 from location where location_id = 1234)");
		exists.init(null, null);
		assertTrue(exists.evaluate(null, null, null, null, connection(1), null).isValid());
		assertFalse(exists.evaluate(null, null, null, null, connection(null), null).isValid());
	}

	/**
	 * A connection whose queries return one row with the given value (or no row when null)
	 */
	private static Connection connection(Object value) {
		Statement st = (Statement) Proxy.newProxyInstance(getLoader(), new Class<?>[] { Statement.class },
				(p, m, a) -> m.getName().equals("executeQuery") ? resultSet(value) : null);

		return (Connection) Proxy.newProxyInstance(getLoader(), new Class<?>[] { Connection.class },
				(p, m, a) -> m.getName().equals("createStatement") ? st : null);
	}

	private static ResultSet resultSet(Object value) {
		return (ResultSet) Proxy.newProxyInstance(getLoader(), new Class<?>[] { ResultSet.class },
				new java.lang.reflect.InvocationHandler() {

					boolean read;

					@Override
					public Object invoke(Object proxy, java.lang.reflect.Method m, Object[] args) {
						switch (m.getName()) {
							case "next":
								boolean has = !read && value != null;
								read = true;
								return has;
							case "getObject":
								return value;
							case "close":
								return null;
							default:
								throw new UnsupportedOperationException(m.getName());
						}
					}
				});
	}

	private static ClassLoader getLoader() {
		return ValidatorShortFormTest.class.getClassLoader();
	}
}
