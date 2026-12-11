package org.openmrs.module.epts.etl.connector.conf;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Serializable configuration for a table, route, queue, topic or file. */
public class ConnectorResourceConfiguration {

	private String connector;
	private String name;
	private String alias;
	private Map<String, Object> properties;

	public String getConnector() {
		return this.connector;
	}

	public void setConnector(String connector) {
		this.connector = connector;
	}

	public String getName() {
		return this.name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getAlias() {
		return this.alias;
	}

	public void setAlias(String alias) {
		this.alias = alias;
	}

	public Map<String, Object> getProperties() {
		return this.properties == null ? Collections.emptyMap() : Collections.unmodifiableMap(this.properties);
	}

	public void setProperties(Map<String, Object> properties) {
		this.properties = properties == null ? null : new LinkedHashMap<>(properties);
	}

	public ConnectorResourceConfiguration copy() {
		ConnectorResourceConfiguration copy = new ConnectorResourceConfiguration();

		copy.setConnector(this.connector);
		copy.setName(this.name);
		copy.setAlias(this.alias);
		copy.setProperties(this.properties);
		return copy;
	}

	@Override
	public String toString() {
		return "ConnectorResourceConfiguration[connector=" + this.connector + ", name=" + this.name + ", alias="
				+ this.alias + ", properties=" + this.getProperties().keySet() + "]";
	}
}
