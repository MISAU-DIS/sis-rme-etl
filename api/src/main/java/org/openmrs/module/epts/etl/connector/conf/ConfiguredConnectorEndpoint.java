package org.openmrs.module.epts.etl.connector.conf;

import java.util.Set;

import org.openmrs.module.epts.etl.connector.ConnectorEndpoint;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.capability.ConnectorCapability;
import org.openmrs.module.epts.etl.connector.spi.ConnectorProviders;

/**
 * Endpoint of a non-JDBC connector; its capabilities are the ones of the
 * installed provider.
 */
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
		return ConnectorProviders.capabilitiesOf(this.configuration.getType());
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
