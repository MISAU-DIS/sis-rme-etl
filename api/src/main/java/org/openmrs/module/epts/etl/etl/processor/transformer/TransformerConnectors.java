package org.openmrs.module.epts.etl.etl.processor.transformer;

import java.sql.Connection;
import java.util.List;

import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.BaseConfiguration;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.ConnectorEndpoint;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader;
import org.openmrs.module.epts.etl.connector.capability.reader.ConnectorRecordReadersAggregator;
import org.openmrs.module.epts.etl.connector.capability.reader.ResourceBoundConnectorRecordReader;
import org.openmrs.module.epts.etl.connector.conf.ConnectorConfigurationResolver;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;

/**
 * Resolves the JDBC readers used by field transformers that query a connector other than the one
 * of the record being transformed.
 */
final class TransformerConnectors {

	private TransformerConnectors() {
	}

	/**
	 * Returns a JDBC reader for the given resource. The reader of the record being transformed is
	 * used when it is served by the same endpoint. Otherwise the connection kept by the readers of
	 * the current batch is used and, when there is none, a connection is opened and added to
	 * {@code ownedConnections} so that the caller closes it.
	 *
	 * @param resource the JDBC resource to read from
	 * @param mainReader the reader of the record being transformed, may be null
	 * @param etlConfiguration the configuration used to open connections
	 * @param openedFrom the configuration requesting the connection
	 * @param ownedConnections receives the connections the caller must close
	 * @return the reader
	 * @throws DBException if the connection cannot be opened
	 */
	static ConnectorRecordReader<?> jdbcReader(ConnectorResource resource, ConnectorRecordReader<?> mainReader,
			EtlConfiguration etlConfiguration, BaseConfiguration openedFrom, List<OpenConnection> ownedConnections)
			throws DBException {
		OpenConnection connection;

		if (mainReader != null && ConnectorRecordReadersAggregator.sameEndpoint(mainReader.getResource(), resource)
				&& TransformerConnectors.isJdbc(mainReader)) {
			return mainReader;
		}

		if (mainReader != null && mainReader.getAggregator() instanceof ConnectorRecordReadersAggregator) {
			return ((ConnectorRecordReadersAggregator) mainReader.getAggregator()).getOrOpen(resource,
					etlConfiguration, openedFrom);
		}

		connection = etlConfiguration.openResolvedSourceConnectorConnection(resource, openedFrom);
		ownedConnections.add(connection);

		return new ResourceBoundConnectorRecordReader<>(resource, connection);
	}

	/**
	 * Resolves a JDBC resource on a connector of the catalog.
	 *
	 * @param etlConfiguration the configuration holding the connector catalog
	 * @param connectorId the connector; when empty the default source connector is used
	 * @param resourceName the logical name of the resource
	 * @param description the description of the requester, used in error messages
	 * @return the resource
	 */
	/**
	 * Returns the connection of the destination writer when it points to the same
	 * endpoint as the given resource, so that the query sees the records already
	 * written by the current batch and not yet committed.
	 *
	 * @param resource the resource on which the query runs
	 * @param writer the writer of the record being transformed
	 * @return the writer connection or null when it cannot be reused
	 */
	static Connection writerConnection(ConnectorResource resource,
			org.openmrs.module.epts.etl.connector.capability.ConnectorRecordWriter<?> writer) {

		if (writer == null || writer.getResource() == null
				|| !ConnectorRecordReadersAggregator.sameEndpoint(writer.getResource(), resource)) {
			return null;
		}

		try {
			return writer.unwrap(Connection.class);
		} catch (IllegalArgumentException | ClassCastException | UnsupportedOperationException e) {
			return null;
		}
	}

	static ConnectorResource jdbcResource(EtlConfiguration etlConfiguration, String connectorId, String resourceName,
			String description) {
		ConnectorEndpoint endpoint;
		ConnectorResourceConfiguration resource;

		endpoint = etlConfiguration.getInitializedConnectorRegistry().select(connectorId,
				etlConfiguration.getDefaultSourceConnector(), EtlSide.SRC);

		if (endpoint.getType() != ConnectorType.JDBC) {
			throw new EtlConfException(
					"The connector of " + description + " must be a JDBC connector; found " + endpoint.getType());
		}

		resource = new ConnectorResourceConfiguration();
		resource.setConnector(connectorId);
		resource.setName(resourceName);

		return ConnectorConfigurationResolver.resolveResource(resource, null, EtlSide.SRC, endpoint);
	}

	/**
	 * Checks whether the reader is backed by a JDBC connection.
	 *
	 * @param reader the reader
	 * @return true when the reader exposes a JDBC connection
	 */
	static boolean isJdbc(ConnectorRecordReader<?> reader) {

		if (reader == null) {
			return false;
		}

		if (reader.getResource() != null && reader.getResource().getEndpoint() != null
				&& reader.getResource().getEndpoint().getType() != ConnectorType.JDBC) {
			return false;
		}

		try {
			return reader.unwrap(Connection.class) != null;
		} catch (IllegalArgumentException | ClassCastException | UnsupportedOperationException e) {
			return false;
		}
	}

	/**
	 * Closes the connections opened by {@link #jdbcReader}.
	 *
	 * @param ownedConnections the connections to close
	 * @param openedFrom the configuration that opened them
	 */
	static void close(List<OpenConnection> ownedConnections, BaseConfiguration openedFrom) {

		for (OpenConnection connection : ownedConnections) {
			connection.markAsSuccessifullyTerminated();
			connection.finalizeConnection(openedFrom);
		}

		ownedConnections.clear();
	}
}
