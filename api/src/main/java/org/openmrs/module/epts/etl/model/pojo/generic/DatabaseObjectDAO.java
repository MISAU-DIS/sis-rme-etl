package org.openmrs.module.epts.etl.model.pojo.generic;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.openmrs.module.epts.etl.conf.Key;
import org.openmrs.module.epts.etl.conf.AbstractTableConfiguration;
import org.openmrs.module.epts.etl.conf.JdbcTableDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.UniqueKeyInfo;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord;
import org.openmrs.module.epts.etl.etl.model.EtlDatabaseObjectSearchParams;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.SearchClauses;
import org.openmrs.module.epts.etl.model.SimpleValue;
import org.openmrs.module.epts.etl.model.base.BaseDAO;
import org.openmrs.module.epts.etl.utilities.DateAndTimeUtilities;
import org.openmrs.module.epts.etl.utilities.EtlLogger;
import org.openmrs.module.epts.etl.utilities.concurrent.TimeCountDown;
import org.openmrs.module.epts.etl.utilities.db.DBUtilities;
import org.openmrs.module.epts.etl.utilities.db.SQLUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseDialect;
import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseDialects;
import org.openmrs.module.epts.etl.utilities.db.dialect.SqlIdentifiers;

public class DatabaseObjectDAO extends BaseDAO {

	private static final EtlLogger LOG = EtlLogger.getLogger(DatabaseObjectDAO.class);

	private static final int MAX_INSERT_RETRIES = 25;

	private static void refreshLastSyncDate(EtlDatabaseObject syncRecord, TableConfiguration tableConfiguration,
			String recordOriginLocationCode, Connection conn) throws DBException {
		Object[] params = { DateAndTimeUtilities.getCurrentSystemDate(conn), recordOriginLocationCode,
				syncRecord.getObjectId() };

		String originDestin = tableConfiguration.isDestinationInstallationType() ? "record_destination_id"
				: "record_origin_id";

		String sql = "";

		sql += " UPDATE " + tableConfiguration.generateFullSrcStageTableName();
		sql += " SET    last_sync_date = ? ";
		sql += " WHERE  record_origin_location_code = ? ";
		sql += "		AND " + originDestin + " = ? ";

		executeQueryWithRetryOnError(sql, params, conn);
	}

	public static void refreshLastSyncDateOnDestination(EtlDatabaseObject syncRecord,
			TableConfiguration tableConfiguration, String recordOriginLocationCode, Connection conn)
			throws DBException {
		refreshLastSyncDate(syncRecord, tableConfiguration, recordOriginLocationCode, conn);
	}

	public static void refreshLastSyncDateOnOrigin(EtlDatabaseObject syncRecord, TableConfiguration tableConfiguration,
			String recordOriginLocationCode, Connection conn) throws DBException {
		refreshLastSyncDate(syncRecord, tableConfiguration, recordOriginLocationCode, conn);
	}

	private static void refreshLastSyncDate(List<EtlDatabaseObject> syncRecords, TableConfiguration tableConfiguration,
			String recordOriginLocationCode, Connection conn) throws DBException {
		Object[] params = { DateAndTimeUtilities.getCurrentSystemDate(conn), recordOriginLocationCode,
				syncRecords.get(0).getObjectId(), syncRecords.get(syncRecords.size() - 1).getObjectId() };

		String originDestin = tableConfiguration.isDestinationInstallationType() ? "record_destination_id"
				: "record_origin_id";

		String sql = "";

		sql += " UPDATE " + tableConfiguration.generateFullSrcStageTableName();
		sql += " SET    last_sync_date = ? ";
		sql += " WHERE  record_origin_location_code = ? ";
		sql += "		AND " + originDestin + " between ? and ? ";

		executeQueryWithRetryOnError(sql, params, conn);
	}

	public static void refreshLastSyncDateOnDestination(List<EtlDatabaseObject> syncRecords,
			TableConfiguration tableConfiguration, String recordOriginLocationCode, Connection conn)
			throws DBException {
		refreshLastSyncDate(syncRecords, tableConfiguration, recordOriginLocationCode, conn);
	}

	public static void refreshLastSyncDateOnOrigin(List<EtlDatabaseObject> syncRecords,
			TableConfiguration tableConfiguration, String recordOriginLocationCode, Connection conn)
			throws DBException {
		refreshLastSyncDate(syncRecords, tableConfiguration, recordOriginLocationCode, conn);
	}

	public static void update(EtlDatabaseObject record, Connection conn) throws DBException {
		Object[] params = record.getUpdateParams();
		String sql = record.getUpdateSQL();

		conn = resolveConnection(record, conn);

		adaptUpdateParams(params, record, conn);

		if (!DatabaseDialects.of(conn).isGeneratedKeyUpdatable()) {
			TableConfiguration tabConf = record.getRelatedConfiguration() == null ? null
					: record.getRelatedConfiguration().retrieveRelatedTableConf();

			if (tabConf != null && tabConf.getPrimaryKey() != null) {
				updateWithoutKeyColumns(params, tabConf, conn);

				return;
			}
		}

		sql = SQLUtilities.tryToPutSchemaOnUpdateScript(sql, conn);

		executeQueryWithRetryOnError(sql, params, conn);
	}

	private static Connection resolveConnection(EtlDatabaseObject record, Connection conn) throws DBException {
		TableConfiguration tabConf = record.getRelatedConfiguration() == null ? null
				: record.getRelatedConfiguration().retrieveRelatedTableConf();

		return tabConf == null ? conn : tabConf.resolveConnection(conn);
	}

