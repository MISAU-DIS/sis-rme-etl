package org.openmrs.module.epts.etl.utilities.db.dialect;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.openmrs.module.epts.etl.conf.types.DbmsType;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;

/**
 * Finds the {@link DatabaseDialect} of a connection
 */
public final class DatabaseDialects {

	private static final List<DatabaseDialect> DIALECTS = Collections.unmodifiableList(Arrays.asList(new MySqlDialect(),
			new PostgreSqlDialect(), new SqlServerDialect(), new OracleDialect(), new H2Dialect()));

	private DatabaseDialects() {
	}

	public static DatabaseDialect of(Connection conn) throws DBException {

		if (conn instanceof OpenConnection) {
			return ((OpenConnection) conn).getDialect();
		}

		try {
			String uri = conn.getMetaData().getURL();
			DatabaseDialect dialect = uri == null ? null : findByUri(uri);

			return dialect != null ? dialect : ofUri(conn.getMetaData().getDriverName());
		} catch (SQLException e) {
			throw DatabaseDialect.wrap(e);
		}
	}

	public static DatabaseDialect ofUri(String connectionUri) {
		DatabaseDialect dialect = findByUri(connectionUri);

		if (dialect == null) {
			throw new ForbiddenOperationException("The database of the address '" + connectionUri
					+ "' is not supported. The supported databases are MySQL, MariaDB, PostgreSQL, SQL Server, Oracle and H2");
		}

		return dialect;
	}

	public static DatabaseDialect of(DbmsType type) {

		for (DatabaseDialect dialect : DIALECTS) {

			if (dialect.getType() == type) {
				return dialect;
			}
		}

		throw new ForbiddenOperationException("There is no dialect for the database " + type);
	}

	private static DatabaseDialect findByUri(String connectionUri) {

		if (connectionUri == null) {
			return null;
		}

		for (DatabaseDialect dialect : DIALECTS) {

			if (dialect.acceptsUri(connectionUri)) {
				return dialect;
			}
		}

		return null;
	}
}
