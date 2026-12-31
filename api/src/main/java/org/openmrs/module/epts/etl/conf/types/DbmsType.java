package org.openmrs.module.epts.etl.conf.types;

import java.sql.Connection;

import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseDialects;

public enum DbmsType {
	// @formatter:off
	ORACLE,
	MYSQL,
	POSTGRESQL,
	SQLSERVER,
	H2;
	// @formatter:on

	public boolean isOracle() {
		return this.equals(ORACLE);
	}

	public boolean isMysql() {
		return this.equals(MYSQL);
	}

	public boolean isPostgres() {
		return this.equals(POSTGRESQL);
	}

	public boolean isH2() {
		return this.equals(H2);
	}

	public boolean issSqlServer() {
		return this.equals(SQLSERVER);
	}

	public static DbmsType determineFromConnection(Connection conn) throws DBException {
		return DatabaseDialects.of(conn).getType();
	}
}
