package org.openmrs.module.epts.etl.connector.conf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;

import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.conf.GenericTableConfiguration;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.ConnectorEndpoint;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.UnsupportedConnectorCapabilityException;
import org.openmrs.module.epts.etl.connector.capability.ConnectorCapability;
import org.openmrs.module.epts.etl.utilities.ObjectMapperProvider;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionIsolationLevel;

import com.fasterxml.jackson.databind.ObjectMapper;

class ConnectorConfigurationResolverTest {

	private final ObjectMapper mapper = new ObjectMapperProvider().getContext(ConnectorEndpointConfiguration.class);

	@Test
	void shouldDefaultMissingTypeToJdbcAndMapNeutralPropertyNames() throws Exception {
		ConnectorEndpointConfiguration configured = this.mapper.readValue(
				"{" + "\"uri\":\"jdbc:mysql://server/openmrs\"," + "\"userName\":\"etl\"," + "\"password\":\"secret\","
						+ "\"properties\":{\"driverClassName\":\"com.mysql.cj.jdbc.Driver\",\"schema\":\"openmrs\"}}",
				ConnectorEndpointConfiguration.class);

		ConnectorEndpoint endpoint = ConnectorConfigurationResolver.resolveEndpoint(configured, null);
		DBConnectionInfo jdbc = endpoint.unwrap(DBConnectionInfo.class);

		assertEquals(ConnectorType.JDBC, configured.getType());
		assertEquals("jdbc:mysql://server/openmrs", jdbc.getConnectionURI());
		assertEquals("etl", jdbc.getDataBaseUserName());
		assertEquals("secret", jdbc.getDataBaseUserPassword());
		assertEquals("com.mysql.cj.jdbc.Driver", jdbc.getDriveClassName());
		assertEquals("openmrs", jdbc.getSchema());
		assertFalse(configured.toString().contains("secret"));
	}

	@Test
	void shouldPreserveOperationalJdbcPropertiesFromConnectorConfiguration() throws Exception {
		ConnectorEndpointConfiguration configured = this.mapper.readValue(
				"{\"properties\":{" + "\"isolationLevel\":\"TRANSACTION_READ_COMMITTED\",\"defaultAutoCommit\":false,"
						+ "\"maxActiveConnections\":\"24\",\"maxIdleConnections\":8,\"minIdleConnections\":\"2\","
						+ "\"databaseSchemaPath\":\"sis-rme-empty-db.sql\"}}",
				ConnectorEndpointConfiguration.class);
		DBConnectionInfo resolved = ConnectorConfigurationResolver.resolveEndpoint(configured, null)
				.unwrap(DBConnectionInfo.class);

		assertEquals(DBConnectionIsolationLevel.TRANSACTION_READ_COMMITTED, resolved.getIsolationLevel());
		assertEquals(Boolean.FALSE, resolved.getDefaultAutoCommit());
		assertEquals(24, resolved.getMaxActiveConnections());
		assertEquals(8, resolved.getMaxIdleConnections());
		assertEquals(2, resolved.getMinIdleConnections());
		assertEquals("sis-rme-empty-db.sql", resolved.getDatabaseSchemaPath());
	}

	@Test
	void shouldKeepLegacyTransactionSettingsUnlessExplicitlyOverridden() throws Exception {
		DBConnectionInfo legacy = new DBConnectionInfo();
		ConnectorEndpointConfiguration configured;
		DBConnectionInfo resolved;

		legacy.setIsolationLevel(DBConnectionIsolationLevel.TRANSACTION_SERIALIZABLE);
		legacy.setDefaultAutoCommit(Boolean.TRUE);
		legacy.setMaxActiveConnections(12);
		configured = this.mapper.readValue("{\"properties\":{\"maxIdleConnections\":3}}",
				ConnectorEndpointConfiguration.class);
		resolved = ConnectorConfigurationResolver.resolveEndpoint(configured, legacy).unwrap(DBConnectionInfo.class);
		assertEquals(DBConnectionIsolationLevel.TRANSACTION_SERIALIZABLE, resolved.getIsolationLevel());
		assertEquals(Boolean.TRUE, resolved.getDefaultAutoCommit());
		assertEquals(12, resolved.getMaxActiveConnections());
		assertEquals(3, resolved.getMaxIdleConnections());

		configured = this.mapper.readValue(
				"{\"properties\":{\"isolationLevel\":\"TRANSACTION_READ_COMMITTED\"," + "\"defaultAutoCommit\":false}}",
				ConnectorEndpointConfiguration.class);
		resolved = ConnectorConfigurationResolver.resolveEndpoint(configured, legacy).unwrap(DBConnectionInfo.class);
		assertEquals(DBConnectionIsolationLevel.TRANSACTION_READ_COMMITTED, resolved.getIsolationLevel());
		assertEquals(Boolean.FALSE, resolved.getDefaultAutoCommit());
		assertEquals(DBConnectionIsolationLevel.TRANSACTION_SERIALIZABLE, legacy.getIsolationLevel());
	}

