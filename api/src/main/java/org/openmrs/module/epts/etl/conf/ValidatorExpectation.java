package org.openmrs.module.epts.etl.conf;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.openmrs.module.epts.etl.exceptions.EtlConfException;

/**
 * The expectation of a short form validator ("check" + "expect"). Supported forms (case
 * insensitive): empty or EXISTS (default: a non null value is returned), NOT EXISTS, IS NULL, IS NOT
 * NULL, "= v", "&lt;&gt; v", "!= v", "&gt; v", "&gt;= v", "&lt; v", "&lt;= v", "IN (a, b)", "NOT IN (a, b)". Text values can
 * be quoted with ' or ".
 */
public final class ValidatorExpectation {

	public enum Operator {
		EXISTS, NOT_EXISTS, IS_NULL, IS_NOT_NULL, EQ, NE, GT, GE, LT, LE, IN, NOT_IN
	}

	private static final Pattern COMPARISON = Pattern.compile("^(>=|<=|<>|!=|=|>|<)\\s*(.+)$", Pattern.DOTALL);

	private static final Pattern IN_LIST = Pattern.compile("^(NOT\\s+)?IN\\s*\\((.*)\\)$",
			Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

	private final String source;

	private final Operator operator;

	private final List<String> values;

	private ValidatorExpectation(String source, Operator operator, List<String> values) {
		this.source = source;
		this.operator = operator;
		this.values = values;
	}

	public Operator getOperator() {
		return operator;
	}

	public List<String> getValues() {
		return values;
	}

	public static ValidatorExpectation parse(String expect) {
		String e = expect == null ? "" : expect.trim();

		String upper = e.toUpperCase().replaceAll("\\s+", " ");

		switch (upper) {
			case "":
			case "EXISTS":
				return new ValidatorExpectation("EXISTS", Operator.EXISTS, new ArrayList<>());
			case "NOT EXISTS":
				return new ValidatorExpectation(e, Operator.NOT_EXISTS, new ArrayList<>());
			case "IS NULL":
				return new ValidatorExpectation(e, Operator.IS_NULL, new ArrayList<>());
			case "IS NOT NULL":
				return new ValidatorExpectation(e, Operator.IS_NOT_NULL, new ArrayList<>());
			default:
				break;
		}

		Matcher in = IN_LIST.matcher(e);

		if (in.matches()) {
			List<String> values = new ArrayList<>();

			for (String v : in.group(2).split(",")) {
				if (!v.trim().isEmpty()) {
					values.add(unquote(v));
				}
			}

			if (values.isEmpty()) {
				throw new EtlConfException("Invalid expect '" + expect + "': the IN list is empty");
			}

			return new ValidatorExpectation(e, in.group(1) != null ? Operator.NOT_IN : Operator.IN, values);
		}

		Matcher cmp = COMPARISON.matcher(e);

		if (cmp.matches()) {
			List<String> values = new ArrayList<>();
			values.add(unquote(cmp.group(2)));

			return new ValidatorExpectation(e, toOperator(cmp.group(1)), values);
		}

		throw new EtlConfException("Invalid expect '" + expect
				+ "'. Use EXISTS, NOT EXISTS, IS NULL, IS NOT NULL, = v, <> v, > v, >= v, < v, <= v, IN (a, b) or NOT IN (a, b)");
	}

	private static Operator toOperator(String op) {
		switch (op) {
			case "=":
				return Operator.EQ;
			case "<>":
			case "!=":
				return Operator.NE;
			case ">":
				return Operator.GT;
			case ">=":
				return Operator.GE;
			case "<":
				return Operator.LT;
			default:
				return Operator.LE;
		}
	}

	private static String unquote(String v) {
		String s = v.trim();

		if (s.length() >= 2 && ((s.startsWith("'") && s.endsWith("'")) || (s.startsWith("\"") && s.endsWith("\"")))) {
			return s.substring(1, s.length() - 1);
		}

		return s;
	}

	public boolean evaluate(Object obtained) {
		boolean present = obtained != null && !obtained.toString().isEmpty();

		switch (this.operator) {
			case EXISTS:
				return present;
			case NOT_EXISTS:
				return !present;
			case IS_NULL:
				return obtained == null;
			case IS_NOT_NULL:
				return obtained != null;
			case EQ:
				return ValidatorValues.areEqual(obtained, values.get(0));
			case NE:
				return obtained != null && !ValidatorValues.areEqual(obtained, values.get(0));
			case IN:
			case NOT_IN:
				boolean found = false;

				for (String v : values) {
					found = found || ValidatorValues.areEqual(obtained, v);
				}

				return this.operator == Operator.IN ? found : obtained != null && !found;
			default:
				Integer c = ValidatorValues.compare(obtained, values.get(0));

				if (c == null) {
					return false;
				}

				switch (this.operator) {
					case GT:
						return c > 0;
					case GE:
						return c >= 0;
					case LT:
						return c < 0;
					default:
						return c <= 0;
				}
		}
	}

	@Override
	public String toString() {
		return this.source;
	}
}
