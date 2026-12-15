package org.openmrs.module.epts.etl.connector.conf;

import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.ConnectorEndpoint;
import org.openmrs.module.epts.etl.connector.ConnectorResource;

/** Neutral resource representation not tied to a relational table. */
final class ConfiguredConnectorResource implements ConnectorResource {

	private final ConnectorResourceConfiguration configuration;
	private final EtlSide direction;
	private final ConnectorEndpoint endpoint;

	ConfiguredConnectorResource(ConnectorResourceConfiguration configuration, EtlSide direction,
			ConnectorEndpoint endpoint) {
		this.configuration = configuration;
		this.direction = direction;
		this.endpoint = endpoint;
	}

	@Override
	public EtlSide getDirection() {
		return this.direction;
	}

	@Override
	public ConnectorEndpoint getEndpoint() {
		return this.endpoint;
	}

	@Override
	public String getName() {
		return this.configuration.getName();
	}

	@Override
	public String getAlias() {
		return this.configuration.getAlias() == null || this.configuration.getAlias().trim().isEmpty() ? this.getName()
				: this.configuration.getAlias();
	}

	@Override
	public <T> T unwrap(Class<T> nativeType) {

		if (nativeType != null && nativeType.isInstance(this.configuration)) {
			return nativeType.cast(this.configuration);
		}

		throw new IllegalArgumentException(
				"Configured resource cannot be unwrapped as " + (nativeType == null ? "null" : nativeType.getName()));
	}

	@Override
	public String toString() {
		return "ConfiguredConnectorResource[name=" + this.getName() + ", alias=" + this.getAlias() + ", direction="
				+ this.direction + ", endpoint=" + this.endpoint + "]";
	}
}
