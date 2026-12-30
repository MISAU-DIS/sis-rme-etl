package org.openmrs.module.epts.etl.connector.spi;

import java.util.Set;

import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.UnsupportedConnectorTypeException;
import org.openmrs.module.epts.etl.connector.capability.ConnectorCapability;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordWriter;
import org.openmrs.module.epts.etl.connector.messaging.ConnectorMessageReader;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;

/**
 * Implements one {@link ConnectorType}. Providers of the optional modules are
 * discovered with {@link java.util.ServiceLoader} through
 * {@code META-INF/services/} entries named after this interface.
 * <p>
 * A provider is shared by every item and thread of the ETL, so the readers and
 * writers it creates must not share mutable state unless that state is thread
 * safe. Clients that are expensive to open (a Kafka producer, a JMS connection)
 * may be kept by the provider and released in {@link #close()}.
 */
public interface ConnectorProvider extends AutoCloseable {

	ConnectorType getType();

	/**
	 * @return the capabilities advertised by every endpoint of this type
	 */
	Set<ConnectorCapability> getCapabilities();

	/**
	 * Creates a reader for one batch of records read by id intervals.
	 */
	default <T extends EtlDatabaseObject> ConnectorRecordReader<T> createReader(ConnectorReaderContext<T> context) {
		throw new UnsupportedConnectorTypeException(this.getType(), EtlSide.SRC);
	}

	/**
	 * Creates a writer for one batch scope.
	 */
	default <T extends EtlDatabaseObject> ConnectorRecordWriter<T> createWriter(ConnectorWriterContext context) {
		throw new UnsupportedConnectorTypeException(this.getType(), EtlSide.DST);
	}

	/**
	 * Opens a long-lived message session for a source that advertises
	 * {@link ConnectorCapability#STREAM}. The engine owns the session: it polls one
	 * batch at a time and closes the session when the item ends.
	 */
	default <T extends EtlDatabaseObject> ConnectorMessageReader<T> openMessageReader(
			ConnectorReaderContext<T> context) {
		throw new UnsupportedConnectorTypeException(this.getType(), EtlSide.SRC);
	}

	/**
	 * Releases the clients kept by this provider. Called once, when the JVM shuts
	 * down or when {@link ConnectorProviders#closeAll()} is called.
	 */
	@Override
	default void close() {
	}
}
