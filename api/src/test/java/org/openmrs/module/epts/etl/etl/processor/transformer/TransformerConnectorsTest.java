package org.openmrs.module.epts.etl.etl.processor.transformer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.EtlItemConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.EtlSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.JdbcTablePrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.ConnectorEndpoint;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.capability.ConnectorCapability;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader;
import org.openmrs.module.epts.etl.connector.capability.reader.ConnectorRecordReadersAggregator;
import org.openmrs.module.epts.etl.connector.capability.reader.ResourceBoundConnectorRecordReader;
import org.openmrs.module.epts.etl.controller.conf.tablemapping.FieldsMapping;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;

class TransformerConnectorsTest {

	private static final ConnectorEndpoint SOURCE_DB = endpoint(ConnectorType.JDBC, "jdbc:mysql://localhost/source");

	private static final ConnectorEndpoint SOURCE_DB_COPY = endpoint(ConnectorType.JDBC,
			"jdbc:mysql://localhost/source");

	private static final ConnectorEndpoint DESTINATION_DB = endpoint(ConnectorType.JDBC,
			"jdbc:mysql://localhost/destination");

	private static final ConnectorEndpoint JSON_FILE = endpoint(ConnectorType.FILE, "file:///tmp/records.json");

	@Test
	void shouldCompareEndpointsByUri() {
		assertTrue(ConnectorRecordReadersAggregator.sameEndpoint(resource("a", SOURCE_DB), resource("b", SOURCE_DB)));
		assertTrue(ConnectorRecordReadersAggregator.sameEndpoint(resource("a", SOURCE_DB),
				resource("b", SOURCE_DB_COPY)));
		assertFalse(ConnectorRecordReadersAggregator.sameEndpoint(resource("a", SOURCE_DB),
				resource("b", DESTINATION_DB)));
		assertFalse(ConnectorRecordReadersAggregator.sameEndpoint(resource("a", SOURCE_DB), resource("b", null)));
		assertFalse(ConnectorRecordReadersAggregator.sameEndpoint(null, resource("b", SOURCE_DB)));
	}

	@Test
	void shouldUseTheMainReaderWhenItIsOnTheSameJdbcEndpoint() throws Exception {
		ConnectorRecordReader<?> mainReader = reader(resource("obs", SOURCE_DB), connection());
		List<OpenConnection> owned = new ArrayList<>();

		assertSame(mainReader, TransformerConnectors.jdbcReader(resource("person", SOURCE_DB_COPY), mainReader, null,
				null, owned));
		assertTrue(owned.isEmpty());
	}

	@Test
	void shouldUseTheBatchReaderOfTheRequestedEndpoint() throws Exception {
		ConnectorResource mainResource = resource("records", JSON_FILE);
		ConnectorResource destinationResource = resource("person", DESTINATION_DB);
		ConnectorRecordReader<EtlDatabaseObject> mainReader = reader(mainResource, new Object());
		ConnectorRecordReader<EtlDatabaseObject> destinationReader = reader(destinationResource, connection());
		Map<ConnectorResource, ConnectorRecordReader<? extends EtlDatabaseObject>> readers = new IdentityHashMap<>();
		List<OpenConnection> owned = new ArrayList<>();

		readers.put(mainResource, mainReader);
		readers.put(destinationResource, destinationReader);
		new ConnectorRecordReadersAggregator(null, mainReader, readers, Collections.emptyMap());

		assertFalse(TransformerConnectors.isJdbc(mainReader));
		assertSame(destinationReader, TransformerConnectors.jdbcReader(
				resource("person_lookup", endpoint(ConnectorType.JDBC, DESTINATION_DB.getUri())), mainReader, null,
				null, owned));
		assertTrue(owned.isEmpty());
	}

	@Test
	void shouldRecognizeJdbcReaders() {
		assertTrue(TransformerConnectors.isJdbc(reader(resource("obs", SOURCE_DB), connection())));
		assertFalse(TransformerConnectors.isJdbc(reader(resource("obs", SOURCE_DB), new Object())));
		assertFalse(TransformerConnectors.isJdbc(reader(resource("records", JSON_FILE), connection())));
		assertFalse(TransformerConnectors.isJdbc(null));
	}

