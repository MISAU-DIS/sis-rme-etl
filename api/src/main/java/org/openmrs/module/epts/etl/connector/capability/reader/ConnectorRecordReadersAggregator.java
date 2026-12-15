package org.openmrs.module.epts.etl.connector.capability.reader;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.BaseConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataSource;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.capability.ConnectorCapabilityProvider;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader;
import org.openmrs.module.epts.etl.connector.capability.aggregator.ConnectorRecordCapabilityProviderAggregator;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.pojo.generic.EtlObjectConfiguration;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;

/** Readers resolved for one ETL worker, indexed by source configuration. */
public final class ConnectorRecordReadersAggregator implements ConnectorRecordCapabilityProviderAggregator {

	private final Map<ConnectorResource, ConnectorRecordReader<? extends EtlDatabaseObject>> readers;
	private final Map<EtlDataSource, ConnectorResource> resourcesByConfiguration;
	private final ConnectorRecordReader<? extends EtlDatabaseObject> primaryReader;
	private final OpenConnection etlSrcConn;
	private final Map<String, ConnectorRecordReader<? extends EtlDatabaseObject>> openedOnDemand;

	public ConnectorRecordReadersAggregator(OpenConnection etlSrcConn,
			Map<ConnectorResource, ConnectorRecordReader<? extends EtlDatabaseObject>> readers,
			Map<EtlDataSource, ConnectorResource> resourcesByConfiguration) {
		this(etlSrcConn, null, readers, resourcesByConfiguration);
	}

	public ConnectorRecordReadersAggregator(OpenConnection etlSrcConn,
			ConnectorRecordReader<? extends EtlDatabaseObject> primaryReader,
			Map<ConnectorResource, ConnectorRecordReader<? extends EtlDatabaseObject>> readers,
			Map<EtlDataSource, ConnectorResource> resourcesByConfiguration) {

		this.primaryReader = primaryReader;
		this.readers = Collections.unmodifiableMap(new IdentityHashMap<>(readers));
		this.resourcesByConfiguration = Collections.unmodifiableMap(new IdentityHashMap<>(resourcesByConfiguration));
		this.etlSrcConn = etlSrcConn;
		this.openedOnDemand = new ConcurrentHashMap<>();
		this.loadAggregatorToAvaliableCapabilities();
	}

	public Connection getEtlSrcConn() {
		return this.etlSrcConn;
	}

	@SuppressWarnings("unchecked")
	public <T extends EtlDatabaseObject> ConnectorRecordReader<T> getPrimary() {

		if (this.primaryReader == null) {
			throw new IllegalStateException("No primary reader was registered");
		}
		return (ConnectorRecordReader<T>) this.primaryReader;
	}

	@SuppressWarnings("unchecked")
	public <T extends EtlDatabaseObject> ConnectorRecordReader<T> get(ConnectorResource resource) {
		ConnectorRecordReader<?> reader = this.readers.get(resource);

		if (reader == null) {
			throw new IllegalArgumentException("No reader registered for source resource " + resource);
		}

		return (ConnectorRecordReader<T>) reader;
	}

	@Override
	public <T extends EtlDatabaseObject> ConnectorRecordReader<T> get(EtlObjectConfiguration configuration) {
		return this.get(this.getResource(configuration));
	}

	public ConnectorResource getResource(EtlObjectConfiguration configuration) {
		ConnectorResource resource = this.resourcesByConfiguration.get(configuration);

		if (resource == null) {
			throw new IllegalArgumentException("No source resource registered for " + configuration);
		}

		return resource;
	}

	/**
	 * Returns a JDBC reader for the endpoint of the given resource. A reader already registered on the
	 * same endpoint is reused; otherwise a connection is opened on the first request and kept until
	 * this aggregator is finalized.
	 *
	 * @param resource the JDBC resource to read from
	 * @param etlConfiguration the configuration used to open the connection
	 * @param openedFrom the configuration requesting the connection
	 * @return the reader bound to the endpoint of the resource
	 * @throws DBException if the connection cannot be opened
	 */
	public ConnectorRecordReader<? extends EtlDatabaseObject> getOrOpen(ConnectorResource resource,
			EtlConfiguration etlConfiguration, BaseConfiguration openedFrom) throws DBException {
		ConnectorRecordReader<? extends EtlDatabaseObject> reader;
		String key;

		reader = this.findJdbcReader(resource);

		if (reader != null) {
			return reader;
		}

		key = resource.getEndpoint().getUri() + "|" + resource.getEndpoint().getUserName();

		synchronized (this.openedOnDemand) {
			reader = this.openedOnDemand.get(key);

			if (reader == null) {
				ResourceBoundConnectorRecordReader<EtlDatabaseObject> opened;

				opened = new ResourceBoundConnectorRecordReader<>(resource,
						etlConfiguration.openResolvedSourceConnectorConnection(resource, openedFrom));
				opened.setAggregator(this);

				this.openedOnDemand.put(key, opened);
				reader = opened;
			}
		}

		return reader;
	}

