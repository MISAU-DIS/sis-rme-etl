package org.openmrs.module.epts.etl.connector.messaging;

import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

/**
 * Confirms the delivery of a batch to the source. The engine acknowledges a
 * batch only after every destination committed it; it rejects the batch
 * otherwise, asking the source to deliver it again. A failed call has an
 * unknown outcome: the batch may or may not be delivered again.
 */
public interface ConnectorAcknowledgement {

	void acknowledge() throws DBException;

	void reject() throws DBException;
}
