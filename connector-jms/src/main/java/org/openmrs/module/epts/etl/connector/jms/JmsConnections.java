package org.openmrs.module.epts.etl.connector.jms;

import java.util.HashMap;
import java.util.Map;

import javax.jms.Connection;
import javax.jms.ConnectionFactory;
import javax.jms.JMSException;

import org.openmrs.module.epts.etl.connector.messaging.MessageConnectorWriteException;
import org.openmrs.module.epts.etl.utilities.EtlLogger;

/**
 * Connections shared by the readers and writers of the same connector. A JMS
 * connection is thread safe and expensive to open; each reader and writer opens
 * its own session on it. A connection that reports a failure is discarded and
 * opened again on the next use.
 */
final class JmsConnections {

	private static final EtlLogger LOG = EtlLogger.getLogger(JmsConnections.class);

	private final Map<String, Connection> connections;

	JmsConnections() {
		this.connections = new HashMap<>();
	}

	synchronized Connection get(JmsClientSettings settings) {
		String key = settings.connectionKey();
		Connection connection = this.connections.get(key);

		if (connection == null) {
			connection = this.open(settings, key);

			this.connections.put(key, connection);
		}

		return connection;
	}

	/**
	 * Discards the connection after a failure: the next session opens a new one.
	 */
	synchronized void discard(JmsClientSettings settings) {
		Connection connection = this.connections.remove(settings.connectionKey());

		if (connection != null) {
			closeQuietly(connection);
		}
	}

	synchronized void closeAll() {

		for (Connection connection : this.connections.values()) {
			closeQuietly(connection);
		}

		this.connections.clear();
	}

	private Connection open(JmsClientSettings settings, String key) {
		ConnectionFactory factory = settings.createConnectionFactory();
		Connection connection = null;
		String userName = settings.getEndpoint().getUserName();

		try {
			connection = userName == null || userName.trim().isEmpty() ? factory.createConnection()
					: factory.createConnection(userName, settings.getEndpoint().getPassword());

			if (settings.getClientId() != null) {
				connection.setClientID(settings.getClientId());
			}

			connection.setExceptionListener(failure -> this.onFailure(key, failure));
			connection.start();

			return connection;
		} catch (JMSException e) {
			closeQuietly(connection);

			throw new MessageConnectorWriteException(
					"Unable to connect the JMS connector '" + settings.getEndpoint().getId() + "'", e);
		}
	}

	private synchronized void onFailure(String key, JMSException failure) {
		Connection connection = this.connections.remove(key);

		LOG.warn("JMS connection failure; it will be opened again: " + failure.getMessage());

		if (connection != null) {
			closeQuietly(connection);
		}
	}

	private static void closeQuietly(Connection connection) {

		if (connection == null) {
			return;
		}

		try {
			connection.close();
		} catch (JMSException | RuntimeException e) {
			LOG.debug("Failed to close a JMS connection: " + e.getMessage());
		}
	}
}
