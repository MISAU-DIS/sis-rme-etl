package org.openmrs.module.epts.etl.utilities.db.conn;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.Lock;
import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseDialects;

public final class ConnectionKeepAlive implements AutoCloseable {

	private final Connection connection;
	private final Lock connectionLock;
	private final int queryTimeoutSeconds;
	private final ConnectionKeepAliveManager manager;

	private final AtomicBoolean closed = new AtomicBoolean(false);

	ConnectionKeepAlive(Connection connection, Lock connectionLock, int queryTimeoutSeconds,
			ConnectionKeepAliveManager manager) {

		this.connection = connection;
		this.connectionLock = connectionLock;
		this.queryTimeoutSeconds = queryTimeoutSeconds;
		this.manager = manager;
	}

	void pingSafely() {

		DBConnectionInfo.logDebug("Pinging connection {}", this.connection);

		if (this.closed.get()) {
			return;
		}

		/*
		 * O keep-alive nunca deve atrasar o trabalho real.
		 */
		if (!this.connectionLock.tryLock()) {
			return;
		}

		try {

			if (this.closed.get() || this.connection.isClosed()) {
				return;
			}

			try (PreparedStatement statement = this.connection
					.prepareStatement(DatabaseDialects.of(this.connection).getValidationQuery())) {

				statement.setQueryTimeout(this.queryTimeoutSeconds);

				statement.execute();
			}

		} catch (SQLException e) {
			DBConnectionInfo.logError("Destination connection keep-alive failed: {}", e, e.getMessage());

		} finally {
			this.connectionLock.unlock();
		}
	}

	@Override
	public void close() {

		if (!this.closed.compareAndSet(false, true)) {
			return;
		}

		this.manager.unregister(this);

		/*
		 * Depois de adquirir este lock, temos garantia de que nenhum ping anterior
		 * continua a utilizar a conexão.
		 */
		this.connectionLock.lock();

		try {
			// Apenas sincronização.
		} finally {
			this.connectionLock.unlock();
		}
	}
}