	@Test
	void shouldReadTheConnectorParameterOfFastSql() throws Exception {
		FieldsMapping field = field();
		FastSqlFieldTransformer transformer;

		transformer = new FastSqlFieldTransformer(
				Arrays.<Object>asList("query:select 1", "connector:destination_db", "name:lookup"),
				field.getTransformationTargetObject(), field);

		assertEquals("destination_db", transformer.getConnector());
		assertEquals("select 1", transformer.getSqlQuery());
	}

	@Test
	void shouldRejectUnknownFastSqlParameters() throws Exception {
		FieldsMapping field = field();

		assertThrows(ForbiddenOperationException.class,
				() -> new FastSqlFieldTransformer(Arrays.<Object>asList("query:select 1", "query_connection:DST"),
						field.getTransformationTargetObject(), field));
	}

	@Test
	void shouldRunFastSqlOnTheRecordConnectorWhenNoConnectorIsGiven() throws Exception {
		FieldsMapping field = field();
		ConnectorResource resource = resource("obs", SOURCE_DB);
		FastSqlFieldTransformer transformer;

		transformer = new FastSqlFieldTransformer(Collections.<Object>singletonList("select 1"),
				field.getTransformationTargetObject(), field);

		assertNull(transformer.getConnector());
		assertSame(resource, transformer.resolveQueryResource(reader(resource, connection())));
	}

	private static FieldsMapping field() throws Exception {
		EtlItemConfiguration item = new EtlItemConfiguration();
		EtlSourceConfiguration source;
		JdbcTablePrimaryDataSourceConfiguration primary;
		EtlDestinationConfiguration destination;
		FieldsMapping field;

		item.setRelatedEtlConf(new EtlConfiguration());
		source = new EtlSourceConfiguration();
		primary = new JdbcTablePrimaryDataSourceConfiguration();
		primary.setTableName("obs");
		primary.setTableAlias("obs_src");
		primary.setFields(Collections.singletonList(Field.fastCreateWithType("value_coded", "INT")));
		source.setTableDataSource(primary);
		item.setSource(source);
		source.initialize(item);
		primary.setParentConf(item);
		destination = new EtlDestinationConfiguration();
		destination.setName("orders");
		destination.setParentConf(item);
		destination.loadDataSourceInfo(null);
		field = new FieldsMapping();
		field.setDstField("person_id");
		field.setTransformer("FAST_SQL_TRANSFORMER");
		field.setTransformationTargetObject(destination);

		return field;
	}

	private static ConnectorRecordReader<EtlDatabaseObject> reader(ConnectorResource resource, Object nativeState) {
		return new ResourceBoundConnectorRecordReader<>(resource, nativeState);
	}

	private static Connection connection() {
		return (Connection) Proxy.newProxyInstance(TransformerConnectorsTest.class.getClassLoader(),
				new Class<?>[] { Connection.class }, (proxy, method, args) -> null);
	}

	private static ConnectorResource resource(String name, ConnectorEndpoint endpoint) {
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
				return endpoint;
			}

			@Override
			public <T> T unwrap(Class<T> nativeType) {
				throw new IllegalArgumentException("No native resource state");
			}
		};
	}

	private static ConnectorEndpoint endpoint(ConnectorType type, String uri) {
		return new ConnectorEndpoint() {

			@Override
			public ConnectorType getType() {
				return type;
			}

			@Override
			public String getUri() {
				return uri;
			}

			@Override
			public String getUserName() {
				return null;
			}

			@Override
			public String getPassword() {
				return null;
			}

			@Override
			public Set<ConnectorCapability> getCapabilities() {
				return EnumSet.noneOf(ConnectorCapability.class);
			}

			@Override
			public <T> T unwrap(Class<T> nativeType) {
				return null;
			}
		};
	}
}