	/**
	 * The record is found by its key, so the key keeps the same value. A generated
	 * column cannot be updated, not even with its own value.
	 */
	private static void updateWithoutKeyColumns(Object[] params, TableConfiguration tabConf, Connection conn)
			throws DBException {
		List<Object> usedParams = new ArrayList<>();
		String columns = "";
		int qtyColumns = tabConf.getFields().size();

		for (int i = 0; i < qtyColumns; i++) {
			String name = tabConf.getFields().get(i).getName();

			if (!tabConf.getPrimaryKey().containsKey(new Key(name))) {
				columns = utilities.concatStringsWithSeparator(columns, SqlIdentifiers.quoteIfNeeded(name) + " = ?",
						", ");
				usedParams.add(params[i]);
			}
		}

		if (usedParams.isEmpty()) {
			return;
		}

		for (int i = qtyColumns; i < params.length; i++) {
			usedParams.add(params[i]);
		}

		executeQueryWithRetryOnError(
				SQLUtilities.tryToPutSchemaOnUpdateScript("UPDATE " + tabConf.generateSqlTableName() + " SET " + columns
						+ " WHERE " + tabConf.getPrimaryKey().parseToParametrizedStringConditionWithoutAlias(), conn),
				usedParams.toArray(), conn);
	}

	/**
	 * The parameters of an update are the values of all the columns followed by the
	 * values of the key
	 */
	private static void adaptUpdateParams(Object[] params, EtlDatabaseObject record, Connection conn)
			throws DBException {
		List<Field> columns;
		TableConfiguration tabConf;
		DatabaseDialect dialect = DatabaseDialects.of(conn);

		if (record.getRelatedConfiguration() == null) {
			return;
		}

		tabConf = record.getRelatedConfiguration().requireRelatedTableConf();
		columns = new ArrayList<>();

		if (tabConf.getFields() == null) {
			return;
		}

		columns.addAll(tabConf.getFields());

		if (tabConf.getPrimaryKey() != null) {
			columns.addAll(tabConf.getPrimaryKey().getFields());
		} else if (tabConf.getUniqueKeys() != null) {

			for (UniqueKeyInfo key : tabConf.getUniqueKeys()) {
				columns.addAll(key.getFields());
			}
		}

		if (columns.size() == params.length) {
			adaptParams(params, 0, columns, tabConf, dialect);
		}
	}

	private static void adaptParams(Object[] params, int startAt, List<? extends Field> columns,
			TableConfiguration tabConf, DatabaseDialect dialect) {

		for (int i = 0; i < columns.size(); i++) {
			Field column = columns.get(i);

			if (!column.hasDataType()) {
				column = findColumn(tabConf, column.getName());
			}

			if (column != null) {
				params[startAt + i] = dialect.adaptValue(params[startAt + i], column);
			}
		}
	}

	private static Field findColumn(TableConfiguration tabConf, String name) {

		if (tabConf.getFields() != null) {

			for (Field field : tabConf.getFields()) {

				if (field.getName().equals(name)) {
					return field;
				}
			}
		}

		return null;
	}

	/**
	 * @return the values of the key, ready to be compared with its columns
	 */
	private static Object[] determineKeyParams(UniqueKeyInfo key, TableConfiguration tabConf, Connection conn)
			throws DBException {
		Object[] params = key.parseValuesToArray();

		adaptParams(params, 0, key.getFields(), tabConf, DatabaseDialects.of(conn));

		return params;
	}

	public static EtlDatabaseObject thinGetByRecordOrigin(Integer recordOriginId, String recordOriginLocationCode,
			TableConfiguration parentTableConfiguration, Connection conn) throws DBException {

		if (UUID.randomUUID() != null) {
			throw new ForbiddenOperationException("rever este methodo");
		}

		try {
			Object[] params = { recordOriginId, recordOriginLocationCode };

			String tableName = parentTableConfiguration.getTableName();

			String columnsToSelect = parentTableConfiguration.generateFullAliasedSelectColumns();

			String clauseFromStarting = tableName;
			String sql = "";

			if (parentTableConfiguration.useSharedPKKey()) {
				TableConfiguration sharedTabConf = parentTableConfiguration.getSharedTableConf(conn);

				clauseFromStarting += " INNER JOIN " + sharedTabConf.generateTableNameWithAlias() + " ON "
						+ parentTableConfiguration.getSharedKeyRefInfo(conn).generateJoinCondition() + "\n";

				columnsToSelect += ", \n" + sharedTabConf.generateFullAliasedSelectColumns();
			}

			sql += " SELECT " + columnsToSelect + "\n";
			sql += " FROM  	" + clauseFromStarting + " INNER JOIN "
					+ parentTableConfiguration.generateFullSrcStageTableName() + " ON record_uuid = uuid\n";
			sql += " WHERE 	record_origin_id = ? and record_origin_location_code = ? ";

			return find(parentTableConfiguration.getLoadHealper(),
					parentTableConfiguration.generateEtlRecordClass(parentTableConfiguration.requireEtlSide()), sql,
					params, conn);
		} catch (Exception e) {
			LOG.info("Error trying do retrieve dstRecord on table " + parentTableConfiguration.getTableName() + "["
					+ e.getMessage() + "]");

			TimeCountDown.sleep(2000);

			throw new RuntimeException("Error trying do retrieve dstRecord on table "
					+ parentTableConfiguration.getTableName() + "[" + e.getMessage() + "]");
		}
	}

	public static <T extends EtlDatabaseObject> T getByUniqueKey(TableConfiguration tableConfiguration,
			UniqueKeyInfo uk, Connection conn) throws DBException {
		return getByUniqueKey(tableConfiguration, uk, DBUtilities.determineSchemaName(conn), conn);
	}

	@SuppressWarnings("unchecked")
	private static <T extends EtlDatabaseObject> T getByUniqueKey(TableConfiguration tableConfiguration,
			UniqueKeyInfo uniqueKey, String schema, Connection conn) throws DBException {
		String conditionSQL = "";
		String sql = "";
		T recOnDb;

		conn = tableConfiguration.resolveConnection(conn);

		if (!tableConfiguration.isFullLoaded()) {
			tableConfiguration.fullLoad();
		}

		Object[] params = {};

		uniqueKey.setTabConf(tableConfiguration);

		try {
			params = utilities.setParam(params, determineKeyParams(uniqueKey, tableConfiguration, conn));

			conditionSQL = uniqueKey.parseToParametrizedStringConditionWithAlias();
		} catch (ForbiddenOperationException e) {
		}

		if (conditionSQL.isEmpty()) {
			return null;
		}

		sql += " SELECT " + tableConfiguration.generateFullAliasedSelectColumns() + "\n";
		sql += " FROM     " + tableConfiguration.generateFullTableNameWithAlias() + "\n";
		sql += " WHERE 	" + conditionSQL;

		recOnDb = (T) find(tableConfiguration.getLoadHealper(), tableConfiguration.getEtlRecordClass(), sql, params,
				conn);

		if (recOnDb != null) {
			recOnDb.loadObjectIdData(tableConfiguration);
		}

		return recOnDb;
	}

