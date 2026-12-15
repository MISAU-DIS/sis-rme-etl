package org.openmrs.module.epts.etl.conf.external;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;

import org.openmrs.module.epts.etl.conf.types.ExternalDataSourceStructure;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;
import org.openmrs.module.epts.etl.external.ExternalDataSourceQueryParams;
import org.openmrs.module.epts.etl.external.ExternalDataSourceSqlNames;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * An external data source is data which is not visible from the source database
 * of the ETL (ex: data on the destination database or on another server). It is
 * declared once on the root of the EtlConfiguration ("externalDataSources")
 * and, when the process starts, it is copied (materialized) to a local table.
 * The ETL items then reference that table on plain SQL, like any other local
 * table, on any number of items.
 *
 * <pre>
 * "externalDataSources": [
 *   {
 *     "name": "dst_drug",
 *     "resource": { "connector": "migr-dst" },
 *     "query": "select drug_id, concept_id, name from drug where retired = 0",
 *     "materialization": {
 *       "table": "sesp_sisrme_drug",
 *       "primaryKey": ["drug_id"],
 *       "indexes": ["concept_id"]
 *     }
 *   }
 * ]
 * </pre>
 */
public class ExternalDataSourceConfiguration {

	private static final CommonUtilities utilities = CommonUtilities.getInstance();

	private String name;

	/**
	 * Where the external data is read from. Only JDBC connectors are supported for
	 * now.
	 */
	private ConnectorResourceConfiguration resource;

	/**
	 * The query which returns the external data. Exclusive with {@link #table}
	 */
	private String query;

	/**
	 * The external table to copy. Exclusive with {@link #query}
	 */
	private String table;

	private ExternalDataSourceMaterialization materialization;

	/**
	 * Restricts the external query to the keys found locally (see
	 * {@link ExternalDataSourceLocalKeys})
	 */
	private ExternalDataSourceLocalKeys localKeys;

	/**
	 * A SQL condition evaluated on the local database after the copy, over the
	 * copied rows (alias "ext"). The rows for which it is not true are removed
	 * before the local table is replaced. Ex: "exists (select 1 from person p where
	 * p.uuid = ext.uuid)"
	 */
	private String localFilter;

	private Boolean disabled;

