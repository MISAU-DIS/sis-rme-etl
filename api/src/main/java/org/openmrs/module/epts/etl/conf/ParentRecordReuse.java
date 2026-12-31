package org.openmrs.module.epts.etl.conf;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Locale;
import java.util.Set;

import org.openmrs.module.epts.etl.conf.datasource.JdbcTablePrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.PrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.controller.conf.tablemapping.FieldsMapping;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;

/**
 * Decides when a child item may reuse the source record of its parent instead
 * of reading it again, and builds the child record from the parent record.
 * <p>
 * A JDBC child whose primary data source reads the same table, on the same
 * endpoint, joined to the parent by the complete primary key and without any
 * extra condition or auxiliary table, always selects exactly the parent record.
 * In that case the record already loaded for the parent is copied instead of
 * being selected again.
 */
public final class ParentRecordReuse {

	private static final CommonUtilities utilities = CommonUtilities.getInstance();

	private ParentRecordReuse() {
	}

	/**
	 * Checks whether the child item always selects the source record of its parent.
	 *
	 * @param child the child item
	 * @return true when the record of the parent can be reused
	 */
	public static boolean canReuseParentRecord(EtlChildItemConfiguration child) {
		PrimaryDataSourceConfiguration childPrimary;
		PrimaryDataSourceConfiguration parentPrimary;
		JdbcTablePrimaryDataSourceConfiguration childTable;
		JdbcTablePrimaryDataSourceConfiguration parentTable;

		if (!child.hasParentItemConf()) {
			return false;
		}

		childPrimary = child.getPrimaryDataSource();
		parentPrimary = child.getParentItemConf().getPrimaryDataSource();

		if (!(childPrimary instanceof JdbcTablePrimaryDataSourceConfiguration)
				|| !(parentPrimary instanceof JdbcTablePrimaryDataSourceConfiguration)) {
			return false;
		}

		childTable = (JdbcTablePrimaryDataSourceConfiguration) childPrimary;
		parentTable = (JdbcTablePrimaryDataSourceConfiguration) parentPrimary;

		if (!sameTable(childTable.getFullTableName(), parentTable.getFullTableName())
				|| !sameEndpoint(childTable.getResolvedResource(), parentTable.getResolvedResource())) {
			return false;
		}

		if (utilities.stringHasValue(childTable.getJoinExtraCondition())
				|| utilities.stringHasValue(childTable.getExtraConditionForExtract())
				|| Boolean.TRUE.equals(childTable.hasAuxExtractTable())) {
			return false;
		}

		if (!joinsByCompletePrimaryKey(childTable, parentTable)) {
			return false;
		}

		return !isWrittenByParent(child, childTable);
	}

	/**
	 * Creates the record of the child primary data source from the source record of
	 * the parent.
	 *
	 * @param childPrimary the primary data source of the child item
	 * @param parentRecord the source record of the parent item
	 * @return the child record
	 */
	public static EtlDatabaseObject createChildRecord(PrimaryDataSourceConfiguration childPrimary,
			EtlDatabaseObject parentRecord) {
		EtlDatabaseObject record;

		record = childPrimary.newInstance();

		copyFieldValues(childPrimary.getFields(), parentRecord, record);

		if (record.getSharedPkObj() != null && parentRecord.getSharedPkObj() != null
				&& record.getSharedPkObj().getRelatedConfiguration() != null) {
			copyFieldValues(record.getSharedPkObj().getRelatedConfiguration().getFields(),
					parentRecord.getSharedPkObj(), record.getSharedPkObj());
			record.getSharedPkObj().setLoadedFromDb(parentRecord.getSharedPkObj().isLoadedFromDb());
		}

		record.loadObjectIdData(childPrimary);
		record.setLoadedFromDb(parentRecord.isLoadedFromDb());

		return record;
	}

	/**
	 * Creates the join fields that link a table to itself through its primary key.
	 *
	 * @param table the table
	 * @return the join fields, or null when the primary key is not known yet
	 */
	public static List<FieldsMapping> primaryKeyJoinFields(JdbcTablePrimaryDataSourceConfiguration table) {
		List<FieldsMapping> joinFields;

		if (table.getPrimaryKey() == null || !utilities.listHasElement(table.getPrimaryKey().getFields())) {
			return null;
		}

		joinFields = new ArrayList<>();

		for (Key key : table.getPrimaryKey().getFields()) {
			FieldsMapping mapping;

			mapping = new FieldsMapping();
			mapping.setSrcField(key.getName());
			mapping.setDstField(key.getName());

			joinFields.add(mapping);
		}

		return joinFields;
	}

