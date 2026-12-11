package org.openmrs.module.epts.etl.conf.datasource;

import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;

/** Physical source resource and the rules used to locate its records. */
public class SourceResourceConfiguration extends ConnectorResourceConfiguration {

	private JsonRecordLayout layout;

	private String recordPath;

	public JsonRecordLayout getLayout() {
		return this.layout;
	}

	public void setLayout(JsonRecordLayout layout) {
		this.layout = layout;
	}

	public String getRecordPath() {
		return this.recordPath;
	}

	public void setRecordPath(String recordPath) {
		this.recordPath = recordPath;
	}

	public JsonRecordLayout jsonLayout() {
		return this.layout == null ? JsonRecordLayout.JSON_LINES : this.layout;
	}

	public String normalizedRecordPath() {
		return this.recordPath == null || this.recordPath.trim().isEmpty() ? "/" : this.recordPath.trim();
	}
}
