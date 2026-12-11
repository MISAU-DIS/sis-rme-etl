package org.openmrs.module.epts.etl.connector;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.conf.datasource.JdbcTablePrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.TransformableDataSource;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataSource;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader;
import org.openmrs.module.epts.etl.connector.capability.reader.ConnectorRecordReadersAggregator;
import org.openmrs.module.epts.etl.connector.capability.reader.ResourceBoundConnectorRecordReader;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;

class ConnectorRecordReadersAggregatorTest {

	@Test
	void shouldResolveReadersByConfigurationIdentity() {
		ConnectorResource primaryResource = this.resource("patient");
		ConnectorResource additionalResource = this.resource("person");
		JdbcTablePrimaryDataSourceConfiguration primary = new JdbcTablePrimaryDataSourceConfiguration();
		TransformableDataSource additional = new TransformableDataSource();
		Object primaryNativeState = new Object();
		Object additionalNativeState = new Object();

		ConnectorRecordReader<EtlDatabaseObject> primaryReader = new ResourceBoundConnectorRecordReader<>(
				primaryResource, primaryNativeState);
		ConnectorRecordReader<EtlDatabaseObject> additionalReader = new ResourceBoundConnectorRecordReader<>(
				additionalResource, additionalNativeState);

		Map<ConnectorResource, ConnectorRecordReader<? extends EtlDatabaseObject>> readers = new IdentityHashMap<>();
		Map<EtlDataSource, ConnectorResource> resources;

		readers.put(primaryResource, primaryReader);
		readers.put(additionalResource, additionalReader);
		resources = new IdentityHashMap<>();
		resources.put(primary, primaryResource);
		resources.put(additional, additionalResource);

		ConnectorRecordReadersAggregator scope = new ConnectorRecordReadersAggregator(null, primaryReader, readers,
				resources);

		assertSame(primaryReader, scope.get(primary));
		assertSame(additionalReader, scope.get(additional));
		assertSame(additionalResource, scope.getResource(additional));
		assertEquals(2, scope.getAll().size());
		assertSame(scope, primaryReader.getAggregator());
		assertSame(scope, additionalReader.getAggregator());
		assertThrows(IllegalArgumentException.class, () -> scope.get(new TransformableDataSource()));
	}

	@Test
	void shouldReturnEachNativeStateOnlyOnceByIdentity() {
		ConnectorResource first = this.resource("first");
		ConnectorResource second = this.resource("second");
		Object sharedNativeState = new Object();
		Map<ConnectorResource, ConnectorRecordReader<? extends EtlDatabaseObject>> readers = new IdentityHashMap<>();
		ConnectorRecordReadersAggregator scope;

		readers.put(first, new ResourceBoundConnectorRecordReader<>(first, sharedNativeState));
		readers.put(second, new ResourceBoundConnectorRecordReader<>(second, sharedNativeState));

		scope = new ConnectorRecordReadersAggregator(null, readers, Collections.emptyMap());

		assertEquals(1, scope.unwrapAll(Object.class).size());
		assertSame(sharedNativeState, scope.unwrapAll(Object.class).get(0));
	}

	private ConnectorResource resource(String name) {
		return new ConnectorResource() {
			@Override
			public String getName() {
				return name;
			}

			@Override
			public EtlSide getDirection() {
				return EtlSide.SRC;
			}

			@Override
			public ConnectorEndpoint getEndpoint() {
				return null;
			}

			@Override
			public <T> T unwrap(Class<T> nativeType) {
				throw new IllegalArgumentException("No native resource state");
			}

			@Override
			public String toString() {
				return name;
			}
		};
	}
}