	@SuppressWarnings("unchecked")
	public static <T extends EtlDatabaseObject> T getByUniqueKeys(T record, Connection conn) throws DBException {
		TableConfiguration tableConfiguration;
		String conditionSQL = "";
		String sql = "";

		record.loadUniqueKeyValues();

		tableConfiguration = record.getRelatedConfiguration().requireRelatedTableConf();

		if (!record.hasAtLeastOnUniqueKeyWIthAllFieldsFilled()) {
			throw new ForbiddenOperationException("No valued uniqueKey found within object: " + record);
		}

		conn = tableConfiguration.resolveConnection(conn);

		Object[] params = {};

		for (UniqueKeyInfo uniqueKey : record.getUniqueKeysInfo()) {

			uniqueKey.setTabConf(tableConfiguration);

			if (!uniqueKey.hasNullFields()) {

				String tmpCodition = "";

				try {
					params = utilities.setParam(params, determineKeyParams(uniqueKey, tableConfiguration, conn));

					tmpCodition = uniqueKey.parseToParametrizedStringConditionWithAlias();
				} catch (ForbiddenOperationException e) {
				}

				if (!tmpCodition.isEmpty()) {

					if (!conditionSQL.isEmpty()) {
						conditionSQL += " OR ";
					}

					conditionSQL += "(" + tmpCodition + ")";
				}
			}
		}

		if (conditionSQL.isEmpty()) {
			return null;
		}

		sql += " SELECT " + tableConfiguration.generateFullAliasedSelectColumns() + "\n";
		sql += " FROM     " + tableConfiguration.generateSelectFromClauseContent() + "\n";
		sql += " WHERE 	" + conditionSQL;

		return (T) find(tableConfiguration.getLoadHealper(), record.getClass(), sql, params, conn);
	}

	public static <T extends EtlDatabaseObject> List<T> getByField(TableConfiguration tableConfiguration,
			String fieldName, String fieldValue, Connection conn) throws DBException {

		Object[] params = { fieldValue };

		@SuppressWarnings("unchecked")
		Class<T> openMRSClass = (Class<T>) tableConfiguration
				.generateEtlRecordClass(tableConfiguration.requireEtlSide());

		String sql = "";

		sql += " SELECT " + tableConfiguration.generateFullAliasedSelectColumns() + "\n";
		sql += " FROM     " + tableConfiguration.generateSelectFromClauseContent() + "\n";
		sql += " WHERE 	" + tableConfiguration.getTableAlias() + "." + SqlIdentifiers.quoteIfNeeded(fieldName) + " = ?";
		sql += " ORDER BY " + tableConfiguration.getTableAlias() + "." + SqlIdentifiers.quoteIfNeeded(fieldName);

		return search(tableConfiguration.getLoadHealper(), openMRSClass, sql, params, conn);
	}

	@SuppressWarnings({ "unchecked", "deprecation" })
	public static <T extends EtlDatabaseObject> T getByOid(TableConfiguration tabConf, Oid oid, Connection conn)
			throws DBException {

		try {

			Class<T> openMRSClass;
			T record;
			Object[] params;
			String sql = "";

			oid.setTabConf(tabConf);

			conn = tabConf.resolveConnection(conn);

			if (!tabConf.isFullLoaded()) {
				tabConf.fullLoad(conn);
			}

			openMRSClass = (Class<T>) tabConf.generateEtlRecordClass(tabConf.requireEtlSide());

			record = openMRSClass.newInstance();

			record.setRelatedConfiguration(tabConf);

			params = determineKeyParams(oid, tabConf, conn);

			sql += " SELECT " + tabConf.generateFullAliasedSelectColumns() + "\n";
			sql += " FROM  	" + tabConf.generateSelectFromClauseContent() + "\n";
			sql += " WHERE 	" + oid.parseToParametrizedStringConditionWithAlias();

			record = find(tabConf.getLoadHealper(), openMRSClass, sql, params, conn);

			if (record != null) {
				record.loadObjectIdData(tabConf);
			}

			return record;

		} catch (InstantiationException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		} catch (IllegalAccessException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		}
	}

	public static List<EtlDatabaseObject> getByParentId(TableConfiguration tableConfiguration, String parentField,
			Integer parentId, Connection conn) throws DBException {
		Object[] params = { parentField };

		String sql = " SELECT * FROM " + tableConfiguration.getTableName() + " WHERE 	" + parentField + " = ?";

		return utilities.parseList(
				search(tableConfiguration.getLoadHealper(), GenericDatabaseObject.class, sql, params, conn),
				EtlDatabaseObject.class);
	}

	public static EtlDatabaseObject getDefaultRecord(TableConfiguration tableConfiguration, Connection conn)
			throws DBException {
		Object[] params = {};

		String sql = "";

		sql += " SELECT " + tableConfiguration.generateFullAliasedSelectColumns() + "\n";
		sql += " FROM  	" + tableConfiguration.generateSelectFromClauseContent() + "\n";

		sql = DatabaseDialects.of(conn).limitToFirstRecord(sql);

		return find(tableConfiguration.getLoadHealper(),
				tableConfiguration.generateEtlRecordClass(tableConfiguration.requireEtlSide()), sql, params, conn);
	}

	public static long countAll(TableConfiguration tableConfiguration, Connection conn) throws DBException {
		Object[] params = {};

		String sql = "";

		sql += " SELECT count(*) value FROM " + tableConfiguration.generateSqlTableName();

		return find(SimpleValue.class, sql, params, conn).longValue();
	}

	public static EtlDatabaseObject getFirstConsistentRecordInOrigin(TableConfiguration tableInfo, Connection conn)
			throws DBException {
		return getConsistentRecordInOrigin(tableInfo, "min", conn);
	}