	private ConnectorRecordReader<? extends EtlDatabaseObject> findJdbcReader(ConnectorResource resource) {

		for (ConnectorRecordReader<? extends EtlDatabaseObject> candidate : this.getAll()) {

			if (candidate.getResource() != null
					&& ConnectorRecordReadersAggregator.sameEndpoint(candidate.getResource(), resource)) {

				try {
					candidate.unwrap(Connection.class);

					return candidate;
				} catch (IllegalArgumentException | ClassCastException e) {
					// Not a JDBC reader: look for another one.
				}
			}
		}

		return null;
	}

	public List<ConnectorRecordReader<? extends EtlDatabaseObject>> getAll() {
		List<ConnectorRecordReader<? extends EtlDatabaseObject>> all = new ArrayList<>(this.readers.values());

		if (this.primaryReader != null && !this.containsIdentity(all, this.primaryReader)) {
			all.add(this.primaryReader);
		}
		return Collections.unmodifiableList(all);
	}

	public <N> List<N> unwrapAll(Class<N> nativeType) {
		List<N> values = new ArrayList<>();

		for (ConnectorRecordReader<?> reader : this.getAll()) {
			N value;

			try {
				value = reader.unwrap(nativeType);
			} catch (IllegalArgumentException e) {
				continue;
			}

			if (!this.containsIdentity(values, value)) {
				values.add(value);
			}
		}
		return Collections.unmodifiableList(values);
	}

	private boolean containsIdentity(List<?> values, Object candidate) {

		for (Object value : values) {

			if (value == candidate) {
				return true;
			}
		}
		return false;
	}

	@Override
	public List<ConnectorCapabilityProvider<?>> collectAvaliableCapabilities() {
		List<ConnectorCapabilityProvider<?>> capabilities = new ArrayList<ConnectorCapabilityProvider<?>>(
				this.readers.values());

		if (this.openedOnDemand != null) {
			capabilities.addAll(this.openedOnDemand.values());
		}

		if (this.primaryReader != null && !this.containsIdentity(capabilities, this.primaryReader)) {
			capabilities.add(this.primaryReader);
		}
		return capabilities;
	}

	@Override
	public void markAvaliableCapabilitiesAsSuccessifullyTerminected() {
		ConnectorRecordCapabilityProviderAggregator.super.markAvaliableCapabilitiesAsSuccessifullyTerminected();

		if (this.etlSrcConn != null) {
			this.etlSrcConn.markAsSuccessifullyTerminated();
		}
	}

	@Override
	public void finalizeAvaliableCapabilities(BaseConfiguration openedFrom) {
		ConnectorRecordCapabilityProviderAggregator.super.finalizeAvaliableCapabilities(openedFrom);

		if (this.etlSrcConn != null) {
			this.etlSrcConn.finalizeConnection(openedFrom);
		}
	}

	/**
	 * Checks whether two resources are served by the same endpoint.
	 *
	 * @param first the first resource
	 * @param second the second resource
	 * @return true when both resources use the same endpoint
	 */
	public static boolean sameEndpoint(ConnectorResource first, ConnectorResource second) {

		if (first == null || second == null || first.getEndpoint() == null || second.getEndpoint() == null) {
			return false;
		}

		if (first.getEndpoint() == second.getEndpoint()) {
			return true;
		}

		return first.getEndpoint().getType() == second.getEndpoint().getType()
				&& first.getEndpoint().getUri() != null
				&& first.getEndpoint().getUri().equals(second.getEndpoint().getUri())
				&& Objects.equals(first.getEndpoint().getUserName(), second.getEndpoint().getUserName());
	}
}
