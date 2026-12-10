package org.openmrs.module.epts.etl.conf.startup;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.openmrs.module.epts.etl.conf.types.StartupScriptPreconditionFailureAction;
import org.openmrs.module.epts.etl.conf.types.StartupScriptRunPolicy;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * A list of startup scripts explicitly bound to one database. The scripts are executed, in the
 * declared order, only on the database named on {@link #database}, reached through the JDBC
 * {@link #connector}. Before executing anything the ETL checks that the connector is really
 * connected to that database.
 *
 * <pre>
 * "startupScripts": [
 *   {
 *     "name": "dst_schema",
 *     "connector": "migr-dst",
 *     "database": "${migrDstDb}",
 *     "scripts": ["dst/prepare_schema.sql"],
 *     "precondition": "select count(*) > 0 from location where location_id = 1",
 *     "runPolicy": "ONCE"
 *   }
 * ]
 * </pre>
 */
public class StartupScriptsConfiguration {

	private static final CommonUtilities utilities = CommonUtilities.getInstance();

	private String name;

	private String connector;

	private String database;

	/**
	 * The scripts, relative to &lt;etlRootDirectory&gt;/dump-scripts/startup (or absolute). On the
	 * JSON it can also be a string with several paths separated by ';' or ','
	 */
	private List<String> scripts;

	/**
	 * Optional SQL executed on the database before the scripts. Its first column must be true
	 * (non zero)
	 */
	private String precondition;

	private StartupScriptPreconditionFailureAction onPreconditionFailure;

	private StartupScriptRunPolicy runPolicy;

	private Boolean disabled;

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getConnector() {
		return connector;
	}

	public void setConnector(String connector) {
		this.connector = connector;
	}

	public String getDatabase() {
		return database;
	}

	public void setDatabase(String database) {
		this.database = database;
	}

	public List<String> getScripts() {
		return scripts;
	}

	public void setScripts(List<String> scripts) {
		this.scripts = expandScripts(scripts);
	}

	/**
	 * Accepts a list or a single string. Each element may hold several paths separated by ';' or ','
	 * (ex: an env placeholder "${migrSrcStartupScripts}"); empty elements are discarded.
	 */
	@JsonSetter("scripts")
	public void setScriptsFromJson(JsonNode node) {
		List<String> raw = new ArrayList<>();

		if (node == null || node.isNull()) {
			this.scripts = null;

			return;
		}

		if (node.isArray()) {
			for (JsonNode e : node) {
				if (!e.isNull()) {
					raw.add(e.asText());
				}
			}
		} else {
			raw.add(node.asText());
		}

		this.scripts = expandScripts(raw);
	}

	public static List<String> expandScripts(List<String> raw) {
		if (raw == null) {
			return null;
		}

		List<String> expanded = new ArrayList<>();

		for (String element : raw) {
			if (element == null) {
				continue;
			}

			for (String part : element.split("[;,]")) {
				if (!part.trim().isEmpty()) {
					expanded.add(part.trim());
				}
			}
		}

		return expanded;
	}

	/**
	 * @return true if the list has no script (ex: the placeholder was empty). Such a list is skipped
	 */
	@JsonIgnore
	public boolean hasNoScripts() {
		return this.scripts == null || this.scripts.isEmpty();
	}

	public String getPrecondition() {
		return precondition;
	}

	public void setPrecondition(String precondition) {
		this.precondition = precondition;
	}

	public StartupScriptPreconditionFailureAction getOnPreconditionFailure() {
		return onPreconditionFailure;
	}

	public void setOnPreconditionFailure(StartupScriptPreconditionFailureAction onPreconditionFailure) {
		this.onPreconditionFailure = onPreconditionFailure;
	}

	public StartupScriptRunPolicy getRunPolicy() {
		return runPolicy;
	}

	public void setRunPolicy(StartupScriptRunPolicy runPolicy) {
		this.runPolicy = runPolicy;
	}

	public Boolean getDisabled() {
		return disabled;
	}

	public void setDisabled(Boolean disabled) {
		this.disabled = disabled;
	}

	@JsonIgnore
	public boolean mustBeIgnored() {
		return Boolean.TRUE.equals(this.disabled);
	}

	@JsonIgnore
	public boolean hasPrecondition() {
		return utilities.stringHasValue(this.precondition);
	}

	@JsonIgnore
	public StartupScriptRunPolicy resolveRunPolicy() {
		return this.runPolicy != null ? this.runPolicy : StartupScriptRunPolicy.ONCE;
	}

	@JsonIgnore
	public StartupScriptPreconditionFailureAction resolveOnPreconditionFailure() {
		return this.onPreconditionFailure != null ? this.onPreconditionFailure
				: StartupScriptPreconditionFailureAction.ABORT;
	}

	/**
	 * Normalizes the path of a script as it is recorded on the database (separator '/', no leading
	 * "./").
	 */
	public static String normalizePath(String path) {
		String p = path.trim().replace('\\', '/');

		while (p.startsWith("./")) {
			p = p.substring(2);
		}

		return p;
	}

	public static File resolveScriptFile(File startupScriptsDir, String path) {
		File f = new File(path.trim());

		return f.isAbsolute() ? f : new File(startupScriptsDir, normalizePath(path));
	}

	/**
	 * Validates this list.
	 *
	 * @param startupScriptsDir the directory where the relative scripts are resolved
	 * @return the issues found
	 */
	public List<String> validate(File startupScriptsDir) {
		List<String> issues = new ArrayList<>();

		String id = "startupScripts '" + (utilities.stringHasValue(this.name) ? this.name : "<no name>") + "': ";

		if (isBlank(this.name)) {
			issues.add(id + "the name is required");
		}

		if (isBlank(this.connector)) {
			issues.add(id + "the connector is required");
		}

		if (isBlank(this.database)) {
			issues.add(id + "the database is required");
		}

		if (hasNoScripts()) {
			return issues;
		}

		Set<String> paths = new HashSet<>();

		for (String script : this.scripts) {
			if (isBlank(script)) {
				issues.add(id + "contains an empty script path");
				continue;
			}

			if (!paths.add(normalizePath(script))) {
				issues.add(id + "the script '" + script + "' is declared more than once");
			}

			File file = resolveScriptFile(startupScriptsDir, script);

			if (!file.isFile()) {
				issues.add(id + "the script '" + script + "' was not found (" + file.getAbsolutePath() + ")");
			}
		}

		return issues;
	}

	private static boolean isBlank(String s) {
		return s == null || s.trim().isEmpty();
	}

	@Override
	public String toString() {
		return "startupScripts[" + this.name + " on " + this.connector + "/" + this.database + "]";
	}
}
