package org.openmrs.module.epts.etl.conf.types;

/**
 * Defines whether the extra data sources (extraQueryDataSource,
 * extraTableDataSource, etc.) and the destinations applyCondition are
 * considered when the total of records to process is calculated
 * (table_operation_progress_info.total_records).
 */
public enum ExtraDataSourcesCountMode {
	// @formatter:off
	/**
	 * The extra data sources are ignored on the count. Only the main extraction query is counted.
	 * This is the default behavior.
	 */
	IGNORE,
	/**
	 * Each required extra data source which can be translated to SQL (extraTableDataSource with join
	 * fields and extraQueryDataSource whose parameters are fields of the main source) and which is on
	 * the same database server of the main source is added to the count query as an EXISTS condition.
	 * The others are not considered and a warning is logged.
	 */
	SQL,
	/**
	 * Each candidate record is evaluated as on the transformation: a record is counted if no required
	 * extra data source returns empty and at least one enabled destination has its applyCondition
	 * satisfied. Works with any connector (including other database servers), but runs one query per
	 * record and data source.
	 */
	EVALUATE;
	// @formatter:on

	public boolean isIgnore() {
		return this == IGNORE;
	}

	public boolean isSql() {
		return this == SQL;
	}

	public boolean isEvaluate() {
		return this == EVALUATE;
	}

	/**
	 * Resolves the effective mode: the item value overrides the operation value.
	 * Defaults to {@link #IGNORE}.
	 */
	public static ExtraDataSourcesCountMode resolve(ExtraDataSourcesCountMode itemMode,
			ExtraDataSourcesCountMode operationMode) {

		return resolve(itemMode, operationMode, null);
	}

	/**
	 * Resolves the effective mode: the item value overrides the operation value,
	 * which overrides the configuration (process) value. Defaults to
	 * {@link #IGNORE}.
	 */
	public static ExtraDataSourcesCountMode resolve(ExtraDataSourcesCountMode itemMode,
			ExtraDataSourcesCountMode operationMode, ExtraDataSourcesCountMode configurationMode) {

		if (itemMode != null) {
			return itemMode;
		}

		if (operationMode != null) {
			return operationMode;
		}

		return configurationMode != null ? configurationMode : IGNORE;
	}
}
