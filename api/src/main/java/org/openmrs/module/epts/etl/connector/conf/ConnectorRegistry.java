package org.openmrs.module.epts.etl.connector.conf;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.ConnectorEndpoint;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;

/** Immutable, per-configuration registry of resolved connector endpoints. */
public final class ConnectorRegistry {

	private static final CommonUtilities UTILITIES = CommonUtilities.getInstance();

	private final Map<String, ConnectorEndpoint> endpoints;

	public ConnectorRegistry(List<ConnectorEndpointConfiguration> configurations) {

		Map<String, ConnectorEndpoint> resolved = new LinkedHashMap<>();

		if (configurations != null) {

			for (ConnectorEndpointConfiguration configuration : configurations) {
				String id;

				if (configuration == null || !UTILITIES.stringHasValue(configuration.getId())) {
					throw new IllegalArgumentException("Every connector must define a non-empty id");
				}

				id = configuration.getId();

				if (resolved.put(id, ConnectorConfigurationResolver.resolveEndpoint(configuration)) != null) {
					throw new IllegalArgumentException("Connector id '" + id + "' is duplicated");
				}
			}
		}

		this.endpoints = Collections.unmodifiableMap(resolved);
	}

	public Map<String, ConnectorEndpoint> getEndpoints() {
		return this.endpoints;
	}

	public ConnectorEndpoint get(String id) {
		ConnectorEndpoint endpoint = this.endpoints.get(id);

		if (endpoint == null) {
			throw new IllegalArgumentException("Unknown connector id '" + id + "'");
		}
		return endpoint;
	}

	public ConnectorEndpoint select(String requestedId, String defaultId, EtlSide direction) {

		String selectedId = requestedId;

		if (!UTILITIES.stringHasValue(selectedId)) {
			selectedId = defaultId;
		}

		if (!UTILITIES.stringHasValue(selectedId) && this.endpoints.size() == 1) {
			selectedId = this.endpoints.keySet().iterator().next();
		}

		if (!UTILITIES.stringHasValue(selectedId)) {
			throw new IllegalArgumentException("Connector selection is ambiguous for " + direction
					+ "; specify the resource connector or a default connector");
		}

		return ConnectorConfigurationResolver.requireDirectionCapability(this.get(selectedId), direction);
	}
}
