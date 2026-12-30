package org.openmrs.module.epts.etl.connector.capability.reader;

import java.sql.Connection;
import java.util.Collections;

import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.ConnectorEndpoint;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.capability.ConnectorCapability;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader;
import org.openmrs.module.epts.etl.connector.messaging.DetachedStreamRecordReader;
import org.openmrs.module.epts.etl.connector.messaging.MessageStreamRecordReader;
import org.openmrs.module.epts.etl.connector.messaging.MessageStreamSession;
import org.openmrs.module.epts.etl.connector.spi.ConnectorProvider;
import org.openmrs.module.epts.etl.connector.spi.ConnectorProviders;
import org.openmrs.module.epts.etl.connector.spi.ConnectorReaderContext;
import org.openmrs.module.epts.etl.engine.AbstractEtlSearchParams;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;

/** Selects the source execution adapter for a resolved resource. */
public final class ConnectorRecordReaderFactory {

	private ConnectorRecordReaderFactory() {
	}

	public static <T extends EtlDatabaseObject> ConnectorRecordReader<T> create(ConnectorResource resource,
			AbstractEtlSearchParams<T> searchParams, Connection srcConnection) {
		ConnectorEndpoint endpoint;
		ConnectorProvider provider;
		MessageStreamSession<T> session;

		if (resource == null) {
			throw new IllegalArgumentException("Resolved source resource cannot be null");
		}

		if (resource.getDirection() != EtlSide.SRC) {
			throw new IllegalArgumentException("Record reader requires a SOURCE resource");
		}

		endpoint = resource.getEndpoint();
		endpoint.requireCapabilities(Collections.singleton(ConnectorCapability.READ));

		provider = ConnectorProviders.require(endpoint.getType());
		session = searchParams == null ? null : searchParams.getMessageStreamSession();

		if (session != null && session.getResource() == resource) {
			return new MessageStreamRecordReader<>(session, srcConnection);
		}

		if (endpoint.supports(ConnectorCapability.STREAM)) {
			return new DetachedStreamRecordReader<>(resource, srcConnection);
		}

		return provider.createReader(new ConnectorReaderContext<>(resource, searchParams, srcConnection));
	}
}