	public static EtlDatabaseObject getLastConsistentRecordOnOrigin(TableConfiguration tableInfo, Connection conn)
			throws DBException {
		return getConsistentRecordInOrigin(tableInfo, "max", conn);
	}

	private static GenericDatabaseObject getConsistentRecordInOrigin(TableConfiguration tableConfiguration,
			String function, Connection conn) throws DBException {

		String sql = "";
		String table;
		String stageTable;
		String tablesToSelect;
		String simplePk;

		utilities.throwReviewMethodException();

		Object[] params = {};

		table = tableConfiguration.getTableName();
		stageTable = tableConfiguration.generateFullSrcStageTableName();

		tablesToSelect = stageTable + " stage_ INNER JOIN " + table + " src_ on src_.uuid = stage_.record_uuid";

		simplePk = tableConfiguration.getTableAlias() + "."
				+ tableConfiguration.getPrimaryKey().retrieveSimpleKeyColumnName();

		sql += " SELECT " + simplePk + " object_id \n";
		sql += " FROM  	" + tableConfiguration.generateSelectFromClauseContent() + "\n";
		sql += " WHERE 	1 = 1 \n";
		sql += "		AND " + simplePk + " = ";
		sql += " 			 (	SELECT " + function + "(" + tableConfiguration.getPrimaryKey() + ")\n";
		sql += "				FROM   " + tablesToSelect + "\n";
		sql += "				WHERE consistent = 1;\n";

		return find(tableConfiguration.getLoadHealper(), GenericDatabaseObject.class, sql, params, conn);
	}

	public static EtlDatabaseObject getFirstNeverProcessedRecordOnOrigin(TableConfiguration tableInfo, Connection conn)
			throws DBException {
		return getExtremeNeverProcessedRecordOnOrigin(tableInfo, "min", conn);
	}

	public static EtlDatabaseObject getLastNeverProcessedRecordOnOrigin(TableConfiguration tableInfo, Connection conn)
			throws DBException {
		return getExtremeNeverProcessedRecordOnOrigin(tableInfo, "max", conn);
	}

	private static EtlDatabaseObject getExtremeNeverProcessedRecordOnOrigin(TableConfiguration tabConf, String function,
			Connection conn) throws DBException {
		Object[] params = {};

		String sql = "";

		sql += " SELECT " + tabConf.generateFullAliasedSelectColumns();
		sql += " FROM  	" + tabConf.generateSelectFromClauseContent() + "\n";
		sql += " WHERE 	" + tabConf.getPrimaryKey() + "	=	 (	SELECT " + function + "(" + tabConf.getPrimaryKey()
				+ ")\n";
		sql += "													FROM   " + tabConf.getTableName() + " \n";
		sql += "													WHERE  NOT EXISTS ( SELECT * \n";
		sql += "																		FROM "
				+ tabConf.generateFullSrcStageTableName() + "\n";
		sql += "																		WHERE record_origin_id = "
				+ tabConf.getPrimaryKey() + "\n)";
		sql += "												   )";

		return find(tabConf.getLoadHealper(), tabConf.generateEtlRecordClass(tabConf.requireEtlSide()), sql, params,
				conn);
	}

	public static void remove(EtlDatabaseObject record, Connection conn) throws DBException {
		Object[] params;
		TableConfiguration conf;
		String sql;

		record.loadObjectIdData(record.getRelatedConfiguration().requireRelatedTableConf());

		conf = record.getRelatedConfiguration().requireRelatedTableConf();
		conn = conf.resolveConnection(conn);

		params = determineKeyParams(record.getObjectId(), conf, conn);

		sql = " DELETE" + " FROM " + conf.generateSqlTableName() + " WHERE  "
				+ record.getObjectId().parseToParametrizedStringConditionWithoutAlias();

		executeQueryWithRetryOnError(sql, params, conn);
	}

	public static void removeAll(TableConfiguration tabConf, String condition, Connection conn) throws DBException {

		String sql = " DELETE FROM " + tabConf.generateSqlTableName() + " WHERE  " + condition;

		executeQueryWithRetryOnError(sql, null, tabConf.resolveConnection(conn));
	}

	public static int countAllOfOriginParentId(String parentField, Integer parentOriginId, String appOriginCode,
			TableConfiguration tableConfiguration, Connection conn) throws DBException {

		Object[] params = { parentOriginId, appOriginCode };

		String sql = " SELECT count(*) value";
		SimpleValue v;

		sql += " FROM  	" + tableConfiguration.getTableName() + " INNER JOIN "
				+ tableConfiguration.generateFullSrcStageTableName() + " ON record_destination_id = "
				+ tableConfiguration.getPrimaryKey() + "\n";
		sql += " WHERE 	" + parentField + " = ? ";
		sql += "			AND record_origin_location_code = ? ";

		v = find(SimpleValue.class, sql, params, conn);

		return v.intValue();
	}

	public static Integer countAllOfParentId(Class<? extends EtlDatabaseObject> clazz, String parentField,
			Integer parentId, Connection conn) throws DBException {
		Object[] params = { parentId };

		EtlDatabaseObject record = utilities.createInstance(clazz);

		String sql = " SELECT count(*) value" + " FROM     " + record.generateTableName() + " WHERE 	" + parentField
				+ " = ? ";

		SimpleValue v = find(SimpleValue.class, sql, params, conn);

		return v.IntegerValue();
	}

	public static List<? extends EtlDatabaseObject> getByOriginParentId(String parentField, Integer parentOriginId,
			String appOriginCode, TableConfiguration tableConfiguration, Connection conn) throws DBException {
		Object[] params = { parentOriginId, appOriginCode };

		String sql = " SELECT * ";

		sql += " FROM  	" + tableConfiguration.getTableName() + " INNER JOIN "
				+ tableConfiguration.generateFullSrcStageTableName() + " ON record_uuid = uuid\n";
		sql += " WHERE 	" + parentField + " = ? ";
		sql += "			AND record_origin_location_code = ? ";

		return search(tableConfiguration.getLoadHealper(),
				tableConfiguration.generateEtlRecordClass(tableConfiguration.requireEtlSide()), sql, params, conn);
	}

