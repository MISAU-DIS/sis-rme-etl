package org.openmrs.module.epts.etl.conf.physical;

import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Stable identity used by generated/persisted metadata. Unlike
 * {@link PhysicalTableIdentity}, it contains no connection URL or database
 * user.
 */
public final class PhysicalTableKey {

	private final String logicalDatabaseId;
	private final String databaseDialect;
	private final String catalog;
	private final String schema;
	private final String tableName;

	@JsonCreator
	public PhysicalTableKey(@JsonProperty("logicalDatabaseId") String logicalDatabaseId,
			@JsonProperty("databaseDialect") String databaseDialect, @JsonProperty("catalog") String catalog,
			@JsonProperty("schema") String schema, @JsonProperty("tableName") String tableName) {
		this.logicalDatabaseId = normalize(logicalDatabaseId);
		this.databaseDialect = normalize(databaseDialect);
		this.catalog = normalize(catalog);
		this.schema = normalize(schema);
		this.tableName = normalize(tableName);
	}

	public String getLogicalDatabaseId() {
		return this.logicalDatabaseId;
	}

	public String getDatabaseDialect() {
		return this.databaseDialect;
	}

	public String getCatalog() {
		return this.catalog;
	}

	public String getSchema() {
		return this.schema;
	}

	public String getTableName() {
		return this.tableName;
	}

	@Override
	public boolean equals(Object object) {
		PhysicalTableKey other;

		if (this == object) {
			return true;
		}

		if (!(object instanceof PhysicalTableKey)) {
			return false;
		}
		other = (PhysicalTableKey) object;
		return Objects.equals(this.logicalDatabaseId, other.logicalDatabaseId)
				&& Objects.equals(this.databaseDialect, other.databaseDialect)
				&& Objects.equals(this.catalog, other.catalog) && Objects.equals(this.schema, other.schema)
				&& Objects.equals(this.tableName, other.tableName);
	}

	@Override
	public int hashCode() {
		return Objects.hash(this.logicalDatabaseId, this.databaseDialect, this.catalog, this.schema, this.tableName);
	}

	@Override
	public String toString() {
		return this.logicalDatabaseId + "|" + this.databaseDialect + "|" + this.catalog + "|" + this.schema + "."
				+ this.tableName;
	}

	private static String normalize(String value) {
		return value == null ? "" : value.trim();
	}
}
