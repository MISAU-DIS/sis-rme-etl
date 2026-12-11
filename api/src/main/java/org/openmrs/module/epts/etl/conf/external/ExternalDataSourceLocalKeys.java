package org.openmrs.module.epts.etl.conf.external;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * Restricts the data read from an external data source to the keys found
 * locally. The local query returns the keys; they are read in batches and each
 * batch is sent to the external query, where each "@column" (a column of the
 * local query) is replaced by the list of the values of the batch.
 *
 * <pre>
 * "localKeys": { "query": "select distinct uuid from person", "batchSize": 1000 },
 * "query": "select person_id, uuid from person where uuid in (@uuid)"
 * </pre>
 */
public class ExternalDataSourceLocalKeys {

	public static final int DEFAULT_BATCH_SIZE = 1000;

	/**
	 * The JDBC connector where the local query runs. When omitted the connector of
	 * the materialization is used.
	 */
	private String connector;

	private String query;

	private Integer batchSize;

	public String getConnector() {
		return this.connector;
	}

	public void setConnector(String connector) {
		this.connector = connector;
	}

	public String getQuery() {
		return this.query;
	}

	public void setQuery(String query) {
		this.query = query;
	}

	public Integer getBatchSize() {
		return this.batchSize;
	}

	public void setBatchSize(Integer batchSize) {
		this.batchSize = batchSize;
	}

	@JsonIgnore
	public int resolveBatchSize() {
		return this.batchSize != null && this.batchSize > 0 ? this.batchSize : DEFAULT_BATCH_SIZE;
	}
}
