package org.openmrs.module.epts.etl.utilities.db;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.openmrs.module.epts.etl.conf.types.DbmsType;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;

/**
 * Splits a script in the commands which can be executed one by one, following
 * the rules of the command line program of each engine:
 * <ul>
 * <li>the commands end with a semicolon, or with the delimiter defined with
 * DELIMITER on MySQL</li>
 * <li>on SQL Server they end with a line containing only GO</li>
 * <li>on Oracle the blocks, triggers and procedures end with a line containing
 * only a slash</li>
 * </ul>
 */
class SqlScriptParser {

	private static final Pattern DELIMITER_LINE = Pattern
			.compile("(?i)[ \\t]*DELIMITER[ \\t]+(\\S+)[ \\t]*(\\r?\\n|$)");

	private static final Pattern GO_LINE = Pattern.compile("(?i)[ \\t]*GO[ \\t]*(\\r?\\n|$)");

	private static final Pattern SLASH_LINE = Pattern.compile("[ \\t]*/[ \\t]*(\\r?\\n|$)");

	private static final Pattern DOLLAR_QUOTE = Pattern.compile("\\$([A-Za-z_][A-Za-z_0-9]*)?\\$");

	private static final Pattern ORACLE_BLOCK = Pattern.compile("(?is)^(begin|declare|create\\s+(or\\s+replace\\s+)?"
			+ "((non)?editionable\\s+)?(function|procedure|trigger|package|type))\\b.*");

	private static final Pattern COPY_FROM_STDIN = Pattern.compile("(?is)^copy\\b.*\\bfrom\\s+stdin\\b.*");

	private final DbmsType type;

	private final List<Command> commands;

	private String script;

	private int position;

	private int line;

	private String delimiter;

	private StringBuilder current;

	/**
	 * The current command without its comments
	 */
	private StringBuilder currentContent;

	private int currentLine;

	private boolean currentEmpty;

	SqlScriptParser(DbmsType type) {
		this.type = type;
		this.commands = new ArrayList<>();
		this.delimiter = ";";
		this.line = 1;
		this.currentEmpty = true;
		this.current = new StringBuilder();
		this.currentContent = new StringBuilder();
	}

	private boolean isLineStart() {
		return this.position == 0 || this.script.charAt(this.position - 1) == '\n';
	}

	private boolean isInOracleBlock() {
		return this.type.isOracle() && this.script.startsWith(this.delimiter, this.position)
				&& ORACLE_BLOCK.matcher(this.currentContent.toString().trim()).matches();
	}

	List<Command> parse(String content) {
		// The mark at the start of the files written by some Windows programs
		this.script = content.startsWith("\uFEFF") ? content.substring(1) : content;

		while (this.position < this.script.length()) {

			if (this.isLineStart() && this.readSeparatorLine()) {
				continue;
			}

			if (!this.type.issSqlServer() && !this.isInOracleBlock()
					&& this.script.startsWith(this.delimiter, this.position)) {
				this.skip(this.delimiter.length());
				this.finishCommand();
			} else {
				this.readNextPart();
			}
		}

		this.finishCommand();

		return this.commands;
	}

	private boolean readSeparatorLine() {
		Matcher matcher;

		if (this.type.isMysql()) {
			matcher = this.matchHere(DELIMITER_LINE);

			if (matcher == null || !this.currentEmpty) {
				return false;
			}

			this.delimiter = matcher.group(1);
			this.skip(matcher.group().length());

			return true;
		}

		if (this.type.isPostgres() && this.currentEmpty && this.script.charAt(this.position) == '\\') {
			throw new ForbiddenOperationException("The script has a command which only works on psql, on line "
					+ this.line + ". Remove it or generate the script with 'pg_dump --inserts'");
		}

		matcher = this.type.issSqlServer() ? this.matchHere(GO_LINE)
				: this.type.isOracle() ? this.matchHere(SLASH_LINE) : null;

		if (matcher == null) {
			return false;
		}

		this.skip(matcher.group().length());
		this.finishCommand();

		return true;
	}

	/**
	 * Reads the next character, or the complete literal or comment which starts
	 * with it
	 */
	private void readNextPart() {
		char next = this.script.charAt(this.position);
		boolean comment = false;
		int end = this.position + 1;

		if (next == '\'' || next == '"' || next == '`' && this.type.isMysql()) {
			end = this.findLiteralEnd(next);
		} else if (next == '[' && this.type.issSqlServer()) {
			end = this.findEnd("]", this.position + 1);
		} else if (this.script.startsWith("--", this.position) || next == '#' && this.type.isMysql()) {
			end = this.findEnd("\n", this.position);
			comment = true;
		} else if (this.script.startsWith("/*", this.position)) {
			end = this.findEnd("*/", this.position + 2);
			// MySQL executes the content of /*! ... */
			comment = !(this.type.isMysql() && this.script.startsWith("/*!", this.position));
		} else if (next == '$' && this.type.isPostgres()) {
			Matcher quote = this.matchHere(DOLLAR_QUOTE);

			if (quote != null) {
				end = this.findEnd(quote.group(), this.position + quote.group().length());
			}
		}

		this.read(end, comment);
	}

	private int findLiteralEnd(char quote) {
		int end = this.position + 1;

		while (end < this.script.length()) {
			char next = this.script.charAt(end);

			if (next == '\\' && this.type.isMysql() && quote != '`') {
				end += 2;
			} else if (next == quote) {
				return end + 1;
			} else {
				end++;
			}
		}

		return this.script.length();
	}

	private int findEnd(String text, int start) {
		int end = this.script.indexOf(text, start);

		return end < 0 ? this.script.length() : end + text.length();
	}

	private Matcher matchHere(Pattern pattern) {
		Matcher matcher = pattern.matcher(this.script).region(this.position, this.script.length());

		return matcher.lookingAt() ? matcher : null;
	}

	private void read(int end, boolean comment) {
		String part = this.script.substring(this.position, Math.min(end, this.script.length()));

		if (this.currentEmpty && !comment && !part.trim().isEmpty()) {
			this.currentLine = this.line;
			this.currentEmpty = false;
		}

		this.current.append(part);
		this.currentContent.append(comment ? " " : part);
		this.skip(part.length());
	}

	private void skip(int length) {

		for (int i = 0; i < length; i++) {

			if (this.script.charAt(this.position + i) == '\n') {
				this.line++;
			}
		}

		this.position += length;
	}

	private void finishCommand() {

		if (!this.currentEmpty) {
			String content = this.currentContent.toString().trim();

			if (this.type.isPostgres() && COPY_FROM_STDIN.matcher(content).matches()) {
				throw new ForbiddenOperationException("The script has a COPY command with its data, on line "
						+ this.currentLine + ". Generate the script with 'pg_dump --inserts'");
			}

			this.commands.add(new Command(this.current.toString().trim(), this.currentLine));
		}

		this.current = new StringBuilder();
		this.currentContent = new StringBuilder();
		this.currentEmpty = true;
	}

	static class Command {

		private final String sql;

		private final int line;

		Command(String sql, int line) {
			this.sql = sql;
			this.line = line;
		}

		String getSql() {
			return this.sql;
		}

		int getLine() {
			return this.line;
		}
	}
}
