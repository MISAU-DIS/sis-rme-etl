package org.openmrs.module.epts.etl.conf.interfaces;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;

import org.openmrs.module.epts.etl.conf.AtomicCondition;
import org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.EtlItemConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.PrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.TransformableDataSourceField;
import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.conf.types.FieldMappingResolutionStrategy;
import org.openmrs.module.epts.etl.controller.conf.tablemapping.FieldsMapping;
import org.openmrs.module.epts.etl.etl.processor.transformer.FieldTransformerType;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.FieldAvaliableInMultipleDataSources;
import org.openmrs.module.epts.etl.exceptions.FieldNotAvaliableInAnyDataSource;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.exceptions.InvalidAtomicConditionException;
import org.openmrs.module.epts.etl.exceptions.MissingFieldException;
import org.openmrs.module.epts.etl.exceptions.RequireJdbcException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.pojo.generic.EtlObjectConfiguration;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;

public interface EtlTransformTarget extends EtlObjectConfiguration, ConditionalEtlElement {

	Boolean isLoadedDataSourceInfo();

	List<EtlDataSource> getAllPrefferredDataSource();

	void setAllPrefferredDataSource(List<EtlDataSource> arrayList);

	List<EtlDataSource> getAllNotPrefferredDataSource();

	void setAllNotPrefferredDataSource(List<EtlDataSource> ds);

	List<EtlDataSource> getAllAvaliableDataSource();

	void setAllAvaliableDataSource(List<EtlDataSource> ds);

	PrimaryDataSourceConfiguration getPrimaryDataSource();

	List<FieldsMapping> getAllMapping();

	void setAllMapping(List<FieldsMapping> allMapping);

	void setMapping(List<FieldsMapping> mapping);

	Boolean isAutoIncrementId();

	ActionOnEtlIssue getIncompleteMappingBehavior();

	void loadDataSourceInfo(Connection conn) throws DBException;

	ActionOnEtlIssue onMultipleDataSourceForSameMapping();

	String applyCondition();

	EtlDatabaseObject getTargetDefaultObject(Connection srcConn, Connection dstConn) throws DBException;

	ActionOnEtlIssue unmappedFieldBehavior();

	FieldMappingResolutionStrategy mappingResolutionStrategy();

	default Boolean useAsDataSource() {
		return false;
	}

	default Boolean hasUnmappedFieldBehavior() {
		return this.unmappedFieldBehavior() != null;
	}

	default Boolean hasMappingResolutionStrategy() {
		return this.mappingResolutionStrategy() != null;
	}

	default void addMapping(FieldsMapping fm) throws ForbiddenOperationException {
		List<FieldsMapping> duplicates;

		if (this.getAllMapping() == null) {
			this.setAllMapping(new ArrayList<FieldsMapping>());
		}

		duplicates = this.findMappingsByDstField(fm.getDstField());

		if (duplicates.isEmpty()) {
			this.getAllMapping().add(fm);
			return;
		}

		if (!this.allowDuplicateDestinationMappings()) {
			throw new ForbiddenOperationException("Duplicate mapping for destination field '" + fm.getDstField()
					+ "' is not allowed. Enable allowDuplicateDestinationMappings "
					+ "only when duplicate mappings are controlled by mutually exclusive applyCondition values.");
		}

		for (FieldsMapping existing : duplicates) {
			this.validateDuplicateMapping(existing, fm);
		}

		this.getAllMapping().add(fm);
	}

	default List<FieldsMapping> findMappingsByDstField(String dstField) {

		List<FieldsMapping> result = new ArrayList<>();

		if (this.getAllMapping() == null || dstField == null) {
			return result;
		}

		for (FieldsMapping mapping : this.getAllMapping()) {

			if (dstField.equals(mapping.getDstField())) {
				result.add(mapping);
			}
		}

		return result;
	}

	default FieldsMapping findMappingByDstField(String dstField) {

		if (this.getAllMapping() == null || dstField == null) {
			return null;
		}

		for (FieldsMapping mapping : this.getAllMapping()) {

			if (dstField.equals(mapping.getDstField())) {
				return mapping;
			}
		}

		return null;
	}

	default void validateDuplicateMapping(FieldsMapping existing, FieldsMapping candidate) {

		if (!this.hasCondition(existing) || !this.hasCondition(candidate)) {
			throw new ForbiddenOperationException("Duplicate mappings for destination field '" + candidate.getDstField()
					+ "' are only allowed when all duplicated mappings define an applyCondition.");
		}

		if (!this.conditionsDoNotIntersect(existing.getCondition(), candidate.getCondition())) {
			throw new ForbiddenOperationException("Duplicate mappings for destination field '" + candidate.getDstField()
					+ "' must have mutually exclusive applyCondition values. " + "Existing condition: ["
					+ existing.getCondition() + "], " + "new condition: [" + candidate.getCondition() + "]");
		}
	}

