package org.openmrs.module.epts.etl.conf;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;

import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.conf.types.EtlOperationType;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;

class EngineSupportTest {

	private static final String POSTGRESQL = "jdbc:postgresql://localhost:5432/db";

	private static final String MYSQL = "jdbc:mysql://localhost:3306/db";

	@Test
	void shouldAcceptTheEtlOnAllEngines() {
		assertDoesNotThrow(
				() -> this.configuration(POSTGRESQL, EtlOperationType.ETL).checkIfEnginesSupportOperations());
	}

	@Test
	void shouldRefuseTheOperationsOnlyAvailableOnMySql() {
		EtlConfiguration configuration = this.configuration(POSTGRESQL, EtlOperationType.CONSOLIDATION);
		EtlConfException error = assertThrows(EtlConfException.class,
				() -> configuration.checkIfEnginesSupportOperations());

		assertTrue(error.getMessage().contains("CONSOLIDATION"));
		assertTrue(error.getMessage().contains("PostgreSQL"));

		assertDoesNotThrow(
				() -> this.configuration(MYSQL, EtlOperationType.CONSOLIDATION).checkIfEnginesSupportOperations());
	}

	@Test
	void shouldIgnoreTheDisabledOperations() {
		EtlConfiguration configuration = this.configuration(POSTGRESQL, EtlOperationType.CONSOLIDATION);

		configuration.getOperations().get(0).setDisabled(true);

		assertDoesNotThrow(() -> configuration.checkIfEnginesSupportOperations());
	}

	private EtlConfiguration configuration(String sourceUri, EtlOperationType type) {
		DBConnectionInfo source = new DBConnectionInfo("user", "password", sourceUri, null);
		EtlOperationConfig operation = new EtlOperationConfig();
		EtlConfiguration configuration = new EtlConfiguration() {

			@Override
			public DBConnectionInfo getDefaultSrcConnInfo() {
				return source;
			}

			@Override
			public DBConnectionInfo getDefaultDstConnInfo() {
				return null;
			}
		};

		operation.setOperationType(type);
		configuration.setOperations(Arrays.asList(operation));

		return configuration;
	}
}
