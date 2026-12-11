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

	public EtlSourceConfiguration() {
	}

	public EtlSourceConfiguration(EtlItemConfiguration parentItem) {
		this.parentItem = parentItem;
	}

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

	private List<JsonDataSource> extraJsonDataSource;

	private List<JsonRecordDataSourceConfiguration> extraJsonRecordDataSource;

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

	@com.fasterxml.jackson.annotation.JsonProperty(value = "name", access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
	public void setName(String name) {
		flatResource().setName(name);
	}

	@com.fasterxml.jackson.annotation.JsonProperty(value = "alias", access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
	public void setAlias(String alias) {
		flatResource().setAlias(alias);
	}

	@com.fasterxml.jackson.annotation.JsonProperty(value = "connectorProperties", access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
	public void setConnectorProperties(java.util.Map<String, Object> properties) {
		flatResource().setProperties(properties);
	}

	@com.fasterxml.jackson.annotation.JsonProperty(value = "layout", access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
	public void setLayout(JsonRecordLayout layout) {
		flatResource().setLayout(layout);
	}

	@com.fasterxml.jackson.annotation.JsonProperty(value = "recordPath", access = com.fasterxml.jackson.annotation.JsonProperty.Access.WRITE_ONLY)
	public void setRecordPath(String path) {
		flatResource().setRecordPath(path);
	}

	private SourceResourceConfiguration flatResource() {

		if (nestedResourceConfigured) {
			throw new EtlConfException("Do not mix source.resource with root resource fields");
		}
		flatResourceConfigured = true;

		if (resource == null) {
			resource = new SourceResourceConfiguration();
			resource.setConnector(connector);
			connector = null;
		}
		return resource;
	}

	public ActionOnEtlIssue getMissingRequiredObjectBehavior() {
		return missingRequiredObjectBehavior;
	}

	public void setMissingRequiredObjectBehavior(ActionOnEtlIssue missingRequiredObjectBehavior) {
		this.missingRequiredObjectBehavior = missingRequiredObjectBehavior;
	}

	public ActionOnEtlIssue missingRequiredObjectBehavior() {

		if (processingPolicy != null && processingPolicy.getMissingRequiredObjectBehavior() != null) {
			return processingPolicy.getMissingRequiredObjectBehavior();
		}

		if (missingRequiredObjectBehavior != null) {
			return missingRequiredObjectBehavior;
		}
		return primaryDataSource instanceof JdbcTablePrimaryDataSourceConfiguration
				? ((JdbcTablePrimaryDataSourceConfiguration) primaryDataSource).getMissingRequiredObjectBehavior()
				: null;
	}

	public String getConnector() {
		return flatResourceConfigured && resource != null ? resource.getConnector() : connector;
	}

	public void setConnector(String connector) {

		if (flatResourceConfigured) {
			resource.setConnector(connector);
		} else {
			this.connector = connector;
		}
	}

	public SourceResourceConfiguration getResource() {
		return resource;
	}

	public void setResource(SourceResourceConfiguration resource) {

		if (resource != null && flatResourceConfigured) {
			throw new EtlConfException("Do not mix source.resource with root resource fields");
		}
		nestedResourceConfigured = resource != null;
		this.resource = resource;
	}

	public JdbcTablePrimaryDataSourceConfiguration getTableDataSource() {
		return tableDataSource;
	}

	public void setTableDataSource(JdbcTablePrimaryDataSourceConfiguration tableDataSource) {
		this.tableDataSource = tableDataSource;
	}

	public JsonPrimaryDataSourceConfiguration getJsonDataSource() {
		return jsonDataSource;
	}

	public void setJsonDataSource(JsonPrimaryDataSourceConfiguration jsonDataSource) {
		this.jsonDataSource = jsonDataSource;
	}

	public CsvPrimaryDataSourceConfiguration getCsvDataSource() {
		return csvDataSource;
	}

	public void setCsvDataSource(CsvPrimaryDataSourceConfiguration csvDataSource) {
		this.csvDataSource = csvDataSource;
	}

	public List<TableDataSourceConfig> getExtraTableDataSource() {
		return extraTableDataSource;
	}

	public void setExtraTableDataSource(List<TableDataSourceConfig> extraTableDataSource) {
		this.extraTableDataSource = extraTableDataSource;
	}

	public List<QueryDataSourceConfig> getExtraQueryDataSource() {
		return extraQueryDataSource;
	}

	public void setExtraQueryDataSource(List<QueryDataSourceConfig> extraQueryDataSource) {
		this.extraQueryDataSource = extraQueryDataSource;
	}

	public List<TransformableDataSource> getExtraObjectDataSource() {
		return extraObjectDataSource;
	}

	public void setExtraObjectDataSource(List<TransformableDataSource> extraObjectDataSource) {
		this.extraObjectDataSource = extraObjectDataSource;
	}

	public List<JsonDataSource> getExtraJsonDataSource() {
		return extraJsonDataSource;
	}

	public void setExtraJsonDataSource(List<JsonDataSource> extraJsonDataSource) {
		this.extraJsonDataSource = extraJsonDataSource;
	}

	public List<JsonRecordDataSourceConfiguration> getExtraJsonRecordDataSource() {
		return extraJsonRecordDataSource == null ? java.util.Collections.<JsonRecordDataSourceConfiguration>emptyList()
				: extraJsonRecordDataSource;
	}

	public void setExtraJsonRecordDataSource(List<JsonRecordDataSourceConfiguration> extraJsonRecordDataSource) {
		this.extraJsonRecordDataSource = extraJsonRecordDataSource;
	}

	public SourceProcessingPolicy getProcessingPolicy() {
		return processingPolicy;
	}

	public void setProcessingPolicy(SourceProcessingPolicy processingPolicy) {
		this.processingPolicy = processingPolicy;
	}

	@JsonIgnore
	public PrimaryDataSourceConfiguration getPrimaryDataSource() {

		if (primaryDataSource == null) {
			throw new IllegalStateException("Primary data source has not been resolved; initialize source first");
		}
		return primaryDataSource;
	}

	@JsonIgnore
	public ConnectorResource getResolvedResource() {
		return resolvedResource;
	}

	@JsonIgnore
	public void setResolvedResource(ConnectorResource resolvedResource) {
		this.resolvedResource = resolvedResource;
	}

	public void initialize(EtlItemConfiguration parentItem) {

		if (isInitialized()) {
			return;
		}

		this.parentItem = parentItem;

		tryToLoadFromTemplate();
		applyIncludes();
		resolvePrimaryDataSource();
		primaryDataSource.setEtlSide(EtlSide.SRC);
		markAsInitialized();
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
		additional.setEtlSide(EtlSide.SRC);
		additional.setRelatedPrimaryDataSource(primaryDataSource);
		Connection connection = null;
		org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection ownedConnection = null;

		try {

			if (additional instanceof AbstractTableConfiguration) {
				ownedConnection = additional.openConnection(additional);
				connection = ownedConnection;
			}
			additional.init(primaryDataSource, parentItem.getRelatedEtlSchemaObject(), connection, null);

			if (ownedConnection != null) {
				ownedConnection.markAsSuccessifullyTerminated();
			}
		} finally {

			if (ownedConnection != null) {
				ownedConnection.finalizeConnection(additional);
			}
		}

		TableConfiguration table = additional.retrieveRelatedTableConf();

		if (table != null) {

			if (table.hasAlias()) {
				table.setUsingManualDefinedAlias(true);
				getRelatedEtlConf().tryToAddToBusyTableAliasName(table.getTableAlias());
			} else {
				table.tryToGenerateTableAlias(getRelatedEtlConf());
			}

			getRelatedEtlConf().addConfiguredTable((AbstractTableConfiguration) additional);
		}
	}

	public synchronized void fullLoad() throws DBException {

		if (fullLoaded) {
			return;
		}

		this.initializeDataSources();

		this.primaryDataSource.fullLoad();

		this.loadAdditionalDataSources(null);

		if (this.primaryDataSource instanceof JdbcTablePrimaryDataSourceConfiguration) {
			this.loadEtlFields((JdbcTablePrimaryDataSourceConfiguration) primaryDataSource);
		}

		this.fullLoaded = true;
	}

	private void loadAdditionalDataSources(EtlDatabaseObject schemaInfo) throws DBException {

		if (!hasAdditionalDataSource()) {
			return;
		}

		JdbcTablePrimaryDataSourceConfiguration jdbcSource = primaryDataSource instanceof JdbcTablePrimaryDataSourceConfiguration
				? (JdbcTablePrimaryDataSourceConfiguration) primaryDataSource
				: null;

		if (hasExtraTableDataSourceConfig()) {

			for (TableDataSourceConfig table : extraTableDataSource) {
				TableConfiguration loaded = jdbcSource == null ? null
						: jdbcSource.findFullConfiguredConfInAllRelatedTable(table.getFullTableName(),
								new ArrayList<>());

				table.tryToGenerateTableAlias(getRelatedEtlConf());

				if (loaded != null) {
					table.clone(loaded, primaryDataSource, null, null);
				} else {
					table.fullLoad();
				}

				table.setRelatedPrimaryDataSource(primaryDataSource);

				if (table.useSharedPKKey()) {
					table.getSharedKeyRefInfo(null).tryToGenerateTableAlias(getRelatedEtlConf());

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

		if (hasExtraQueryDataSourceConfig()) {

			for (QueryDataSourceConfig query : extraQueryDataSource) {
				query.setRelatedPrimaryDataSource(primaryDataSource);
				query.fullLoad();
			}
		}

		if (hasExtraObjectDataSourceConfig()) {

			for (TransformableDataSource dataSource : extraObjectDataSource) {
				dataSource.setRelatedPrimaryDataSource(primaryDataSource);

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

		if (hasExtraJsonSourceConfig()) {

			for (JsonDataSource dataSource : extraJsonDataSource) {
				dataSource.setRelatedPrimaryDataSource(primaryDataSource);
				dataSource.fullLoad();
			}
		}

		if (hasExtraJsonRecordDataSourceConfig()) {

			for (JsonRecordDataSourceConfiguration dataSource : getExtraJsonRecordDataSource()) {
				dataSource.setRelatedPrimaryDataSource(primaryDataSource);
				dataSource.fullLoad();
			}
		}
	}

	private void loadEtlFields(JdbcTablePrimaryDataSourceConfiguration jdbcSource) {
		jdbcSource.setEtlFields(new ArrayList<>());

		boolean preserveOriginalNames = !hasAdditionalDataSource() && !jdbcSource.hasAuxExtractTable();

		jdbcSource.loadOwnFieldsToEtlFields(jdbcSource.getEtlFields(), preserveOriginalNames);

		if (!preserveOriginalNames) {

			for (EtlDataSource dataSource : getAvailableAdditionalDataSources()) {
				dataSource.loadOwnFieldsToEtlFields(jdbcSource.getEtlFields(), false);
			}
		}
	}

	@JsonIgnore
	public List<EtlAdditionalDataSource> getAvailableAdditionalDataSources() {
		List<EtlAdditionalDataSource> dataSources = new ArrayList<>();

		if (primaryDataSource instanceof JdbcTablePrimaryDataSourceConfiguration) {
			JdbcTablePrimaryDataSourceConfiguration jdbcSource = (JdbcTablePrimaryDataSourceConfiguration) primaryDataSource;

			if (jdbcSource.useSharedPKKey() && jdbcSource.isFullLoaded()) {
				dataSources.add((EtlAdditionalDataSource) jdbcSource.getSharedKeyRefInfo(null));
			}
		}

		if (hasExtraJsonSourceConfig()) {

			for (JsonDataSource jsonSource : extraJsonDataSource) {
				dataSources.add(jsonSource.getOutputDataSource());

				if (jsonSource.getOutputDataSource().hasParents()) {
					dataSources.addAll(jsonSource.getOutputDataSource().getParentOutputDataSource());
				}
			}
		}

		if (hasExtraTableDataSourceConfig()) {
			dataSources.addAll(extraTableDataSource);
		}

		if (hasExtraQueryDataSourceConfig()) {
			dataSources.addAll(extraQueryDataSource);
		}

		if (hasExtraObjectDataSourceConfig()) {
			dataSources.addAll(extraObjectDataSource);
		}

		if (hasExtraJsonRecordDataSourceConfig()) {
			dataSources.addAll(getExtraJsonRecordDataSource());
		}

		if (parentItem instanceof EtlChildItemConfiguration) {
			EtlItemConfiguration parent = ((EtlChildItemConfiguration) parentItem).getParentItemConf();

			if (parent != null && parent.getSource() != null) {
				dataSources.addAll(parent.getSource().getAvailableAdditionalDataSources());
			}
		}

		return dataSources;
	}

	@JsonIgnore
	public List<EtlAdditionalDataSource> getConfiguredAdditionalDataSources() {
		List<EtlAdditionalDataSource> configured = new ArrayList<>();

		if (hasExtraTableDataSourceConfig()) {
			configured.addAll(extraTableDataSource);
		}

		if (hasExtraQueryDataSourceConfig()) {
			configured.addAll(extraQueryDataSource);
		}

		if (hasExtraObjectDataSourceConfig()) {
			configured.addAll(extraObjectDataSource);
		}

		if (hasExtraJsonSourceConfig()) {
			configured.addAll(extraJsonDataSource);
		}

		if (hasExtraJsonRecordDataSourceConfig()) {
			configured.addAll(getExtraJsonRecordDataSource());
		}
		return configured;
	}

	public boolean hasExtraJsonRecordDataSourceConfig() {
		return utilities.listHasElement(extraJsonRecordDataSource);
	}

	public boolean hasExtraTableDataSourceConfig() {
		return utilities.listHasElement(extraTableDataSource);
	}

	public boolean hasExtraQueryDataSourceConfig() {
		return utilities.listHasElement(extraQueryDataSource);
	}

	public boolean hasExtraObjectDataSourceConfig() {
		return utilities.listHasElement(extraObjectDataSource);
	}

	public boolean hasExtraJsonSourceConfig() {
		return utilities.listHasElement(extraJsonDataSource);
	}

	public boolean hasAdditionalDataSource() {
		return utilities.listHasElement(getConfiguredAdditionalDataSources());
	}

	@JsonIgnore
	public boolean isFullLoaded() {
		return fullLoaded;
	}

	public List<Field> generateAllAvailableFields() {
		List<Field> fields = new ArrayList<>();

		if (primaryDataSource.getFields() != null) {
			fields.addAll(primaryDataSource.getFields());
		}

		for (TableDataSourceConfig table : hasExtraTableDataSourceConfig() ? extraTableDataSource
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
		add(configured, names, "tableDataSource", tableDataSource);
		add(configured, names, "jsonDataSource", jsonDataSource);
		add(configured, names, "csvDataSource", csvDataSource);

		if (configured.size() != 1) {
			throw new EtlConfException(
					"source must define exactly one of [tableDataSource, jsonDataSource, csvDataSource]; configured: "
							+ names);
		}
		PrimaryDataSourceConfiguration resolvedPrimary = configured.get(0);
		validatePrimaryDataSource(resolvedPrimary);
		applyResourceNameToTableDataSource(resolvedPrimary);
		this.primaryDataSource = resolvedPrimary;
		this.primaryDataSource.setParentSource(this);
	}

	/**
	 * Like the destinations, a tableDataSource without an explicit tableName takes
	 * the table name (and alias) from the source resource (source.name/alias).
	 */
	private void applyResourceNameToTableDataSource(PrimaryDataSourceConfiguration resolvedPrimary) {

		if (resolvedPrimary != tableDataSource || resource == null || !utilities.stringHasValue(resource.getName())) {
			return;
		}

		if (!utilities.stringHasValue(tableDataSource.getTableName())) {
			tableDataSource.setTableName(resource.getName());
		}

		if (!utilities.stringHasValue(tableDataSource.getTableAlias())
				&& utilities.stringHasValue(resource.getAlias())) {
			tableDataSource.setTableAlias(resource.getAlias());
		}
	}

	private void validatePrimaryDataSource(PrimaryDataSourceConfiguration resolvedPrimary) {

		if (resolvedPrimary == tableDataSource && tableDataSource.getResource() != null) {
			throw new EtlConfException(
					"source.tableDataSource.resource is not allowed; configure source.resource instead");
		}

		if (resource != null && utilities.stringHasValue(resource.getConnector())) {

			if (!flatResourceConfigured && utilities.stringHasValue(connector)
					&& !connector.equals(resource.getConnector())) {
				throw new EtlConfException("source.connector differs from source.resource.connector");
			}

			if (!flatResourceConfigured) {
				connector = resource.getConnector();
			}
		}

		if (resolvedPrimary != tableDataSource && resource == null) {
			throw new EtlConfException("source.resource is required for non-JDBC primary data sources");
		}

		if (resolvedPrimary != tableDataSource && !utilities.stringHasValue(resolvedPrimary.getName())) {
			throw new EtlConfException("The logical primary data source name is required");
		}

		if (resource != null && !utilities.stringHasValue(resource.getName())) {
			throw new EtlConfException("source.resource.name is required");
		}

		if (resolvedPrimary != tableDataSource
				&& (resolvedPrimary.getFields() == null || resolvedPrimary.getFields().isEmpty())) {
			throw new EtlConfException("source."
					+ (resolvedPrimary == jsonDataSource ? "jsonDataSource" : "csvDataSource") + ".fields is required");
		}

		if (resolvedPrimary == jsonDataSource) {
			validateJsonDataSources();
		}
	}

	private void validateJsonDataSources() {
		String recordPath = resource.normalizedRecordPath();

		if (!"/".equals(recordPath) && !recordPath.startsWith("/")) {
			throw new EtlConfException("source.resource.recordPath must use JSON Pointer syntax");
		}
		Set<String> names = new java.util.HashSet<>();
		names.add(jsonDataSource.getName().trim().toLowerCase(java.util.Locale.ROOT));

		for (JsonRecordDataSourceConfiguration extra : getExtraJsonRecordDataSource()) {

			if (extra == null || !utilities.stringHasValue(extra.getName())) {
				throw new EtlConfException("Every extraJsonRecordDataSource must have a name");
			}

			if (!names.add(extra.getName().trim().toLowerCase(java.util.Locale.ROOT))) {
				throw new EtlConfException("Duplicated JSON data source name '" + extra.getName() + "'");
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
	public EtlConfiguration getRelatedEtlConf() {
		return parentItem == null ? null : parentItem.getRelatedEtlConf();
	}

	@Override
	public EtlDataConfiguration getParentConf() {
		return parentItem;
	}

	@Override
	public void tryToReplacePlaceholders(EtlDatabaseObject schemaInfoSrc) {
	}
}