	default boolean hasCondition(FieldsMapping mapping) {
		return mapping != null && mapping.getCondition() != null && !mapping.getCondition().trim().isEmpty();
	}

	default Boolean allowDuplicateDestinationMappings() {
		return false;
	}

	default boolean conditionsDoNotIntersect(String conditionA, String conditionB)
			throws InvalidAtomicConditionException {

		try {
			AtomicCondition a = AtomicCondition.parse(conditionA);
			AtomicCondition b = AtomicCondition.parse(conditionB);

			return a.doesNotIntersectWith(b);

		} catch (InvalidAtomicConditionException e) {

			throw new InvalidAtomicConditionException(
					"Unable to determine whether two applyCondition expressions may overlap.\n\n" + "Condition A: "
							+ conditionA + "\n" + "Condition B: " + conditionB + "\n\n" + e.getMessage(),
					e);
		}
	}

	default EtlDataSource findDataSource(String dsName) {

		if (this.getAllAvaliableDataSource() != null) {

			for (EtlDataSource ds : this.getAllAvaliableDataSource()) {

				if (ds instanceof PrimaryDataSourceConfiguration
						&& ((PrimaryDataSourceConfiguration) ds).doNotUseAsDatasource()) {
					continue;
				}

				if (ds.getAlias().trim().equals(dsName.trim())) {
					return ds;
				}
			}
		}

		if (this.getAllAvaliableDataSource() != null) {

			for (EtlDataSource ds : this.getAllAvaliableDataSource()) {

				if (ds instanceof PrimaryDataSourceConfiguration
						&& ((PrimaryDataSourceConfiguration) ds).doNotUseAsDatasource()) {
					continue;
				}

				if (ds.getName().trim().equals(dsName.trim())) {
					return ds;
				}
			}
		}

		if (this.hasPreviousDataSourceTargets()) {

			for (EtlTransformTarget ds : this.retrievePreviousDataSourceTargets()) {

				if (((EtlDataSource) ds).getAlias().trim().equals(dsName.trim())) {
					return (EtlDataSource) ds;
				}
			}

			for (EtlTransformTarget ds : this.retrievePreviousDataSourceTargets()) {

				if (((EtlDataSource) ds).getName().trim().equals(dsName.trim())) {
					return (EtlDataSource) ds;
				}
			}
		}

		return null;
	}

	default void tryToLoadDataSourceToFieldMapping(FieldsMapping fm)
			throws FieldNotAvaliableInAnyDataSource, FieldAvaliableInMultipleDataSources, DBException {
		OpenConnection localConnection = null;
		OpenConnection targetConnection = null;
		Connection conn = null;
		Connection targetConn = null;
		EtlItemConfiguration item = this instanceof EtlItemConfigurationComponent
				? ((EtlItemConfigurationComponent) this).getParentEtlItemConf()
				: null;
		boolean needsDefaultObject = (this.hasMappingResolutionStrategy()
				&& this.mappingResolutionStrategy().allowDefault())
				|| (this.hasUnmappedFieldBehavior() && this.unmappedFieldBehavior().useDefaultOnMissingMapping());
		boolean needsJdbc = !this.isLoadedDataSourceInfo() || needsDefaultObject;

		try {

			if (needsJdbc && item != null) {
				localConnection = item.getRelatedEtlConf().openSrcConn(item);
				conn = localConnection;
			}

			if (needsDefaultObject && item != null) {
				targetConnection = this.tryToOpenTargetConnection(item);
			}

			targetConn = targetConnection != null ? targetConnection : conn;

			this.tryToLoadDataSourceToFieldMapping(fm, conn, targetConn);

			if (localConnection != null) {
				localConnection.markAsSuccessifullyTerminated();
			}

			if (targetConnection != null) {
				targetConnection.markAsSuccessifullyTerminated();
			}
		} finally {

			if (localConnection != null) {
				localConnection.finalizeConnection(item);
			}

			if (targetConnection != null) {
				targetConnection.finalizeConnection(item);
			}
		}
	}

	/**
	 * Opens the connection of the resource where this target is written. The default object of
	 * the target and its default parents are looked up and created there.
	 *
	 * @param openedFrom the configuration that owns the connection
	 * @return the connection, or null when the target is not bound to a JDBC resource
	 * @throws DBException if the connection cannot be opened
	 */
	private OpenConnection tryToOpenTargetConnection(BaseConfiguration openedFrom) throws DBException {

		try {
			return this.openConnection(openedFrom);
		} catch (RequireJdbcException e) {
			return null;
		}
	}

