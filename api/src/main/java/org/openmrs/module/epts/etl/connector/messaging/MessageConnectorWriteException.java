package org.openmrs.module.epts.etl.connector.messaging;

/**
 * Publication failed or its outcome is unknown. Retrying may duplicate
 * messages.
 */
public class MessageConnectorWriteException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	public MessageConnectorWriteException(String message, Throwable cause) {
		super(message, cause);
	}
}
