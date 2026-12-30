package org.openmrs.module.epts.etl.connector.messaging;

import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorWriteMode;

/** The change a message carries. */
public enum MessageOperation {
	// @formatter:off
	INSERT,
	UPDATE,
	DELETE;
	// @formatter:on

	public static MessageOperation of(ConnectorWriteMode mode) {

		if (mode == ConnectorWriteMode.INSERT) {
			return INSERT;
		}

		if (mode == ConnectorWriteMode.UPDATE || mode == ConnectorWriteMode.UPDATE_ALL) {
			return UPDATE;
		}

		if (mode == ConnectorWriteMode.DELETE_ALL) {
			return DELETE;
		}

		throw new IllegalArgumentException("Unsupported write mode for messages: " + mode);
	}

	/**
	 * @return the operation named by the text; INSERT when the text is empty
	 */
	public static MessageOperation parse(String text) {

		if (text == null || text.trim().isEmpty()) {
			return INSERT;
		}

		return MessageOperation.valueOf(text.trim().toUpperCase());
	}
}