	public static List<? extends EtlDatabaseObject> getByParentIdOnSpecificSchema(TableConfiguration tabConf,
			String parentField, Integer parentId, String schema, Connection conn) throws DBException {
		Object[] params = { parentId };

		Class<? extends EtlDatabaseObject> clazz = tabConf.getEtlRecordClass();

		EtlDatabaseObject record = utilities.createInstance(clazz);

		String sql = " SELECT " + record.generateTableName() + ".*"
				+ (record.generateTableName().equals("patient") ? ", uuid" : "") + " FROM     " + schema + "."
				+ record.generateTableName()
				+ (record.generateTableName().equals("patient")
						? " inner join " + schema + ".person on person_id = patient_id "
						: "")
				+ " WHERE 	" + parentField + " = ?";

		return search(tabConf.getLoadHealper(), clazz, sql, params, conn);
	}

	public static void insert(EtlDatabaseObject record, TableConfiguration tabConf, Connection conn)
			throws DBException {

		// Do not try to resolve exception as it will be resolved by the caller.
		boolean tryToResolveException = false;
		boolean generateOperationResult = false;

		tabConf.logTrace("Starting Insertion of {}", record);

		insert(utilities.parseToList(record), tabConf, tryToResolveException, generateOperationResult, conn);

		tabConf.logTrace("Finalized Insertion of {}", record);
	}

	public static EtlOperationResultHeader<EtlDatabaseObject> load(List<EtlDatabaseObject> objects,
			TableConfiguration tabConf, Connection conn) throws DBException {

		boolean tryToResolveException = true;
		boolean generateOperationResult = true;

		return insert(objects, tabConf, tryToResolveException, generateOperationResult, conn);
	}

	public static void insert(List<EtlDatabaseObject> objects, Connection conn) throws DBException {
		TableConfiguration tabConf;

		if (utilities.listHasNoElement(objects)) {
			return;
		}

		tabConf = objects.get(0).getRelatedConfiguration().requireRelatedTableConf();

		insert(objects, tabConf, conn);
	}

	public static void insert(List<EtlDatabaseObject> objects, TableConfiguration tabConf, Connection conn)
			throws DBException {

		boolean tryToResolveException = true;
		boolean generateOperationResult = false;

		insert(objects, tabConf, tryToResolveException, generateOperationResult, conn);
	}

	private static EtlOperationResultHeader<EtlDatabaseObject> insert(List<EtlDatabaseObject> objects,
			TableConfiguration tabConf, boolean tryToResolveException, boolean generateOperationResult, Connection conn)
			throws DBException {
		EtlOperationResultHeader<EtlDatabaseObject> result = new EtlOperationResultHeader<>(
				new IntervalExtremeRecord());
		List<EtlDatabaseObject> recordsToInsert;
		String sql = null;

		if (utilities.listHasNoElement(objects)) {
			return result;
		}

		conn = tabConf.resolveConnection(conn);

		recordsToInsert = collectRecordsEligibleForInsert(objects);

		if (recordsToInsert.isEmpty()) {
			return result;
		}

		sql = determineInsertFirstPart(recordsToInsert.get(0), tabConf, conn);

		for (EtlDatabaseObject record : recordsToInsert) {
			record.loadObjectIdData(tabConf);
		}

		{

			try {
				List<Long> ids;

				LOG.trace("Executing insertion of " + recordsToInsert.size() + " " + tabConf.getTableName()
						+ " Using query\n\n" + utilities.garantirXCaracteres(sql, 250));

				ids = insertWithRetryOnError(recordsToInsert, sql, tabConf, conn);

				assignGeneratedIdsAfterBatchInsert(recordsToInsert, tabConf, ids);

				if (generateOperationResult) {
					result.addSuccessfulRecords(EtlDatabaseObject.collectAllSrcRelatedOBjects(recordsToInsert));
				}

				LOG.trace("Inserted " + recordsToInsert.size() + " " + tabConf.getTableName());
			} catch (DBException e) {

				// The database may already have rolled back the complete transaction.
				// Let the engine retry the transactional unit instead of falling back to
				// individual inserts on an invalidated transaction.
				if (e.isTemporaryDBErrr()) {
					throw e;
				}

				if (!tryToResolveException && recordsToInsert.size() > 1) {
					throw new ForbiddenOperationException(
							"For multiple records you must explicity indicate that the exception must be resolved");
				}

				if (tryToResolveException) {

					for (EtlDatabaseObject record : recordsToInsert) {

						try {
							record.loadObjectIdData(tabConf);

							record.save(tabConf, conn);

							if (generateOperationResult) {

								if (record.isInEtlProcess() && record.getEtlDefaultEtlException() != null) {
									result.addToRecordsWithUnresolvedErrors(record.getEtlInfo().getRelatedSrcObject(),
											record.getEtlDefaultEtlException());
								} else {
									result.addToRecordsWithNoError(record.getEtlInfo().getRelatedSrcObject());
								}
							}
						} catch (DBException e1) {

							if (e1.getMessage().contains("stage_record_id")) {
								tabConf.getRelatedEtlConf()
										.warn("Error encountered when creating stage record " + record);
							} else {

								if (tabConf.getRelatedEtlConf().getGeneralBehaviourOnEtlException().log()
										&& generateOperationResult) {

									record.getEtlInfo().setExceptionOnEtl(e1);

									result.addToRecordsWithUnresolvedErrors(record.getEtlInfo().getRelatedSrcObject(),
											e1);
								} else {

									EtlExceptionImpl exc = new EtlExceptionImpl(e1, record,
											ActionOnEtlIssue.ABORT_PROCESS);

									tryToLoadObjToException(exc, record);

									throw exc;
								}
							}
						}
					}
				} else {

					if (recordsToInsert.size() == 1) {
						EtlExceptionImpl exc = new EtlExceptionImpl(e, recordsToInsert.get(0),
								ActionOnEtlIssue.ABORT_PROCESS);

						tryToLoadObjToException(exc, recordsToInsert.get(0));

						throw exc;
					}

					throw e;
				}
			}
		}

		return result;
	}

