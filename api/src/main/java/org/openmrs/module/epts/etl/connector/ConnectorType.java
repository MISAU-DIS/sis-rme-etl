package org.openmrs.module.epts.etl.connector;

/**
 * Identifies the technology used by a data endpoint. A type implemented by an
 * optional module names the module that must be on the classpath to use it.
 */
public enum ConnectorType {
	// @formatter:off
	JDBC(null),
	REST(null),
	JMS("etl-connector-jms"),
	KAFKA("etl-connector-kafka"),
	FILE(null),
	CONSOLE(null),
	CUSTOM(null);
	// @formatter:on

	private final String optionalModule;

	ConnectorType(String optionalModule) {
		this.optionalModule = optionalModule;
	}

	/**
	 * @return the artifact of the optional module that implements this type, or
	 *         null when the type is built into the API or has no implementation
	 *         shipped with the ETL
	 */
	public String getOptionalModule() {
		return this.optionalModule;
	}

	public boolean isProvidedByOptionalModule() {
		return this.optionalModule != null;
	}
}
