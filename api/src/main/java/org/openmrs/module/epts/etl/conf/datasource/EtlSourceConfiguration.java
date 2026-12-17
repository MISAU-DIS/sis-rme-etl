package org.openmrs.module.epts.etl.conf.datasource;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.openmrs.module.epts.etl.conf.AbstractEtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.AbstractTableConfiguration;
import org.openmrs.module.epts.etl.conf.EtlChildItemConfiguration;
import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.EtlItemConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlAdditionalDataSource;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataSource;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.utilities.db.SQLUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * Connector-neutral aggregate for one ETL item's source. Its primary source is
 * inferred from exactly one configured variant.
 */
public class EtlSourceConfiguration extends AbstractEtlDataConfiguration {

	private String connector;

	private SourceResourceConfiguration resource;

	private transient boolean flatResourceConfigured;

	private transient boolean nestedResourceConfigured;

	private JdbcTablePrimaryDataSourceConfiguration tableDataSource;

	private JsonPrimaryDataSourceConfiguration jsonDataSource;

	private CsvPrimaryDataSourceConfiguration csvDataSource;

	private List<TableDataSourceConfig> extraTableDataSource;

	private List<QueryDataSourceConfig> extraQueryDataSource;

	private List<TransformableDataSource> extraObjectDataSource;

	private List<JsonRecordDataSourceConfiguration> extraJsonRecordDataSource;

	private List<CsvRecordDataSourceConfiguration> extraCsvDataSource;

	private ExpansionSourceConfiguration expansion;

	private SourceProcessingPolicy processingPolicy;

	@JsonIgnore
	private transient PrimaryDataSourceConfiguration primaryDataSource;

	@JsonIgnore
	private transient ConnectorResource resolvedResource;

	@JsonIgnore
	private transient EtlItemConfiguration parentItem;

	@JsonIgnore
	private transient boolean dataSourcesInitialized;

	@JsonIgnore
	private transient boolean fullLoaded;

	private ActionOnEtlIssue missingRequiredObjectBehavior;

	public EtlSourceConfiguration() {
	}

	public EtlSourceConfiguration(EtlItemConfiguration parentItem) {
		this.parentItem = parentItem;
	}

	public String getConnector() {
		return this.flatResourceConfigured && this.resource != null ? this.resource.getConnector() : this.connector;
	}

	public void setConnector(String connector) {

		if (this.flatResourceConfigured) {
			this.resource.setConnector(connector);
		} else {
			this.connector = connector;
		}
	}

	public SourceResourceConfiguration getResource() {
		return this.resource;
	}

	public void setResource(SourceResourceConfiguration resource) {

		if (resource != null && this.flatResourceConfigured) {
			throw new EtlConfException("Do not mix source.resource with root resource fields");
		}
		this.nestedResourceConfigured = resource != null;
		this.resource = resource;
	}

	public JdbcTablePrimaryDataSourceConfiguration getTableDataSource() {
		return this.tableDataSource;
	}

	public void setTableDataSource(JdbcTablePrimaryDataSourceConfiguration tableDataSource) {
		this.tableDataSource = tableDataSource;
	}

	public JsonPrimaryDataSourceConfiguration getJsonDataSource() {
		return this.jsonDataSource;
	}

	public void setJsonDataSource(JsonPrimaryDataSourceConfiguration jsonDataSource) {
		this.jsonDataSource = jsonDataSource;
	}

	public CsvPrimaryDataSourceConfiguration getCsvDataSource() {
		return this.csvDataSource;
	}

	public void setCsvDataSource(CsvPrimaryDataSourceConfiguration csvDataSource) {
		this.csvDataSource = csvDataSource;
	}

	public List<TableDataSourceConfig> getExtraTableDataSource() {
		return this.extraTableDataSource;
	}

	public void setExtraTableDataSource(List<TableDataSourceConfig> extraTableDataSource) {
		this.extraTableDataSource = extraTableDataSource;
	}

	public List<QueryDataSourceConfig> getExtraQueryDataSource() {
		return this.extraQueryDataSource;
	}

	public void setExtraQueryDataSource(List<QueryDataSourceConfig> extraQueryDataSource) {
		this.extraQueryDataSource = extraQueryDataSource;
	}

