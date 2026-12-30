package org.openmrs.module.epts.etl.connector.messaging;

/**
 * A message could not be received, decoded or confirmed. When it is raised
 * while confirming a batch the outcome is unknown and the batch may be
 * delivered again.
 */
public class MessageConnectorReadException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	public MessageConnectorReadException(String message) {
		super(message);
	}

	public MessageConnectorReadException(String message, Throwable cause) {
		super(message, cause);
	}
}
