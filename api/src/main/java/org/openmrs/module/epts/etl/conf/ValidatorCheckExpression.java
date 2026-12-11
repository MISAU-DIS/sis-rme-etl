package org.openmrs.module.epts.etl.conf;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

/**
 * The expression of a short form validator ("check"). Syntax (keywords case insensitive):
 *
 * <pre>
 *   operand operator operand        e.g. 1 = SQL(select count(*) from location where location_id = 1234)
 *   operand IS [NOT] NULL           e.g. SQL(select value from x) IS NOT NULL
 *   operand [NOT] IN (a, b, ...)    e.g. SQL(select status from x) IN ('A', 'B')
 *   [NOT] EXISTS SQL(...)           true if the query returns at least one row
 * </pre>
 *
 * The operators are =, &lt;&gt;, !=, &gt;, &gt;=, &lt;, &lt;=. An operand is a literal (number, 'text', "text",
 * NULL, TRUE, FALSE or a bare word taken as text) or a query: SQL(select ...) or SQL[connector](select
 * ...). A query is worth the first column of its first row (null when there is no row). Without a
 * connector the query runs on the default connection of the validator.
 */
public final class ValidatorCheckExpression {

	public enum Operator {

		EQ("="), NE("<>"), GT(">"), GE(">="), LT("<"), LE("<="), IN("IN"), NOT_IN("NOT IN"), IS_NULL("IS NULL"),
		IS_NOT_NULL("IS NOT NULL"), EXISTS("EXISTS"), NOT_EXISTS("NOT EXISTS");

		private final String symbol;

		Operator(String symbol) {
			this.symbol = symbol;
		}

		public String getSymbol() {
			return symbol;
		}
	}

	/**
	 * The result of a query: if it returned a row and the first column of that row
	 */
	public static final class QueryResult {

		private final boolean hasRow;

		private final Object value;

		public QueryResult(boolean hasRow, Object value) {
			this.hasRow = hasRow;
			this.value = value;
		}

		public boolean hasRow() {
			return hasRow;
		}

		public Object getValue() {
			return value;
		}
	}

	/**
	 * Runs the queries of an expression
	 */
	public interface QueryRunner {

		/**
		 * @param connector the connector of the query, null for the default connection
		 */
		QueryResult run(String connector, String sql) throws DBException;
	}

	/**
	 * An operand: a literal, a list of literals or a query
	 */
	public static final class Operand {

		private final Object literal;

		private final List<Object> list;

		private String sql;

		private final String connector;

		private final String source;

		private Operand(Object literal, List<Object> list, String sql, String connector, String source) {
			this.literal = literal;
			this.list = list;
			this.sql = sql;
			this.connector = connector;
			this.source = source;
		}

		public boolean isQuery() {
			return sql != null;
		}

		public boolean isList() {
			return list != null;
		}

		public String getSql() {
			return sql;
		}

		public String getConnector() {
			return connector;
		}

		public Object getLiteral() {
			return literal;
		}

		public List<Object> getList() {
			return list;
		}

		@Override
		public String toString() {
			return source;
		}
	}

	/**
	 * The result of an evaluation: the outcome and a description of the evaluated values
	 */
	public static final class Evaluation {

		private final boolean valid;

		private final String description;

		Evaluation(boolean valid, String description) {
			this.valid = valid;
			this.description = description;
		}

		public boolean isValid() {
			return valid;
		}

		public String getDescription() {
			return description;
		}

		@Override
		public String toString() {
			return description;
		}
	}

	private final String source;

	private final Operand left;

	private final Operator operator;

	private final Operand right;

	private ValidatorCheckExpression(String source, Operand left, Operator operator, Operand right) {
		this.source = source;
		this.left = left;
		this.operator = operator;
		this.right = right;
	}

	public Operand getLeft() {
		return left;
	}

	public Operator getOperator() {
		return operator;
	}

	public Operand getRight() {
		return right;
	}

	/**
	 * @return the connectors referenced by the queries of this expression
	 */
	public List<String> getReferencedConnectors() {
		List<String> connectors = new ArrayList<>();

		for (Operand o : new Operand[] { left, right }) {
			if (o != null && o.getConnector() != null && !connectors.contains(o.getConnector())) {
				connectors.add(o.getConnector());
			}
		}

		return connectors;
	}

