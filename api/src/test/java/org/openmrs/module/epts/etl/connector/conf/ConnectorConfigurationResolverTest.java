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

		ConnectorEndpoint endpoint = ConnectorConfigurationResolver.resolveEndpoint(configured);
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
		DBConnectionInfo resolved = ConnectorConfigurationResolver.resolveEndpoint(configured)
				.unwrap(DBConnectionInfo.class);

		assertEquals(DBConnectionIsolationLevel.TRANSACTION_READ_COMMITTED, resolved.getIsolationLevel());
		assertEquals(Boolean.FALSE, resolved.getDefaultAutoCommit());
		assertEquals(24, resolved.getMaxActiveConnections());
		assertEquals(8, resolved.getMaxIdleConnections());
		assertEquals(2, resolved.getMinIdleConnections());
		assertEquals("sis-rme-empty-db.sql", resolved.getDatabaseSchemaPath());
	}

	@Test
	void shouldRejectInvalidOperationalPropertiesInsteadOfSilentlyUsingDefaults() throws Exception {
		ConnectorEndpointConfiguration invalidIsolation = this.mapper
				.readValue("{\"properties\":{\"isolationLevel\":\"UNKNOWN\"}}", ConnectorEndpointConfiguration.class);

		assertThrows(IllegalArgumentException.class,
				() -> ConnectorConfigurationResolver.resolveEndpoint(invalidIsolation));
		ConnectorEndpointConfiguration invalidPool = this.mapper.readValue(
				"{\"properties\":{\"maxActiveConnections\":\"not-a-number\"}}", ConnectorEndpointConfiguration.class);
		assertThrows(IllegalArgumentException.class, () -> ConnectorConfigurationResolver.resolveEndpoint(invalidPool));
	}

	@Test
	void shouldRejectAnEndpointWhoseConnectorImplementationIsNotInstalled() {
		ConnectorEndpointConfiguration configured = new ConnectorEndpointConfiguration();

		configured.setType(ConnectorType.REST);
		configured.setUri("https://example.test/patients");
		ConnectorEndpoint endpoint = ConnectorConfigurationResolver.resolveEndpoint(configured);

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
		endpoint = ConnectorConfigurationResolver.resolveEndpoint(configured);

		assertTrue(endpoint.supports(ConnectorCapability.READ));
		assertTrue(endpoint.supports(ConnectorCapability.BATCH_READ));
		assertTrue(endpoint.supports(ConnectorCapability.WRITE));
	}

	@Test
	void shouldResolveJdbcTableAndRejectDivergentResourceNames() {
		ConnectorEndpoint endpoint = ConnectorConfigurationResolver.resolveEndpoint(this.connector("db"));
		GenericTableConfiguration table = new GenericTableConfiguration("patient");

		ConnectorResource resource = ConnectorConfigurationResolver.resolveResource(null, table, EtlSide.SRC, endpoint);

		assertEquals("patient", resource.getName());
		assertSame(table, resource.unwrap(GenericTableConfiguration.class));

		ConnectorResourceConfiguration configured = new ConnectorResourceConfiguration();
		configured.setName("another_patient");
		assertThrows(IllegalArgumentException.class,
				() -> ConnectorConfigurationResolver.resolveResource(configured, table, EtlSide.SRC, endpoint));
	}

	@Test
	void shouldUseResourceAliasAsJdbcTableAlias() {
		ConnectorEndpoint endpoint = ConnectorConfigurationResolver.resolveEndpoint(this.connector("db"));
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
	void shouldRejectDuplicateConnectorIds() {
		ConnectorEndpointConfiguration first = this.connector("shared");
		ConnectorEndpointConfiguration duplicate = this.connector("shared");

		assertThrows(IllegalArgumentException.class, () -> new ConnectorRegistry(Arrays.asList(first, duplicate)));
	}

	@Test
	void shouldSelectTheOnlyConnectorWhenNoConnectorIsRequested() {
		ConnectorRegistry registry = new ConnectorRegistry(java.util.Collections.singletonList(this.connector("db")));

		assertSame(registry.get("db"), registry.select(null, null, EtlSide.SRC));
		assertSame(registry.get("db"), registry.select(null, null, EtlSide.DST));
	}

	private ConnectorEndpointConfiguration connector(String id) {
		ConnectorEndpointConfiguration connector = new ConnectorEndpointConfiguration();

		connector.setId(id);
		return connector;
	}

	@Test
	void shouldMapBinaryLogWritingProperty() throws Exception {
		DBConnectionInfo disabled = ConnectorConfigurationResolver.resolveEndpoint(this.mapper
				.readValue("{\"properties\":{\"binaryLogWriting\":\"false\"}}", ConnectorEndpointConfiguration.class))
				.unwrap(DBConnectionInfo.class);
		DBConnectionInfo enabled = ConnectorConfigurationResolver.resolveEndpoint(this.mapper
				.readValue("{\"properties\":{\"binaryLogWriting\":true}}", ConnectorEndpointConfiguration.class))
				.unwrap(DBConnectionInfo.class);
		DBConnectionInfo serverDefault = ConnectorConfigurationResolver.resolveEndpoint(this.mapper
				.readValue("{\"properties\":{\"binaryLogWriting\":\"DEFAULT\"}}", ConnectorEndpointConfiguration.class))
				.unwrap(DBConnectionInfo.class);
		DBConnectionInfo omitted = ConnectorConfigurationResolver
				.resolveEndpoint(this.mapper.readValue("{\"properties\":{}}", ConnectorEndpointConfiguration.class))
				.unwrap(DBConnectionInfo.class);

		assertEquals(Boolean.FALSE, disabled.getBinaryLogWriting());
		assertEquals(Boolean.TRUE, enabled.getBinaryLogWriting());
		assertEquals(null, serverDefault.getBinaryLogWriting());
		assertEquals(null, omitted.getBinaryLogWriting());
		assertThrows(IllegalArgumentException.class,
				() -> ConnectorConfigurationResolver.parseBinaryLogWriting("sometimes"));
	}
}
