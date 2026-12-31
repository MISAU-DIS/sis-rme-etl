package org.openmrs.module.epts.etl.conf.interfaces;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.openmrs.module.epts.etl.conf.datasource.AuxExtractTable;
import org.openmrs.module.epts.etl.conf.types.ConditionClauseScope;
import org.openmrs.module.epts.etl.conf.types.JoinType;
import org.openmrs.module.epts.etl.controller.conf.tablemapping.FieldsMapping;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.FieldAvaliableInMultipleDataSources;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.exceptions.MissingJoiningElementsException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.SQLUtilities;
import org.openmrs.module.epts.etl.utilities.db.dialect.SqlIdentifiers;

/**
 * Represents an database object which can be joined to other database object
 * (the {@link MainJoiningEntity})
 */
public interface JoinableEntity extends TableConfiguration {
	static final Object LOCK_FOR_JOIN_FIELDS = new Object();

	List<FieldsMapping> getJoinFields();

	void setJoinFields(List<FieldsMapping> joinFields);

	String getTableAlias();

	TableConfiguration getJoiningEntity();

	String getJoinExtraCondition();

	void setJoinExtraCondition(String joinExtraCondition);

	JoinType getJoinType();

	void setJoinType(JoinType joinType);

	ConditionClauseScope getJoinExtraConditionScope();

	void setJoinExtraConditionScope(ConditionClauseScope joinExtraConditionScope);

	MainJoiningEntity getMainExtractTable();

	void setMainExtractTable(MainJoiningEntity mainJoiningTable);

	/**
	 * Tells whether this joinable entity is also joining
	 * ({@link MainJoiningEntity}) or not. Example of known main joining entities
	 * are {@link AuxExtractTable}
	 * 
	 * @return 'true' if this joinable entity is also main joining entity
	 */
	Boolean isMainJoiningEntity();

	Boolean doNotUseAsDatasource();

	boolean joinFieldsAlredyLoaded();

	void markJoinFieldAsLoaded();

	/**
	 * @return return this joinable entity as {@link MainJoiningEntity}
	 * @throws ForbiddenOperationException if this main joinable entity is not
	 *                                     joining
	 */
	MainJoiningEntity parseToJoining() throws ForbiddenOperationException;

	default Boolean hasJoinExtraCondition() {
		return utilities.stringHasValue(this.getJoinExtraCondition());
	}

	default void addJoinField(FieldsMapping fm) {

		if (this.getJoinFields() == null) {
			this.setJoinFields(new ArrayList<>());
		}

		this.getJoinFields().add(fm);
	}

	default Boolean hasJoinType() {
		return this.getJoinType() != null;
	}

	default Boolean hasJoinFields() {
		return this.getJoinFields() != null && this.getJoinFields().size() > 0;
	}

	default void tryToLoadJoinFields(DataSourceSide dsSide, Connection conn)
			throws FieldAvaliableInMultipleDataSources, DBException {

		if (this.joinFieldsAlredyLoaded()) {
			return;
		} else {

			synchronized (LOCK_FOR_JOIN_FIELDS) {

				if (this.joinFieldsAlredyLoaded()) {
					return;
				}

				if (!this.hasJoinFields()) {
					this.setJoinFields(this.tryToLoadJoinFields(this.getJoiningEntity(), dsSide, conn));
				} else {
					this.ensureManualConfiguredJoinFieldAreMarked();
				}

				this.markJoinFieldAsLoaded();
			}
		}

	}

	@Override
	default void fullLoad(Connection conn) throws DBException {
		this.tryToLoadDumpScriptContentToFieldAndValidate("joinExtraCondition",
				this.retrieveAllAvailableTemplateParameters(), conn);

		TableConfiguration.super.fullLoad(conn);
	}

	default String generateJoinConditionsFields() {
		String conditionFields = "";

		for (int i = 0; i < this.getJoinFields().size(); i++) {
			FieldsMapping field;

			if (i > 0) {
				conditionFields += " AND ";
			}

			field = this.getJoinFields().get(i);

			if (field.hasSrcField() && field.hasDstField()) {
				conditionFields += this.getTableAlias() + "." + SqlIdentifiers.quoteColumn(field.getSrcField()) + " = "
						+ this.getJoiningEntity().getTableAlias() + "."
						+ SqlIdentifiers.quoteColumn(field.getDstField());
			} else if (field.hasSrcField() && field.hasSrcValue()) {
				conditionFields += this.getTableAlias() + "." + SqlIdentifiers.quoteColumn(field.getSrcField()) + " = "
						+ field.getSrcValue();
			} else if (field.hasDstField() && field.hasDstValue()) {
				conditionFields += this.getJoiningEntity().getTableAlias() + "."
						+ SqlIdentifiers.quoteColumn(field.getDstField()) + " = " + field.getDstValue();
			} else {
				throw new ForbiddenOperationException(
						"The join fields mapping must either have 'srcField and dstField', 'srcField and srcValue' or 'dstField and dstValue'");
			}

		}

		if (this.getJoinExtraConditionScope().isJoinClause() && this.getJoinExtraCondition() != null
				&& !this.getJoinExtraCondition().isEmpty()) {
			conditionFields += " AND (" + this.getJoinExtraCondition() + ")";
		}

		return conditionFields;
	}

