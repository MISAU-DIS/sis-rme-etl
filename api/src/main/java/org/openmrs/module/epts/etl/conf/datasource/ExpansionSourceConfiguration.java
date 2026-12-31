package org.openmrs.module.epts.etl.conf.datasource;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.openmrs.module.epts.etl.conf.EtlItemConfiguration;
import org.openmrs.module.epts.etl.controller.conf.tablemapping.FieldsMapping;
import org.openmrs.module.epts.etl.connector.ConnectorReadRequest;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader;
import org.openmrs.module.epts.etl.connector.capability.reader.ConnectorRecordReaderFactory;
import org.openmrs.module.epts.etl.etl.model.EtlDatabaseObjectSearchParams;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;
import org.openmrs.module.epts.etl.utilities.db.dialect.SqlIdentifiers;

/**
 * Expands each record of the source of an ETL item into several transformation
 * contexts: one for each related record of this expansion.
 * <p>
 * It is configured exactly like the source itself (JDBC table, JSON or CSV,
 * read through a connector) and relates its records to the record being
 * expanded through {@link #getJoinFields() joinFields}, using the same
 * convention as the join fields of an {@code auxExtractTable}: {@code srcField}
 * is a field of the expansion and {@code dstField} a field of the source
 * record; {@code srcValue}/{@code dstValue} define static conditions on either
 * side. A JDBC expansion is queried for each source record: the join fields
 * become conditions of the query and its {@code extraConditionForExtract} may
 * use {@code @field} placeholders resolved from the source record. A file
 * expansion (JSON/CSV) is read once and its records are indexed by the join
 * fields.
 */
public class ExpansionSourceConfiguration extends EtlSourceConfiguration {

	private static final String INTERNAL_ITEM_SUFFIX = "_expansion";

	private static final CommonUtilities UTILITIES = CommonUtilities.getInstance();

	private List<FieldsMapping> joinFields;

	private transient EtlItemConfiguration internalItem;

	private transient Map<List<String>, List<EtlDatabaseObject>> fileRecordsIndex;

	public ExpansionSourceConfiguration() {
		super();
	}

	public List<FieldsMapping> getJoinFields() {
		return this.joinFields;
	}

	public void setJoinFields(List<FieldsMapping> joinFields) {
		this.joinFields = joinFields;
	}

	public boolean isPrepared() {
		return this.internalItem != null;
	}

	public boolean isJdbc() {
		return this.getResolvedResource() != null
				&& this.getResolvedResource().getEndpoint().getType() == ConnectorType.JDBC;
	}

	public boolean hasJoinFields() {
		return ExpansionSourceConfiguration.UTILITIES.listHasElement(this.joinFields);
	}

	/**
	 * Checks the parts of the definition that do not depend on the connector
	 * catalog.
	 *
	 * @param owner describes where the expansion is declared, used in the error
	 *              messages
	 */
	public void validateDefinition(String owner) {

		if (this.hasAdditionalDataSource()) {
			throw new EtlConfException(owner + " does not support extra data sources");
		}

		if (this.hasExpansion()) {
			throw new EtlConfException(owner + " cannot declare another expansion");
		}

		if (this.hasJoinFields()) {

			for (FieldsMapping joinField : this.joinFields) {
				boolean fieldJoin;
				boolean staticExpansionValue;
				boolean staticSourceValue;

				fieldJoin = joinField.hasSrcField() && joinField.hasDstField() && !joinField.hasSrcValue()
						&& !joinField.hasDstValue();
				staticExpansionValue = joinField.hasSrcField() && joinField.hasSrcValue() && !joinField.hasDstField();
				staticSourceValue = joinField.hasDstField() && joinField.hasDstValue() && !joinField.hasSrcField();

				if (!fieldJoin && !staticExpansionValue && !staticSourceValue) {
					throw new EtlConfException(owner + " has an invalid join field (srcField=" + joinField.getSrcField()
							+ ", srcValue=" + joinField.getSrcValue() + ", dstField=" + joinField.getDstField()
							+ ", dstValue=" + joinField.getDstValue() + "): use srcField with dstField, srcField with "
							+ "srcValue, or dstField with dstValue");
				}
			}
		}
	}

