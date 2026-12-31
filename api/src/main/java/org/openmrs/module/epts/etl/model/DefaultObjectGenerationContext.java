package org.openmrs.module.epts.etl.model;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.openmrs.module.epts.etl.conf.RefMapping;
import org.openmrs.module.epts.etl.conf.interfaces.ParentTable;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.base.BaseDAO;
import org.openmrs.module.epts.etl.utilities.db.DBUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseDialect;
import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseDialects;
import org.openmrs.module.epts.etl.utilities.db.dialect.SqlIdentifiers;

/**
 * Tracks the default objects being generated on the destination by the current
 * thread, so that recursive relationships (e.g. person.creator -> users and
 * users.person_id -> person, or the self reference users.creator -> users) can
 * be resolved automatically.
 * <p>
 * While a default object of a table is being generated, any other default
 * object that needs a reference to that same table receives a provisional value
 * and the reference is recorded. Once the referenced default object is saved,
 * the provisional values are replaced by the real key. The foreign key checks
 * of the destination session are disabled only while provisional values exist
 * (MySQL only) and restored when the outermost generation ends.
 */
public class DefaultObjectGenerationContext {

	/**
	 * Serializes the generation of default objects; avoids deadlocks between
	 * threads that start generating the defaults of the same cycle from different
	 * tables.
	 */
	public static final Object LOCK = new Object();

	private static final Object PROVISIONAL_VALUE = 0;

	private static final ThreadLocal<DefaultObjectGenerationContext> CURRENT = new ThreadLocal<>();

	private Connection connection;

	private Deque<Frame> frames;

	private List<PendingReference> pendingReferences;

	private boolean foreignKeyChecksDisabled;

	/**
	 * The command which enables again the foreign keys of each table
	 */
	private Map<String, String> foreignKeysToRestore;

	private DefaultObjectGenerationContext(Connection connection) {
		this.connection = connection;
		this.frames = new ArrayDeque<>();
		this.pendingReferences = new ArrayList<>();
		this.foreignKeysToRestore = new LinkedHashMap<>();
	}

	public Connection getConnection() {
		return this.connection;
	}

	/**
	 * Associates the record being built with the generation that is in progress
	 *
	 * @param record the default object being built
	 */
	public void attachRecord(EtlDatabaseObject record) {
		this.frames.peek().record = record;
	}

	/**
	 * Must be called once the default object of the current generation is saved.
	 * The references to this table that were postponed are updated with the saved
	 * key.
	 *
	 * @param savedRecord the default object as it is on the database
	 * @throws DBException
	 */
	public void complete(EtlDatabaseObject savedRecord) throws DBException {
		Frame frame;
		Iterator<PendingReference> iterator;

		frame = this.frames.peek();

		for (ParentTable parent : frame.deferredParents) {
			this.pendingReferences.add(new PendingReference(frame.tableConfiguration, savedRecord, parent));
		}

		frame.deferredParents.clear();

		iterator = this.pendingReferences.iterator();

		while (iterator.hasNext()) {
			PendingReference reference = iterator.next();

			if (reference.parent.getTableName().equalsIgnoreCase(frame.tableConfiguration.getTableName())) {
				this.resolve(reference, savedRecord);

				iterator.remove();
			}
		}
	}

	/**
	 * Ends the current generation. Must always be called (finally block) after
	 * {@link #begin(TableConfiguration, Connection)}
	 *
	 * @throws DBException
	 */
	public void end() throws DBException {
		this.frames.pop();

		if (!this.frames.isEmpty()) {
			return;
		}

		CURRENT.remove();

		try {

			if (!this.pendingReferences.isEmpty()) {
				throw new ForbiddenOperationException(
						"The default objects of the tables " + this.describePendingReferences()
								+ " were saved with provisional references which could" + " not be resolved");
			}
		} finally {
			this.restoreForeignKeyChecks();
		}
	}

