package org.openmrs.module.epts.etl.connector.messaging;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

/**
 * Records received in one poll, with their confirmation. Repeating the same
 * confirmation does nothing.
 */
public final class ConnectorDeliveryBatch<T extends EtlDatabaseObject> implements ConnectorAcknowledgement {

	private final List<T> records;

	private final ConnectorAcknowledgement acknowledgement;

	private State state;

	public ConnectorDeliveryBatch(List<T> records, ConnectorAcknowledgement acknowledgement) {
		this.records = Collections.unmodifiableList(new ArrayList<>(Objects.requireNonNull(records, "records")));
		this.acknowledgement = Objects.requireNonNull(acknowledgement, "acknowledgement");
		this.state = State.PENDING;
	}

	public List<T> getRecords() {
		return this.records;
	}

	public synchronized State getState() {
		return this.state;
	}

	@Override
	public synchronized void acknowledge() throws DBException {
		this.complete(State.ACKNOWLEDGED);
	}

	@Override
	public synchronized void reject() throws DBException {
		this.complete(State.REJECTED);
	}

	private void complete(State target) throws DBException {

		if (this.state == target) {
			return;
		}

		if (this.state != State.PENDING) {
			throw new IllegalStateException("Delivery is already " + this.state);
		}

		// The source may have confirmed before failing: an uncertain confirmation is
		// never repeated
		this.state = State.UNKNOWN;

		if (target == State.ACKNOWLEDGED) {
			this.acknowledgement.acknowledge();
		} else {
			this.acknowledgement.reject();
		}

		this.state = target;
	}

	public static <T extends EtlDatabaseObject> ConnectorDeliveryBatch<T> empty() {
		return new ConnectorDeliveryBatch<>(Collections.<T>emptyList(), new ConnectorAcknowledgement() {

			@Override
			public void acknowledge() {
			}

			@Override
			public void reject() {
			}
		});
	}

	/** Confirmation state of a batch. */
	public enum State {
		// @formatter:off
		PENDING,
		ACKNOWLEDGED,
		REJECTED,
		UNKNOWN
		// @formatter:on
	}
}
