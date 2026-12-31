package org.openmrs.module.epts.etl.conf.interfaces;

import java.util.ArrayList;
import java.util.List;

import org.openmrs.module.epts.etl.conf.EtlItemConfiguration;
import org.openmrs.module.epts.etl.conf.EtlOperationConfig;
import org.openmrs.module.epts.etl.conf.JdbcTableDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.Key;
import org.openmrs.module.epts.etl.conf.ParentTableImpl;
import org.openmrs.module.epts.etl.conf.RefMapping;
import org.openmrs.module.epts.etl.conf.UniqueKeyInfo;
import org.openmrs.module.epts.etl.conf.datasource.PrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.dialect.SqlIdentifiers;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;

/**
 * Represents a parent table.
 */
@JsonDeserialize(as = ParentTableImpl.class)
public interface ParentTable extends RelatedTable {

	TableConfiguration getChildTableConf();

	void setChildTableConf(TableConfiguration childTableConf);

	public List<Field> getConditionalFields();

	public void setConditionalFields(List<Field> conditionalFields);

	default Boolean isGeneric() {
		return Boolean.FALSE;
	}

	Object getDefaultValueDueInconsistency();

	void setDefaultValueDueInconsistency(Object defaultValueDueInconsistency);

	Boolean isSetNullDueInconsistency();

	void setSetNullDueInconsistency(Boolean setNullDueInconsistency);

	default UniqueKeyInfo parseRelationshipToSelfKey() {
		UniqueKeyInfo uk = new UniqueKeyInfo(this);

		for (RefMapping map : this.getRefMapping()) {
			uk.addKey(new Key(map.getParentFieldName()));
		}

		return uk;
	}

	@Override
	default String generateJoinCondition() {
		String conditionFields = "";

		for (int i = 0; i < this.getRefMapping().size(); i++) {
			RefMapping field;

			if (i > 0) {
				conditionFields += " AND ";
			}

			field = this.getRefMapping().get(i);

			conditionFields += this.getRelatedTabConf().getTableAlias() + "."
					+ SqlIdentifiers.quoteIfNeeded(field.getChildFieldName()) + " = " + this.getTableAlias() + "."
					+ SqlIdentifiers.quoteIfNeeded(field.getParentFieldName());
		}

		return conditionFields;
	}

	default Boolean hasConditionalFields() {
		return utilities.listHasElement(this.getConditionalFields());
	}

	/**
	 * Checks whether a record value matches one of the comma-separated values
	 * configured for a conditional field.
	 */
	default boolean matchesConditionalFieldValue(Field conditionalField, Object recordValue) {

		String configuredValue;
		String currentValue;

		if (conditionalField == null || conditionalField.getValue() == null || recordValue == null) {
			return false;
		}

		configuredValue = conditionalField.getValue().toString();
		currentValue = recordValue.toString();

		if (!configuredValue.contains(",")) {
			return configuredValue.equals(currentValue);
		}

		for (String acceptedValue : configuredValue.split(",", -1)) {

			if (acceptedValue.trim().equals(currentValue)) {
				return true;
			}
		}

		return false;
	}

	default List<JdbcTableDestinationConfiguration> findRelatedDstConf(EtlOperationConfig operationConf)
			throws DBException {
		List<JdbcTableDestinationConfiguration> allDstForTable = new ArrayList<>();

		for (EtlItemConfiguration conf : this.getRelatedEtlConf().resolveEtlItems(operationConf)) {

			if (conf.containsDstTable(this.getTableName())) {

				if (!conf.isFullLoaded()) {
					conf.fullLoad(operationConf);
				}

				for (JdbcTableDestinationConfiguration dst : conf.getJdbcDestinations()) {

					if (dst.getTableName().equals(this.getTableName())) {
						allDstForTable.add(dst);
					}
				}
			}
		}

		return allDstForTable;
	}

	default PrimaryDataSourceConfiguration findRelatedPrimaryDataSource(EtlOperationConfig operationConf)
			throws DBException {

		for (EtlItemConfiguration conf : this.getRelatedEtlConf().resolveEtlItems(operationConf)) {

			PrimaryDataSourceConfiguration primary;

			if (!conf.isFullLoaded()) {
				conf.fullLoad(operationConf);
			}

			primary = conf.getPrimaryDataSource();

			if (primary.getObjectName().equals(this.getTableName())) {
				return primary;
			}
		}

		return null;
	}

	/**
	 * Finds all the srcConf which match with this parent table and have one dstConf
	 * matching with this parent
	 * 
	 * @return
	 * @throws DBException
	 */
	default List<PrimaryDataSourceConfiguration> findRelatedPrimaryDataSourcesWithMatchingDestination(
			EtlOperationConfig operationConf) throws DBException {
		List<PrimaryDataSourceConfiguration> sources = new ArrayList<>();

		for (EtlItemConfiguration conf : this.getRelatedEtlConf().resolveEtlItems(operationConf)) {

			PrimaryDataSourceConfiguration primary = conf.getPrimaryDataSource();

			if (primary.getObjectName().equals(this.getTableName())) {

				if (!conf.isFullLoaded()) {
					conf.fullLoad(operationConf);
				}

				if (conf.containsDstTable(this.getTableName())) {
					sources.add(primary);
				}
			}
		}

		return sources;
	}

	default Boolean hasDefaultValueDueInconsistency() {
		return this.getDefaultValueDueInconsistency() != null;
	}

	default Boolean hasMoreThanOneConditionalFields() {

		if (this.hasConditionalFields()) {
			return utilities.arrayHasMoreThanOneElements(this.getConditionalFields());
		}

		return false;
	}

	default List<Field> parseMappingToChildFields() {
		List<Field> f;

		if (!this.hasMapping()) {
			return null;
		}

		f = new ArrayList<>();

		for (RefMapping map : this.getRefMapping()) {
			f.add(new Field(map.getChildFieldName()));
		}

		return f;
	}

	default List<Field> parseMappingToParentFields() {
		List<Field> f;

		if (!this.hasMapping()) {
			return null;
		}

		f = new ArrayList<>();

		for (RefMapping map : this.getRefMapping()) {
			f.add(new Field(map.getParentFieldName()));
		}

		return f;
	}

	default void addRefMapping(RefMapping cloned) {

		if (!this.hasMapping()) {
			this.setRefMapping(new ArrayList<>());
		}

		if (!this.getRefMapping().contains(cloned)) {
			this.getRefMapping().add(cloned);
		}

	}

	default String getChildFieldName() {

		RefMapping map;

		if (!this.useSimplePk()) {
			throw new ForbiddenOperationException("The parent " + this + " does not use simple pk");
		}

		map = this.getRefMapping().get(0);

		return map.getChildFieldName();
	}

}