	/**
	 * @return the insert of the given record until the list of columns
	 */
	private static String determineInsertFirstPart(EtlDatabaseObject record, TableConfiguration tabConf,
			Connection conn) throws DBException {
		String sql = tabConf.includePrimaryKeyOnInsert() ? record.getInsertSQLWithObjectId()
				: record.getInsertSQLWithoutObjectId();

		sql = sql.substring(0, sql.toUpperCase().lastIndexOf("VALUES")).trim();

		if (tabConf.useMysqlInsertIgnore()) {
			sql = SQLUtilities.addInsertIgnoreOnInsertScript(sql, conn);
		}

		return sql;
	}

	/**
	 * A temporary error is only retried here if each statement has its own
	 * transaction. Otherwise the caller must repeat the complete transaction.
	 */
	private static List<Long> insertWithRetryOnError(List<EtlDatabaseObject> records, String insertFirstPart,
			TableConfiguration tabConf, Connection conn) throws DBException {
		RecordInserter inserter = new RecordInserter(insertFirstPart, tabConf, conn);
		int attempts = 0;

		while (true) {

			try {
				return inserter.insert(records);
			} catch (DBException e) {
				attempts++;

				if (!e.isTemporaryDBErrr() || attempts > MAX_INSERT_RETRIES || !isAutoCommit(conn)) {
					throw e;
				}

				LOG.warn("Temporary error while inserting on {}: {}. Retrying [{}] of [{}]", tabConf.getTableName(),
						e.getMessage(), attempts, MAX_INSERT_RETRIES);

				TimeCountDown.sleep(500);
			}
		}
	}

	private static boolean isAutoCommit(Connection conn) throws DBException {

		try {
			return conn.getAutoCommit();
		} catch (SQLException e) {
			throw new DBException(e);
		}
	}

	private static List<EtlDatabaseObject> collectRecordsEligibleForInsert(List<EtlDatabaseObject> objects) {
		List<EtlDatabaseObject> recordsToInsert = new ArrayList<>(objects.size());

		for (EtlDatabaseObject record : objects) {

			if (record.isExcluded() || record.isInEtlProcess() && record.getEtlInfo().hasExceptionOnEtl()) {
				continue;
			}
			recordsToInsert.add(record);
		}
		return recordsToInsert;
	}

	private static void assignGeneratedIdsAfterBatchInsert(List<EtlDatabaseObject> insertedRecords,
			TableConfiguration tabConf, List<Long> generatedIds) {

		if (tabConf.includePrimaryKeyOnInsert()) {
			return;
		}

		if (!tabConf.useSimplePk()) {
			throw new ForbiddenOperationException(
					"Cannot assign generated IDs to a table with a composite primary key: " + tabConf.getTableName());
		}

		if (generatedIds == null || generatedIds.size() != insertedRecords.size()) {
			throw new ForbiddenOperationException(
					"Expected " + insertedRecords.size() + " generated IDs after inserting " + tabConf.getTableName()
							+ " but received " + (generatedIds == null ? 0 : generatedIds.size()));
		}

		for (int i = 0; i < insertedRecords.size(); i++) {
			insertedRecords.get(i).loadObjectIdData(tabConf, generatedIds.get(i));
		}
	}

	static void tryToLoadObjToException(EtlExceptionImpl e, EtlDatabaseObject obj) {
		obj = obj.isInEtlProcess() ? obj.getEtlInfo().getRelatedSrcObject() : obj;

		e.setEtlObject(obj);
	}

	public static Integer getAvaliableObjectId(TableConfiguration tabConf, Integer maxAcceptableId, Connection conn)
			throws DBException {
		String pkName;
		String sql = "";
		SimpleValue maxId;

		if (maxAcceptableId <= 0) {
			throw new ForbiddenOperationException("There was not find any avaliable id for " + tabConf.getTableName());
		}

		if (tabConf.getPrimaryKey().isCompositeKey()) {
			throw new ForbiddenOperationException("The key for table " + tabConf.getTableName()
					+ " is composite. You cannot determine de avaliable ObjectId");
		}

		if (!tabConf.getPrimaryKey().retrieveSimpleKey().isNumericColumnType()) {
			throw new ForbiddenOperationException("The key should be numeric...!");
		}

		pkName = tabConf.getPrimaryKey().retrieveSimpleKey().getName();

		sql += " SELECT max(" + SqlIdentifiers.quoteIfNeeded(pkName) + ") value\n";
		sql += " FROM  	" + tabConf.generateSqlTableName();

		maxId = find(SimpleValue.class, sql, null, conn);

		if (maxId == null || !maxId.hasValue() || maxId.longValue() < maxAcceptableId) {
			return maxAcceptableId;
		}

		if (getByOid(tabConf, Oid.fastCreate(pkName, maxAcceptableId - 1), conn) == null) {
			return maxAcceptableId - 1;
		}

		return getAvaliableObjectId(tabConf, maxAcceptableId - 1, conn);
	}

	public static Long getFirstRecord(TableConfiguration tableConf, Connection conn)
			throws DBException, ForbiddenOperationException {
		return getSpecificRecord(tableConf, "min", conn);
	}

	public static Long getLastRecord(TableConfiguration tableConf, Connection conn)
			throws DBException, ForbiddenOperationException {
		return getSpecificRecord(tableConf, "max", conn);
	}

	public static Long getSpecificRecord(TableConfiguration tableConf, String function, Connection conn)
			throws DBException, ForbiddenOperationException {

		String sql = "";
		SimpleValue v;

		sql += " SELECT " + function + "("
				+ SqlIdentifiers.quoteIfNeeded(tableConf.getPrimaryKey().asSimpleKey().getName()) + ") value\n";
		sql += " FROM " + tableConf.generateSqlTableName();

		Object[] params = {};

		v = find(SimpleValue.class, sql, params, conn);

		return v != null && v.hasValue() ? v.longValue() : 0L;
	}

	public static Long getFirstRecord(EtlDatabaseObjectSearchParams searchParams, Connection conn)
			throws DBException, ForbiddenOperationException {
		return getSpecificRecord(searchParams, "min", conn);
	}

	public static Long getLastRecord(EtlDatabaseObjectSearchParams searchParams, Connection conn)
			throws DBException, ForbiddenOperationException {
		return getSpecificRecord(searchParams, "max", conn);
	}

