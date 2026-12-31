package org.openmrs.module.epts.etl.conf.startup;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.openmrs.module.epts.etl.conf.DefaultEtlValidator;
import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.StartupScriptExecutionRegistry;
import org.openmrs.module.epts.etl.conf.StartupScriptExecutionRegistry.Decision;
import org.openmrs.module.epts.etl.conf.StartupScriptExecutionRegistry.ExecutionRecord;
import org.openmrs.module.epts.etl.conf.types.DbmsType;
import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.connector.ConnectorEndpoint;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.db.DBUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;

/**
 * Executes the startup scripts explicitly declared on an
 * {@link EtlConfiguration} ("startupScripts"). Each list is bound to one
 * database: before executing anything the ETL checks that the connector of the
 * list is connected to that database and, when defined, that the validators are
 * satisfied.
 */
public class StartupScriptsExecutor {

	private static final Pattern USE_STATEMENT = Pattern.compile("^\\s*USE\\s+",
			Pattern.CASE_INSENSITIVE | Pattern.MULTILINE);

	private static final CommonUtilities utilities = CommonUtilities.getInstance();

	private final EtlConfiguration etlConf;

	private final File startupScriptsDir;

	public StartupScriptsExecutor(EtlConfiguration etlConf) {
		this.etlConf = etlConf;
		this.startupScriptsDir = etlConf.getStartupScriptsDirectory();
	}

	public void executeAll(List<StartupScriptsConfiguration> lists) throws DBException {
		List<StartupScriptsConfiguration> declared = lists != null ? lists : new ArrayList<>();

		for (StartupScriptsConfiguration list : declared) {

			if (list != null) {
				list.setRelatedEtlConf(this.etlConf);
			}
		}

		validate(declared, this.startupScriptsDir);

		this.warnUndeclaredScripts(declared);

		for (StartupScriptsConfiguration list : declared) {

			if (list.mustBeIgnored()) {
				this.etlConf.warn("Startup scripts list '" + list.getName() + "' is disabled. Skipping...");

				continue;
			}

			if (list.hasNoScripts()) {
				this.etlConf.warn(list + " has no scripts. Skipping...");

				continue;
			}

			this.execute(list);
		}
	}

	DBConnectionInfo resolveConnector(StartupScriptsConfiguration list) {
		ConnectorEndpoint endpoint;

		try {
			endpoint = this.etlConf.getInitializedConnectorRegistry().get(list.getConnector());
		} catch (IllegalArgumentException e) {
			throw new EtlConfException(list + ": " + e.getMessage());
		}

		if (endpoint.getType() != ConnectorType.JDBC) {
			throw new EtlConfException(list + ": the connector '" + list.getConnector() + "' is " + endpoint.getType()
					+ ". Only JDBC connectors can run startup scripts");
		}

		return endpoint.unwrap(DBConnectionInfo.class);
	}

	private void execute(StartupScriptsConfiguration list) throws DBException {
		DBConnectionInfo connInfo = this.resolveConnector(list);
		StartupScriptExecutionRegistry registry;
		List<File> files;
		List<String> paths;
		List<String> checksums;
		List<Decision> decisions;
		StringBuilder plan;
		boolean anyToExecute = false;

		this.checkDatabase(list, connInfo);

		registry = new StartupScriptExecutionRegistry(connInfo, this.etlConf);

		files = new ArrayList<>();
		paths = new ArrayList<>();
		checksums = new ArrayList<>();
		decisions = new ArrayList<>();

		plan = new StringBuilder("Startup scripts plan for " + list + " (" + list.resolveRunPolicy() + "):");

		for (String script : list.getScripts()) {
			String path = StartupScriptsConfiguration.normalizePath(script);
			File file = StartupScriptsConfiguration.resolveScriptFile(this.startupScriptsDir, script);
			String checksum = StartupScriptExecutionRegistry.checksum(file);

			ExecutionRecord record = registry.find(path);

			boolean legacy = record == null && registry.isLegacyExecuted(path);

			Decision decision = StartupScriptExecutionRegistry.decide(list.resolveRunPolicy(), record, legacy,
					checksum);

			files.add(file);
			paths.add(path);
			checksums.add(checksum);
			decisions.add(decision);

			anyToExecute = anyToExecute || decision.isExecute();

			plan.append("\n  - ").append(path).append(": ").append(decision);
		}

		this.etlConf.warn(plan.toString());

		if (anyToExecute && list.hasValidators() && !this.checkValidators(list, connInfo)) {
			return;
		}

		for (int i = 0; i < files.size(); i++) {
			Decision decision = decisions.get(i);

			if (decision == Decision.REGISTER_LEGACY_EXECUTION) {
				registry.record(paths.get(i), list.getName(), checksums.get(i), this.etlConf.generateProcessId(),
						StartupScriptExecutionRegistry.STATUS_SUCCESS, null, true);

				continue;
			}

			if (!decision.isExecute()) {
				continue;
			}

			this.warnUseStatements(list, files.get(i));

			try {
				DBUtilities.runScriptOnDbServer(connInfo, files.get(i).getAbsolutePath());
			} catch (Exception e) {
				this.etlConf.err("Error executing the startup script '" + paths.get(i) + "' of " + list, e);

				registry.record(paths.get(i), list.getName(), checksums.get(i), this.etlConf.generateProcessId(),
						StartupScriptExecutionRegistry.STATUS_FAILED, e.getMessage(), false);

				throw e;
			}

			registry.record(paths.get(i), list.getName(), checksums.get(i), this.etlConf.generateProcessId(),
					StartupScriptExecutionRegistry.STATUS_SUCCESS, null, false);
		}
	}