	public List<TransformableDataSource> getExtraObjectDataSource() {
		return this.extraObjectDataSource;
	}

	public void setExtraObjectDataSource(List<TransformableDataSource> extraObjectDataSource) {
		this.extraObjectDataSource = extraObjectDataSource;
	}

	public List<JsonRecordDataSourceConfiguration> getExtraJsonRecordDataSource() {
		return this.extraJsonRecordDataSource == null
				? java.util.Collections.<JsonRecordDataSourceConfiguration>emptyList()
				: this.extraJsonRecordDataSource;
	}

	public void setExtraJsonRecordDataSource(List<JsonRecordDataSourceConfiguration> extraJsonRecordDataSource) {
		this.extraJsonRecordDataSource = extraJsonRecordDataSource;
	}

	public List<CsvRecordDataSourceConfiguration> getExtraCsvDataSource() {
		return this.extraCsvDataSource;
	}

	public void setExtraCsvDataSource(List<CsvRecordDataSourceConfiguration> extraCsvDataSource) {
		this.extraCsvDataSource = extraCsvDataSource;
	}

	public ExpansionSourceConfiguration getExpansion() {
		return this.expansion;
	}

	public void setExpansion(ExpansionSourceConfiguration expansion) {
		this.expansion = expansion;
	}

	public SourceProcessingPolicy getProcessingPolicy() {
		return this.processingPolicy;
	}

	public void setProcessingPolicy(SourceProcessingPolicy processingPolicy) {
		this.processingPolicy = processingPolicy;
	}

	@JsonIgnore
	public PrimaryDataSourceConfiguration getPrimaryDataSource() {

		if (this.primaryDataSource == null) {
			throw new IllegalStateException("Primary data source has not been resolved; initialize source first");
		}
		return this.primaryDataSource;
	}

	@JsonIgnore
	public ConnectorResource getResolvedResource() {
		return this.resolvedResource;
	}

	@JsonIgnore
	public void setResolvedResource(ConnectorResource resolvedResource) {
		this.resolvedResource = resolvedResource;
	}

	@JsonIgnore
	public boolean isFullLoaded() {
		return this.fullLoaded;
	}

	public ActionOnEtlIssue getMissingRequiredObjectBehavior() {
		return this.missingRequiredObjectBehavior;
	}

	public void setMissingRequiredObjectBehavior(ActionOnEtlIssue missingRequiredObjectBehavior) {
		this.missingRequiredObjectBehavior = missingRequiredObjectBehavior;
	}

