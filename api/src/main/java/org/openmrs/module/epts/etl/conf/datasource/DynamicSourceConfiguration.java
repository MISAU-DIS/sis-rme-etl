package org.openmrs.module.epts.etl.conf.datasource;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.EtlItemConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.BaseConfiguration;
import org.openmrs.module.epts.etl.connector.ConnectorReadRequest;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader;
import org.openmrs.module.epts.etl.connector.capability.reader.ConnectorRecordReaderFactory;
import org.openmrs.module.epts.etl.connector.conf.ConnectorEndpointConfiguration;
import org.openmrs.module.epts.etl.etl.model.EtlDatabaseObjectSearchParams;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;

import com.fasterxml.jackson.annotation.JsonSetter;

/**
 * A source whose records expand a configuration: each record produces one {@link EtlConfiguration} (when used as
 * {@code dynamicSrcConf}) or one {@link EtlItemConfiguration} (when used as {@code etlItemSrcConf}). The fields of
 * each record are the values of the {@code @field} placeholders of the expanded configuration.
 * <p>
 * It is configured exactly like the {@code source} of an ETL item (JDBC table, JSON or CSV) and is read through its
 * connector, which must be named explicitly and fully configured: it is read before any record exists, so it cannot
 * use {@code @field} placeholders.
 */
public class DynamicSourceConfiguration extends EtlSourceConfiguration {

	private static final String INTERNAL_ITEM_CODE = "dynamic_source";

	private static final Pattern PLACEHOLDER = Pattern.compile("@[A-Za-z_]\\w*");

	private static final String LEGACY_FORMAT_MESSAGE = "The dynamic source no longer accepts '%s' at its root. "
			+ "Configure it like the source of an ETL item, with an explicit connector, e.g. "
			+ "{\"connector\": \"main-db\", \"tableDataSource\": {\"tableName\": \"src_database\"}}";

	public DynamicSourceConfiguration() {
		super();
	}

	@JsonSetter("tableName")
	public void setLegacyTableName(Object value) {
		throw new EtlConfException(String.format(DynamicSourceConfiguration.LEGACY_FORMAT_MESSAGE, "tableName"));
	}

	@JsonSetter("extraConditionForExtract")
	public void setLegacyExtraConditionForExtract(Object value) {
		throw new EtlConfException(
				String.format(DynamicSourceConfiguration.LEGACY_FORMAT_MESSAGE, "extraConditionForExtract"));
	}

	@JsonSetter("auxExtractTable")
	public void setLegacyAuxExtractTable(Object value) {
		throw new EtlConfException(String.format(DynamicSourceConfiguration.LEGACY_FORMAT_MESSAGE, "auxExtractTable"));
	}

	/**
	 * Checks the parts of the definition that do not depend on the connector catalog.
	 *
	 * @param owner describes where the dynamic source is declared, used in the error messages
	 */
	public void validateDefinition(String owner) {

		if (!utilities.stringHasValue(this.getConnector())) {
			throw new EtlConfException(owner + " must name the connector it is read from ('connector'). "
					+ "A dynamic source is always associated with a fully configured connector");
		}

		if (this.hasAdditionalDataSource()) {
			throw new EtlConfException(owner + " does not support extra data sources");
		}

		if (this.hasExpansion()) {
			throw new EtlConfException(owner + " does not support an expansion");
		}
	}

	/**
	 * Reads all the records of this source through its connector.
	 *
	 * @param etlConf the configuration that declares this source; its connector catalog is used
	 * @param owner describes where the dynamic source is declared, used in the error messages
	 * @param openedFrom the configuration that opens the connections
	 * @return the records of the source, in the order returned by the connector
	 * @throws DBException if the source cannot be read
	 */
	public List<EtlDatabaseObject> loadRecords(EtlConfiguration etlConf, String owner, BaseConfiguration openedFrom)
			throws DBException {

		EtlItemConfiguration item;
		ConnectorResource resource;
		OpenConnection connection;
		ConnectorRecordReader<EtlDatabaseObject> reader;
		List<EtlDatabaseObject> records;

		this.validateDefinition(owner);

		connection = null;
		reader = null;

		try {
			item = new EtlItemConfiguration();
			item.setRelatedEtlConfig(etlConf);
			item.setConfigCode(DynamicSourceConfiguration.INTERNAL_ITEM_CODE);
			item.setSource(this);

			resource = item.prepareAsDynamicSourceReader();

			this.fullLoad();

			if (resource.getEndpoint().getType() == ConnectorType.JDBC) {
				connection = etlConf.openResolvedSourceConnectorConnection(resource, openedFrom);
			}

			reader = ConnectorRecordReaderFactory.create(resource,
					new EtlDatabaseObjectSearchParams(this.getPrimaryDataSource(), null), connection);

			records = reader.read(new ConnectorReadRequest<>(null, null, null, false));

			if (connection != null) {
				connection.markAsSuccessifullyTerminated();
			}
		}
		catch (DBException | RuntimeException e) {
			throw new EtlConfException(this.buildReadFailureMessage(etlConf, owner, e), e);
		}
		finally {

			if (reader != null) {
				reader.finalizeCapability(openedFrom);
			} else if (connection != null) {
				connection.finalizeConnection(openedFrom);
			}
		}

		return records != null ? records : new ArrayList<>();
	}

	private String buildReadFailureMessage(EtlConfiguration etlConf, String owner, Exception cause) {

		String message;

		message = "Could not read " + owner + " through the connector '" + this.getConnector() + "': "
				+ cause.getMessage();

		if (this.connectorUsesPlaceholders(etlConf)) {
			message += ". Note that the connector of a dynamic source must be fully configured: it cannot use "
					+ "@placeholders, which are only resolved after the dynamic source is read";
		}

		return message;
	}

	private boolean connectorUsesPlaceholders(EtlConfiguration etlConf) {

		if (etlConf.getConnectors() == null) {
			return false;
		}

		for (ConnectorEndpointConfiguration endpoint : etlConf.getConnectors()) {

			if (this.getConnector().equals(endpoint.getId())) {
				return DynamicSourceConfiguration.containsPlaceholder(endpoint.getUri())
						|| DynamicSourceConfiguration.containsPlaceholder(endpoint.getUserName())
						|| DynamicSourceConfiguration.containsPlaceholder(endpoint.getProperties());
			}
		}

		return false;
	}

	private static boolean containsPlaceholder(Object value) {

		if (value instanceof Map) {

			for (Object entry : ((Map<?, ?>) value).values()) {

				if (DynamicSourceConfiguration.containsPlaceholder(entry)) {
					return true;
				}
			}

			return false;
		}

		return value instanceof String && DynamicSourceConfiguration.PLACEHOLDER.matcher((String) value).find();
	}
}