	default void loadJoinElements(EtlDatabaseObject schemaInfo, DataSourceSide dsSide, Connection conn)
			throws DBException {

		if (this.hasJoinExtraCondition()) {

			if (!SQLUtilities.isValidSelectSqlQuery("select * from where " + this.getJoinExtraCondition(), null)) {
				throw new EtlConfException("Invalid joinExtraCondition \n" + this.getJoinExtraCondition());
			}
		}

		this.tryToLoadJoinFields(dsSide, conn);

		if (this.hasJoinExtraCondition() && !this.isUsingManualDefinedAlias()) {
			this.setJoinExtraCondition(
					SQLUtilities.qualifyUnqualifiedSqlFields(this.getJoinExtraCondition(), this.getTableName()));

			this.setJoinExtraCondition(
					this.getJoinExtraCondition().replaceAll(this.getTableName() + "\\.", this.getTableAlias() + "\\."));

			if (schemaInfo != null) {
				this.setJoinExtraCondition(
						SQLUtilities.tryToReplaceParamsInQuery(this.getJoinExtraCondition(), schemaInfo));
			}
		}

		if (!this.hasJoinFields()) {
			throw new MissingJoiningElementsException(this, this.getJoiningEntity());
		} else {

			for (FieldsMapping joiningField : this.getJoinFields()) {

				if (schemaInfo != null) {
					joiningField.setSrcField(
							SQLUtilities.tryToReplaceParamsInQuery(joiningField.getSrcField(), schemaInfo));
					joiningField.setSrcValue(
							SQLUtilities.tryToReplaceParamsInQuery(joiningField.getSrcValue(), schemaInfo));
					joiningField.setDstField(
							SQLUtilities.tryToReplaceParamsInQuery(joiningField.getDstField(), schemaInfo));
					joiningField.setDstValue(
							SQLUtilities.tryToReplaceParamsInQuery(joiningField.getDstValue(), schemaInfo));
				}
			}
		}

		if (!this.hasJoinType()) {
			this.setJoinType(this.determineJoinType());
		}
	}

	default void loadAlias() {

		if (this.hasJoinExtraCondition() && !this.isUsingManualDefinedAlias()) {
			String condition;

			this.setJoinExtraCondition(
					this.getJoinExtraCondition().replaceAll(this.getTableName() + "\\.", this.getTableAlias() + "\\."));

			this.setJoinExtraCondition(this.getJoinExtraCondition().replaceAll(
					this.getMainExtractTable().getObjectName() + "\\.", this.getMainExtractTable().getAlias() + "\\."));

			condition = SQLUtilities.tryToPutTableNameInFieldsInASqlClause(this.getJoinExtraCondition(),
					this.getTableAlias(), this.getFields());

			this.setJoinExtraCondition(condition);
		}
	}

	default JoinType determineJoinType() {

		if (utilities.arrayHasMoreThanOneElements(this.getMainExtractTable().getJoiningTable())) {
			return JoinType.LEFT;
		} else {
			return JoinType.INNER;
		}
	}

	@Override
	default Map<String, Object> retrieveAllAvailableTemplateParameters() {
		Map<String, Object> allParameters = new HashMap<>();

		Map<String, Object> parentParameters = this.getMainExtractTable().retrieveAllAvailableTemplateParameters();
		Map<String, Object> ownParameters;

		if (parentParameters != null && !parentParameters.isEmpty()) {
			allParameters.putAll(parentParameters);
		}

		ownParameters = TableConfiguration.super.retrieveAllAvailableTemplateParameters();

		if (ownParameters != null && !ownParameters.isEmpty()) {
			allParameters.putAll(ownParameters);
		}

		return allParameters;
	}

	default void ensureManualConfiguredJoinFieldAreMarked() {

		if (this.hasJoinFields()) {

			for (FieldsMapping j : this.getJoinFields()) {
				j.setManuallyConfigured(true);
			}
		}
	}

}