	@com.fasterxml.jackson.annotation.JsonProperty(value = "name", access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
	public void setName(String name) {
		this.flatResource().setName(name);
	}

	@com.fasterxml.jackson.annotation.JsonProperty(value = "alias", access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
	public void setAlias(String alias) {
		this.flatResource().setAlias(alias);
	}

	@com.fasterxml.jackson.annotation.JsonProperty(value = "connectorProperties", access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
	public void setConnectorProperties(java.util.Map<String, Object> properties) {
		this.flatResource().setProperties(properties);
	}

	@com.fasterxml.jackson.annotation.JsonProperty(value = "layout", access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
	public void setLayout(JsonRecordLayout layout) {
		this.flatResource().setLayout(layout);
	}

	@com.fasterxml.jackson.annotation.JsonProperty(value = "recordPath", access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
	public void setRecordPath(String path) {
		this.flatResource().setRecordPath(path);
	}

	@Override
	public EtlConfiguration getRelatedEtlConf() {
		return this.parentItem == null ? null : this.parentItem.getRelatedEtlConf();
	}

	@Override
	public EtlDataConfiguration getParentConf() {
		return this.parentItem;
	}

	private SourceResourceConfiguration flatResource() {

		if (this.nestedResourceConfigured) {
			throw new EtlConfException("Do not mix source.resource with root resource fields");
		}
		this.flatResourceConfigured = true;

		if (this.resource == null) {
			this.resource = new SourceResourceConfiguration();
			this.resource.setConnector(this.connector);
			this.connector = null;
		}
		return this.resource;
	}

	public ActionOnEtlIssue missingRequiredObjectBehavior() {

		if (this.processingPolicy != null && this.processingPolicy.getMissingRequiredObjectBehavior() != null) {
			return this.processingPolicy.getMissingRequiredObjectBehavior();
		}

		if (this.missingRequiredObjectBehavior != null) {
			return this.missingRequiredObjectBehavior;
		}
		return this.primaryDataSource instanceof JdbcTablePrimaryDataSourceConfiguration
				? ((JdbcTablePrimaryDataSourceConfiguration) this.primaryDataSource).getMissingRequiredObjectBehavior()
				: null;
	}

	public void initialize(EtlItemConfiguration parentItem) {

		if (super.isInitialized()) {
			return;
		}

		this.parentItem = parentItem;

		this.tryToLoadFromTemplate();
		this.applyIncludes();
		this.resolvePrimaryDataSource();
		this.primaryDataSource.setEtlSide(EtlSide.SRC);
		super.markAsInitialized();
	}

	public synchronized void initializeDataSources() throws DBException {

		if (this.dataSourcesInitialized) {
			return;
		}

		if (!this.isInitialized()) {
			throw new IllegalStateException("SourceConfiguration must be structurally initialized first");
		}

		if (this.primaryDataSource instanceof JdbcTablePrimaryDataSourceConfiguration) {
			JdbcTablePrimaryDataSourceConfiguration jdbcSource = (JdbcTablePrimaryDataSourceConfiguration) this.primaryDataSource;

			if (!jdbcSource.doNotUseAsDatasource()) {
				org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection connection = jdbcSource
						.openConnection(jdbcSource);

				try {
					jdbcSource.init(this.parentItem, connection, null);
					connection.markAsSuccessifullyTerminated();
				} finally {
					connection.finalizeConnection(jdbcSource);
				}

				this.getRelatedEtlConf().addConfiguredTable(jdbcSource);
			}
		}

		for (EtlAdditionalDataSource additional : this.getConfiguredAdditionalDataSources()) {
			this.initAdditionalDataSource(additional);
		}

		this.dataSourcesInitialized = true;
	}

	private void initAdditionalDataSource(EtlAdditionalDataSource additional) throws DBException {
		Connection connection = null;
		org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection ownedConnection = null;
		TableConfiguration table;

		additional.setEtlSide(EtlSide.SRC);
		additional.setRelatedPrimaryDataSource(this.primaryDataSource);

		try {

			if (additional instanceof AbstractTableConfiguration) {
				ownedConnection = additional.openConnection(additional);
				connection = ownedConnection;
			}
			additional.init(this.primaryDataSource, this.parentItem.getRelatedEtlSchemaObject(), connection, null);

			if (ownedConnection != null) {
				ownedConnection.markAsSuccessifullyTerminated();
			}
		} finally {

			if (ownedConnection != null) {
				ownedConnection.finalizeConnection(additional);
			}
		}

		table = additional.retrieveRelatedTableConf();

		if (table != null) {

			if (table.hasAlias()) {
				table.setUsingManualDefinedAlias(true);
				this.getRelatedEtlConf().tryToAddToBusyTableAliasName(table.getTableAlias());
			} else {
				table.tryToGenerateTableAlias(this.getRelatedEtlConf());
			}

			this.getRelatedEtlConf().addConfiguredTable((AbstractTableConfiguration) additional);
		}
	}

	public synchronized void fullLoad() throws DBException {

		if (this.fullLoaded) {
			return;
		}

		this.initializeDataSources();

		this.primaryDataSource.fullLoad();

		this.loadAdditionalDataSources(null);

		if (this.primaryDataSource instanceof JdbcTablePrimaryDataSourceConfiguration) {
			this.loadEtlFields((JdbcTablePrimaryDataSourceConfiguration) this.primaryDataSource);
		}

		if (this.hasExpansion()) {
			this.expansion.prepare(this, this.parentItem);
		}

		this.fullLoaded = true;
	}

	private void loadAdditionalDataSources(EtlDatabaseObject schemaInfo) throws DBException {

		JdbcTablePrimaryDataSourceConfiguration jdbcSource;

		if (!this.hasAdditionalDataSource()) {
			return;
		}

		jdbcSource = this.primaryDataSource instanceof JdbcTablePrimaryDataSourceConfiguration
				? (JdbcTablePrimaryDataSourceConfiguration) this.primaryDataSource
				: null;

		if (this.hasExtraTableDataSourceConfig()) {

			for (TableDataSourceConfig table : this.extraTableDataSource) {
				TableConfiguration loaded = jdbcSource == null ? null
						: jdbcSource.findFullConfiguredConfInAllRelatedTable(table.getFullTableName(),
								new ArrayList<>());

				table.tryToGenerateTableAlias(this.getRelatedEtlConf());

				if (loaded != null) {
					table.clone(loaded, this.primaryDataSource, null, null);
				} else {
					table.fullLoad();
				}

				table.setRelatedPrimaryDataSource(this.primaryDataSource);

				if (table.useSharedPKKey()) {
					table.getSharedKeyRefInfo(null).tryToGenerateTableAlias(this.getRelatedEtlConf());

					loaded = jdbcSource == null ? null
							: jdbcSource.findFullConfiguredConfInAllRelatedTable(
									table.getSharedKeyRefInfo(null).getFullTableName(), new ArrayList<>());

					if (loaded != null) {
						table.getSharedKeyRefInfo(null).clone(loaded, jdbcSource, null, null);
					} else {
						table.getSharedKeyRefInfo(null).fullLoad();
					}
				}
			}
		}

		if (this.hasExtraQueryDataSourceConfig()) {

			for (QueryDataSourceConfig query : this.extraQueryDataSource) {
				query.setRelatedPrimaryDataSource(this.primaryDataSource);
				query.fullLoad();
			}
		}

		if (this.hasExtraObjectDataSourceConfig()) {

			for (TransformableDataSource dataSource : this.extraObjectDataSource) {
				dataSource.setRelatedPrimaryDataSource(this.primaryDataSource);

				if (dataSource.hasObjectFields()) {

					for (DataSourceField field : dataSource.getObjectFields()) {
						field.setName(SQLUtilities.tryToReplaceParamsInQuery(field.getName().toString(), schemaInfo));

						if (field.hasValue() && schemaInfo != null) {
							field.setValue(
									SQLUtilities.tryToReplaceParamsInQuery(field.getValue().toString(), schemaInfo));
						}
					}
				}

				dataSource.fullLoad();
			}
		}

		if (this.hasExtraJsonRecordDataSourceConfig()) {

			for (JsonRecordDataSourceConfiguration dataSource : this.getExtraJsonRecordDataSource()) {
				dataSource.setRelatedPrimaryDataSource(this.primaryDataSource);
				dataSource.fullLoad();
			}
		}

		if (this.hasExtraCsvDataSourceConfig()) {

			for (CsvRecordDataSourceConfiguration dataSource : this.extraCsvDataSource) {
				dataSource.setRelatedPrimaryDataSource(this.primaryDataSource);
				dataSource.fullLoad();
			}
		}
	}

	private void loadEtlFields(JdbcTablePrimaryDataSourceConfiguration jdbcSource) {
		boolean preserveOriginalNames;

		jdbcSource.setEtlFields(new ArrayList<>());

		preserveOriginalNames = !this.hasAdditionalDataSource() && !jdbcSource.hasAuxExtractTable();

		jdbcSource.loadOwnFieldsToEtlFields(jdbcSource.getEtlFields(), preserveOriginalNames);

		if (!preserveOriginalNames) {

			for (EtlDataSource dataSource : this.getAvailableAdditionalDataSources()) {
				dataSource.loadOwnFieldsToEtlFields(jdbcSource.getEtlFields(), false);
			}
		}
	}

	@JsonIgnore
	public List<EtlAdditionalDataSource> getAvailableAdditionalDataSources() {
		List<EtlAdditionalDataSource> dataSources = new ArrayList<>();

		if (this.primaryDataSource instanceof JdbcTablePrimaryDataSourceConfiguration) {
			JdbcTablePrimaryDataSourceConfiguration jdbcSource = (JdbcTablePrimaryDataSourceConfiguration) this.primaryDataSource;

			if (jdbcSource.useSharedPKKey() && jdbcSource.isFullLoaded()) {
				dataSources.add((EtlAdditionalDataSource) jdbcSource.getSharedKeyRefInfo(null));
			}
		}

		// JSON record data sources come first: the other extra data sources usually depend on them, never the
		// opposite
		if (this.hasExtraJsonRecordDataSourceConfig()) {
			dataSources.addAll(this.getExtraJsonRecordDataSource());
		}

		// CSV data sources only depend on records already available (the main record and the JSON records)
		if (this.hasExtraCsvDataSourceConfig()) {
			dataSources.addAll(this.extraCsvDataSource);
		}

		if (this.hasExtraTableDataSourceConfig()) {
			dataSources.addAll(this.extraTableDataSource);
		}

		if (this.hasExtraQueryDataSourceConfig()) {
			dataSources.addAll(this.extraQueryDataSource);
		}

		if (this.hasExtraObjectDataSourceConfig()) {
			dataSources.addAll(this.extraObjectDataSource);
		}

		if (this.parentItem instanceof EtlChildItemConfiguration) {
			EtlItemConfiguration parent = ((EtlChildItemConfiguration) this.parentItem).getParentItemConf();

			if (parent != null && parent.getSource() != null) {
				dataSources.addAll(parent.getSource().getAvailableAdditionalDataSources());
			}
		}

		return dataSources;
	}

	@JsonIgnore
	public List<EtlAdditionalDataSource> getConfiguredAdditionalDataSources() {
		List<EtlAdditionalDataSource> configured = new ArrayList<>();

		if (this.hasExtraTableDataSourceConfig()) {
			configured.addAll(this.extraTableDataSource);
		}

		if (this.hasExtraQueryDataSourceConfig()) {
			configured.addAll(this.extraQueryDataSource);
		}

		if (this.hasExtraObjectDataSourceConfig()) {
			configured.addAll(this.extraObjectDataSource);
		}

		if (this.hasExtraJsonRecordDataSourceConfig()) {
			configured.addAll(this.getExtraJsonRecordDataSource());
		}

		if (this.hasExtraCsvDataSourceConfig()) {
			configured.addAll(this.extraCsvDataSource);
		}
		return configured;
	}

	public boolean hasExpansion() {
		return this.expansion != null;
	}

	public boolean hasExtraJsonRecordDataSourceConfig() {
		return utilities.listHasElement(this.extraJsonRecordDataSource);
	}

	public boolean hasExtraCsvDataSourceConfig() {
		return utilities.listHasElement(this.extraCsvDataSource);
	}

	public boolean hasExtraTableDataSourceConfig() {
		return utilities.listHasElement(this.extraTableDataSource);
	}

	public boolean hasExtraQueryDataSourceConfig() {
		return utilities.listHasElement(this.extraQueryDataSource);
	}

	public boolean hasExtraObjectDataSourceConfig() {
		return utilities.listHasElement(this.extraObjectDataSource);
	}

	public boolean hasAdditionalDataSource() {
		return utilities.listHasElement(this.getConfiguredAdditionalDataSources());
	}

	public List<Field> generateAllAvailableFields() {
		List<Field> fields = new ArrayList<>();

		if (this.primaryDataSource.getFields() != null) {
			fields.addAll(this.primaryDataSource.getFields());
		}

		for (TableDataSourceConfig table : this.hasExtraTableDataSourceConfig() ? this.extraTableDataSource
				: java.util.Collections.<TableDataSourceConfig>emptyList()) {

			for (Field field : table.getFields()) {

				if (!fields.contains(field)) {
					fields.add(field);
				}
			}
		}
		return fields;
	}

	private void resolvePrimaryDataSource() {
		List<PrimaryDataSourceConfiguration> configured = new ArrayList<>();
		List<String> names = new ArrayList<>();
		PrimaryDataSourceConfiguration resolvedPrimary;

		this.add(configured, names, "tableDataSource", this.tableDataSource);
		this.add(configured, names, "jsonDataSource", this.jsonDataSource);
		this.add(configured, names, "csvDataSource", this.csvDataSource);

		if (configured.size() != 1) {
			throw new EtlConfException(
					"source must define exactly one of [tableDataSource, jsonDataSource, csvDataSource]; configured: "
							+ names);
		}
		resolvedPrimary = configured.get(0);
		this.validatePrimaryDataSource(resolvedPrimary);
		this.applyResourceNameToTableDataSource(resolvedPrimary);
		this.primaryDataSource = resolvedPrimary;
		this.primaryDataSource.setParentSource(this);
	}

	/**
	 * Like the destinations, a tableDataSource without an explicit tableName takes
	 * the table name (and alias) from the source resource (source.name/alias).
	 */
	private void applyResourceNameToTableDataSource(PrimaryDataSourceConfiguration resolvedPrimary) {

		if (resolvedPrimary != this.tableDataSource || this.resource == null
				|| !utilities.stringHasValue(this.resource.getName())) {
			return;
		}

		if (!utilities.stringHasValue(this.tableDataSource.getTableName())) {
			this.tableDataSource.setTableName(this.resource.getName());
		}

		if (!utilities.stringHasValue(this.tableDataSource.getTableAlias())
				&& utilities.stringHasValue(this.resource.getAlias())) {
			this.tableDataSource.setTableAlias(this.resource.getAlias());
		}
	}

	private void validatePrimaryDataSource(PrimaryDataSourceConfiguration resolvedPrimary) {

		if (resolvedPrimary == this.tableDataSource && this.tableDataSource.getResource() != null) {
			throw new EtlConfException(
					"source.tableDataSource.resource is not allowed; configure source.resource instead");
		}

		if (this.resource != null && utilities.stringHasValue(this.resource.getConnector())) {

			if (!this.flatResourceConfigured && utilities.stringHasValue(this.connector)
					&& !this.connector.equals(this.resource.getConnector())) {
				throw new EtlConfException("source.connector differs from source.resource.connector");
			}

			if (!this.flatResourceConfigured) {
				this.connector = this.resource.getConnector();
			}
		}

		if (resolvedPrimary != this.tableDataSource && this.resource == null) {
			throw new EtlConfException("source.resource is required for non-JDBC primary data sources");
		}

		if (resolvedPrimary != this.tableDataSource && !utilities.stringHasValue(resolvedPrimary.getName())) {
			throw new EtlConfException("The logical primary data source name is required");
		}

		if (this.resource != null && !utilities.stringHasValue(this.resource.getName())) {
			throw new EtlConfException("source.resource.name is required");
		}

		if (resolvedPrimary != this.tableDataSource
				&& (resolvedPrimary.getFields() == null || resolvedPrimary.getFields().isEmpty())) {
			throw new EtlConfException(
					"source." + (resolvedPrimary == this.jsonDataSource ? "jsonDataSource" : "csvDataSource")
							+ ".fields is required");
		}

		if (resolvedPrimary == this.jsonDataSource) {
			this.validateJsonDataSources();
		}
	}

	private void validateJsonDataSources() {
		String recordPath = this.resource.normalizedRecordPath();
		Set<String> names;

		if (!"/".equals(recordPath) && !recordPath.startsWith("/")) {
			throw new EtlConfException("source.resource.recordPath must use JSON Pointer syntax");
		}
		names = new java.util.HashSet<>();
		names.add(this.jsonDataSource.getName().trim().toLowerCase(java.util.Locale.ROOT));

		for (JsonRecordDataSourceConfiguration extra : this.getExtraJsonRecordDataSource()) {

			if (extra == null || !utilities.stringHasValue(extra.getName())) {
				throw new EtlConfException("Every extraJsonRecordDataSource must have a name");
			}

			if (!names.add(extra.getName().trim().toLowerCase(java.util.Locale.ROOT))) {
				throw new EtlConfException("Duplicated JSON data source name '" + extra.getName() + "'");
			}

			if (extra.hasPayload()) {
				continue;
			}

			if (!utilities.stringHasValue(extra.getPath()) || "/".equals(extra.getPath().trim())
					|| !extra.getPath().trim().startsWith("/")) {
				throw new EtlConfException("extraJsonRecordDataSource '" + extra.getName()
						+ "' must define a child path using JSON Pointer syntax");
			}

			if (extra.getFields() == null || extra.getFields().isEmpty()) {
				throw new EtlConfException("extraJsonRecordDataSource '" + extra.getName() + "' must define fields");
			}
		}
	}

	private void add(List<PrimaryDataSourceConfiguration> configured, List<String> names, String name,
			PrimaryDataSourceConfiguration candidate) {

		if (candidate != null) {
			configured.add(candidate);
			names.add(name);
		}
	}

	@Override
	public void tryToReplacePlaceholders(EtlDatabaseObject schemaInfoSrc) {
	}
}