	/**
	 * Replaces the SQL of each query operand by the result of the resolver (e.g. to load a SQL file)
	 */
	public void resolveQueries(java.util.function.UnaryOperator<String> resolver) {
		for (Operand o : new Operand[] { left, right }) {
			if (o != null && o.isQuery()) {
				o.sql = resolver.apply(o.sql);
			}
		}
	}

	// ------------------------------------------------------------------ parsing

	/**
	 * Builds an expression from its parts (the "comparison" form of a validator).
	 *
	 * @param leftOperand an operand text (literal or SQL(...)), a number or a boolean
	 * @param operator =, &lt;&gt;, !=, &gt;, &gt;=, &lt;, &lt;=, IN, NOT IN, IS NULL, IS NOT NULL, EXISTS, NOT EXISTS
	 * @param rightOperand like the leftOperand; a JSON list or "(a, b)" for IN; absent for IS [NOT] NULL
	 *            and [NOT] EXISTS
	 */
	public static ValidatorCheckExpression of(Object leftOperand, String operator, Object rightOperand) {
		String source = describe(leftOperand) + " " + (operator == null ? "?" : operator.trim()) + " "
				+ (rightOperand == null ? "" : describe(rightOperand));

		try {
			if (operator == null || operator.trim().isEmpty()) {
				throw new EtlConfException("the operator is missing");
			}

			Operator op = toOperator(operator);

			if (leftOperand == null) {
				throw new EtlConfException("the leftOperand is missing");
			}

			Operand left = toOperand(leftOperand);

			if (left.isList()) {
				throw new EtlConfException("the leftOperand cannot be a list");
			}

			switch (op) {
				case EXISTS:
				case NOT_EXISTS:
					if (!left.isQuery()) {
						throw new EtlConfException(op.getSymbol() + " requires a query (SQL(...)) on the leftOperand");
					}

					if (rightOperand != null) {
						throw new EtlConfException("the rightOperand is not used with " + op.getSymbol());
					}

					return new ValidatorCheckExpression(op.getSymbol() + " " + left, null, op, left);
				case IS_NULL:
				case IS_NOT_NULL:
					if (rightOperand != null) {
						throw new EtlConfException("the rightOperand is not used with " + op.getSymbol());
					}

					return new ValidatorCheckExpression(left + " " + op.getSymbol(), left, op, null);
				default:
					break;
			}

			if (rightOperand == null) {
				throw new EtlConfException("the rightOperand is missing");
			}

			Operand right = toOperand(rightOperand);

			boolean listOperator = op == Operator.IN || op == Operator.NOT_IN;

			if (listOperator && !right.isList()) {
				throw new EtlConfException("the rightOperand of " + op.getSymbol() + " must be a list");
			}

			if (!listOperator && right.isList()) {
				throw new EtlConfException("a list can only be used with IN / NOT IN");
			}

			return new ValidatorCheckExpression(left + " " + op.getSymbol() + " " + right, left, op, right);
		}
		catch (EtlConfException e) {
			throw new EtlConfException("Invalid comparison '" + source.trim() + "': " + e.getMessage());
		}
	}

	private static String describe(Object o) {
		return o instanceof String ? (String) o : String.valueOf(o);
	}

