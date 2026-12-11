package org.openmrs.module.epts.etl.conf.physical;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

/** Immutable description of an imported physical foreign key. */
public final class PhysicalForeignKeyMetadata {

	private final String name;
	private final String referencedCatalog;
	private final String referencedSchema;
	private final String referencedTable;
	private final List<PhysicalForeignKeyMapping> mappings;

	@JsonCreator
	public PhysicalForeignKeyMetadata(@JsonProperty("name") String name,
			@JsonProperty("referencedCatalog") String referencedCatalog,
			@JsonProperty("referencedSchema") String referencedSchema,
			@JsonProperty("referencedTable") String referencedTable,
			@JsonProperty("mappings") List<PhysicalForeignKeyMapping> mappings) {
		this.name = name;
		this.referencedCatalog = referencedCatalog;
		this.referencedSchema = referencedSchema;
		this.referencedTable = referencedTable;
		this.mappings = Collections.unmodifiableList(new ArrayList<>(mappings));
	}

	public String getName() {
		return this.name;
	}

	public String getReferencedCatalog() {
		return this.referencedCatalog;
	}

	public String getReferencedSchema() {
		return this.referencedSchema;
	}

	public String getReferencedTable() {
		return this.referencedTable;
	}

	public List<PhysicalForeignKeyMapping> getMappings() {
		return this.mappings;
	}

	@Override
	public boolean equals(Object object) {
		PhysicalForeignKeyMetadata other;

		if (this == object) {
			return true;
		}

		if (!(object instanceof PhysicalForeignKeyMetadata)) {
			return false;
		}
		other = (PhysicalForeignKeyMetadata) object;
		return Objects.equals(this.name, other.name) && Objects.equals(this.referencedCatalog, other.referencedCatalog)
				&& Objects.equals(this.referencedSchema, other.referencedSchema)
				&& Objects.equals(this.referencedTable, other.referencedTable)
				&& Objects.equals(this.mappings, other.mappings);
	}

	@Override
	public int hashCode() {
		return Objects.hash(this.name, this.referencedCatalog, this.referencedSchema, this.referencedTable,
				this.mappings);
	}

	@Override
	public String toString() {
		return "PhysicalForeignKeyMetadata{name='" + this.name + "', referencedCatalog='" + this.referencedCatalog
				+ "', referencedSchema='" + this.referencedSchema + "', referencedTable='" + this.referencedTable
				+ "', mappings=" + this.mappings + "}";
	}

	public static final class PhysicalForeignKeyMapping {
		private final String childColumn;
		private final String parentColumn;

		@JsonCreator
		public PhysicalForeignKeyMapping(@JsonProperty("childColumn") String childColumn,
				@JsonProperty("parentColumn") String parentColumn) {
			this.childColumn = childColumn;
			this.parentColumn = parentColumn;
		}

		public String getChildColumn() {
			return this.childColumn;
		}

		public String getParentColumn() {
			return this.parentColumn;
		}

		@Override
		public boolean equals(Object object) {
			PhysicalForeignKeyMapping other;

			if (this == object) {
				return true;
			}

			if (!(object instanceof PhysicalForeignKeyMapping)) {
				return false;
			}
			other = (PhysicalForeignKeyMapping) object;
			return Objects.equals(this.childColumn, other.childColumn)
					&& Objects.equals(this.parentColumn, other.parentColumn);
		}

		@Override
		public int hashCode() {
			return Objects.hash(this.childColumn, this.parentColumn);
		}

		@Override
		public String toString() {
			return "PhysicalForeignKeyMapping{childColumn='" + this.childColumn + "', parentColumn='"
					+ this.parentColumn + "'}";
		}
	}
}