	public static Long getSpecificRecord(EtlDatabaseObjectSearchParams searchParams, String function, Connection conn)
			throws DBException, ForbiddenOperationException {

		SearchClauses<EtlDatabaseObject> searchClauses = searchParams.generateSearchClauses(null, null, null, conn,
				null);
		SimpleValue v;

		searchClauses.setColumnsToSelect(
				function + "(" + searchParams.getConfig().requireJdbcPrimaryDataSource().getPrimaryKey() + ") value");

		Object[] params = {};

		v = find(SimpleValue.class, searchClauses.generateSQL(conn), params, conn);

		return v != null && v.hasValue() ? v.longValue() : 0L;
	}

	public static EtlDatabaseObject getFirstOutDatedRecordInDestination(TableConfiguration tableConfiguration,
			Connection conn) throws DBException {
		return getOutDatedRecordInDestination(tableConfiguration, "min", conn);
	}

	public static EtlDatabaseObject getLastOutDatedRecordInDestination(TableConfiguration tableConfiguration,
			Connection conn) throws DBException {
		return getOutDatedRecordInDestination(tableConfiguration, "max", conn);
	}

	private static GenericDatabaseObject getOutDatedRecordInDestination(TableConfiguration tableConfiguration,
			String function, Connection conn) throws DBException {
		Object[] params = {};

		String sql = "";

		String table = tableConfiguration.getTableName();
		String stageTable = tableConfiguration.generateFullSrcStageTableName();

		String tablesToSelect = stageTable + " src_ INNER JOIN " + tableConfiguration.generateTableNameWithAlias()
				+ "  ON " + tableConfiguration.getTableAlias() + ".uuid = src_.record_uuid";
		String startingClause = "1 != 1 ";
		String dateVoidedClause = "";
		String dateChangedClause = "";
		String simpleKey;

		if (tableConfiguration.useSharedPKKey()) {
			tablesToSelect += "INNER JOIN " + tableConfiguration.getSharedTableConf(conn).generateTableNameWithAlias()
					+ " ON " + tableConfiguration.getSharedKeyRefInfo(conn).generateJoinCondition();
		}

		if (!tableConfiguration.hasNoDateVoidedField()) {
			dateVoidedClause += " or (dest_.date_voided is null and src_.record_date_voided is not null) ";
			dateVoidedClause += " or (dest_.date_voided is not null and src_.record_date_voided is null) ";
			dateVoidedClause += " or (dest_.date_voided < src_.record_date_voided)";
		}

		if (!tableConfiguration.hasNotDateChangedField()) {
			dateChangedClause += " or (dest_.date_changed is null and src_.record_date_changed is not null) ";
			dateChangedClause += " or (dest_.date_changed is not null and src_.record_date_changed is null) ";
			dateChangedClause += " or (dest_.date_changed < src_.record_date_changed)";
		}

		simpleKey = tableConfiguration.getPrimaryKey().retrieveSimpleKeyColumnName();

		sql += " SELECT " + simpleKey + " object_id \n";
		sql += " FROM  	" + table + "\n";
		sql += " WHERE 	1 = 1 \n";
		sql += "		AND " + simpleKey + " = ";
		sql += " 			 (	SELECT " + function + "(" + simpleKey + ")\n";
		sql += "				FROM   " + tablesToSelect + "\n";
		sql += "				WHERE 1= 1\n";
		sql += "					AND (" + startingClause + dateVoidedClause + dateChangedClause + "))";

		return find(GenericDatabaseObject.class, sql, params, conn);
	}

	public static EtlDatabaseObject getFirstPhantomRecordInDestination(TableConfiguration tableConfiguration,
			Connection conn) throws DBException {
		return getPhantomRecordInDestination(tableConfiguration, "min", conn);
	}

	public static EtlDatabaseObject getLastPhantomRecordInDestination(TableConfiguration tableConfiguration,
			Connection conn) throws DBException {
		return getPhantomRecordInDestination(tableConfiguration, "max", conn);
	}

	private static EtlDatabaseObject getPhantomRecordInDestination(TableConfiguration tableConfiguration,
			String function, Connection conn) throws DBException {
		Object[] params = {};

		String sql = "";

		String table = tableConfiguration.getTableName();
		String stageTable = tableConfiguration.generateFullSrcStageTableName();

		String tablesToSelect = stageTable + " src_ RIGHT JOIN " + tableConfiguration.generateTableNameWithAlias()
				+ "  on " + tableConfiguration.getTableAlias() + ".uuid = src_.record_uuid";

		if (tableConfiguration.useSharedPKKey()) {
			tablesToSelect += "\n RIGHT JOIN "
					+ tableConfiguration.getSharedTableConf(conn).generateTableNameWithAlias() + " ON "
					+ tableConfiguration.getSharedKeyRefInfo(conn).generateJoinCondition();
		}

		sql += " SELECT " + tableConfiguration.getPrimaryKey().retrieveSimpleKeyColumnName() + " object_id \n";
		sql += " FROM  	" + table + "\n";
		sql += " WHERE 	1 = 1 \n";
		sql += "		AND " + tableConfiguration.getPrimaryKey() + " = ";
		sql += " 			 (	SELECT " + function + "("
				+ tableConfiguration.getPrimaryKey().retrieveSimpleKeyColumnName() + ")\n";
		sql += "				FROM   " + tablesToSelect + "\n";
		sql += "				WHERE id IS NULL\n)";

		return find(GenericDatabaseObject.class, sql, params, conn);
	}

	public static EtlDatabaseObject getFirstOutDatedRecordInDestination_(TableConfiguration tableConfiguration,
			Connection conn) throws DBException {
		return getOutDatedRecordInDestination_(tableConfiguration, "min", conn);
	}

	public static EtlDatabaseObject getLastOutDatedRecordInDestination_(TableConfiguration tableConfiguration,
			Connection conn) throws DBException {
		return getOutDatedRecordInDestination_(tableConfiguration, "max", conn);
	}

