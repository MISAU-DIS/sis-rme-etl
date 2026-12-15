package org.openmrs.module.epts.etl.conf;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

/**
 * The expression of a short form validator ("check"). Syntax (keywords case
 * insensitive):
 *
 * <pre>
 *   operand operator operand        e.g. 1 = SQL(select count(*) from location where location_id = 1234)
 *   operand IS [NOT] NULL           e.g. SQL(select value from x) IS NOT NULL
 *   operand [NOT] IN (a, b, ...)    e.g. SQL(select status from x) IN ('A', 'B')
 *   [NOT] EXISTS SQL(...)           true if the query returns at least one row
 * </pre>
 *
 * The operators are =, &lt;&gt;, !=, &gt;, &gt;=, &lt;, &lt;=. An operand is a
 * literal (number, 'text', "text", NULL, TRUE, FALSE or a bare word taken as
 * text) or a query: SQL(select ...) or SQL[connector](select ...). A query is
 * worth the first column of its first row (null when there is no row). Without
 * a connector the query runs on the default connection of the validator.
 */
public final class ValidatorCheckExpression {

	// ------------------------------------------------------------------ parsing

	// ------------------------------------------------------------------ parsing
	// (expression)

	// ------------------------------------------------------------------ evaluation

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
		return this.left;
	}

	public Operator getOperator() {
		return this.operator;
	}

	public Operand getRight() {
		return this.right;
	}

	/**
	 * @return the connectors referenced by the queries of this expression
	 */
	public List<String> getReferencedConnectors() {
		List<String> connectors = new ArrayList<>();

		for (Operand o : new Operand[] { this.left, this.right }) {

			if (o != null && o.getConnector() != null && !connectors.contains(o.getConnector())) {
				connectors.add(o.getConnector());
			}
		}

		return connectors;
	}

	/**
	 * Replaces the SQL of each query operand by the result of the resolver (e.g. to
	 * load a SQL file)
	 */
	public void resolveQueries(java.util.function.UnaryOperator<String> resolver) {

		for (Operand o : new Operand[] { this.left, this.right }) {

			if (o != null && o.isQuery()) {
				o.sql = resolver.apply(o.sql);
			}
		}
	}

	public Evaluation evaluate(QueryRunner runner) throws DBException {
		Object a;
		Object b;
		String description;
		Integer c;

		switch (this.operator) {
		case EXISTS:
		case NOT_EXISTS: {
			boolean hasRow = runner.run(this.right.getConnector(), this.right.getSql()).hasRow();

			boolean valid = this.operator == Operator.EXISTS ? hasRow : !hasRow;

			return new Evaluation(valid, this.operator.getSymbol() + " -> " + (hasRow ? "row found" : "no row"));
		}

		default:
			break;
		}

		a = valueOf(this.left, runner);

		switch (this.operator) {
		case IS_NULL:
			return new Evaluation(a == null, show(a) + " IS NULL");

		case IS_NOT_NULL:
			return new Evaluation(a != null, show(a) + " IS NOT NULL");

		case IN:
		case NOT_IN: {
			boolean found = false;
			boolean valid;

			for (Object v : this.right.getList()) {
				found = found || ValidatorValues.areEqual(a, v);
			}

			valid = this.operator == Operator.IN ? found : a != null && !found;

			return new Evaluation(valid, show(a) + " " + this.operator.getSymbol() + " " + this.right);
		}

		default:
			break;
		}

		b = valueOf(this.right, runner);

		description = show(a) + " " + this.operator.getSymbol() + " " + show(b);

		switch (this.operator) {
		case EQ:
			return new Evaluation(ValidatorValues.areEqual(a, b), description);

		case NE:
			return new Evaluation(a != null && b != null && !ValidatorValues.areEqual(a, b), description);

		default:
			break;
		}

		c = ValidatorValues.compare(a, b);

		if (c == null) {
			return new Evaluation(false, description);
		}

		boolean valid;

		switch (this.operator) {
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
		return this.source;
	}

	/**
	 * Builds an expression from its parts (the "comparison" form of a validator).
	 *
	 * @param leftOperand  an operand text (literal or SQL(...)), a number or a
	 *                     boolean
	 * @param operator     =, &lt;&gt;, !=, &gt;, &gt;=, &lt;, &lt;=, IN, NOT IN, IS
	 *                     NULL, IS NOT NULL, EXISTS, NOT EXISTS
	 * @param rightOperand like the leftOperand; a JSON list or "(a, b)" for IN;
	 *                     absent for IS [NOT] NULL and [NOT] EXISTS
	 */
	public static ValidatorCheckExpression of(Object leftOperand, String operator, Object rightOperand) {
		String source = describe(leftOperand) + " " + (operator == null ? "?" : operator.trim()) + " "
				+ (rightOperand == null ? "" : describe(rightOperand));

		try {
			Operator op;
			Operand left;
			Operand right;
			boolean listOperator;

			if (operator == null || operator.trim().isEmpty()) {
				throw new EtlConfException("the operator is missing");
			}

			op = toOperator(operator);

			if (leftOperand == null) {
				throw new EtlConfException("the leftOperand is missing");
			}

			left = toOperand(leftOperand);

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

			right = toOperand(rightOperand);

			listOperator = op == Operator.IN || op == Operator.NOT_IN;

			if (listOperator && !right.isList()) {
				throw new EtlConfException("the rightOperand of " + op.getSymbol() + " must be a list");
			}

			if (!listOperator && right.isList()) {
				throw new EtlConfException("a list can only be used with IN / NOT IN");
			}

			return new ValidatorCheckExpression(left + " " + op.getSymbol() + " " + right, left, op, right);
		} catch (EtlConfException e) {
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
		Parser p;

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

		p = new Parser(value.toString());

		Operand o = p.parseOperand();
		p.expectEnd();

		return o;
	}

	public static ValidatorCheckExpression parse(String expression) {
		Parser p;

		if (expression == null || expression.trim().isEmpty()) {
			throw new EtlConfException("Invalid check: the expression is empty");
		}

		p = new Parser(expression);

		try {
			return p.parseExpression();
		} catch (EtlConfException e) {
			throw new EtlConfException("Invalid check '" + expression + "': " + e.getMessage());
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
		} catch (NumberFormatException e) {
			return t;
		}
	}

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

	public enum Operator {
		// @formatter:off
		EQ("="),
		NE("<>"),
		GT(">"),
		GE(">="),
		LT("<"),
		LE("<="),
		IN("IN"),
		NOT_IN("NOT IN"),
		IS_NULL("IS NULL"),
		IS_NOT_NULL("IS NOT NULL"),
		EXISTS("EXISTS"),
		NOT_EXISTS("NOT EXISTS");
		// @formatter:on

		private final String symbol;

		Operator(String symbol) {
			this.symbol = symbol;
		}

		public String getSymbol() {
			return this.symbol;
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

		public Object getValue() {
			return this.value;
		}

		public boolean hasRow() {
			return this.hasRow;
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

		public Object getLiteral() {
			return this.literal;
		}

		public boolean isList() {
			return this.list != null;
		}

		public List<Object> getList() {
			return this.list;
		}

		public String getSql() {
			return this.sql;
		}

		public String getConnector() {
			return this.connector;
		}

		public boolean isQuery() {
			return this.sql != null;
		}

		@Override
		public String toString() {
			return this.source;
		}
	}

	/**
	 * The result of an evaluation: the outcome and a description of the evaluated
	 * values
	 */
	public static final class Evaluation {

		private final boolean valid;

		private final String description;

		Evaluation(boolean valid, String description) {
			this.valid = valid;
			this.description = description;
		}

		public boolean isValid() {
			return this.valid;
		}

		public String getDescription() {
			return this.description;
		}

		@Override
		public String toString() {
			return this.description;
		}
	}

	private static final class Parser {

		private final String text;

		private int pos;

		Parser(String text) {
			this.text = text;
		}

		ValidatorCheckExpression parseExpression() {
			Operand left;
			Operator op;
			Operand right = null;

			this.skipWs();

			if (this.acceptKeywords("NOT", "EXISTS")) {
				return this.unaryExists(Operator.NOT_EXISTS);
			}

			if (this.acceptKeywords("EXISTS")) {
				return this.unaryExists(Operator.EXISTS);
			}

			left = this.parseOperand();

			if (left.isList()) {
				throw this.error("a list can only be used on the right side of IN / NOT IN");
			}

			this.skipWs();

			if (this.atEnd()) {
				throw this
						.error("an operator is expected after '" + left + "' (=, <>, >, >=, <, <=, IN, IS NULL, ...)");
			}

			if (this.acceptKeywords("IS", "NOT", "NULL")) {
				op = Operator.IS_NOT_NULL;
			} else if (this.acceptKeywords("IS", "NULL")) {
				op = Operator.IS_NULL;
			} else if (this.acceptKeywords("NOT", "IN")) {
				op = Operator.NOT_IN;
				right = this.parseList();
			} else if (this.acceptKeywords("IN")) {
				op = Operator.IN;
				right = this.parseList();
			} else {
				op = this.parseComparisonOperator();
				right = this.parseOperand();

				if (right.isList()) {
					throw this.error("a list can only be used with IN / NOT IN");
				}
			}

			this.expectEnd();

			return new ValidatorCheckExpression(this.text.trim(), left, op, right);
		}

		private ValidatorCheckExpression unaryExists(Operator op) {
			Operand query;

			this.skipWs();

			query = this.parseOperand();

			if (!query.isQuery()) {
				throw this.error(op.getSymbol() + " requires a query: " + op.getSymbol() + " SQL(select ...)");
			}

			this.expectEnd();

			return new ValidatorCheckExpression(this.text.trim(), null, op, query);
		}

		private Operator parseComparisonOperator() {
			this.skipWs();

			String[] ops = { ">=", "<=", "<>", "!=", "=", ">", "<" };

			for (String o : ops) {

				if (this.text.startsWith(o, this.pos)) {
					this.pos += o.length();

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

			throw this.error("unknown operator at '" + this.rest()
					+ "' (use =, <>, !=, >, >=, <, <=, IN, NOT IN, IS [NOT] NULL)");
		}

		private Operand parseList() {
			Operand list;

			this.skipWs();

			if (this.atEnd() || this.text.charAt(this.pos) != '(') {
				throw this.error("a list '(a, b, ...)' is expected after IN");
			}

			list = this.parseOperand();

			if (!list.isList()) {
				throw this.error("a list '(a, b, ...)' is expected after IN");
			}

			return list;
		}

		private Operand parseOperand() {
			int start;
			char c;
			String token;

			this.skipWs();

			if (this.atEnd()) {
				throw this.error("an operand is missing");
			}

			start = this.pos;

			if (this.isSqlStart()) {
				String connector = null;
				String body;

				this.pos += 3;
				this.skipWs();

				if (this.text.charAt(this.pos) == '[') {
					int close = this.text.indexOf(']', this.pos);

					if (close < 0) {
						throw this.error("']' is missing after the connector");
					}

					connector = this.text.substring(this.pos + 1, close).trim();

					if (connector.isEmpty()) {
						throw this.error("the connector in SQL[...] is empty");
					}

					this.pos = close + 1;
					this.skipWs();
				}

				if (this.atEnd() || this.text.charAt(this.pos) != '(') {
					throw this.error("'(' is expected after SQL");
				}

				body = this.readBalanced().trim();

				if (body.isEmpty()) {
					throw this.error("the query in SQL(...) is empty");
				}

				return new Operand(null, null, body, connector, this.text.substring(start, this.pos).trim());
			}

			c = this.text.charAt(this.pos);

			if (c == '(') {
				String body = this.readBalanced();
				List<Object> values = new ArrayList<>();

				for (String item : this.splitTopLevel(body)) {

					if (item.trim().isEmpty()) {
						throw this.error("empty item in list '(" + body + ")'");
					}

					values.add(toLiteral(item.trim()));
				}

				return new Operand(null, values, null, null, this.text.substring(start, this.pos).trim());
			}

			if (c == '\'' || c == '"') {
				int close = this.findClosingQuote(this.pos);
				String quoted;

				this.pos = close + 1;

				quoted = this.text.substring(start, this.pos);

				return new Operand(toLiteral(quoted), null, null, null, quoted);
			}

			while (!this.atEnd() && !Character.isWhitespace(this.text.charAt(this.pos))
					&& "=<>!()".indexOf(this.text.charAt(this.pos)) < 0) {
				this.pos++;
			}

			if (this.pos == start) {
				throw this.error("an operand is expected at '" + this.rest() + "'");
			}

			token = this.text.substring(start, this.pos);

			return new Operand(toLiteral(token), null, null, null, token);
		}

		private boolean isSqlStart() {
			int i;

			if (!this.text.regionMatches(true, this.pos, "SQL", 0, 3)) {
				return false;
			}

			i = this.pos + 3;

			while (i < this.text.length() && Character.isWhitespace(this.text.charAt(i))) {
				i++;
			}

			return i < this.text.length() && (this.text.charAt(i) == '(' || this.text.charAt(i) == '[');
		}

		/**
		 * Reads a balanced '( ... )' starting at pos, ignoring parentheses inside
		 * quotes and comments
		 *
		 * @return the content between the outer parentheses
		 */
		private String readBalanced() {
			int open = this.pos;
			int depth = 0;
			int i = this.pos;

			while (i < this.text.length()) {
				char ch = this.text.charAt(i);

				if (ch == '\'' || ch == '"' || ch == '`') {
					i = this.findClosingQuote(i) + 1;
					continue;
				}

				if (ch == '(') {
					depth++;
				} else if (ch == ')') {
					depth--;

					if (depth == 0) {
						this.pos = i + 1;

						return this.text.substring(open + 1, i);
					}
				}

				i++;
			}

			throw this.error("')' is missing for the '(' at position " + (open + 1));
		}

		private int findClosingQuote(int openAt) {
			char q = this.text.charAt(openAt);
			int i = openAt + 1;

			while (i < this.text.length()) {
				char ch = this.text.charAt(i);

				if (ch == '\\') {
					i += 2;
					continue;
				}

				if (ch == q) {

					if (i + 1 < this.text.length() && this.text.charAt(i + 1) == q) {
						i += 2;
						continue;
					}

					return i;
				}

				i++;
			}

			throw this.error("unclosed quote " + q + " at position " + (openAt + 1));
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
			int i = this.pos;

			for (String w : words) {

				while (i < this.text.length() && Character.isWhitespace(this.text.charAt(i))) {
					i++;
				}

				if (!this.text.regionMatches(true, i, w, 0, w.length())) {
					return false;
				}

				i += w.length();

				if (i < this.text.length()
						&& (Character.isLetterOrDigit(this.text.charAt(i)) || this.text.charAt(i) == '_')) {
					return false;
				}
			}

			this.pos = i;

			return true;
		}

		private void expectEnd() {
			this.skipWs();

			if (!this.atEnd()) {
				throw this.error("unexpected text '" + this.rest() + "'");
			}
		}

		private void skipWs() {

			while (!this.atEnd() && Character.isWhitespace(this.text.charAt(this.pos))) {
				this.pos++;
			}
		}

		private boolean atEnd() {
			return this.pos >= this.text.length();
		}

		private String rest() {
			String r = this.text.substring(Math.min(this.pos, this.text.length())).trim();

			return r.length() > 40 ? r.substring(0, 40) + "..." : r;
		}

		private EtlConfException error(String msg) {
			return new EtlConfException(msg);
		}
	}
}