	@Test
	void shouldRejectInvalidOperationalPropertiesInsteadOfSilentlyUsingDefaults() throws Exception {
		ConnectorEndpointConfiguration invalidIsolation = this.mapper
				.readValue("{\"properties\":{\"isolationLevel\":\"UNKNOWN\"}}", ConnectorEndpointConfiguration.class);

		assertThrows(IllegalArgumentException.class,
				() -> ConnectorConfigurationResolver.resolveEndpoint(invalidIsolation, null));
		ConnectorEndpointConfiguration invalidPool = this.mapper.readValue(
				"{\"properties\":{\"maxActiveConnections\":\"not-a-number\"}}", ConnectorEndpointConfiguration.class);
		assertThrows(IllegalArgumentException.class,
				() -> ConnectorConfigurationResolver.resolveEndpoint(invalidPool, null));
	}

	@Test
	void shouldUseTheUnmodifiedLegacyJdbcConfigurationWhenNewConfigurationIsAbsent() {
		DBConnectionInfo legacy = new DBConnectionInfo();
		ConnectorEndpoint endpoint = ConnectorConfigurationResolver.resolveEndpoint(null, legacy);

		assertSame(legacy, endpoint.unwrap(DBConnectionInfo.class));
		assertTrue(endpoint.supports(ConnectorCapability.TRANSACTIONS));
	}

	@Test
	void shouldMergeExplicitNeutralValuesOverLegacyJdbcValues() {
		DBConnectionInfo legacy = new DBConnectionInfo("old-user", "old-password", "jdbc:mysql://old/db", "old.Driver");
		ConnectorEndpointConfiguration configured = new ConnectorEndpointConfiguration();
		DBConnectionInfo resolved;

		configured.setUserName("new-user");

		resolved = ConnectorConfigurationResolver.resolveEndpoint(configured, legacy).unwrap(DBConnectionInfo.class);

		assertEquals("new-user", resolved.getDataBaseUserName());
		assertEquals("old-password", resolved.getDataBaseUserPassword());
		assertEquals("jdbc:mysql://old/db", resolved.getConnectionURI());
		assertEquals("old.Driver", resolved.getDriveClassName());
	}

	@Test
	void shouldRejectAnEndpointWhoseConnectorImplementationIsNotInstalled() {
		ConnectorEndpointConfiguration configured = new ConnectorEndpointConfiguration();

		configured.setType(ConnectorType.REST);
		configured.setUri("https://example.test/patients");
		ConnectorEndpoint endpoint = ConnectorConfigurationResolver.resolveEndpoint(configured, null);

		assertEquals(ConnectorType.REST, endpoint.getType());
		assertThrows(UnsupportedConnectorCapabilityException.class,
				() -> ConnectorConfigurationResolver.requireDirectionCapability(endpoint, EtlSide.SRC));
	}

	@Test
	void shouldAdvertiseFileSourceAndDestinationCapabilities() {
		ConnectorEndpointConfiguration configured = new ConnectorEndpointConfiguration();
		ConnectorEndpoint endpoint;

		configured.setType(ConnectorType.FILE);
		configured.setUri("data/out");
		endpoint = ConnectorConfigurationResolver.resolveEndpoint(configured, null);

		assertTrue(endpoint.supports(ConnectorCapability.READ));
		assertTrue(endpoint.supports(ConnectorCapability.BATCH_READ));
		assertTrue(endpoint.supports(ConnectorCapability.WRITE));
	}

