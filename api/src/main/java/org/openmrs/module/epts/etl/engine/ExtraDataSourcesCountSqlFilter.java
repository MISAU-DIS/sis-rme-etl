package org.openmrs.module.epts.etl.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.openmrs.module.epts.etl.conf.EtlItemConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.JdbcTablePrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.PrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.QueryDataSourceConfig;
import org.openmrs.module.epts.etl.conf.datasource.TableDataSourceConfig;
import org.openmrs.module.epts.etl.conf.interfaces.EtlAdditionalDataSource;
import org.openmrs.module.epts.etl.conf.types.ExtraDataSourcesCountMode;
import org.openmrs.module.epts.etl.connector.ConnectorEndpoint;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.jdbc.JdbcConnectorEndpoint;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;

/**
 * Translates the required extra data sources of an etl item into SQL conditions
 * (EXISTS) to be added to the count of records. Used by
 * {@link ExtraDataSourcesCountMode#SQL}.
 * <p>
 * Only the data sources below are translated, the others are reported as not
 * considered:
 * <ul>
 * <li>extraTableDataSource with join fields, without parameters on the
 * joinExtraCondition;</li>
 * <li>extraQueryDataSource whose parameters (@field) are all fields of the main
 * source;</li>
 * </ul>
 * In both cases the data source must be required, must have no applyCondition
 * and must be on the same database server of the main source.
 */
public class ExtraDataSourcesCountSqlFilter {

	private static final Pattern PARAM_PATTERN = Pattern.compile("@([A-Za-z_][A-Za-z0-9_]*)");

	private static final CommonUtilities utilities = CommonUtilities.getInstance();

	private final String condition;

	private final List<String> translated;

	private final List<String> notConsidered;

	private ExtraDataSourcesCountSqlFilter(String condition, List<String> translated, List<String> notConsidered) {
		this.condition = condition;
		this.translated = translated;
		this.notConsidered = notConsidered;
	}

	/**
	 * @return the SQL condition to be added to the count query or null if no data
	 *         source was translated
	 */
	public String getCondition() {
		return this.condition;
	}

	public List<String> getTranslated() {
		return this.translated;
	}

	/**
	 * @return the required data sources which could not be translated, with the
	 *         reason
	 */
	public List<String> getNotConsidered() {
		return this.notConsidered;
	}

	public static ExtraDataSourcesCountSqlFilter generate(EtlItemConfiguration item) {
		List<String> conditions = new ArrayList<>();
		List<String> translated = new ArrayList<>();
		List<String> notConsidered = new ArrayList<>();

		PrimaryDataSourceConfiguration primary = item.getPrimaryDataSource();
		JdbcTablePrimaryDataSourceConfiguration jdbcPrimary;
		ConnectorResource primaryResource;
		String condition;

		if (!(primary instanceof JdbcTablePrimaryDataSourceConfiguration) || primary.getParentSource() == null) {
			return new ExtraDataSourcesCountSqlFilter(null, translated, notConsidered);
		}

		jdbcPrimary = (JdbcTablePrimaryDataSourceConfiguration) primary;

		primaryResource = item.getResolvedSrcResource();

		for (EtlAdditionalDataSource ds : primary.getParentSource().getAvailableAdditionalDataSources()) {

			String dsName;
			String dsCondition = null;

			if (!Boolean.TRUE.equals(ds.isRequired())) {
				continue;
			}

			dsName = ds.getName();

			if (ds.hasCondition()) {
				notConsidered.add(dsName + " (has applyCondition)");
				continue;
			}

			if (!isOnSameServer(ds.getResolvedResource(), primaryResource)) {
				notConsidered.add(dsName + " (is on other server/connector)");
				continue;
			}

			if (ds instanceof TableDataSourceConfig) {
				dsCondition = translateTableDataSource((TableDataSourceConfig) ds);
			} else if (ds instanceof QueryDataSourceConfig) {
				dsCondition = translateQueryDataSource((QueryDataSourceConfig) ds, jdbcPrimary);
			}

			if (dsCondition == null) {
				notConsidered.add(dsName + " (cannot be translated to SQL)");
			} else {
				conditions.add(dsCondition);
				translated.add(dsName);
			}
		}

		condition = conditions.isEmpty() ? null : String.join("\n AND ", conditions);

		return new ExtraDataSourcesCountSqlFilter(condition, translated, notConsidered);
	}

	static String translateTableDataSource(TableDataSourceConfig ds) {

		if (!ds.hasJoinFields()) {
			return null;
		}

		if (ds.getJoinExtraCondition() != null && ds.getJoinExtraCondition().contains("@")) {
			return null;
		}

		return "EXISTS (SELECT 1 FROM " + ds.generateSqlTableName() + " " + ds.getTableAlias() + " WHERE "
				+ ds.generateJoinCondition() + ")";
	}

	static String translateQueryDataSource(QueryDataSourceConfig ds, JdbcTablePrimaryDataSourceConfiguration primary) {
		String query = ds.getQuery();
		String primaryAlias;
		Matcher matcher;
		StringBuffer translatedQuery;

		if (!utilities.stringHasValue(query)) {
			return null;
		}

		query = query.trim();

		while (query.endsWith(";")) {
			query = query.substring(0, query.length() - 1).trim();
		}

		primaryAlias = primary.getTableAlias();

		// The main source alias cannot be shadowed by an alias of the query itself
		if (Pattern.compile("(?i)\\b" + Pattern.quote(primaryAlias) + "\\b").matcher(query).find()) {
			return null;
		}

		matcher = PARAM_PATTERN.matcher(query);
		translatedQuery = new StringBuffer();

		while (matcher.find()) {
			String param = matcher.group(1);

			if (!Boolean.TRUE.equals(primary.containsField(param))) {
				return null;
			}

			matcher.appendReplacement(translatedQuery, Matcher.quoteReplacement(primaryAlias + "." + param));
		}

		matcher.appendTail(translatedQuery);

		return "EXISTS (" + translatedQuery + ")";
	}

	static boolean isOnSameServer(ConnectorResource resource, ConnectorResource primaryResource) {

		ConnectorEndpoint endpoint;
		ConnectorEndpoint primaryEndpoint;

		if (resource == null || primaryResource == null) {
			return resource == null;
		}

		endpoint = resource.getEndpoint();
		primaryEndpoint = primaryResource.getEndpoint();

		if (endpoint == primaryEndpoint) {
			return true;
		}

		if (endpoint instanceof JdbcConnectorEndpoint && primaryEndpoint instanceof JdbcConnectorEndpoint) {
			String server = extractServer(((JdbcConnectorEndpoint) endpoint).getConnectionInfo().getConnectionURI());
			String primaryServer = extractServer(
					((JdbcConnectorEndpoint) primaryEndpoint).getConnectionInfo().getConnectionURI());

			return server != null && server.equalsIgnoreCase(primaryServer);
		}

		return false;
	}

	/**
	 * @return the "host:port" part of a jdbc url
	 */
	static String extractServer(String jdbcUrl) {

		Matcher m;

		if (jdbcUrl == null) {
			return null;
		}

		m = Pattern.compile("//([^/?;]+)").matcher(jdbcUrl);

		return m.find() ? m.group(1) : null;
	}
}
