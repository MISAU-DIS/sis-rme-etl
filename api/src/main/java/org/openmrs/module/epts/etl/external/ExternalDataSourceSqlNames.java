package org.openmrs.module.epts.etl.external;

import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * SQL (MySQL) helpers used on the materialization of the external data sources:
 * identifiers, column definitions and table definitions.
 */
public final class ExternalDataSourceSqlNames {

	public static final int MAX_IDENTIFIER_LENGTH = 64;

	private static final Pattern IDENTIFIER_PART = Pattern.compile("[A-Za-z0-9_$\\-]+");

	private static final Pattern FOREIGN_KEY_LINE = Pattern
			.compile("^\\s*(CONSTRAINT\\s+`?[^`]*`?\\s+)?FOREIGN\\s+KEY.*$", Pattern.CASE_INSENSITIVE);

	private static final Pattern AUTO_INCREMENT_OPTION = Pattern.compile("\\s+AUTO_INCREMENT=\\d+",
			Pattern.CASE_INSENSITIVE);

	private ExternalDataSourceSqlNames() {
	}

	private static String stripQuotes(String part) {
		String p = part.trim();

		if (p.length() >= 2 && p.startsWith("`") && p.endsWith("`")) {
			p = p.substring(1, p.length() - 1);
		}

		return p;
	}

	/**
	 * @param value            the identifier, optionally qualified (schema.table)
	 *                         and quoted with backticks
	 * @param qualifiedAllowed if the identifier can be qualified with the schema
	 */
	public static boolean isValidIdentifier(String value, boolean qualifiedAllowed) {
		String[] parts;

		if (value == null || value.trim().isEmpty()) {
			return false;
		}

		parts = value.trim().split("\\.", -1);

		if (parts.length > (qualifiedAllowed ? 2 : 1)) {
			return false;
		}

		for (String part : parts) {
			String p = stripQuotes(part);

			if (p.isEmpty() || p.length() > MAX_IDENTIFIER_LENGTH || !IDENTIFIER_PART.matcher(p).matches()) {
				return false;
			}
		}

		return true;
	}

	/**
	 * @return [schema, table]; the schema is null when the name is not qualified
	 */
	public static String[] splitQualified(String name) {
		String[] parts = name.trim().split("\\.", -1);

		if (parts.length == 1) {
			return new String[] { null, stripQuotes(parts[0]) };
		}

		return new String[] { stripQuotes(parts[0]), stripQuotes(parts[1]) };
	}

	public static String quote(String identifier) {
		return "`" + stripQuotes(identifier) + "`";
	}

	public static String quoteQualified(String name) {
		String[] parts = splitQualified(name);

		return parts[0] == null ? quote(parts[1]) : quote(parts[0]) + "." + quote(parts[1]);
	}

	public static String quoteQualified(String schema, String table) {
		return schema == null ? quote(table) : quote(schema) + "." + quote(table);
	}

	public static List<String> parseIndexColumns(String index) {
		List<String> cols = new ArrayList<>();

		if (index == null) {
			return cols;
		}

		for (String c : index.split(",")) {

			if (!c.trim().isEmpty()) {
				cols.add(stripQuotes(c));
			}
		}

		return cols;
	}

	/**
	 * Generates the name of an auxiliary table (temporary or old copy) of a local
	 * table, respecting the maximum length of identifiers.
	 */
	public static String auxiliaryTableName(String table, String suffix) {
		String name = table + suffix;
		String hash;
		int keep;

		if (name.length() <= MAX_IDENTIFIER_LENGTH) {
			return name;
		}

		hash = Integer.toHexString(table.hashCode());

		keep = MAX_IDENTIFIER_LENGTH - suffix.length() - hash.length() - 1;

		return table.substring(0, keep) + "_" + hash + suffix;
	}

	public static String generateIndexName(String table, int position) {
		return auxiliaryTableName(table, "_ext_idx_" + position);
	}

	/**
	 * Generates the MySQL definition of a column from the metadata of a result set
	 * column.
	 */
	public static String generateColumnType(String typeName, int jdbcType, int precision, int scale) {
		String type = typeName == null ? "" : typeName.trim().toUpperCase();

		boolean unsigned = type.endsWith(" UNSIGNED");
		String suffix;

		if (unsigned) {
			type = type.substring(0, type.length() - " UNSIGNED".length()).trim();
		}

		suffix = unsigned ? " UNSIGNED" : "";

		switch (type) {
		case "VARCHAR":
		case "CHAR":
		case "NVARCHAR":
		case "NCHAR":
			if (precision <= 0 || precision > 16383) {
				return textType(precision);
			}

			return (type.endsWith("VARCHAR") ? "VARCHAR" : "CHAR") + "(" + precision + ")";

		case "VARBINARY":
		case "BINARY":
			if (precision <= 0 || precision > 65535) {
				return blobType(precision);
			}

			return type + "(" + precision + ")";

		case "TINYTEXT":
		case "TEXT":
		case "MEDIUMTEXT":
		case "LONGTEXT":
			return textType(precision);

		case "TINYBLOB":
		case "BLOB":
		case "MEDIUMBLOB":
		case "LONGBLOB":
			return blobType(precision);

		case "DECIMAL":
		case "NUMERIC":
			int p = precision > 0 ? Math.min(precision, 65) : 65;
			int s = Math.max(0, Math.min(scale, Math.min(30, p)));

			return "DECIMAL(" + p + "," + s + ")" + suffix;

		case "BIT":
			return "BIT(" + Math.max(1, Math.min(precision, 64)) + ")";

		case "DATETIME":
		case "TIMESTAMP":
		case "TIME":
			return scale > 0 && scale <= 6 ? type + "(" + scale + ")" : type;

		case "TINYINT":
		case "SMALLINT":
		case "MEDIUMINT":
		case "INT":
		case "INTEGER":
		case "BIGINT":
		case "FLOAT":
		case "DOUBLE":
		case "REAL":
			return type + suffix;

		case "DATE":
		case "YEAR":
		case "JSON":
		case "BOOLEAN":
		case "BOOL":
		case "GEOMETRY":
			return type;

		case "ENUM":
		case "SET":
			// The values are not available on the metadata
			return "VARCHAR(" + (precision > 0 && precision <= 16383 ? precision : 255) + ")";

		default:
			return fromJdbcType(jdbcType, precision, scale);
		}
	}

