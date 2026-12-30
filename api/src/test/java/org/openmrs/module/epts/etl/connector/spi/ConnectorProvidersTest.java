package org.openmrs.module.epts.etl.connector.spi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.capability.ConnectorCapability;
import org.openmrs.module.epts.etl.connector.console.ConsoleConnectorProvider;
import org.openmrs.module.epts.etl.connector.file.FileConnectorProvider;
import org.openmrs.module.epts.etl.connector.jdbc.JdbcConnectorProvider;

class ConnectorProvidersTest {

	@AfterEach
	void reload() {
		ConnectorProviders.reload();
	}

	@Test
	void installsTheBuiltInProviders() {
		assertTrue(ConnectorProviders.require(ConnectorType.JDBC) instanceof JdbcConnectorProvider);
		assertTrue(ConnectorProviders.require(ConnectorType.FILE) instanceof FileConnectorProvider);
		assertTrue(ConnectorProviders.require(ConnectorType.CONSOLE) instanceof ConsoleConnectorProvider);
		assertTrue(ConnectorProviders.capabilitiesOf(ConnectorType.FILE).contains(ConnectorCapability.READ));
	}

	@Test
	void namesTheModuleOfAMissingOptionalConnector() {
		ConnectorProviderNotFoundException error;

		error = assertThrows(ConnectorProviderNotFoundException.class,
				() -> ConnectorProviders.require(ConnectorType.JMS));

		assertTrue(error.getMessage().contains("etl-connector-jms"));
		assertEquals(ConnectorType.JMS, error.getType());
		assertNull(ConnectorProviders.find(ConnectorType.KAFKA));
		assertTrue(ConnectorProviders.capabilitiesOf(ConnectorType.KAFKA).isEmpty());
	}

	@Test
	void acceptsProvidersRegisteredProgrammatically() {
		int[] closed = { 0 };
		ConnectorProvider provider = new ConnectorProvider() {

			@Override
			public ConnectorType getType() {
				return ConnectorType.CUSTOM;
			}

			@Override
			public Set<ConnectorCapability> getCapabilities() {
				return Collections.unmodifiableSet(EnumSet.of(ConnectorCapability.WRITE));
			}

			@Override
			public void close() {
				closed[0]++;
			}
		};

		ConnectorProviders.register(provider);

		assertSame(provider, ConnectorProviders.require(ConnectorType.CUSTOM));
		ConnectorProviders.closeAll();
		assertEquals(1, closed[0]);
	}
}