	private static Operator toOperator(String operator) {
		String op = operator.trim().toUpperCase().replaceAll("\\s+", " ");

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
			case "<=":
				return Operator.LE;
			case "IN":
				return Operator.IN;
			case "NOT IN":
				return Operator.NOT_IN;
			case "IS NULL":
				return Operator.IS_NULL;
			case "IS NOT NULL":
				return Operator.IS_NOT_NULL;
			case "EXISTS":
				return Operator.EXISTS;
			case "NOT EXISTS":
				return Operator.NOT_EXISTS;
			default:
				throw new EtlConfException("unknown operator '" + operator
						+ "' (use =, <>, !=, >, >=, <, <=, IN, NOT IN, IS NULL, IS NOT NULL, EXISTS, NOT EXISTS)");
		}
	}

	private static Operand toOperand(Object value) {
		if (value instanceof Number) {
			return new Operand(new BigDecimal(value.toString()), null, null, null, value.toString());
		}

		if (value instanceof Boolean) {
			return new Operand(value, null, null, null, value.toString());
		}

		if (value instanceof List) {
			List<Object> values = new ArrayList<>();
			List<String> shown = new ArrayList<>();

			for (Object item : (List<?>) value) {
				Operand o = toOperand(item == null ? "NULL" : item);

				if (o.isQuery() || o.isList()) {
					throw new EtlConfException("a list can only hold literals");
				}

				values.add(o.getLiteral());
				shown.add(o.toString());
			}

			if (values.isEmpty()) {
				throw new EtlConfException("the list is empty");
			}

			return new Operand(null, values, null, null, "(" + String.join(", ", shown) + ")");
		}

		Parser p = new Parser(value.toString());

		Operand o = p.parseOperand();
		p.expectEnd();

		return o;
	}

	// ------------------------------------------------------------------ parsing (expression)

	public static ValidatorCheckExpression parse(String expression) {
		if (expression == null || expression.trim().isEmpty()) {
			throw new EtlConfException("Invalid check: the expression is empty");
		}

		Parser p = new Parser(expression);

		try {
			return p.parseExpression();
		}
		catch (EtlConfException e) {
			throw new EtlConfException("Invalid check '" + expression + "': " + e.getMessage());
		}
	}

	private static final class Parser {

		private final String text;

		private int pos;

		Parser(String text) {
			this.text = text;
		}

		ValidatorCheckExpression parseExpression() {
			skipWs();

			if (acceptKeywords("NOT", "EXISTS")) {
				return unaryExists(Operator.NOT_EXISTS);
			}

			if (acceptKeywords("EXISTS")) {
				return unaryExists(Operator.EXISTS);
			}

			Operand left = parseOperand();

			if (left.isList()) {
				throw error("a list can only be used on the right side of IN / NOT IN");
			}

			skipWs();

			if (atEnd()) {
				throw error("an operator is expected after '" + left + "' (=, <>, >, >=, <, <=, IN, IS NULL, ...)");
			}

			Operator op;
			Operand right = null;

			if (acceptKeywords("IS", "NOT", "NULL")) {
				op = Operator.IS_NOT_NULL;
			} else if (acceptKeywords("IS", "NULL")) {
				op = Operator.IS_NULL;
			} else if (acceptKeywords("NOT", "IN")) {
				op = Operator.NOT_IN;
				right = parseList();
			} else if (acceptKeywords("IN")) {
				op = Operator.IN;
				right = parseList();
			} else {
				op = parseComparisonOperator();
				right = parseOperand();

				if (right.isList()) {
					throw error("a list can only be used with IN / NOT IN");
				}
			}

			expectEnd();

			return new ValidatorCheckExpression(text.trim(), left, op, right);
		}

		private ValidatorCheckExpression unaryExists(Operator op) {
			skipWs();

			Operand query = parseOperand();

			if (!query.isQuery()) {
				throw error(op.getSymbol() + " requires a query: " + op.getSymbol() + " SQL(select ...)");
			}

			expectEnd();

			return new ValidatorCheckExpression(text.trim(), null, op, query);
		}

		private Operator parseComparisonOperator() {
			skipWs();

			String[] ops = { ">=", "<=", "<>", "!=", "=", ">", "<" };

			for (String o : ops) {
				if (text.startsWith(o, pos)) {
					pos += o.length();

					switch (o) {
						case ">=":
							return Operator.GE;
						case "<=":
							return Operator.LE;
						case "<>":
						case "!=":
							return Operator.NE;
						case "=":
							return Operator.EQ;
						case ">":
							return Operator.GT;
						default:
							return Operator.LT;
					}
				}
			}

			throw error("unknown operator at '" + rest() + "' (use =, <>, !=, >, >=, <, <=, IN, NOT IN, IS [NOT] NULL)");
		}

		private Operand parseList() {
			skipWs();

			if (atEnd() || text.charAt(pos) != '(') {
				throw error("a list '(a, b, ...)' is expected after IN");
			}

			Operand list = parseOperand();

			if (!list.isList()) {
				throw error("a list '(a, b, ...)' is expected after IN");
			}

			return list;
		}

		private Operand parseOperand() {
			skipWs();

			if (atEnd()) {
				throw error("an operand is missing");
			}

			int start = pos;

			if (isSqlStart()) {
				pos += 3;
				skipWs();

				String connector = null;

				if (text.charAt(pos) == '[') {
					int close = text.indexOf(']', pos);

					if (close < 0) {
						throw error("']' is missing after the connector");
					}

					connector = text.substring(pos + 1, close).trim();

					if (connector.isEmpty()) {
						throw error("the connector in SQL[...] is empty");
					}

					pos = close + 1;
					skipWs();
				}

				if (atEnd() || text.charAt(pos) != '(') {
					throw error("'(' is expected after SQL");
				}

				String body = readBalanced().trim();

				if (body.isEmpty()) {
					throw error("the query in SQL(...) is empty");
				}

				return new Operand(null, null, body, connector, text.substring(start, pos).trim());
			}

			char c = text.charAt(pos);

			if (c == '(') {
				String body = readBalanced();
				List<Object> values = new ArrayList<>();

				for (String item : splitTopLevel(body)) {
					if (item.trim().isEmpty()) {
						throw error("empty item in list '(" + body + ")'");
					}

					values.add(toLiteral(item.trim()));
				}

				return new Operand(null, values, null, null, text.substring(start, pos).trim());
			}

			if (c == '\'' || c == '"') {
				int close = findClosingQuote(pos);

				pos = close + 1;

				String quoted = text.substring(start, pos);

				return new Operand(toLiteral(quoted), null, null, null, quoted);
			}

			while (!atEnd() && !Character.isWhitespace(text.charAt(pos)) && "=<>!()".indexOf(text.charAt(pos)) < 0) {
				pos++;
			}

			if (pos == start) {
				throw error("an operand is expected at '" + rest() + "'");
			}

			String token = text.substring(start, pos);

			return new Operand(toLiteral(token), null, null, null, token);
		}

		private boolean isSqlStart() {
			if (!text.regionMatches(true, pos, "SQL", 0, 3)) {
				return false;
			}

			int i = pos + 3;

			while (i < text.length() && Character.isWhitespace(text.charAt(i))) {
				i++;
			}

			return i < text.length() && (text.charAt(i) == '(' || text.charAt(i) == '[');
		}

		/**
		 * Reads a balanced '( ... )' starting at pos, ignoring parentheses inside quotes and comments
		 *
		 * @return the content between the outer parentheses
		 */
		private String readBalanced() {
			int open = pos;
			int depth = 0;
			int i = pos;

			while (i < text.length()) {
				char ch = text.charAt(i);

				if (ch == '\'' || ch == '"' || ch == '`') {
					i = findClosingQuote(i) + 1;
					continue;
				}

				if (ch == '(') {
					depth++;
				} else if (ch == ')') {
					depth--;

					if (depth == 0) {
						pos = i + 1;

						return text.substring(open + 1, i);
					}
				}

				i++;
			}

			throw error("')' is missing for the '(' at position " + (open + 1));
		}

		private int findClosingQuote(int openAt) {
			char q = text.charAt(openAt);
			int i = openAt + 1;

			while (i < text.length()) {
				char ch = text.charAt(i);

				if (ch == '\\') {
					i += 2;
					continue;
				}

				if (ch == q) {
					if (i + 1 < text.length() && text.charAt(i + 1) == q) {
						i += 2;
						continue;
					}

					return i;
				}

				i++;
			}

			throw error("unclosed quote " + q + " at position " + (openAt + 1));
		}

		private List<String> splitTopLevel(String body) {
			List<String> items = new ArrayList<>();
			Parser inner = new Parser(body);
			int start = 0;
			int i = 0;

			while (i < body.length()) {
				char ch = body.charAt(i);

				if (ch == '\'' || ch == '"') {
					i = inner.findClosingQuote(i) + 1;
					continue;
				}

				if (ch == ',') {
					items.add(body.substring(start, i));
					start = i + 1;
				}

				i++;
			}

			items.add(body.substring(start));

			return items;
		}

		private boolean acceptKeywords(String... words) {
			int i = pos;

			for (String w : words) {
				while (i < text.length() && Character.isWhitespace(text.charAt(i))) {
					i++;
				}

				if (!text.regionMatches(true, i, w, 0, w.length())) {
					return false;
				}

				i += w.length();

				if (i < text.length() && (Character.isLetterOrDigit(text.charAt(i)) || text.charAt(i) == '_')) {
					return false;
				}
			}

			pos = i;

			return true;
		}

		private void expectEnd() {
			skipWs();

			if (!atEnd()) {
				throw error("unexpected text '" + rest() + "'");
			}
		}

		private void skipWs() {
			while (!atEnd() && Character.isWhitespace(text.charAt(pos))) {
				pos++;
			}
		}

		private boolean atEnd() {
			return pos >= text.length();
		}

		private String rest() {
			String r = text.substring(Math.min(pos, text.length())).trim();

			return r.length() > 40 ? r.substring(0, 40) + "..." : r;
		}

		private EtlConfException error(String msg) {
			return new EtlConfException(msg);
		}
	}

	static Object toLiteral(String token) {
		String t = token.trim();

		if (t.length() >= 2 && ((t.startsWith("'") && t.endsWith("'")) || (t.startsWith("\"") && t.endsWith("\"")))) {
			char q = t.charAt(0);

			return t.substring(1, t.length() - 1).replace("" + q + q, "" + q);
		}

		if (t.equalsIgnoreCase("NULL")) {
			return null;
		}

		if (t.equalsIgnoreCase("TRUE")) {
			return Boolean.TRUE;
		}

		if (t.equalsIgnoreCase("FALSE")) {
			return Boolean.FALSE;
		}

		try {
			return new BigDecimal(t);
		}
		catch (NumberFormatException e) {
			return t;
		}
	}

	// ------------------------------------------------------------------ evaluation

	private static Object valueOf(Operand o, QueryRunner runner) throws DBException {
		if (o.isQuery()) {
			return runner.run(o.getConnector(), o.getSql()).getValue();
		}

		return o.getLiteral();
	}

	private static String show(Object value) {
		if (value == null) {
			return "NULL";
		}

		if (value instanceof String) {
			return "'" + value + "'";
		}

		return value.toString();
	}

	public Evaluation evaluate(QueryRunner runner) throws DBException {
		switch (operator) {
			case EXISTS:
			case NOT_EXISTS: {
				boolean hasRow = runner.run(right.getConnector(), right.getSql()).hasRow();

				boolean valid = operator == Operator.EXISTS ? hasRow : !hasRow;

				return new Evaluation(valid, operator.getSymbol() + " -> " + (hasRow ? "row found" : "no row"));
			}
			default:
				break;
		}

		Object a = valueOf(left, runner);

		switch (operator) {
			case IS_NULL:
				return new Evaluation(a == null, show(a) + " IS NULL");
			case IS_NOT_NULL:
				return new Evaluation(a != null, show(a) + " IS NOT NULL");
			case IN:
			case NOT_IN: {
				boolean found = false;

				for (Object v : right.getList()) {
					found = found || ValidatorValues.areEqual(a, v);
				}

				boolean valid = operator == Operator.IN ? found : a != null && !found;

				return new Evaluation(valid, show(a) + " " + operator.getSymbol() + " " + right);
			}
			default:
				break;
		}

		Object b = valueOf(right, runner);

		String description = show(a) + " " + operator.getSymbol() + " " + show(b);

		switch (operator) {
			case EQ:
				return new Evaluation(ValidatorValues.areEqual(a, b), description);
			case NE:
				return new Evaluation(a != null && b != null && !ValidatorValues.areEqual(a, b), description);
			default:
				break;
		}

		Integer c = ValidatorValues.compare(a, b);

		if (c == null) {
			return new Evaluation(false, description);
		}

		boolean valid;

		switch (operator) {
			case GT:
				valid = c > 0;
				break;
			case GE:
				valid = c >= 0;
				break;
			case LT:
				valid = c < 0;
				break;
			default:
				valid = c <= 0;
		}

		return new Evaluation(valid, description);
	}

	@Override
	public String toString() {
		return source;
	}
}