	private boolean isInProgress(String tableName) {

		for (Frame frame : this.frames) {

			if (frame.tableConfiguration.getTableName().equalsIgnoreCase(tableName)) {
				return true;
			}
		}

		return false;
	}

	private boolean defer(EtlDatabaseObject record, ParentTable parent) throws DBException {
		Object provisionalValue = PROVISIONAL_VALUE;
		Frame frame;

		frame = this.frames.peek();

		if (frame.record != record) {
			return false;
		}

		if (!frame.tableConfiguration.getPrimaryKey().isSimpleKey()) {
			throw new ForbiddenOperationException(
					"There are recursive relationships between " + frame.tableConfiguration.getTableName() + " and "
							+ parent.getTableName() + " which cannot be automatically resolved because the table "
							+ frame.tableConfiguration.getTableName() + " has a composite primary key. "
							+ "Please manually create the default records on the destination.");
		}

		if (!DBUtilities.isMySQLDB(this.connection) && this.acceptsNull(frame, parent)) {
			provisionalValue = null;
		} else {
			this.disableForeignKeyChecks(frame, parent);
		}

		for (RefMapping map : parent.getRefMapping()) {
			record.setFieldValue(map.getChildFieldNameAsAttClass(), provisionalValue);
		}

		frame.deferredParents.add(parent);

		return true;
	}

	private void resolve(PendingReference reference, EtlDatabaseObject referencedRecord) throws DBException {
		List<Object> params;
		String sql;
		String setClause;

		params = new ArrayList<>();
		setClause = "";

		for (RefMapping map : reference.parent.getRefMapping()) {

			if (!setClause.isEmpty()) {
				setClause += ", ";
			}

			setClause += SqlIdentifiers.quoteIfNeeded(map.getChildFieldName()) + " = ?";

			params.add(referencedRecord.getFieldValue(map.getParentFieldNameAsAttClass()));
		}

		params.add(reference.record.getObjectId().getSimpleValue());

		sql = "UPDATE "
				+ reference.tableConfiguration.generateSqlTableName() + " SET " + setClause + " WHERE " + SqlIdentifiers
						.quoteIfNeeded(reference.tableConfiguration.getPrimaryKey().retrieveSimpleKeyColumnName())
				+ " = ?";

		BaseDAO.executeQueryWithRetryOnError(sql, params.toArray(), this.connection);

		for (RefMapping map : reference.parent.getRefMapping()) {
			reference.record.setFieldValue(map.getChildFieldNameAsAttClass(),
					referencedRecord.getFieldValue(map.getParentFieldNameAsAttClass()));
		}
	}

	private boolean acceptsNull(Frame frame, ParentTable parent) {

		for (RefMapping map : parent.getRefMapping()) {

			if (!this.acceptsNull(frame.tableConfiguration, map.getChildFieldName())) {
				return false;
			}
		}

		return true;
	}

	private boolean acceptsNull(TableConfiguration tableConfiguration, String fieldName) {

		if (tableConfiguration.getFields() == null) {
			return false;
		}

		for (Field field : tableConfiguration.getFields()) {

			if (field.getName().equals(fieldName)) {
				return field.isAllowNull();
			}
		}

		return false;
	}

	private void disableForeignKeyChecks(Frame frame, ParentTable parent) throws DBException {

		if (!DBUtilities.isMySQLDB(this.connection)) {
			this.disableForeignKeysOfTable(frame, parent);

			return;
		}

		if (this.foreignKeyChecksDisabled) {
			return;
		}

		this.executeStatement("SET @etl_saved_foreign_key_checks = @@FOREIGN_KEY_CHECKS", "SET FOREIGN_KEY_CHECKS = 0");

		this.foreignKeyChecksDisabled = true;
	}