	private static void copyFieldValues(List<? extends Field> fields, EtlDatabaseObject from, EtlDatabaseObject to) {

		if (fields == null) {
			return;
		}

		for (Field field : fields) {
			to.setFieldValue(field.getName(), from.getFieldValue(field.getName()));
		}
	}

	private static boolean joinsByCompletePrimaryKey(JdbcTablePrimaryDataSourceConfiguration childTable,
			JdbcTablePrimaryDataSourceConfiguration parentTable) {
		Set<String> keyNames;
		Set<String> joinedNames;
		Set<String> allowedPrefixes;

		if (childTable.getPrimaryKey() == null || !utilities.listHasElement(childTable.getPrimaryKey().getFields())
				|| !utilities.listHasElement(childTable.getJoinFields())) {
			return false;
		}

		keyNames = new HashSet<>();

		for (Key key : childTable.getPrimaryKey().getFields()) {
			keyNames.add(normalize(key.getName()));
		}

		allowedPrefixes = new HashSet<>();

		for (String prefix : new String[] { childTable.getTableName(), childTable.getTableAlias(), childTable.getName(),
				parentTable.getTableName(), parentTable.getTableAlias(), parentTable.getName(),
				parentTable.getAlias() }) {

			if (utilities.stringHasValue(prefix)) {
				allowedPrefixes.add(normalize(prefix));
			}
		}

		joinedNames = new HashSet<>();

		for (FieldsMapping mapping : childTable.getJoinFields()) {
			String srcName;
			String dstName;

			if (mapping.getSrcValue() != null || mapping.getDstValue() != null) {
				return false;
			}

			srcName = fieldName(mapping.getSrcField(), allowedPrefixes);
			dstName = fieldName(mapping.getDstField(), allowedPrefixes);

			if (srcName == null && dstName == null) {
				return false;
			}

			if (srcName != null && dstName != null && !srcName.equals(dstName)) {
				return false;
			}

			if (!keyNames.contains(srcName != null ? srcName : dstName)) {
				return false;
			}

			joinedNames.add(srcName != null ? srcName : dstName);
		}

		return joinedNames.equals(keyNames);
	}

	/**
	 * Returns the normalized field name, without the data source prefix, or null
	 * when the field is not set. A prefix that does not name the child or the
	 * parent makes the field unusable: an impossible name is returned.
	 */
	private static String fieldName(String field, Set<String> allowedPrefixes) {
		int separator;

		if (!utilities.stringHasValue(field)) {
			return null;
		}

		separator = field.lastIndexOf('.');

		if (separator < 0) {
			return normalize(field);
		}

		if (!allowedPrefixes.contains(normalize(field.substring(0, separator)))) {
			return "#" + normalize(field);
		}

		return normalize(field.substring(separator + 1));
	}

	private static boolean isWrittenByParent(EtlChildItemConfiguration child,
			JdbcTablePrimaryDataSourceConfiguration childTable) {

		if (child.getParentItemConf().getDestinations() == null) {
			return false;
		}

		for (EtlDestinationConfiguration destination : child.getParentItemConf().getDestinations()) {

			if (destination.isJdbcDestination()
					&& sameTable(destination.getTableDataDestination().getFullTableName(),
							childTable.getFullTableName())
					&& (destination.getResolvedResource() == null
							|| sameEndpoint(destination.getResolvedResource(), childTable.getResolvedResource()))) {
				return true;
			}
		}

		return false;
	}

	private static boolean sameTable(String first, String second) {
		return first != null && second != null && first.equalsIgnoreCase(second);
	}

	private static boolean sameEndpoint(ConnectorResource first, ConnectorResource second) {

		if (first == null || second == null || first.getEndpoint() == null || second.getEndpoint() == null) {
			return false;
		}

		if (first.getEndpoint() == second.getEndpoint()) {
			return true;
		}

		return first.getEndpoint().getUri() != null
				&& first.getEndpoint().getUri().equals(second.getEndpoint().getUri())
				&& Objects.equals(first.getEndpoint().getUserName(), second.getEndpoint().getUserName());
	}

	private static String normalize(String value) {
		return value.trim().toLowerCase(Locale.ROOT);
	}
}