	/**
	 * Resolves the connector resource and loads the structure of this expansion.
	 * The expansion uses the connector of the source when it does not name one.
	 *
	 * @param owner     the source that declares this expansion
	 * @param ownerItem the item of that source
	 * @throws DBException
	 */
	public synchronized void prepare(EtlSourceConfiguration owner, EtlItemConfiguration ownerItem) throws DBException {
		String description;
		EtlItemConfiguration item;

		if (this.isPrepared()) {
			return;
		}

		description = "The expansion of the item [" + ownerItem.getConfigCode() + "]";

		this.validateDefinition(description);

		if (!ExpansionSourceConfiguration.UTILITIES.stringHasValue(this.getConnector())
				&& ExpansionSourceConfiguration.UTILITIES.stringHasValue(owner.getConnector())) {
			this.setConnector(owner.getConnector());
		}

		item = new EtlItemConfiguration();
		item.setRelatedEtlConfig(ownerItem.getRelatedEtlConf());
		item.setConfigCode(ownerItem.getConfigCode() + ExpansionSourceConfiguration.INTERNAL_ITEM_SUFFIX);
		item.setSource(this);

		try {
			item.prepareAsDynamicSourceReader();

			this.fullLoad();
		} catch (DBException | RuntimeException e) {
			throw new EtlConfException(description + " could not be prepared: " + e.getMessage(), e);
		}

		if (this.isJdbc() && this.hasJoinFields()) {
			this.addJoinFieldsToJdbcCondition();
		}

		this.internalItem = item;
	}

	/**
	 * Returns the records of this expansion related to the given source record.
	 *
	 * @param sourceRecord           the record being expanded
	 * @param availableSourceObjects other source objects available in the
	 *                               transformation context; they may also provide
	 *                               the values of {@code @field} placeholders and
	 *                               join fields
	 * @param readerScope            the reader the item scope registered for this
	 *                               expansion; it supplies the JDBC connection
	 * @return the related records; empty if there is none
	 * @throws DBException
	 */
	public List<EtlDatabaseObject> expand(EtlDatabaseObject sourceRecord,
			List<EtlDatabaseObject> availableSourceObjects, ConnectorRecordReader<?> readerScope) throws DBException {
		List<EtlDatabaseObject> related;

		if (!this.isPrepared()) {
			throw new IllegalStateException("The expansion was not prepared");
		}

		if (!this.sourceMatchesStaticValues(sourceRecord, availableSourceObjects)) {
			return new ArrayList<>();
		}

		if (this.isJdbc()) {
			related = this.queryJdbc(sourceRecord, availableSourceObjects, readerScope);
		} else {
			related = this.lookupFileRecords(sourceRecord, availableSourceObjects);
		}

		return related != null ? related : new ArrayList<>();
	}

	private void addJoinFieldsToJdbcCondition() {
		JdbcTablePrimaryDataSourceConfiguration table;
		String condition;

		table = (JdbcTablePrimaryDataSourceConfiguration) this.getPrimaryDataSource();
		condition = "";

		for (FieldsMapping joinField : this.joinFields) {

			if (!joinField.hasSrcField()) {
				continue;
			}

			if (!condition.isEmpty()) {
				condition += " AND ";
			}

			condition += table.getTableAlias() + "." + SqlIdentifiers.quoteColumn(joinField.getSrcField()) + " = ";

			if (joinField.hasDstField()) {
				condition += "@" + joinField.getDstField();
			} else {
				condition += ExpansionSourceConfiguration.toSqlLiteral(joinField.getSrcValue());
			}
		}

		if (condition.isEmpty()) {
			return;
		}

		if (table.hasExtraConditionForExtract()) {
			condition = "(" + table.getExtraConditionForExtract() + ") AND " + condition;
		}

		table.setExtraConditionForExtract(condition);
	}

	private List<EtlDatabaseObject> queryJdbc(EtlDatabaseObject sourceRecord,
			List<EtlDatabaseObject> availableSourceObjects, ConnectorRecordReader<?> readerScope) throws DBException {
		OpenConnection connection;
		ConnectorRecordReader<EtlDatabaseObject> reader;

		if (readerScope == null) {
			throw new IllegalStateException("A JDBC expansion requires the reader registered for it");
		}

		connection = readerScope.unwrap(OpenConnection.class);

		reader = ConnectorRecordReaderFactory.create(this.getResolvedResource(),
				new EtlDatabaseObjectSearchParams(this.getPrimaryDataSource(), null), connection);

		return reader.read(new ConnectorReadRequest<>(null, sourceRecord, availableSourceObjects, false));
	}

	private List<EtlDatabaseObject> lookupFileRecords(EtlDatabaseObject sourceRecord,
			List<EtlDatabaseObject> availableSourceObjects) throws DBException {
		List<String> key;
		List<EtlDatabaseObject> related;

		this.loadFileRecordsIndex();

		key = new ArrayList<>();

		for (FieldsMapping joinField : this.fieldJoins()) {
			Object value;

			value = ExpansionSourceConfiguration.findValue(joinField.getDstField(), sourceRecord,
					availableSourceObjects);

			if (value == null) {
				return new ArrayList<>();
			}

			key.add(ExpansionSourceConfiguration.normalizeKeyValue(value));
		}

		related = this.fileRecordsIndex.get(key);

		return related != null ? new ArrayList<>(related) : new ArrayList<>();
	}

