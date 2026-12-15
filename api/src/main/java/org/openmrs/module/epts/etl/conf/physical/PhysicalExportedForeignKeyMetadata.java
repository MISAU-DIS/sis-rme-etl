package org.openmrs.module.epts.etl.conf.physical;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

/** Immutable description of a foreign key exported to a child table. */
public final class PhysicalExportedForeignKeyMetadata {

	private final String name;
	private final String childCatalog;
	private final String childSchema;
	private final String childTable;
	private final List<PhysicalForeignKeyMetadata.PhysicalForeignKeyMapping> mappings;

	@JsonCreator
	public PhysicalExportedForeignKeyMetadata(@JsonProperty("name") String name,
			@JsonProperty("childCatalog") String childCatalog, @JsonProperty("childSchema") String childSchema,
			@JsonProperty("childTable") String childTable,
			@JsonProperty("mappings") List<PhysicalForeignKeyMetadata.PhysicalForeignKeyMapping> mappings) {
		this.name = name;
		this.childCatalog = childCatalog;
		this.childSchema = childSchema;
		this.childTable = childTable;
		this.mappings = mappings == null ? Collections.emptyList()
				: Collections.unmodifiableList(new ArrayList<>(mappings));
	}

	public String getName() {
		return this.name;
	}

	public String getChildCatalog() {
		return this.childCatalog;
	}

	public String getChildSchema() {
		return this.childSchema;
	}

	public String getChildTable() {
		return this.childTable;
	}

	public List<PhysicalForeignKeyMetadata.PhysicalForeignKeyMapping> getMappings() {
		return this.mappings;
	}

	@Override
	public boolean equals(Object object) {
		PhysicalExportedForeignKeyMetadata other;

		if (this == object) {
			return true;
		}

		if (!(object instanceof PhysicalExportedForeignKeyMetadata)) {
			return false;
		}
		other = (PhysicalExportedForeignKeyMetadata) object;
		return Objects.equals(this.name, other.name) && Objects.equals(this.childCatalog, other.childCatalog)
				&& Objects.equals(this.childSchema, other.childSchema)
				&& Objects.equals(this.childTable, other.childTable) && Objects.equals(this.mappings, other.mappings);
	}

	@Override
	public int hashCode() {
		return Objects.hash(this.name, this.childCatalog, this.childSchema, this.childTable, this.mappings);
	}

	@Override
	public String toString() {
		return "PhysicalExportedForeignKeyMetadata{name='" + this.name + "', childCatalog='" + this.childCatalog
				+ "', childSchema='" + this.childSchema + "', childTable='" + this.childTable + "', mappings="
				+ this.mappings + "}";
	}
}