	/**
	 * Checks that the connector is connected to the declared database (by the
	 * connection URI and by the database actually in use on the server).
	 */
	private void checkDatabase(StartupScriptsConfiguration list, DBConnectionInfo connInfo) throws DBException {
		DbmsType engine = connInfo.getDialect().getType();
		String configured = engine.isPostgres() || engine.issSqlServer()
				? connInfo.getDialect().getDatabaseName(connInfo.getConnectionURI())
				: connInfo.determineSchema();
		OpenConnection conn;

		if (!list.getDatabase().equalsIgnoreCase(configured)) {
			throw new EtlConfException(
					list + ": the connector '" + list.getConnector() + "' is connected to the database '" + configured
							+ "' and not to '" + list.getDatabase() + "'. The scripts were NOT executed");
		}

		conn = connInfo.openConnection(this.etlConf);

		try (Statement st = conn.createStatement();
				ResultSet rs = st.executeQuery(connInfo.getDialect().getCurrentDatabaseQuery())) {
			String inUse = rs.next() ? rs.getString(1) : null;

			if (inUse == null || !list.getDatabase().equalsIgnoreCase(inUse)) {
				throw new EtlConfException(list + ": the database in use on the connection is '" + inUse + "' and not '"
						+ list.getDatabase() + "'. The scripts were NOT executed");
			}

			conn.markAsSuccessifullyTerminated();
		} catch (SQLException e) {
			throw e instanceof DBException ? (DBException) e : new DBException(e);
		} finally {
			conn.finalizeConnection(this.etlConf);
		}
	}

	/**
	 * Runs the validators of the list. A validator without connector runs on the
	 * connector of the list.
	 *
	 * @return false if the list must be skipped (a validator with behavior IGNORE
	 *         failed)
	 */
	private boolean checkValidators(StartupScriptsConfiguration list, DBConnectionInfo connInfo) throws DBException {

		for (DefaultEtlValidator validator : list.getValidators()) {

			OpenConnection conn;
			DefaultEtlValidator.ValidationOutcome outcome;
			String msg;

			if (validator.isDisabled()) {
				continue;
			}

			if (!utilities.stringHasValue(validator.getConnector())) {
				validator.setConnector(list.getConnector());
			}

			conn = connInfo.openConnection(this.etlConf);

			try {
				validator.init(this.etlConf, conn);

				outcome = validator.evaluate(conn);

				conn.markAsSuccessifullyTerminated();
			} finally {
				conn.finalizeConnection(this.etlConf);
			}

			if (outcome.isValid()) {
				continue;
			}

			msg = list + ": " + validator.generateFailureMessage(outcome.getObtainedValue());

			if (validator.getBehavior() == ActionOnEtlIssue.LOG) {
				this.etlConf.warn(msg);

				continue;
			}

			if (validator.getBehavior() == ActionOnEtlIssue.IGNORE) {
				this.etlConf.warn(msg + " The scripts of the list were skipped");

				return false;
			}

			throw new EtlConfException(msg + " The scripts were NOT executed");
		}

		return true;
	}

	private void warnUseStatements(StartupScriptsConfiguration list, File script) {

		try {

			if (containsUseStatement(new String(Files.readAllBytes(script.toPath()), StandardCharsets.UTF_8))) {
				this.etlConf.warn("The startup script '" + script + "' of " + list
						+ " contains a USE statement: it can change a database other than '" + list.getDatabase()
						+ "'");
			}
		} catch (IOException e) {
			// The execution itself will report the problem
		}
	}

	/**
	 * Warns about the files on the startup scripts directory which are not declared
	 * on this configuration (they are never executed).
	 */
	private void warnUndeclaredScripts(List<StartupScriptsConfiguration> lists) {

		if (!this.startupScriptsDir.isDirectory()) {
			return;
		}

		Set<String> declared = new HashSet<>();

		for (StartupScriptsConfiguration list : lists) {

			if (list.getScripts() != null) {

				for (String s : list.getScripts()) {
					declared.add(StartupScriptsConfiguration.resolveScriptFile(this.startupScriptsDir, s)
							.getAbsoluteFile().toPath().normalize().toString());
				}
			}
		}

		Path root = this.startupScriptsDir.toPath();

		try (Stream<Path> files = Files.walk(root)) {
			List<String> undeclared = files.filter(Files::isRegularFile)
					.filter(p -> !declared.contains(p.toAbsolutePath().normalize().toString()))
					.map(p -> root.relativize(p).toString().replace('\\', '/')).sorted().collect(Collectors.toList());

			if (!undeclared.isEmpty()) {
				this.etlConf.info("Startup scripts not declared on this configuration (not executed): " + undeclared);
			}
		} catch (IOException e) {
			// Only informative
		}
	}

	/**
	 * Validates the lists of startup scripts (names, connectors, databases and
	 * files).
	 *
	 * @throws EtlConfException if any issue is found
	 */
	public static void validate(List<StartupScriptsConfiguration> lists, File startupScriptsDir) {
		List<String> issues = new ArrayList<>();

		Set<String> names = new HashSet<>();

		for (StartupScriptsConfiguration list : lists) {

			if (list == null) {
				issues.add("startupScripts contains an empty entry");
				continue;
			}

			issues.addAll(list.validate(startupScriptsDir));

			if (list.getName() != null && !names.add(list.getName().toLowerCase())) {
				issues.add("startupScripts '" + list.getName() + "' is duplicated");
			}
		}

		if (!issues.isEmpty()) {
			throw new EtlConfException("Invalid startupScripts:\n - " + String.join("\n - ", issues));
		}
	}

	static boolean containsUseStatement(String sql) {
		return USE_STATEMENT.matcher(sql).find();
	}
}
