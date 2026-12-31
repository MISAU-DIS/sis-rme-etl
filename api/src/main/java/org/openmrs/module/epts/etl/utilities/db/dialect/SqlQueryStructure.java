package org.openmrs.module.epts.etl.utilities.db.dialect;

/**
 * Finds the main clauses of a query, ignoring the subqueries, the literals and
 * the comments
 */
public final class SqlQueryStructure {

	private SqlQueryStructure() {
	}

	public static boolean hasOrderBy(String sql) {
		return keepMainClauses(sql).matches("(?is).*\\border\\s+by\\b.*");
	}

	/**
	 * Replaces with spaces everything which does not belong to the main query
	 */
	static String keepMainClauses(String sql) {
		StringBuilder main = new StringBuilder(sql.length());
		int depth = 0;
		int position = 0;

		while (position < sql.length()) {
			char current = sql.charAt(position);
			String delimiter = null;
			int start = position + 1;

			if (current == '\'' || current == '"' || current == '`') {
				delimiter = String.valueOf(current);
			} else if (current == '[') {
				delimiter = "]";
			} else if (sql.startsWith("--", position)) {
				delimiter = "\n";
			} else if (sql.startsWith("/*", position)) {
				delimiter = "*/";
				start = position + 2;
			}

			if (delimiter != null) {
				int end = sql.indexOf(delimiter, start);

				position = end < 0 ? sql.length() : end + delimiter.length();

				main.append(' ');

				continue;
			}

			if (current == ')') {
				depth--;
			}

			main.append(depth > 0 || current == '(' || current == ')' ? ' ' : current);

			if (current == '(') {
				depth++;
			}

			position++;
		}

		return main.toString();
	}
}
