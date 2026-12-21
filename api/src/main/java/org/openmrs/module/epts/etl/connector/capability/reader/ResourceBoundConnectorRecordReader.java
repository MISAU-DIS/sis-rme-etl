package org.openmrs.module.epts.etl.connector.capability.reader;

import java.util.List;

import org.openmrs.module.epts.etl.conf.interfaces.BaseConfiguration;
import org.openmrs.module.epts.etl.connector.ConnectorReadRequest;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;

/**
 * Resource-bound reader used while connector-specific related reads are being
 * migrated. It exposes the correct resource and optional native state, but does
 * not pretend to implement record extraction.
 */
public final class ResourceBoundConnectorRecordReader<T extends EtlDatabaseObject>
		extends AbstractConnectorRecordReader<T> {

	private final ConnectorResource resource;
	private final Object nativeState;

	public ResourceBoundConnectorRecordReader(ConnectorResource resource, Object nativeState) {

		if (resource == null) {
			throw new IllegalArgumentException("resource cannot be null");
		}
		this.resource = resource;
		this.nativeState = nativeState;
	}

	@Override
	public ConnectorResource getResource() {
		return this.resource;
	}

	@Override
	public List<T> read(ConnectorReadRequest<T> request) throws DBException {
		throw new UnsupportedOperationException(
				"Related record extraction has not yet been implemented for resource " + this.resource.getName());
	}

	@Override
	public <N> N unwrap(Class<N> nativeType) {

		if (nativeType != null && this.nativeState != null && nativeType.isInstance(this.nativeState)) {
			return nativeType.cast(this.nativeState);
		}
		throw new IllegalArgumentException("Reader for resource '" + this.resource.getName()
				+ "' cannot be unwrapped as " + (nativeType == null ? "null" : nativeType.getName()));
	}

	@Override
	public void finalizeCapability(BaseConfiguration openedFrom) {

		if (this.nativeState instanceof OpenConnection) {
			OpenConnection connection = (OpenConnection) this.nativeState;

			// The reader owns the connection it was created with
			connection.finalizeConnection(connection.getOpenedFrom());
		}
	}

	@Override
	public void markAsSuccessifullyTerminected() {

		if (this.nativeState instanceof OpenConnection) {
			((OpenConnection) this.nativeState).markAsSuccessifullyTerminated();
		}
	}
}
