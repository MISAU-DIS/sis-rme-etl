package org.openmrs.module.epts.etl.utilities.db.dialect;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

import org.openmrs.module.epts.etl.utilities.db.dialect.ForeignKeyColumn.TableReference;

/**
 * Reads the keys of a table from the catalog of the database. All the names are
 * returned as the ETL knows them.
 */
public final class DatabaseMetadataReader {

	private static final Pattern NOT_NULL_FILTER = Pattern
			.compile("(?i)[(\\s]*\\S+ is not null[)\\s]*(and[(\\s]*\\S+ is not null[)\\s]*)*");

	private final Connection connection;

	private final DatabaseDialect dialect;

	public DatabaseMetadataReader(Connection connection) throws SQLException {
		this.connection = connection;
		this.dialect = DatabaseDialects.of(connection);
	}

	/**
	 * @return the name of the primary key and its columns, in the order they are
	 *         defined on the key. Empty if the table has no primary key
	 */
	public Map<String, List<String>> readPrimaryKey(String schema, String tableName) throws SQLException {
		Map<Short, String> columns = new TreeMap<>();
		Map<String, List<String>> primaryKey = new LinkedHashMap<>();
		String keyName = null;

		try (ResultSet result = this.connection.getMetaData().getPrimaryKeys(this.catalog(schema),
				this.dialect.getMetadataSchema(schema), this.dialect.toStoredName(tableName))) {

			while (result.next()) {
				columns.put(result.getShort("KEY_SEQ"), this.name(result, "COLUMN_NAME"));

				keyName = this.name(result, "PK_NAME");
			}
		}

		if (!columns.isEmpty()) {
			primaryKey.put(keyName, new ArrayList<>(columns.values()));
		}

		return primaryKey;
	}

	public List<ForeignKeyColumn> readImportedKeys(String schema, String tableName) throws SQLException {

		try (ResultSet result = this.connection.getMetaData().getImportedKeys(this.catalog(schema),
				this.dialect.getMetadataSchema(schema), this.dialect.toStoredName(tableName))) {
			return this.readForeignKeys(result);
		}
	}

	public List<ForeignKeyColumn> readExportedKeys(String schema, String tableName) throws SQLException {

		try (ResultSet result = this.connection.getMetaData().getExportedKeys(this.catalog(schema),
				this.dialect.getMetadataSchema(schema), this.dialect.toStoredName(tableName))) {
			return this.readForeignKeys(result);
		}
	}

	/**
	 * Reads the unique indexes, including the primary key. The indexes on
	 * expressions or limited to some records are ignored because they do not
	 * identify a record by the values of its columns.
	 *
	 * @param tableColumns the columns of the table
	 * @return the columns of each index
	 */
	public Map<String, List<String>> readUniqueIndexes(String schema, String tableName, Collection<String> tableColumns)
			throws SQLException {
		Map<String, List<String>> indexes = new LinkedHashMap<>();
		Set<String> ignoredIndexes = new HashSet<>();

		try (ResultSet result = this.connection.getMetaData().getIndexInfo(this.catalog(schema),
				this.dialect.getMetadataSchema(schema), this.dialect.toStoredName(tableName), true, true)) {

			while (result.next()) {
				String indexName = this.name(result, "INDEX_NAME");
				String columnName = this.name(result, "COLUMN_NAME");
				String filter = result.getString("FILTER_CONDITION");

				if (indexName == null) {
					// Statistics of the table
					continue;
				}

				if (!tableColumns.contains(columnName) || !isUniqueWhenFilled(filter)) {
					ignoredIndexes.add(indexName);
				}

				indexes.computeIfAbsent(indexName, name -> new ArrayList<>()).add(columnName);
			}
		}

		indexes.keySet().removeAll(ignoredIndexes);

		return indexes;
	}

	private List<ForeignKeyColumn> readForeignKeys(ResultSet result) throws SQLException {
		List<ForeignKeyColumn> columns = new ArrayList<>();

		while (result.next()) {
			TableReference parent = this.table(result, "PKTABLE");
			TableReference child = this.table(result, "FKTABLE");

			columns.add(new ForeignKeyColumn(this.name(result, "FK_NAME"), parent, this.name(result, "PKCOLUMN_NAME"),
					child, this.name(result, "FKCOLUMN_NAME")));
		}

		return columns;
	}

	private TableReference table(ResultSet result, String prefix) throws SQLException {
		return new TableReference(this.name(result, prefix + "_CAT"), this.name(result, prefix + "_SCHEM"),
				this.name(result, prefix + "_NAME"));
	}

	private String name(ResultSet result, String column) throws SQLException {
		return this.dialect.toEtlName(result.getString(column));
	}

	private String catalog(String schema) throws SQLException {
		return this.dialect.getMetadataCatalog(schema, this.connection);
	}

	/**
	 * An index which only ignores the records without value works as the unique
	 * keys of the other engines
	 */
	private static boolean isUniqueWhenFilled(String filter) {
		return filter == null || filter.isEmpty() || NOT_NULL_FILTER.matcher(filter).matches();
	}
}