	public String getName() {
		return this.name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public ConnectorResourceConfiguration getResource() {
		return this.resource;
	}

	public void setResource(ConnectorResourceConfiguration resource) {
		this.resource = resource;
	}

	public String getQuery() {
		return this.query;
	}

	public void setQuery(String query) {
		this.query = query;
	}

	public String getTable() {
		return this.table;
	}

	public void setTable(String table) {
		this.table = table;
	}

	public ExternalDataSourceMaterialization getMaterialization() {
		return this.materialization;
	}

	public void setMaterialization(ExternalDataSourceMaterialization materialization) {
		this.materialization = materialization;
	}

	public ExternalDataSourceLocalKeys getLocalKeys() {
		return this.localKeys;
	}

	public void setLocalKeys(ExternalDataSourceLocalKeys localKeys) {
		this.localKeys = localKeys;
	}

	public String getLocalFilter() {
		return this.localFilter;
	}

	public void setLocalFilter(String localFilter) {
		this.localFilter = localFilter;
	}

	public Boolean getDisabled() {
		return this.disabled;
	}

	public void setDisabled(Boolean disabled) {
		this.disabled = disabled;
	}

	@JsonIgnore
	public boolean isQuerySource() {
		return utilities.stringHasValue(this.query);
	}

	@JsonIgnore
	public boolean isTableSource() {
		return utilities.stringHasValue(this.table);
	}

	@JsonIgnore
	public String getSourceConnector() {
		return this.resource != null ? this.resource.getConnector() : null;
	}

	@JsonIgnore
	public boolean hasLocalKeys() {
		return this.localKeys != null;
	}

	@JsonIgnore
	public boolean hasLocalFilter() {
		return this.localFilter != null && !this.localFilter.trim().isEmpty();
	}

	@JsonIgnore
	public boolean mustBeIgnored() {
		return Boolean.TRUE.equals(this.disabled);
	}

	@JsonIgnore
	public ExternalDataSourceStructure resolveStructure() {

		if (this.materialization != null && this.materialization.getStructure() != null) {
			return this.materialization.getStructure();
		}

		return this.isTableSource() ? ExternalDataSourceStructure.COPY_SOURCE_TABLE
				: ExternalDataSourceStructure.FROM_RESULTSET;
	}

	/**
	 * @return the query executed on the external connector to read the data
	 */
	@JsonIgnore
	public String generateSelectQuery() {

		if (this.isQuerySource()) {
			return this.query;
		}

		return "SELECT * FROM " + ExternalDataSourceSqlNames.quoteQualified(this.table);
	}

	/**
	 * Validates this configuration.
	 *
	 * @return the list of issues found (empty when valid)
	 */
	public List<String> validate() {
		List<String> issues = new ArrayList<>();

		String id = "externalDataSource '" + (utilities.stringHasValue(this.name) ? this.name : "<no name>") + "': ";
		ExternalDataSourceStructure structure;

		if (!utilities.stringHasValue(this.name)) {
			issues.add(id + "the name is required");
		}

		if (this.resource == null || !utilities.stringHasValue(this.resource.getConnector())) {
			issues.add(id + "resource.connector is required");
		}

		if (this.isQuerySource() == this.isTableSource()) {
			issues.add(id + "exactly one of 'query' or 'table' must be defined");
		}

		if (this.isTableSource()) {
			checkIdentifier(id + "table", this.table, true, issues);
		}

		if (this.hasLocalKeys()) {

			if (!utilities.stringHasValue(this.localKeys.getQuery())) {
				issues.add(id + "localKeys.query is required");
			}

			if (!this.isQuerySource()) {
				issues.add(id + "localKeys requires a 'query' external data source");
			} else if (ExternalDataSourceQueryParams.extractParams(this.query).isEmpty()) {
				issues.add(id + "with localKeys the query must use at least one @column of the localKeys query"
						+ " (ex: where uuid in (@uuid))");
			}
		}

		if (this.localFilter != null && !this.hasLocalFilter()) {
			issues.add(id + "localFilter is empty");
		}

		if (this.materialization == null) {
			issues.add(id + "materialization is required");

			return issues;
		}

		if (!utilities.stringHasValue(this.materialization.getTable())) {
			issues.add(id + "materialization.table is required");
		} else {
			checkIdentifier(id + "materialization.table", this.materialization.getTable(), true, issues);
		}

		structure = this.resolveStructure();

		if (structure.isCopySourceTable()) {

			if (!this.isTableSource()) {
				issues.add(id + "structure COPY_SOURCE_TABLE requires a 'table' external data source");
			}

			if (utilities.listHasElement(this.materialization.getPrimaryKey())) {
				issues.add(id + "materialization.primaryKey is not allowed with COPY_SOURCE_TABLE"
						+ " (the primary key is copied from the source table)");
			}
		}

		if (this.materialization.getPrimaryKey() != null) {

			for (String col : this.materialization.getPrimaryKey()) {
				checkIdentifier(id + "materialization.primaryKey", col, false, issues);
			}
		}

		if (this.materialization.getIndexes() != null) {

			for (String index : this.materialization.getIndexes()) {
				List<String> cols = ExternalDataSourceSqlNames.parseIndexColumns(index);

				if (cols.isEmpty()) {
					issues.add(id + "materialization.indexes has an empty entry");
				}

				for (String col : cols) {
					checkIdentifier(id + "materialization.indexes", col, false, issues);
				}
			}
		}

		if (this.materialization.resolveRefreshStrategy().isMaxAge()
				&& (this.materialization.getMaxAgeSeconds() == null || this.materialization.getMaxAgeSeconds() <= 0)) {
			issues.add(id + "materialization.maxAgeSeconds (> 0) is required for the refreshStrategy MAX_AGE");
		}

		return issues;
	}

	/**
	 * A hash of everything that defines the content and the structure of the local
	 * table. When it changes the local table is reloaded whatever the refresh
	 * strategy.
	 */
	@JsonIgnore
	public String computeDefinitionHash() {
		StringBuilder sb = new StringBuilder();

		sb.append("connector=").append(this.getSourceConnector()).append('\n');
		sb.append("query=").append(normalize(this.query)).append('\n');
		sb.append("table=").append(normalize(this.table)).append('\n');
		sb.append("structure=").append(this.resolveStructure()).append('\n');

		if (this.hasLocalKeys()) {
			sb.append("localKeys.connector=").append(this.localKeys.getConnector()).append('\n');
			sb.append("localKeys.query=").append(normalize(this.localKeys.getQuery())).append('\n');
		}

		if (this.hasLocalFilter()) {
			sb.append("localFilter=").append(normalize(this.localFilter)).append('\n');
		}

		if (this.materialization != null) {
			sb.append("pk=").append(this.materialization.getPrimaryKey()).append('\n');
			sb.append("indexes=").append(this.materialization.getIndexes()).append('\n');
		}

		return sha256(sb.toString());
	}

	@Override
	public String toString() {
		return "ExternalDataSource[" + this.name + "]";
	}

	private static void checkIdentifier(String what, String value, boolean qualifiedAllowed, List<String> issues) {

		if (!ExternalDataSourceSqlNames.isValidIdentifier(value, qualifiedAllowed)) {
			issues.add(what + " has an invalid name: '" + value + "'");
		}
	}

	private static String normalize(String s) {
		return s == null ? "" : s.trim().replaceAll("\\s+", " ");
	}

	static String sha256(String value) {

		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));

			StringBuilder sb = new StringBuilder();

			for (byte b : hash) {
				sb.append(String.format("%02x", b));
			}

			return sb.toString();
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}
}