	@Test
	void shouldResolveLegacyJdbcTableAndRejectDivergentTransitionalNames() {
		DBConnectionInfo jdbc = new DBConnectionInfo();
		ConnectorEndpoint endpoint = ConnectorConfigurationResolver.resolveEndpoint(null, jdbc);
		GenericTableConfiguration table = new GenericTableConfiguration("patient");

		ConnectorResource legacy = ConnectorConfigurationResolver.resolveResource(null, table, EtlSide.SRC, endpoint);

		assertEquals("patient", legacy.getName());
		assertSame(table, legacy.unwrap(GenericTableConfiguration.class));

		ConnectorResourceConfiguration configured = new ConnectorResourceConfiguration();
		configured.setName("another_patient");
		assertThrows(IllegalArgumentException.class,
				() -> ConnectorConfigurationResolver.resolveResource(configured, table, EtlSide.SRC, endpoint));
	}

	@Test
	void shouldUseResourceAliasAsJdbcTableAlias() {
		DBConnectionInfo jdbc = new DBConnectionInfo();
		ConnectorEndpoint endpoint = ConnectorConfigurationResolver.resolveEndpoint(null, jdbc);
		GenericTableConfiguration table = new GenericTableConfiguration("patient");
		ConnectorResourceConfiguration configured = new ConnectorResourceConfiguration();
		ConnectorResource resource;

		configured.setName("patient");
		configured.setAlias("source_patient");

		resource = ConnectorConfigurationResolver.resolveResource(configured, table, EtlSide.SRC, endpoint);

		assertEquals("patient", resource.getName());
		assertEquals("source_patient", resource.getAlias());
		assertEquals("source_patient", table.getTableAlias());
		assertEquals("source_patient", configured.copy().getAlias());
	}

	@Test
	void shouldRejectDuplicateAndReservedConnectorIds() {
		ConnectorEndpointConfiguration first = this.connector("shared");
		ConnectorEndpointConfiguration duplicate = this.connector("shared");

		assertThrows(IllegalArgumentException.class,
				() -> new ConnectorRegistry(Arrays.asList(first, duplicate), null, null));

		ConnectorEndpointConfiguration reserved = this.connector(ConnectorRegistry.LEGACY_SOURCE_CONNECTOR_ID);
		assertThrows(IllegalArgumentException.class,
				() -> new ConnectorRegistry(java.util.Collections.singletonList(reserved), null, null));
	}

	@Test
	void shouldKeepLegacySourceAndDestinationAsSeparateInternalConnectors() {
		DBConnectionInfo source = new DBConnectionInfo();
		DBConnectionInfo destination = new DBConnectionInfo();
		ConnectorRegistry registry = new ConnectorRegistry(null, source, destination);

		assertSame(source, registry.select(null, null, EtlSide.SRC, true).unwrap(DBConnectionInfo.class));
		assertSame(destination, registry.select(null, null, EtlSide.DST, true).unwrap(DBConnectionInfo.class));
	}

	private ConnectorEndpointConfiguration connector(String id) {
		ConnectorEndpointConfiguration connector = new ConnectorEndpointConfiguration();

		connector.setId(id);
		return connector;
	}

	@Test
	void shouldMapBinaryLogWritingProperty() throws Exception {
		DBConnectionInfo disabled = ConnectorConfigurationResolver
				.resolveEndpoint(this.mapper.readValue("{\"properties\":{\"binaryLogWriting\":\"false\"}}",
						ConnectorEndpointConfiguration.class), null)
				.unwrap(DBConnectionInfo.class);
		DBConnectionInfo enabled = ConnectorConfigurationResolver.resolveEndpoint(this.mapper
				.readValue("{\"properties\":{\"binaryLogWriting\":true}}", ConnectorEndpointConfiguration.class), null)
				.unwrap(DBConnectionInfo.class);
		DBConnectionInfo serverDefault = ConnectorConfigurationResolver
				.resolveEndpoint(this.mapper.readValue("{\"properties\":{\"binaryLogWriting\":\"DEFAULT\"}}",
						ConnectorEndpointConfiguration.class), null)
				.unwrap(DBConnectionInfo.class);
		DBConnectionInfo omitted = ConnectorConfigurationResolver
				.resolveEndpoint(this.mapper.readValue("{\"properties\":{}}", ConnectorEndpointConfiguration.class),
						null)
				.unwrap(DBConnectionInfo.class);

		assertEquals(Boolean.FALSE, disabled.getBinaryLogWriting());
		assertEquals(Boolean.TRUE, enabled.getBinaryLogWriting());
		assertEquals(null, serverDefault.getBinaryLogWriting());
		assertEquals(null, omitted.getBinaryLogWriting());
		assertThrows(IllegalArgumentException.class,
				() -> ConnectorConfigurationResolver.parseBinaryLogWriting("sometimes"));
	}
}
