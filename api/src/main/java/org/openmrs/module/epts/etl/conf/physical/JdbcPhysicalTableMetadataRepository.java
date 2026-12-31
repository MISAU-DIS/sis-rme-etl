package org.openmrs.module.epts.etl.conf.physical;

import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.utilities.db.DBUtilities;
import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseMetadataReader;
import org.openmrs.module.epts.etl.utilities.db.dialect.ForeignKeyColumn;
import org.openmrs.module.epts.etl.utilities.db.dialect.ForeignKeyColumn.TableReference;

/** Live-schema repository backed exclusively by JDBC DatabaseMetaData. */
public final class JdbcPhysicalTableMetadataRepository implements PhysicalTableMetadataRepository {

	private final Connection connection;

	public JdbcPhysicalTableMetadataRepository(Connection connection) {
		this.connection = connection;
	}

	@Override
	public Optional<PhysicalTableMetadata> find(PhysicalTableKey key) throws IOException {

		try {
			List<PhysicalColumnMetadata> columns;
			PhysicalKeyMetadata primaryKey;
			List<PhysicalKeyMetadata> uniqueKeys;
			List<PhysicalForeignKeyMetadata> foreignKeys;
			List<PhysicalExportedForeignKeyMetadata> exportedForeignKeys;

			if (!DBUtilities.isTableExists(key.getSchema(), key.getTableName(), this.connection)) {
				return Optional.empty();
			}
			columns = this.columns(key);
			primaryKey = this.primaryKey(key, columns);
			uniqueKeys = this.uniqueKeys(key, columns, primaryKey);
			foreignKeys = this.importedForeignKeys(key);
			exportedForeignKeys = this.findExportedForeignKeys(key);
			return Optional.of(
					new PhysicalTableMetadata(key, columns, primaryKey, uniqueKeys, foreignKeys, exportedForeignKeys));
		} catch (Exception exception) {
			throw new IOException("Could not load JDBC schema metadata for " + key, exception);
		}
	}

	private List<PhysicalColumnMetadata> columns(PhysicalTableKey key) throws Exception {
		List<Field> fields = DBUtilities.getTableFields(key.getTableName(), key.getSchema(), this.connection);
		List<PhysicalColumnMetadata> columns = new ArrayList<>(fields.size());

		for (Field field : fields)
			columns.add(PhysicalColumnMetadata.fromField(field));
		return columns;
	}

	private PhysicalKeyMetadata primaryKey(PhysicalTableKey key, List<PhysicalColumnMetadata> columns)
			throws SQLException {
		Map<String, List<String>> primaryKey = this.reader().readPrimaryKey(key.getSchema(), key.getTableName());

		for (Map.Entry<String, List<String>> definition : primaryKey.entrySet()) {
			return this.key(definition, columns);
		}

		return null;
	}

	private List<PhysicalKeyMetadata> uniqueKeys(PhysicalTableKey key, List<PhysicalColumnMetadata> columns,
			PhysicalKeyMetadata primaryKey) throws SQLException {
		List<PhysicalKeyMetadata> keys = new ArrayList<>();
		Set<String> columnNames = new HashSet<>();
		Map<String, List<String>> indexes;

		for (PhysicalColumnMetadata column : columns) {
			columnNames.add(column.getName());
		}

		indexes = this.reader().readUniqueIndexes(key.getSchema(), key.getTableName(), columnNames);

		for (Map.Entry<String, List<String>> index : indexes.entrySet()) {
			PhysicalKeyMetadata candidate = this.key(index, columns);

			if (primaryKey == null || !primaryKey.getColumns().equals(candidate.getColumns())) {
				keys.add(candidate);
			}
		}

		return keys;
	}

	private PhysicalKeyMetadata key(Map.Entry<String, List<String>> definition, List<PhysicalColumnMetadata> columns) {
		List<PhysicalKeyMetadata.PhysicalKeyColumnMetadata> keyColumns = new ArrayList<>();

		for (String column : definition.getValue()) {
			keyColumns.add(new PhysicalKeyMetadata.PhysicalKeyColumnMetadata(column, this.dataType(columns, column)));
		}

		return new PhysicalKeyMetadata(definition.getKey(), keyColumns, false);
	}

	private List<PhysicalForeignKeyMetadata> importedForeignKeys(PhysicalTableKey key) throws SQLException {
		Map<String, ForeignKeyBuilder> builders = new LinkedHashMap<>();
		List<PhysicalForeignKeyMetadata> keys;

		for (ForeignKeyColumn column : this.reader().readImportedKeys(key.getSchema(), key.getTableName())) {
			TableReference parent = column.getParentTable();
			String name = column.getKeyName();
			ForeignKeyBuilder builder = builders.computeIfAbsent(name == null ? parent.getName() : name,
					ignored -> new ForeignKeyBuilder(name, parent));

			builder.mappings.add(new PhysicalForeignKeyMetadata.PhysicalForeignKeyMapping(column.getChildColumn(),
					column.getParentColumn()));
		}

		keys = new ArrayList<>(builders.size());

		for (ForeignKeyBuilder builder : builders.values()) {
			keys.add(new PhysicalForeignKeyMetadata(builder.name, builder.table.getCatalog(),
					builder.table.getReportedSchema(), builder.table.getName(), builder.mappings));
		}

		return keys;
	}

	/** Loads relationships in which this table is the referenced parent. */
	public List<PhysicalExportedForeignKeyMetadata> findExportedForeignKeys(PhysicalTableKey key) throws SQLException {
		Map<String, ForeignKeyBuilder> builders = new LinkedHashMap<>();
		List<PhysicalExportedForeignKeyMetadata> keys;

		for (ForeignKeyColumn column : this.reader().readExportedKeys(key.getSchema(), key.getTableName())) {
			TableReference child = column.getChildTable();
			String name = column.getKeyName();
			ForeignKeyBuilder builder = builders.computeIfAbsent(name == null ? child.getName() : name,
					ignored -> new ForeignKeyBuilder(name, child));

			builder.mappings.add(new PhysicalForeignKeyMetadata.PhysicalForeignKeyMapping(column.getChildColumn(),
					column.getParentColumn()));
		}

		keys = new ArrayList<>(builders.size());

		for (ForeignKeyBuilder builder : builders.values()) {
			keys.add(new PhysicalExportedForeignKeyMetadata(builder.name, builder.table.getCatalog(),
					builder.table.getReportedSchema(), builder.table.getName(), builder.mappings));
		}

		return keys;
	}

	private String dataType(List<PhysicalColumnMetadata> columns, String columnName) {

		for (PhysicalColumnMetadata column : columns) {

			if (column.getName().equalsIgnoreCase(columnName)) {
				return column.getDataType();
			}
		}
		return null;
	}

	private DatabaseMetadataReader reader() throws SQLException {
		return new DatabaseMetadataReader(this.connection);
	}

	/**
	 * Collects the columns of a foreign key and the table on its other side
	 */
	private static final class ForeignKeyBuilder {
		private final String name;

		private final TableReference table;

		private final List<PhysicalForeignKeyMetadata.PhysicalForeignKeyMapping> mappings = new ArrayList<>();

		private ForeignKeyBuilder(String name, TableReference table) {
			this.name = name;
			this.table = table;
		}
	}
}