	private static GenericDatabaseObject getOutDatedRecordInDestination_(TableConfiguration tableConfiguration,
			String function, Connection conn) throws DBException {
		Object[] params = {};

		String sql = "";

		String table = tableConfiguration.getTableName();
		String stageTable = tableConfiguration.generateFullSrcStageTableName();

		String tablesToSelect = stageTable + " src_ INNER JOIN " + tableConfiguration.generateTableNameWithAlias()
				+ "  on " + tableConfiguration.getTableAlias() + ".uuid = src_.record_uuid";
		String startingClause = "1 != 1 ";
		String dateVoidedClause = "";
		String dateChangedClause = "";

		if (tableConfiguration.useSharedPKKey()) {
			tablesToSelect += "\n INNER JOIN "
					+ tableConfiguration.getSharedTableConf(conn).generateTableNameWithAlias() + " ON "
					+ tableConfiguration.getSharedKeyRefInfo(conn).generateJoinCondition();
		}

		if (!tableConfiguration.hasNoDateVoidedField()) {
			dateVoidedClause += " or (dest_.date_voided is null and src_.record_date_voided is not null) ";
			dateVoidedClause += " or (dest_.date_voided is not null and src_.record_date_voided is null) ";
			dateVoidedClause += " or (dest_.date_voided < src_.record_date_voided)";
		}

		if (!tableConfiguration.hasNotDateChangedField()) {
			dateChangedClause += " or (dest_.date_changed is null and src_.record_date_changed is not null) ";
			dateChangedClause += " or (dest_.date_changed is not null and src_.record_date_changed is null) ";
			dateChangedClause += " or (dest_.date_changed < src_.record_date_changed)";
		}

		sql += " SELECT " + tableConfiguration.getPrimaryKey().parseFieldNamesToCommaSeparatedString() + " \n";
		sql += " FROM  	" + table + "\n";
		sql += " WHERE 	1 = 1 \n";
		sql += "		AND " + tableConfiguration.getPrimaryKey() + " = ";
		sql += " 			 (	SELECT " + function + "(" + tableConfiguration.getPrimaryKey() + ")\n";
		sql += "				FROM   " + tablesToSelect + "\n";
		sql += "				WHERE 1= 1\n";
		sql += "					AND (" + startingClause + dateVoidedClause + dateChangedClause + "))";

		return find(tableConfiguration.getLoadHealper(), GenericDatabaseObject.class, sql, params, conn);
	}

	public static EtlOperationResultHeader<EtlDatabaseObject> updateAll(List<EtlDatabaseObject> objects,
			AbstractTableConfiguration config, Connection conn) throws DBException {

		EtlOperationResultHeader<EtlDatabaseObject> result = new EtlOperationResultHeader<>(
				new IntervalExtremeRecord());

		for (EtlDatabaseObject record : objects) {
			record.update(config, conn);

			result.addToRecordsWithNoError(record.getEtlInfo().getRelatedSrcObject());
		}

		return result;
	}

	public static EtlOperationResultHeader<EtlDatabaseObject> deleteAll(List<EtlDatabaseObject> objects,
			AbstractTableConfiguration config, Connection conn) throws DBException {

		EtlOperationResultHeader<EtlDatabaseObject> result = new EtlOperationResultHeader<>(
				new IntervalExtremeRecord());

		for (EtlDatabaseObject record : objects) {

			try {
				record.delete(conn);
			} catch (DBException e) {

				if (!config.getRelatedEtlConf().resolveExceptionBehavior(e.getAction()).ignore()) {
					throw e;
				}
			}

			result.addToRecordsWithNoError(record.isSrcObject() ? record : record.getEtlInfo().getRelatedSrcObject());
		}

		return result;
	}

	private static Object adaptPatchValue(Object value, String patchField, TableConfiguration dstConf, Connection conn)
			throws DBException {
		Field column = findColumn(dstConf, patchField);

		return column == null ? value : DatabaseDialects.of(conn).adaptValue(value, column);
	}

	private static void patch(EtlDatabaseObject record, JdbcTableDestinationConfiguration dstConf, Connection conn)
			throws DBException {
		List<Object> params = new java.util.ArrayList<>();
		String setClause = "";
		String sql;

		if (!utilities.listHasElement(dstConf.getPatchFields())) {
			return;
		}

		for (String patchField : dstConf.getPatchFields()) {
			setClause = utilities.concatStringsWithSeparator(setClause,
					SqlIdentifiers.quoteIfNeeded(patchField) + " = ?", ", ");

			params.add(adaptPatchValue(record.getFieldValue(patchField), patchField, dstConf, conn));
		}

		for (Object keyValue : determineKeyParams(record.getObjectId(), dstConf, conn)) {
			params.add(keyValue);
		}

		sql = "UPDATE " + dstConf.generateSqlTableName() + " SET " + setClause + " WHERE "
				+ record.getObjectId().parseToParametrizedStringConditionWithoutAlias();

		executeQueryWithRetryOnError(sql, params.toArray(), conn);
	}

	public static EtlOperationResultHeader<EtlDatabaseObject> update(List<EtlDatabaseObject> objects,
			JdbcTableDestinationConfiguration dstConf, Connection conn) throws DBException {

		EtlOperationResultHeader<EtlDatabaseObject> result = new EtlOperationResultHeader<>(
				new IntervalExtremeRecord());

		for (EtlDatabaseObject record : objects) {
			EtlDatabaseObject recordOnDB = DatabaseObjectDAO.getByOid(dstConf, record.getObjectId(), conn);

			if (recordOnDB == null) {
				throw new ForbiddenOperationException("Atempt to update not existing record: " + record);
			}

			if (dstConf.hasActionWhenRecordIdIsSet() && dstConf.getIdentifiedRecordAction().isNone()) {
				continue;
			}

			if (dstConf.hasActionWhenRecordIdIsSet() && dstConf.getIdentifiedRecordAction().isPatchUpdate()) {
				// Only the patch fields are written; every other column keeps its value
				DatabaseObjectDAO.patch(record, dstConf, conn);

				result.addToRecordsWithNoError(record.getEtlInfo().getRelatedSrcObject());

				continue;
			}

			record.update(dstConf, conn);

			result.addToRecordsWithNoError(record.getEtlInfo().getRelatedSrcObject());
		}

		return result;
	}
}
