package org.openmrs.module.epts.etl.utilities.db.dialect;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.sql.Timestamp;

import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.conf.types.DbmsType;
import org.openmrs.module.epts.etl.model.Field;

class DatabaseDialectTest {

	@Test
	void shouldFindTheEngineByTheAddress() {
		assertSame(DbmsType.MYSQL, this.typeOf("jdbc:mysql://host:3306/db"));
		assertSame(DbmsType.POSTGRESQL, this.typeOf("jdbc:postgresql://host:5432/db?currentSchema=s"));
		assertSame(DbmsType.SQLSERVER, this.typeOf("jdbc:sqlserver://host:1433;databaseName=db"));
		assertSame(DbmsType.ORACLE, this.typeOf("jdbc:oracle:thin:@//host:1521/service"));
		assertSame(DbmsType.H2, this.typeOf("jdbc:h2:file:/tmp/stage"));
	}

	@Test
	void shouldNameTheModuleOfTheDriver() {
		assertEquals("etl-driver-postgresql", DatabaseDialects.of(DbmsType.POSTGRESQL).getDriverModule());
		assertEquals("etl-driver-sqlserver", DatabaseDialects.of(DbmsType.SQLSERVER).getDriverModule());
		assertEquals("etl-driver-oracle", DatabaseDialects.of(DbmsType.ORACLE).getDriverModule());
	}

	@Test
	void shouldAdaptTheValuesToTheTypeOfTheColumn() {
		DatabaseDialect dialect = DatabaseDialects.of(DbmsType.POSTGRESQL);

		assertEquals(Timestamp.valueOf("2020-01-02 00:00:00"), this.adapt(dialect, "2020-01-02", "DATETIME"));
		assertEquals(Timestamp.valueOf("2020-01-02 10:20:30"), this.adapt(dialect, "2020-01-02T10:20:30", "DATETIME"));
		assertEquals("not a date", this.adapt(dialect, "not a date", "DATETIME"));
		assertEquals(1, this.adapt(dialect, true, "INT"));
		assertEquals(true, this.adapt(dialect, 1, "BOOLEAN"));
		assertEquals("10000000000", this.adapt(dialect, 1.0E10, "VARCHAR"));
		assertEquals("0.0000001", this.adapt(dialect, new BigDecimal("1E-7"), "VARCHAR"));
		assertEquals("12", this.adapt(dialect, 12, "VARCHAR"));
	}

	@Test
	void shouldNotChangeTheValuesOnMySql() {
		assertEquals("2020-01-02", this.adapt(DatabaseDialects.of(DbmsType.MYSQL), "2020-01-02", "DATETIME"));
	}

	@Test
	void shouldKeepTheNamesInLowerCaseOnOracle() {
		DatabaseDialect dialect = DatabaseDialects.of(DbmsType.ORACLE);

		assertEquals("person", dialect.toEtlName("PERSON"));
		assertEquals("PERSON", dialect.toStoredName("person"));
		assertEquals("MixedCase", dialect.toEtlName("MixedCase"));
		assertEquals("MixedCase", dialect.toStoredName("MixedCase"));
	}

	@Test
	void shouldPaginateWithoutChangingTheQuery() {
		String query = "SELECT * FROM person WHERE name = 'Ana'";

		for (DbmsType type : DbmsType.values()) {
			assertTrue(DatabaseDialects.of(type).paginate(query, 1, 10).contains("name = 'Ana'"), type.name());
		}
	}

	private DbmsType typeOf(String uri) {
		return DatabaseDialects.ofUri(uri).getType();
	}

	private Object adapt(DatabaseDialect dialect, Object value, String type) {
		return dialect.adaptValue(value, Field.fastCreateWithType("column", type));
	}
}