	private void tryToLoadDataSourceToFieldMapping(FieldsMapping fm, Connection conn, Connection targetConn)
			throws FieldNotAvaliableInAnyDataSource, FieldAvaliableInMultipleDataSources, DBException {

		int qtyOccurences = 0;
		List<EtlTransformTarget> previousDataSourceTarget;
		Boolean hasTransformer;

		this.getRelatedEtlConf().trace(
				"Initializing dataSource info loading within FieldsMapping {} transformer {} on target {}", fm,
				fm.getTransformer(), this);

		if (fm.hasTransformer()) {
			fm.tryToLoadTransformer(this);

			if (!fm.useDefaultTransformer()) {

				if (fm.useSimpleValueTransformer() && (fm.hasValue() || fm.getTransformerInstance().hasInput())) {
					// Force the mapping to be resolved as there is no input and srcValue for
					// SimpleValueTransformer
				} else {
					return;
				}
			}
		}

		if (this.getPrimaryKey() != null
				&& utilities.equalsFieldsName(this.getPrimaryKey().asSimpleKey().getName(), fm.getDstField())
				&& this.isAutoIncrementId()) {
			return;
		}

		if (!this.isLoadedDataSourceInfo()) {
			this.loadDataSourceInfo(conn);
		}

		if (fm.getSrcValue() != null || fm.isMapToNullValue()) {
			return;
		}

		if (fm.hasDataSourceName()) {
			fm.setDataSource(this.findDataSource(fm.getDataSourceName()));
			return;
		}

		if (this.hasMappingResolutionStrategy()) {

			if (!this.mappingResolutionStrategy().allowAuto() && this.mappingResolutionStrategy().allowDefault()) {
				EtlDatabaseObject defaultObject = this.getTargetDefaultObject(conn, targetConn);

				if (defaultObject != null) {

					try {
						fm.setSrcValue(defaultObject.getFieldValue(fm.getDstField()));
					} catch (MissingFieldException e) {
						this.getRelatedEtlConf().err(
								"Error while loading data source info within FieldsMapping {} transformer {} on target {} from object {}",
								fm, fm.getTransformer(), this, defaultObject);

						throw e;
					}
					fm.resetAndLoadTransformer(this, FieldTransformerType.SIMPLE_VALUE_TRANSFORMER);
				} else {
					throw new ForbiddenOperationException("The default object was not generated...!");
				}

				return;
			}
		}

		if (utilities.listHasElement(this.getAllPrefferredDataSource())) {

			for (EtlDataSource pref : this.getAllPrefferredDataSource()) {

				if (pref.containsField(fm.getSrcField())) {
					fm.setDataSourceName(pref.getAlias());
					fm.setDataSource(pref);

					fm.loadType(this, pref);

					if (fm.getDefaultValue() == null) {

						Field f = pref.getField(fm.getSrcField());

						if (f instanceof TransformableDataSourceField) {
							TransformableDataSourceField prefField = (TransformableDataSourceField) f;

							if (prefField.getDefaultValue() != null) {
								fm.setDefaultValue(prefField.getDefaultValue());
								fm.setOverrideTriggerValue(prefField.getOverrideTriggerValue());
							}
						}
					}

					qtyOccurences++;

					break;
				}
			}
		}

		if (qtyOccurences == 0 && utilities.listHasElement(this.getAllNotPrefferredDataSource())) {

			for (EtlDataSource notPref : this.getAllNotPrefferredDataSource()) {

				if (notPref.containsField(fm.getSrcField())) {
					qtyOccurences++;

					if (qtyOccurences > 1) {
						fm.getPossibleSrc().add(notPref.getAlias());

						break;
					} else {
						fm.setDataSourceName(notPref.getAlias());
						fm.setDataSource(notPref);
						fm.loadType(this, notPref);
					}
				}
			}
		}

		if (qtyOccurences == 0 && this instanceof EtlDestinationConfiguration) {
			EtlDestinationConfiguration c = (EtlDestinationConfiguration) this;

			if (c.hasParentDstConf()) {
				TableConfiguration table = c.retrieveRelatedTableConf();
				ParentTable ref = table != null ? table.getFieldIsRelatedParent(fm) : null;

				if (ref != null) {
					EtlDataSource parentRelatedDs = c.findParentDataSource(ref);

					qtyOccurences++;

					fm.setSrcField(parentRelatedDs.getPrimaryKey().asSimpleKey().getName());
					fm.setDataSourceName(parentRelatedDs.getAlias());
					fm.setDataSource(parentRelatedDs);
					fm.loadType(this, parentRelatedDs);
				}
			}

		}

		previousDataSourceTarget = this.retrievePreviousDataSourceTargets();

		if (qtyOccurences == 0 && utilities.listHasElement(previousDataSourceTarget)) {

			for (EtlTransformTarget ds : previousDataSourceTarget) {

				if (ds.containsField(fm.getSrcField())) {
					qtyOccurences++;

					if (qtyOccurences > 1) {
						fm.getPossibleSrc().add(ds.getAlias());

						break;
					} else {
						fm.setDataSourceName(ds.getAlias());
						fm.setDataSource((EtlDataSource) ds);
						fm.loadType(this, (EtlDataSource) ds);
					}
				}
			}
		}

		hasTransformer = fm.hasTransformer() && !fm.useDefaultTransformer();

		if (hasTransformer) {
			fm.loadType(this, null);

			if (fm.getDataSource() == null) {
				fm.setDataSource(this.getPrimaryDataSource());
			}
		}

		if (qtyOccurences == 0 && !hasTransformer) {

			if (this.hasUnmappedFieldBehavior()) {

				if (this.unmappedFieldBehavior().useDefaultOnMissingMapping()) {
					EtlDatabaseObject defaultObject = this.getTargetDefaultObject(conn, targetConn);

					if (defaultObject != null) {
						fm.setSrcValue(defaultObject.getFieldValue(fm.getDstField()));
						fm.resetAndLoadTransformer(this, FieldTransformerType.SIMPLE_VALUE_TRANSFORMER);
					}
				} else if (!this.unmappedFieldBehavior().ignore()) {
					throw new FieldNotAvaliableInAnyDataSource(fm.getSrcField());
				}
			} else {
				throw new FieldNotAvaliableInAnyDataSource(fm.getSrcField());
			}
		}

		if (qtyOccurences > 1 && !hasTransformer && !this.onMultipleDataSourceForSameMapping().useLast()) {
			throw new FieldAvaliableInMultipleDataSources(fm.getSrcField());
		}

	}