	private void restoreForeignKeyChecks() throws DBException {
		List<String> commands = new ArrayList<>(this.foreignKeysToRestore.values());

		this.foreignKeysToRestore.clear();

		if (!commands.isEmpty()) {
			DBUtilities.executeBatch(this.connection, commands.toArray(new String[0]));
		}

		if (!this.foreignKeyChecksDisabled) {
			return;
		}

		this.foreignKeyChecksDisabled = false;

		this.executeStatement("SET FOREIGN_KEY_CHECKS = IFNULL(@etl_saved_foreign_key_checks, 1)");
	}

	private void disableForeignKeysOfTable(Frame frame, ParentTable parent) throws DBException {
		TableConfiguration table = frame.tableConfiguration;
		DatabaseDialect dialect = DatabaseDialects.of(this.connection);

		if (this.foreignKeysToRestore.containsKey(table.generateSqlTableName())) {
			return;
		}

		try {
			String restoreCommands = dialect.disableForeignKeys(table.getSchema(), table.getTableName(),
					this.connection);

			this.foreignKeysToRestore.put(table.generateSqlTableName(), restoreCommands);
		} catch (SQLException e) {
			throw new ForbiddenOperationException("There are recursive relationships between " + table.getTableName()
					+ " and " + parent.getTableName() + ", and the foreign keys could not be temporarily disabled on "
					+ dialect + " (" + e.getMessage()
					+ "). Please manually create the default records on the destination.");
		}
	}

	private void executeStatement(String... sqls) throws DBException {

		try (Statement statement = this.connection.createStatement()) {

			for (String sql : sqls) {
				statement.execute(sql);
			}
		} catch (SQLException exception) {
			throw new DBException(exception);
		}
	}

	private String describePendingReferences() {
		List<String> descriptions;

		descriptions = new ArrayList<>();

		for (PendingReference reference : this.pendingReferences) {
			descriptions.add(reference.tableConfiguration.getTableName() + " -> " + reference.parent.getTableName());
		}

		return descriptions.toString();
	}

	/**
	 * Starts the generation of the default object of the given table
	 *
	 * @param tableConfiguration the table whose default object will be generated
	 * @param connection         the destination connection
	 * @return the context; {@link #end()} must be called when the generation ends
	 */
	public static DefaultObjectGenerationContext begin(TableConfiguration tableConfiguration, Connection connection) {
		DefaultObjectGenerationContext context;

		context = CURRENT.get();

		if (context == null) {
			context = new DefaultObjectGenerationContext(connection);

			CURRENT.set(context);
		} else if (context.isInProgress(tableConfiguration.getTableName())) {
			throw new ForbiddenOperationException("The default object of the table " + tableConfiguration.getTableName()
					+ " is already being generated");
		}

		context.frames.push(new Frame(tableConfiguration));

		return context;
	}

	/**
	 * Tries to postpone the reference from the given record to a parent whose
	 * default object is still being generated (recursive relationship). On success,
	 * the reference receives a provisional value which is replaced once the parent
	 * default object is saved.
	 *
	 * @param record the default object being built
	 * @param parent the parent whose default object is missing
	 * @return true if the reference was postponed; false if there is no recursive
	 *         relationship
	 * @throws DBException
	 */
	public static boolean tryToDeferRecursiveParent(EtlDatabaseObject record, ParentTable parent) throws DBException {
		DefaultObjectGenerationContext context;

		context = CURRENT.get();

		if (context == null || !context.isInProgress(parent.getTableName())) {
			return false;
		}

		return context.defer(record, parent);
	}

	private static class Frame {

		private TableConfiguration tableConfiguration;

		private EtlDatabaseObject record;

		private List<ParentTable> deferredParents;

		private Frame(TableConfiguration tableConfiguration) {
			this.tableConfiguration = tableConfiguration;
			this.deferredParents = new ArrayList<>();
		}
	}

	private static class PendingReference {

		private TableConfiguration tableConfiguration;

		private EtlDatabaseObject record;

		private ParentTable parent;

		private PendingReference(TableConfiguration tableConfiguration, EtlDatabaseObject record, ParentTable parent) {
			this.tableConfiguration = tableConfiguration;
			this.record = record;
			this.parent = parent;
		}
	}
}
