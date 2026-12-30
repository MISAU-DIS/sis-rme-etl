package org.openmrs.module.epts.etl.connector.messaging;

import org.openmrs.module.epts.etl.model.EtlDatabaseObject;

/** One encoded record ready to be published. */
public final class OutgoingMessage {

	private final EtlDatabaseObject record;

	private final MessageOperation operation;

	private final String key;

	private final String payload;

	public OutgoingMessage(EtlDatabaseObject record, MessageOperation operation, String key, String payload) {
		this.record = record;
		this.operation = operation;
		this.key = key;
		this.payload = payload;
	}

	public EtlDatabaseObject getRecord() {
		return this.record;
	}

	public MessageOperation getOperation() {
		return this.operation;
	}

	/**
	 * @return the value of the resource {@code keyField}; null when no key field is
	 *         configured
	 */
	public String getKey() {
		return this.key;
	}

	public String getPayload() {
		return this.payload;
	}
}
