package org.openmrs.module.epts.etl.conf.external;

import java.util.List;

import org.openmrs.module.epts.etl.conf.types.ExternalDataSourceRefreshMode;
import org.openmrs.module.epts.etl.conf.types.ExternalDataSourceRefreshStrategy;
import org.openmrs.module.epts.etl.conf.types.ExternalDataSourceStructure;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * Defines where and how an external data source is copied (materialized) on a
 * local database, so the ETL items can reference it on plain SQL as any other
 * local table.
 */
public class ExternalDataSourceMaterialization {

	public static final int DEFAULT_BATCH_SIZE = 1000;

	/**
	 * The JDBC connector where the local table is created. When omitted the source
	 * connection of the ETL (srcConnInfo / defaultSourceConnector) is used.
	 */
	private String connector;

	/**
	 * The local table. May be qualified with the schema (ex:
	 * ${etlMgtDb}.ext_dst_person). When not qualified the schema of the connector
	 * is used.
	 */
	private String table;

	private ExternalDataSourceStructure structure;

	/**
	 * The primary key of the local table (only for
	 * {@link ExternalDataSourceStructure#FROM_RESULTSET})
	 */
	private List<String> primaryKey;

	/**
	 * The indexes to create on the local table. Each entry is a comma separated
	 * list of columns. Ex: ["concept_id", "name, voided"]
	 */
	private List<String> indexes;

	private Integer batchSize;

	private ExternalDataSourceRefreshStrategy refreshStrategy;

	private Integer maxAgeSeconds;

	private ExternalDataSourceRefreshMode refreshMode;

	/**
	 * When true the local table is dropped when the process finishes
	 */
	private Boolean dropOnFinish;

	public String getConnector() {
		return this.connector;
	}

	public void setConnector(String connector) {
		this.connector = connector;
	}

	public String getTable() {
		return this.table;
	}

	public void setTable(String table) {
		this.table = table;
	}

	public ExternalDataSourceStructure getStructure() {
		return this.structure;
	}

	public void setStructure(ExternalDataSourceStructure structure) {
		this.structure = structure;
	}

	public List<String> getPrimaryKey() {
		return this.primaryKey;
	}

	public void setPrimaryKey(List<String> primaryKey) {
		this.primaryKey = primaryKey;
	}

	public List<String> getIndexes() {
		return this.indexes;
	}

	public void setIndexes(List<String> indexes) {
		this.indexes = indexes;
	}

	public Integer getBatchSize() {
		return this.batchSize;
	}

	public void setBatchSize(Integer batchSize) {
		this.batchSize = batchSize;
	}

	public ExternalDataSourceRefreshStrategy getRefreshStrategy() {
		return this.refreshStrategy;
	}

	public void setRefreshStrategy(ExternalDataSourceRefreshStrategy refreshStrategy) {
		this.refreshStrategy = refreshStrategy;
	}

	public Integer getMaxAgeSeconds() {
		return this.maxAgeSeconds;
	}

	public void setMaxAgeSeconds(Integer maxAgeSeconds) {
		this.maxAgeSeconds = maxAgeSeconds;
	}

	public ExternalDataSourceRefreshMode getRefreshMode() {
		return this.refreshMode;
	}

	public void setRefreshMode(ExternalDataSourceRefreshMode refreshMode) {
		this.refreshMode = refreshMode;
	}

	public Boolean getDropOnFinish() {
		return this.dropOnFinish;
	}

	public void setDropOnFinish(Boolean dropOnFinish) {
		this.dropOnFinish = dropOnFinish;
	}

	@JsonIgnore
	public boolean mustDropOnFinish() {
		return Boolean.TRUE.equals(this.dropOnFinish);
	}

	@JsonIgnore
	public int resolveBatchSize() {
		return this.batchSize != null && this.batchSize > 0 ? this.batchSize : DEFAULT_BATCH_SIZE;
	}

	@JsonIgnore
	public ExternalDataSourceRefreshStrategy resolveRefreshStrategy() {
		return this.refreshStrategy != null ? this.refreshStrategy : ExternalDataSourceRefreshStrategy.ON_PROCESS_START;
	}

	@JsonIgnore
	public ExternalDataSourceRefreshMode resolveRefreshMode() {
		return this.refreshMode != null ? this.refreshMode : ExternalDataSourceRefreshMode.FULL;
	}
}
