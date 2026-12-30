package org.openmrs.module.epts.etl.connector.spi;

import org.openmrs.module.epts.etl.connector.ConnectorType;

/**
 * Raised when a configuration uses a connector type whose provider is not on
 * the classpath.
 */
public class ConnectorProviderNotFoundException extends IllegalArgumentException {

	private static final long serialVersionUID = 1L;

	private final ConnectorType type;

	public ConnectorProviderNotFoundException(ConnectorType type, String loadFailure) {
		super(buildMessage(type, loadFailure));
		this.type = type;
	}

	public ConnectorType getType() {
		return this.type;
	}

	private static String buildMessage(ConnectorType type, String loadFailure) {
		String message;

		if (type.isProvidedByOptionalModule()) {
			message = "The connector type " + type + " is not installed. Add the module '" + type.getOptionalModule()
					+ "' (its jar and dependencies) to the ETL classpath";
		} else {
			message = "No connector provider is installed for connector type " + type;
		}

		if (loadFailure != null) {
			message += ". A provider was found but could not be loaded: " + loadFailure;
		}

		return message;
	}
}
