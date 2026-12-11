package org.openmrs.module.epts.etl.conf.physical;

import java.util.Objects;

/**
 * Runtime cache identity for a physical table. Connection details intentionally
 * remain here and must not be used as the identity of persisted metadata; use
 * {@link PhysicalTableKey} for generated artifacts.
 */
public final class PhysicalTableIdentity {

	private final String connectionUrl;
	private final String databaseUser;
	private final String catalog;
	private final String schema;
	private final String tableName;

	public PhysicalTableIdentity(String connectionUrl, String databaseUser, String catalog, String schema,
			String tableName) {
		this.connectionUrl = normalize(connectionUrl);
		this.databaseUser = normalize(databaseUser);
		this.catalog = normalize(catalog);
		this.schema = normalize(schema);
		this.tableName = normalize(tableName);
	}

	public String getConnectionUrl() {
		return this.connectionUrl;
	}

	public String getDatabaseUser() {
		return this.databaseUser;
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

	public PhysicalTableKey toPersistentKey(String logicalDatabaseId, String databaseDialect) {
		return new PhysicalTableKey(logicalDatabaseId, databaseDialect, this.catalog, this.schema, this.tableName);
	}

	@Override
	public int hashCode() {
		return Objects.hash(this.connectionUrl, this.databaseUser, this.catalog, this.schema, this.tableName);
	}

	@Override
	public boolean equals(Object obj) {
		PhysicalTableIdentity other;

		if (this == obj) {
			return true;
		}

		if (!(obj instanceof PhysicalTableIdentity)) {
			return false;
		}
		other = (PhysicalTableIdentity) obj;

		return Objects.equals(this.connectionUrl, other.connectionUrl)
				&& Objects.equals(this.databaseUser, other.databaseUser) && Objects.equals(this.catalog, other.catalog)
				&& Objects.equals(this.schema, other.schema) && Objects.equals(this.tableName, other.tableName);
	}

	@Override
	public String toString() {
		return this.connectionUrl + "|" + this.databaseUser + "|" + this.catalog + "|" + this.schema + "."
				+ this.tableName;
	}

	private static String normalize(String value) {
		return value == null ? "" : value.trim();
	}
}
