package org.openmrs.module.epts.etl.conf;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.HashMap;
import java.util.Map;

import org.junit.Test;
import org.openmrs.module.epts.etl.conf.ValidatorCheckExpression.Operator;
import org.openmrs.module.epts.etl.conf.ValidatorCheckExpression.QueryResult;
import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;

import com.fasterxml.jackson.databind.ObjectMapper;

public class ValidatorShortFormTest {

	@Test
	public void parsesQueriesWithNestedParenthesesAndQuotes() {
		ValidatorCheckExpression e = ValidatorCheckExpression
				.parse("1 = SQL(select count(*) from location where name in ('a)', \"(b\") and location_id = 1234)");
		ValidatorCheckExpression c;

		assertEquals(Operator.EQ, e.getOperator());
		assertFalse(e.getLeft().isQuery());
		assertEquals(new BigDecimal("1"), e.getLeft().getLiteral());
		assertTrue(e.getRight().isQuery());
		assertNull(e.getRight().getConnector());
		assertEquals("select count(*) from location where name in ('a)', \"(b\") and location_id = 1234",
				e.getRight().getSql());

		c = ValidatorCheckExpression.parse("sql[migr-dst] (select 1) >= SQL[ migr-src ](select 2)");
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
		String[] invalid = { "", "select count(*) from x", "SQL(select 1)", "SQL(select 1) bigger 3",
				"1 = SQL(select (1)", "1 = SQL()", "SQL(select 1) IN 3", "EXISTS 1", "(1,2) = 1",
				"1 = SQL(select 1) extra", "1 = SQL[](select 1)", "1 = 'abc" };

		for (String expr : invalid) {

			try {
				ValidatorCheckExpression.parse(expr);
				fail("Should be invalid: " + expr);
			} catch (EtlConfException e) {
				assertTrue(e.getMessage(), e.getMessage().startsWith("Invalid check"));
			}
		}
	}

	@Test
	public void comparisonBuildsTheSameExpression() throws Exception {
		Map<String, Object> r = rows("select a", 1872L, "select s", "X");

		ValidatorCheckExpression e = ValidatorCheckExpression.of("SQL(select a)", "=", 1872);

		assertEquals(Operator.EQ, e.getOperator());
		assertTrue(e.evaluate(runner(r)).isValid());
		assertFalse(ValidatorCheckExpression.of("SQL(select a)", "<>", 1872).evaluate(runner(r)).isValid());
		assertTrue(ValidatorCheckExpression.of("SQL(select a)", "in", Arrays.asList(1, 1872)).evaluate(runner(r))
				.isValid());
		assertTrue(ValidatorCheckExpression.of("SQL(select a)", "IN", "(1, 1872)").evaluate(runner(r)).isValid());
		assertTrue(ValidatorCheckExpression.of("SQL(select s)", "not  in", Arrays.asList("a", "b")).evaluate(runner(r))
				.isValid());
		assertTrue(ValidatorCheckExpression.of("SQL(select a)", "is not null", null).evaluate(runner(r)).isValid());
		assertTrue(ValidatorCheckExpression.of("SQL(select none)", "NOT EXISTS", null).evaluate(runner(r)).isValid());
		assertTrue(ValidatorCheckExpression.of("SQL(select s)", "=", "'X'").evaluate(runner(r)).isValid());
		assertTrue(ValidatorCheckExpression.of(1872, "=", "SQL[migr-dst](select a)").getRight().isQuery());

		Object[][] invalid = { { "SQL(select a)", null, 1 }, { "SQL(select a)", "~", 1 }, { null, "=", 1 },
				{ "SQL(select a)", "=", null }, { "SQL(select a)", "IN", 1 },
				{ "SQL(select a)", "=", Arrays.asList(1) }, { "1", "EXISTS", null }, { "SQL(select a)", "IS NULL", 1 },
				{ "SQL(select a", "=", 1 } };

		for (Object[] i : invalid) {

			try {
				ValidatorCheckExpression.of(i[0], (String) i[1], i[2]);
				fail("Should be invalid: " + Arrays.toString(i));
			} catch (EtlConfException ex) {
				assertTrue(ex.getMessage(), ex.getMessage().startsWith("Invalid comparison"));
			}
		}
	}