	private synchronized void loadFileRecordsIndex() throws DBException {
		ConnectorRecordReader<EtlDatabaseObject> reader;
		List<EtlDatabaseObject> records;
		Map<List<String>, List<EtlDatabaseObject>> index;

		if (this.fileRecordsIndex != null) {
			return;
		}

		reader = ConnectorRecordReaderFactory.create(this.getResolvedResource(),
				new EtlDatabaseObjectSearchParams(this.getPrimaryDataSource(), null), null);

		records = reader.read(new ConnectorReadRequest<>(null, null, null, false));
		index = new HashMap<>();

		if (records == null) {
			records = new ArrayList<>();
		}

		for (EtlDatabaseObject record : records) {
			List<String> key;

			if (this.matchesStaticExpansionValues(record)) {
				key = this.buildExpansionKey(record);

				if (key != null) {
					index.computeIfAbsent(key, k -> new ArrayList<>()).add(record);
				}
			}
		}

		this.fileRecordsIndex = index;
	}

	private List<FieldsMapping> fieldJoins() {
		List<FieldsMapping> fieldJoins;

		fieldJoins = new ArrayList<>();

		if (this.hasJoinFields()) {

			for (FieldsMapping joinField : this.joinFields) {

				if (joinField.hasSrcField() && joinField.hasDstField()) {
					fieldJoins.add(joinField);
				}
			}
		}

		return fieldJoins;
	}

	private List<String> buildExpansionKey(EtlDatabaseObject record) {
		List<String> key;

		key = new ArrayList<>();

		for (FieldsMapping joinField : this.fieldJoins()) {
			Object value;

			value = ExpansionSourceConfiguration.tryGetFieldValue(record, joinField.getSrcField());

			if (value == null) {
				return null;
			}

			key.add(ExpansionSourceConfiguration.normalizeKeyValue(value));
		}

		return key;
	}

	private boolean matchesStaticExpansionValues(EtlDatabaseObject record) {

		if (!this.hasJoinFields()) {
			return true;
		}

		for (FieldsMapping joinField : this.joinFields) {

			if (joinField.hasSrcField() && joinField.hasSrcValue()
					&& !ExpansionSourceConfiguration.sameValue(
							ExpansionSourceConfiguration.tryGetFieldValue(record, joinField.getSrcField()),
							joinField.getSrcValue())) {
				return false;
			}
		}

		return true;
	}

	private boolean sourceMatchesStaticValues(EtlDatabaseObject sourceRecord,
			List<EtlDatabaseObject> availableSourceObjects) {

		if (!this.hasJoinFields()) {
			return true;
		}

		for (FieldsMapping joinField : this.joinFields) {

			if (!joinField.hasSrcField() && joinField.hasDstValue()
					&& !ExpansionSourceConfiguration.sameValue(ExpansionSourceConfiguration.findValue(
							joinField.getDstField(), sourceRecord, availableSourceObjects), joinField.getDstValue())) {
				return false;
			}
		}

		return true;
	}

	private static boolean sameValue(Object value, Object expected) {

		if (value == null || expected == null) {
			return value == expected;
		}

		return ExpansionSourceConfiguration.normalizeKeyValue(value)
				.equals(ExpansionSourceConfiguration.normalizeKeyValue(expected));
	}

	private static String toSqlLiteral(Object value) {

		if (value instanceof Number) {
			return value.toString();
		}

		return "'" + value.toString().replace("'", "''") + "'";
	}

	private static Object findValue(String fieldName, EtlDatabaseObject sourceRecord,
			List<EtlDatabaseObject> availableSourceObjects) {
		Object value;

		value = ExpansionSourceConfiguration.tryGetFieldValue(sourceRecord, fieldName);

		if (value != null || availableSourceObjects == null) {
			return value;
		}

		for (EtlDatabaseObject available : availableSourceObjects) {
			value = ExpansionSourceConfiguration.tryGetFieldValue(available, fieldName);

			if (value != null) {
				return value;
			}
		}

		return null;
	}

	private static Object tryGetFieldValue(EtlDatabaseObject record, String fieldName) {

		if (record == null) {
			return null;
		}

		try {
			return record.getFieldValue(fieldName);
		} catch (RuntimeException e) {
			return null;
		}
	}

	private static String normalizeKeyValue(Object value) {

		if (value instanceof Number) {
			double number;

			number = ((Number) value).doubleValue();

			if (number == Math.rint(number) && !Double.isInfinite(number)) {
				return Long.toString((long) number);
			}
		}

		return value.toString().trim();
	}
}
