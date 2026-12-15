package org.openmrs.module.epts.etl.connector.conf;

import java.util.Collections;
import java.util.Set;

import org.openmrs.module.epts.etl.connector.ConnectorEndpoint;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.capability.ConnectorCapability;

/** Endpoint representation used before a concrete connector is installed. */
final class ConfiguredConnectorEndpoint implements ConnectorEndpoint {

	private final ConnectorEndpointConfiguration configuration;

	ConfiguredConnectorEndpoint(ConnectorEndpointConfiguration configuration) {
		this.configuration = configuration;
	}

	@Override
	public ConnectorType getType() {
		return this.configuration.getType();
	}

	@Override
	public String getUri() {
		return this.configuration.getUri();
	}

	@Override
	public String getUserName() {
		return this.configuration.getUserName();
	}

	@Override
	public String getPassword() {
		return this.configuration.getPassword();
	}

	@Override
	public Set<ConnectorCapability> getCapabilities() {

		if (this.configuration.getType() == ConnectorType.FILE) {
			return java.util.EnumSet.of(ConnectorCapability.READ, ConnectorCapability.BATCH_READ,
					ConnectorCapability.WRITE, ConnectorCapability.BATCH_WRITE);
		}

		if (this.configuration.getType() == ConnectorType.CONSOLE) {
			return java.util.EnumSet.of(ConnectorCapability.WRITE, ConnectorCapability.BATCH_WRITE);
		}
		return Collections.emptySet();
	}

	@Override
	public <T> T unwrap(Class<T> nativeType) {

		if (nativeType != null && nativeType.isInstance(this.configuration)) {
			return nativeType.cast(this.configuration);
		}
		throw new IllegalArgumentException(
				"Configured endpoint cannot be unwrapped as " + (nativeType == null ? "null" : nativeType.getName()));
	}

	@Override
	public String toString() {
		return this.configuration.toString();
	}
}
