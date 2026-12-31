package org.openmrs.module.epts.etl.utilities.db.dialect;

/**
 * One column of a foreign key, with the names as the ETL knows them
 */
public final class ForeignKeyColumn {

	private final String keyName;

	private final TableReference parentTable;

	private final String parentColumn;

	private final TableReference childTable;

	private final String childColumn;

	ForeignKeyColumn(String keyName, TableReference parentTable, String parentColumn, TableReference childTable,
			String childColumn) {
		this.keyName = keyName;
		this.parentTable = parentTable;
		this.parentColumn = parentColumn;
		this.childTable = childTable;
		this.childColumn = childColumn;
	}

	public String getKeyName() {
		return this.keyName;
	}

	public TableReference getParentTable() {
		return this.parentTable;
	}

	public String getParentColumn() {
		return this.parentColumn;
	}

	public TableReference getChildTable() {
		return this.childTable;
	}

	public String getChildColumn() {
		return this.childColumn;
	}

	public static final class TableReference {

		private final String catalog;

		private final String schema;

		private final String name;

		TableReference(String catalog, String schema, String name) {
			this.catalog = catalog;
			this.schema = schema;
			this.name = name;
		}

		public String getCatalog() {
			return this.catalog;
		}

		/**
		 * @return the schema. In MySQL it is the name of the database.
		 */
		public String getSchema() {
			return this.schema == null || this.schema.isEmpty() ? this.catalog : this.schema;
		}

		public String getName() {
			return this.name;
		}

		/**
		 * @return the schema as reported by the driver, which is empty in MySQL
		 */
		public String getReportedSchema() {
			return this.schema;
		}
	}
}