	@Test
	public void definitionIsValidated() throws Exception {
		ObjectMapper mapper = new ObjectMapper();

		DefaultEtlValidator v = mapper.readValue(
				"{\"expression\":\"SQL(select count(*) from   location\\n where 1=1) > 0\",\"behavior\":\"LOG\"}",
				DefaultEtlValidator.class);
		DefaultEtlValidator c;
		DefaultEtlValidator marking;

		assertTrue(v.validateDefinition().isEmpty());
		assertEquals("SQL(select count(*) from location where 1=1) > 0", v.getName());

		v.setExpression("select count(*) from location");
		assertEquals(1, v.validateDefinition().size());

		c = mapper.readValue("{\"name\":\"dst_location\",\"connector\":\"migr-dst\","
				+ "\"comparison\":{\"leftOperand\":\"SQL(select service_concept_id from clinical_service)\","
				+ "\"operator\":\"=\",\"rightOperand\":1872}}", DefaultEtlValidator.class);
		assertTrue(c.validateDefinition().isEmpty());
		assertEquals(Operator.EQ, c.buildExpression().getOperator());

		c.setExpression("1 = 1");
		assertEquals(1, c.validateDefinition().size());

		assertEquals(1, new DefaultEtlValidator().validateDefinition().size());

		marking = new DefaultEtlValidator();
		marking.setExpression("1 = 1");
		marking.setBehavior(ActionOnEtlIssue.MARK_RECORD_AS_FAILED);
		assertEquals(1, marking.validateDefinition().size());

		for (String removed : new String[] { "check", "value", "rule", "connectionToUse" }) {

			try {
				mapper.readValue("{\"expression\":\"1 = 1\",\"" + removed + "\":\"x\"}", DefaultEtlValidator.class);
				fail(removed + " no longer exists");
			} catch (Exception e) {
				assertTrue(e.getMessage(), e.getMessage().contains(removed));
			}
		}
	}

	@Test
	public void queriesCanComeFromSqlFiles() throws Exception {
		File dir = Files.createTempDirectory("validator-sql").toFile();
		File sql = new File(dir, "count_dup.sql");
		DefaultEtlValidator v;
		String[] executed;
		DefaultEtlValidator missing;

		Files.write(sql.toPath(), "select count(*)\nfrom dup;\n".getBytes(StandardCharsets.UTF_8));

		v = new DefaultEtlValidator();
		v.setExpression("SQL(" + sql.getAbsolutePath() + ") = 0");
		v.init(null, null);

		executed = new String[1];
		assertTrue(v.evaluate(connection(0L, executed)).isValid());
		assertEquals("select count(*)\nfrom dup", executed[0]);

		missing = new DefaultEtlValidator();
		missing.setExpression("SQL(" + new File(dir, "missing.sql").getAbsolutePath() + ") = 0");

		try {
			missing.init(null, null);
			fail();
		} catch (EtlConfException e) {
			assertTrue(e.getMessage(), e.getMessage().contains("SQL file not found"));
		}

		assertTrue(DefaultEtlValidator.isSqlFileName("queries/a.SQL"));
		assertFalse(DefaultEtlValidator.isSqlFileName("select x from a.sql"));
	}

	@Test
	public void runsTheQueriesAndReportsTheEvaluatedValues() throws Exception {
		DefaultEtlValidator v = new DefaultEtlValidator();
		DefaultEtlValidator.ValidationOutcome bad;
		String msg;
		DefaultEtlValidator exists;
		ValidatorComparison comparison;

		v.setName("no_duplicates");
		v.setExpression("SQL(select count(*) from dup) = 0");
		v.init(null, null);

		assertTrue(v.evaluate(connection(0L)).isValid());

		bad = v.evaluate(connection(3L));
		assertFalse(bad.isValid());
		assertEquals("3 = 0", bad.getObtainedValue());

		msg = v.generateFailureMessage(bad.getObtainedValue());
		assertTrue(msg, msg.contains("(expression: SQL(select count(*) from dup) = 0; evaluated: 3 = 0)"));

		assertFalse(v.evaluate(connection(null)).isValid());

		try {
			v.validate(null, null, null, null, connection(3L), null);
			fail();
		} catch (EtlExceptionImpl e) {
			assertTrue(e.getMessage().contains("no_duplicates"));
		}

		exists = new DefaultEtlValidator();
		comparison = new ValidatorComparison();
		comparison.setLeftOperand("SQL(select 1 from location where location_id = 1234)");
		comparison.setOperator("EXISTS");
		exists.setComparison(comparison);
		exists.init(null, null);
		assertTrue(exists.evaluate(connection(1)).isValid());
		assertFalse(exists.evaluate(connection(null)).isValid());
		assertEquals("EXISTS SQL(select 1 from location where location_id = 1234)", exists.getName());
	}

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

	private static ValidatorCheckExpression.QueryRunner runner(Map<String, Object> results) {
		return (c, sql) -> results.containsKey(sql) ? new QueryResult(true, results.get(sql))
				: new QueryResult(false, null);
	}

	private static Connection connection(Object value) {
		return connection(value, new String[1]);
	}

	/**
	 * A connection whose queries return one row with the given value (or no row
	 * when null)
	 */
	private static Connection connection(Object value, String[] executed) {
		Statement st = (Statement) Proxy.newProxyInstance(getLoader(), new Class<?>[] { Statement.class },
				(p, m, a) -> {

					if (m.getName().equals("executeQuery")) {
						executed[0] = (String) a[0];
						return resultSet(value);
					}
					return null;
				});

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
							boolean has = !this.read && value != null;
							this.read = true;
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