	private static String fromJdbcType(int jdbcType, int precision, int scale) {

		switch (jdbcType) {
		case Types.BIGINT:
			return "BIGINT";

		case Types.INTEGER:
			return "INT";

		case Types.SMALLINT:
			return "SMALLINT";

		case Types.TINYINT:
			return "TINYINT";

		case Types.BOOLEAN:
			return "TINYINT(1)";

		case Types.DECIMAL:
		case Types.NUMERIC:
			return generateColumnType("DECIMAL", jdbcType, precision, scale);

		case Types.DOUBLE:
		case Types.FLOAT:
			return "DOUBLE";

		case Types.REAL:
			return "FLOAT";

		case Types.DATE:
			return "DATE";

		case Types.TIME:
			return "TIME";

		case Types.TIMESTAMP:
			return "DATETIME";

		case Types.BLOB:
		case Types.LONGVARBINARY:
		case Types.VARBINARY:
		case Types.BINARY:
			return blobType(precision);

		case Types.CLOB:
		case Types.LONGVARCHAR:
			return textType(precision);

		default:
			return precision > 0 && precision <= 16383 ? "VARCHAR(" + precision + ")" : "TEXT";
		}
	}

	private static String textType(int length) {

		if (length > 0 && length <= 65535) {
			return "TEXT";
		}

		if (length > 0 && length <= 16777215) {
			return "MEDIUMTEXT";
		}

		return "LONGTEXT";
	}

	private static String blobType(int length) {

		if (length > 0 && length <= 65535) {
			return "BLOB";
		}

		if (length > 0 && length <= 16777215) {
			return "MEDIUMBLOB";
		}

		return "LONGBLOB";
	}

	/**
	 * Generates the CREATE TABLE of a table with the given columns. The columns of
	 * the primary key are NOT NULL; all the others accept null.
	 */
	public static String generateCreateTable(String qualifiedTable, List<ColumnSpec> columns, List<String> primaryKey) {
		StringBuilder sb = new StringBuilder("CREATE TABLE ").append(qualifiedTable).append(" (\n");

		List<String> pk = new ArrayList<>();

		if (primaryKey != null) {

			for (String c : primaryKey) {
				pk.add(stripQuotes(c).toLowerCase());
			}
		}

		for (int i = 0; i < columns.size(); i++) {
			ColumnSpec col = columns.get(i);

			sb.append("  ").append(quote(col.getName())).append(" ").append(col.getDefinition());
			sb.append(pk.contains(col.getName().toLowerCase()) ? " NOT NULL" : " NULL");

			if (i < columns.size() - 1 || !pk.isEmpty()) {
				sb.append(",");
			}

			sb.append("\n");
		}

		if (!pk.isEmpty()) {
			sb.append("  PRIMARY KEY (");

			for (int i = 0; i < primaryKey.size(); i++) {
				sb.append(i > 0 ? ", " : "").append(quote(primaryKey.get(i)));
			}

			sb.append(")\n");
		}

		sb.append(")");

		return sb.toString();
	}

	/**
	 * Rewrites the output of "SHOW CREATE TABLE" of the source table to create the
	 * local table with the given name. The foreign keys and the AUTO_INCREMENT
	 * counter are removed.
	 */
	public static String rewriteCreateTable(String showCreateTable, String qualifiedTable) {
		int open = showCreateTable.indexOf('(');
		String body;
		String[] lines;
		List<String> kept;
		String rewritten;

		if (open < 0) {
			throw new IllegalArgumentException("Not a CREATE TABLE statement: " + showCreateTable);
		}

		body = showCreateTable.substring(open);

		lines = body.split("\r?\n");

		kept = new ArrayList<>();

		for (String line : lines) {

			if (!FOREIGN_KEY_LINE.matcher(line).matches()) {
				kept.add(line);
			}
		}

		// Fix the comma of the last definition which can be left before the closing
		// parenthesis
		for (int i = 1; i < kept.size(); i++) {

			if (kept.get(i).trim().startsWith(")")) {
				String previous = kept.get(i - 1);
				String trimmed = previous.replaceAll("\\s+$", "");

				if (trimmed.endsWith(",")) {
					kept.set(i - 1, trimmed.substring(0, trimmed.length() - 1));
				}
			}
		}

		rewritten = String.join("\n", kept);

		rewritten = AUTO_INCREMENT_OPTION.matcher(rewritten).replaceAll("");

		return "CREATE TABLE " + qualifiedTable + " " + rewritten;
	}

	/**
	 * A column of a table to create from the metadata of a result set.
	 */
	public static class ColumnSpec {

		private final String name;

		private final String definition;

		public ColumnSpec(String name, String definition) {
			this.name = name;
			this.definition = definition;
		}

		public String getName() {
			return this.name;
		}

		public String getDefinition() {
			return this.definition;
		}
	}
}
