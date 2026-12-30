package org.openmrs.module.epts.etl.connector.messaging;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;

import org.openmrs.module.epts.etl.conf.interfaces.BaseConfiguration;
import org.openmrs.module.epts.etl.connector.ConnectorReadRequest;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.capability.reader.AbstractConnectorRecordReader;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

/**
 * Reader of one batch of a STREAM source. It polls the engine's message session
 * once and confirms the batch when the batch scope is finalized: acknowledged
 * when the work was marked as successful, rejected otherwise. Readers are
 * finalized after the writers, so a batch is only acknowledged after the
 * destinations committed it.
 */
public final class MessageStreamRecordReader<T extends EtlDatabaseObject> extends AbstractConnectorRecordReader<T> {

	private final MessageStreamSession<T> session;

	private final Connection supportingConnection;

	private ConnectorDeliveryBatch<T> batch;

	private boolean succeeded;

	private boolean finalized;

	public MessageStreamRecordReader(MessageStreamSession<T> session, Connection supportingConnection) {
		this.session = session;
		this.supportingConnection = supportingConnection;
	}

	/**
	 * @return the batch received by {@link #read(ConnectorReadRequest)}; null
	 *         before the read
	 */
	public ConnectorDeliveryBatch<T> getBatch() {
		return this.batch;
	}

	@Override
	public ConnectorResource getResource() {
		return this.session.getResource();
	}

	@Override
	public synchronized List<T> read(ConnectorReadRequest<T> request) throws DBException {

		if (this.batch != null) {
			throw new IllegalStateException("A stream batch reader polls only once");
		}

		this.batch = this.session.poll();

		return new ArrayList<>(this.batch.getRecords());
	}

	@Override
	public synchronized void markAsSuccessifullyTerminected() {
		this.succeeded = true;
	}

	@Override
	public synchronized void finalizeCapability(BaseConfiguration openedFrom) {

		if (this.finalized) {
			return;
		}

		this.finalized = true;

		// An empty batch is confirmed too: the source may have skipped or dead-lettered
		// messages
		if (this.batch == null) {
			return;
		}

		try {

			if (this.succeeded) {
				this.batch.acknowledge();
			} else {
				this.batch.reject();
			}
		} catch (DBException e) {
			throw new MessageConnectorReadException(
					"Unable to confirm the batch of " + this.getResource().getName() + "; it may be delivered again",
					e);
		}
	}

	@Override
	public <N> N unwrap(Class<N> nativeType) {

		if (nativeType != null && nativeType.isInstance(this.supportingConnection)) {
			return nativeType.cast(this.supportingConnection);
		}

		if (nativeType != null && nativeType.isInstance(this.session.getReader())) {
			return nativeType.cast(this.session.getReader());
		}

		throw new IllegalArgumentException(
				"Stream reader cannot be unwrapped as " + (nativeType == null ? "null" : nativeType.getName()));
	}
}
