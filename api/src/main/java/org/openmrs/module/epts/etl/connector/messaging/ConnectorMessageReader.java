package org.openmrs.module.epts.etl.connector.messaging;

import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

/**
 * Long-lived message session of a STREAM source. The engine polls one batch at
 * a time from the same thread and confirms it before the next poll. An empty
 * poll does not mean the end of the input.
 */
public interface ConnectorMessageReader<T extends EtlDatabaseObject> extends AutoCloseable {

	/**
	 * @param maxRecords    the maximum number of records of the batch
	 * @param timeoutMillis how long to wait for the first record; 0 uses the reader
	 *                      default
	 */
	ConnectorDeliveryBatch<T> poll(int maxRecords, long timeoutMillis) throws DBException;

	/**
	 * Closes the session. A batch that was not confirmed is delivered again by the
	 * source.
	 */
	@Override
	void close() throws DBException;
}