	/**
	 * Returns all destination configurations that:
	 * <ul>
	 * <li>belong to the same parent ETL item configuration;</li>
	 * <li>appear before this destination configuration;</li>
	 * <li>are configured to be used as transformation data sources.</li>
	 * </ul>
	 *
	 * <p>
	 * The returned list preserves the declaration order in the ETL configuration,
	 * allowing subsequent destination mappings to reference records produced by
	 * previously executed destination configurations.
	 *
	 * @param conn the database connection (currently unused)
	 * @return all preceding destination configurations that can be used as data
	 *         sources
	 */
	default List<EtlTransformTarget> retrievePreviousDataSourceTargets() {
		return null;
	}

	default Boolean hasPreviousDataSourceTargets() {
		return utilities.listHasElement(this.retrievePreviousDataSourceTargets());
	}

	default void addToPrefferedDataSource(EtlDataSource ds) {

		if (this.getAllPrefferredDataSource() == null) {
			this.setAllPrefferredDataSource(new ArrayList<>());
		}

		if (ds == null) {
			throw new EtlExceptionImpl("Empty ds was provided");
		}

		for (EtlDataSource ds1 : this.getAllPrefferredDataSource()) {

			if (ds == ds1) {
				return;
			}
		}

		this.getAllPrefferredDataSource().add(ds);
	}

	default void addToNotPrefferedDataSource(EtlDataSource ds) {

		if (this.getAllNotPrefferredDataSource() == null) {
			this.setAllNotPrefferredDataSource(new ArrayList<>());
		}

		if (ds == null) {
			throw new ForbiddenOperationException("Empty ds was provided");
		}

		for (EtlDataSource ds1 : this.getAllNotPrefferredDataSource()) {

			if (ds == ds1) {
				return;
			}
		}

		this.getAllNotPrefferredDataSource().add(ds);
	}

	default void addToAvaliableDataSource(EtlDataSource ds) {

		if (this.getAllAvaliableDataSource() == null) {
			this.setAllAvaliableDataSource(new ArrayList<>());
		}

		if (ds == null) {
			throw new ForbiddenOperationException("Empty ds was provided");
		}

		for (EtlDataSource ds1 : this.getAllAvaliableDataSource()) {

			if (ds == ds1) {
				return;
			}
		}

		this.getAllAvaliableDataSource().add(ds);
	}

	default void addAllToAvaliableDataSource(List<? extends EtlDataSource> ds) {

		if (utilities.listHasElement(ds)) {

			for (EtlDataSource d : ds) {
				this.addToAvaliableDataSource(d);
			}
		}
	}

	default void addAllToPreferredDataSource(List<EtlDataSource> ds) {

		if (utilities.listHasElement(ds)) {

			for (EtlDataSource d : ds) {
				this.addToPrefferedDataSource(d);
			}
		}
	}

	default boolean hasDataSource() {
		return utilities.listHasElement(this.getAllAvaliableDataSource());
	}

	default boolean hasIncompleteMappingBehavior() {
		return this.getIncompleteMappingBehavior() != null;
	}

}
