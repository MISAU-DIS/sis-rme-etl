package org.openmrs.module.epts.etl.connector.messaging;

import java.sql.Connection;
import java.util.List;

import org.openmrs.module.epts.etl.conf.interfaces.BaseConfiguration;
import org.openmrs.module.epts.etl.connector.ConnectorReadRequest;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.capability.reader.AbstractConnectorRecordReader;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;

/**
 * Reader of a STREAM source used outside a message session, by the operations
 * that do not consume the stream (such as DB_PREPARATION). It only gives access
 * to the supporting connection: reading records fails.
 */
public final class DetachedStreamRecordReader<T extends EtlDatabaseObject> extends AbstractConnectorRecordReader<T> {

	private final ConnectorResource resource;

	private final Connection supportingConnection;

	public DetachedStreamRecordReader(ConnectorResource resource, Connection supportingConnection) {
		this.resource = resource;
		this.supportingConnection = supportingConnection;
	}

	@Override
	public ConnectorResource getResource() {
		return this.resource;
	}

	@Override
	public List<T> read(ConnectorReadRequest<T> request) {
		throw new UnsupportedOperationException("The " + this.resource.getEndpoint().getType() + " source '"
				+ this.resource.getName() + "' is a stream: only the ETL operation reads its messages");
	}

	@Override
	public void markAsSuccessifullyTerminected() {
	}

	@Override
	public void finalizeCapability(BaseConfiguration openedFrom) {
	}

	@Override
	public <N> N unwrap(Class<N> nativeType) {

		if (nativeType != null && nativeType.isInstance(this.supportingConnection)) {
			return nativeType.cast(this.supportingConnection);
		}

		throw new IllegalArgumentException(
				"Stream reader cannot be unwrapped as " + (nativeType == null ? "null" : nativeType.getName()));
	}
}
