package org.openmrs.module.epts.etl.utilities.db;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseDialect;

/**
 * Executes a script file through JDBC, one command at a time. It stops on the
 * first error, which tells the line of the command on the file.
 */
public class SqlScriptRunner {

	private static final int MAX_COMMAND_ON_ERROR = 300;

	private final Connection conn;

	private final DatabaseDialect dialect;

	public SqlScriptRunner(Connection conn, DatabaseDialect dialect) {
		this.conn = conn;
		this.dialect = dialect;
	}

	public void run(File script) throws IOException, DBException {
		String content = new String(Files.readAllBytes(script.toPath()), StandardCharsets.UTF_8);
		List<SqlScriptParser.Command> commands = new SqlScriptParser(this.dialect.getType()).parse(content);

		for (SqlScriptParser.Command command : commands) {

			try (Statement statement = this.conn.createStatement()) {
				statement.setEscapeProcessing(false);
				statement.execute(command.getSql());

				SqlScriptRunner.readAllResults(statement);
			} catch (SQLException e) {
				String sql = command.getSql();

				if (sql.length() > MAX_COMMAND_ON_ERROR) {
					sql = sql.substring(0, MAX_COMMAND_ON_ERROR) + "...";
				}

				throw new DBException("Error on line " + command.getLine() + " of the script "
						+ script.getAbsolutePath() + ": " + e.getMessage() + "\nCommand: " + sql, e);
			}
		}

		this.commitIfNeeded();
	}

	private void commitIfNeeded() throws DBException {

		try {

			if (!this.conn.getAutoCommit()) {
				this.conn.commit();
			}
		} catch (SQLException e) {
			throw new DBException(e);
		}
	}

	/**
	 * Some drivers only report the errors of the last commands of a group when the
	 * previous results are read
	 */
	private static void readAllResults(Statement statement) throws SQLException {

		while (statement.getMoreResults() || statement.getUpdateCount() != -1) {
			// The results of a script are not used
		}
	}
}
