package org.openmrs.module.epts.etl.connector.messaging;

import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

/**
 * The message reader of a STREAM source, kept by the engine while the item
 * runs.
 */
public final class MessageStreamSession<T extends EtlDatabaseObject> implements AutoCloseable {

	private final ConnectorResource resource;

	private final ConnectorMessageReader<T> reader;

	private final int maxRecords;

	private boolean closed;

	public MessageStreamSession(ConnectorResource resource, ConnectorMessageReader<T> reader, int maxRecords) {

		if (maxRecords <= 0) {
			throw new IllegalArgumentException("maxRecords must be positive");
		}

		this.resource = resource;
		this.reader = reader;
		this.maxRecords = maxRecords;
	}

	public ConnectorResource getResource() {
		return this.resource;
	}

	public ConnectorMessageReader<T> getReader() {
		return this.reader;
	}

	public int getMaxRecords() {
		return this.maxRecords;
	}

	public synchronized boolean isClosed() {
		return this.closed;
	}

	public synchronized ConnectorDeliveryBatch<T> poll() throws DBException {

		if (this.closed) {
			throw new IllegalStateException("The message session of " + this.resource.getName() + " is closed");
		}

		return this.reader.poll(this.maxRecords, 0);
	}

	@Override
	public synchronized void close() throws DBException {

		if (this.closed) {
			return;
		}

		this.closed = true;
		this.reader.close();
	}
}
