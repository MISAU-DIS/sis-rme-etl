package org.openmrs.module.epts.etl.conf;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.BaseConfiguration;
import org.openmrs.module.epts.etl.connector.ConnectorEndpoint;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;

/**
 * Lazily opens and owns the JDBC connections required by the destinations of
 * one ETL item execution.
 * <p>
 * Destinations resolved against the same connector endpoint share one
 * connection. Non-JDBC destinations remain registered in the aggregator, but
 * never cause a database connection to be opened.
 */
public final class DestinationConnectorConnections implements AutoCloseable {

	private final EtlConfiguration etlConfiguration;

	private final BaseConfiguration openedFrom;

	private final Map<EtlDestinationConfiguration, ConnectorResource> resourcesByConfiguration;

	private final Map<ConnectorEndpoint, OpenConnection> connectionsByEndpoint = new IdentityHashMap<>();

	private boolean closed;

	DestinationConnectorConnections(EtlConfiguration etlConfiguration, List<EtlDestinationConfiguration> destinations,
			BaseConfiguration openedFrom) {

		Map<EtlDestinationConfiguration, ConnectorResource> resources;

		if (etlConfiguration == null) {
			throw new IllegalArgumentException("The related ETL configuration is required");
		}

		if (openedFrom == null) {
			throw new IllegalArgumentException("The connection owner is required");
		}

		this.etlConfiguration = etlConfiguration;
		this.openedFrom = openedFrom;

		resources = new IdentityHashMap<>();

		if (destinations != null) {

			for (EtlDestinationConfiguration destination : destinations) {

				if (destination == null || destination.getResolvedResource() == null) {
					throw new IllegalStateException("Every destination must have an initialized connector resource");
				}
				resources.put(destination, destination.getResolvedResource());
			}
		}

		this.resourcesByConfiguration = Collections.unmodifiableMap(resources);
	}

	public synchronized List<OpenConnection> getOpenedConnections() {
		return Collections.unmodifiableList(new ArrayList<>(this.connectionsByEndpoint.values()));
	}

	public ConnectorResource getResource(EtlDestinationConfiguration destination) {
		ConnectorResource resource = this.resourcesByConfiguration.get(destination);

		if (resource == null) {
			throw new IllegalArgumentException("No destination resource registered for " + destination);
		}

		return resource;
	}

	public boolean isJdbc(EtlDestinationConfiguration destination) {
		return this.getResource(destination).getEndpoint().getType() == ConnectorType.JDBC;
	}

	/**
	 * Returns the connection for a JDBC destination, opening it on first use.
	 */
	public synchronized OpenConnection get(EtlDestinationConfiguration destination) throws DBException {

		ConnectorResource resource;
		ConnectorEndpoint endpoint;
		OpenConnection connection;

		this.ensureOpen();
		resource = this.getResource(destination);

		if (resource.getEndpoint().getType() != ConnectorType.JDBC) {
			throw new ForbiddenOperationException(
					"Destination resource " + resource.getName() + " is not backed by a JDBC connector");
		}

		endpoint = resource.getEndpoint();
		connection = this.connectionsByEndpoint.get(endpoint);

		if (connection == null) {
			connection = this.etlConfiguration.openDestinationConnectorConnection(resource, this.openedFrom);
			this.connectionsByEndpoint.put(endpoint, connection);
		}

		return connection;
	}

	/**
	 * Returns the lazy JDBC connection, or {@code null} for a non-JDBC destination.
	 */
	public Connection getIfJdbc(EtlDestinationConfiguration destination) throws DBException {
		return this.isJdbc(destination) ? this.get(destination) : null;
	}

	Connection getIfJdbc(JdbcTableDestinationConfiguration jdbcAdapter) throws DBException {

		if (!(jdbcAdapter instanceof JdbcTableDestinationConfiguration)) {
			throw new IllegalArgumentException("Legacy DstConf is not registered as a destination adapter");
		}
		return this.getIfJdbc(((JdbcTableDestinationConfiguration) jdbcAdapter).getMainDestination());
	}

	public synchronized void markAllAsSuccessfullyTerminated() {
		OpenConnection.markAllAsSuccessifullyTerminected(new ArrayList<>(this.connectionsByEndpoint.values()));
	}

	/**
	 * Finalizes every connection opened by this aggregator. Unless
	 * {@link #markAllAsSuccessfullyTerminated()} was called first, the existing
	 * {@link OpenConnection} rollback semantics are preserved.
	 */
	@Override
	public synchronized void close() {

		if (this.closed) {
			return;
		}
		this.closed = true;

		try {
			OpenConnection.finalizeAllConnections(new ArrayList<>(this.connectionsByEndpoint.values()),
					this.openedFrom);
		} finally {
			this.connectionsByEndpoint.clear();
		}
	}

	private void ensureOpen() {

		if (this.closed) {
			throw new IllegalStateException("Destination connector connections have already been finalized");
		}
	}
}
