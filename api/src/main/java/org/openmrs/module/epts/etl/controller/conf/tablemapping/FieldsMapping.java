package org.openmrs.module.epts.etl.controller.conf.tablemapping;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;

import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.EtlField;
import org.openmrs.module.epts.etl.conf.Extension;
import org.openmrs.module.epts.etl.conf.FastEtlTransformingTarget;
import org.openmrs.module.epts.etl.conf.datasource.EtlConfParamsAsDataSource;
import org.openmrs.module.epts.etl.conf.datasource.TransformableDataSource;
import org.openmrs.module.epts.etl.conf.datasource.TransformableDataSourceField;
import org.openmrs.module.epts.etl.conf.interfaces.ConditionalEtlElement;
import org.openmrs.module.epts.etl.conf.interfaces.EtlAdditionalDataSource;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataSource;
import org.openmrs.module.epts.etl.conf.interfaces.EtlTransformTarget;
import org.openmrs.module.epts.etl.conf.interfaces.TransformableField;
import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.conf.types.RelationshipResolutionStrategy;
import org.openmrs.module.epts.etl.etl.processor.transformer.AbstractEtlFieldTransformer;
import org.openmrs.module.epts.etl.etl.processor.transformer.EtlFieldTransformer;
import org.openmrs.module.epts.etl.etl.processor.transformer.SimpleValueTransformer;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.FieldAvaliableInMultipleDataSources;
import org.openmrs.module.epts.etl.exceptions.FieldNotAvaliableInAnyDataSource;
import org.openmrs.module.epts.etl.exceptions.FieldsMappingException;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.exceptions.IncompleteFieldsMappingException;
import org.openmrs.module.epts.etl.exceptions.InvalidDataSourceOnFieldDefifitionException;
import org.openmrs.module.epts.etl.exceptions.MissingFieldException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.utilities.AttDefinedElements;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.db.SQLUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

/**
 * This class is used to map fields between any source table and destination
 * table
 * 
 * @author jpboane
 */
public class FieldsMapping extends Field implements TransformableField, ConditionalEtlElement {

	private static final long serialVersionUID = -2713197928272643006L;

	static CommonUtilities utilities = CommonUtilities.getInstance();

	private Object srcValue;

	private Object dstValue;

	private String srcField;

	private String dataSourceName;

	private String dstField;

	private Boolean mapToNullValue;

	private String transformer;

	private EtlFieldTransformer transformerInstance;

	private Extension extension;

	private Boolean dataTypeLoaded;

	private List<String> possibleSrc;

	private Object defaultValue;

	private Object overrideTriggerValue;

	private String originalSrcFieldDefinition;

	private RelationshipResolutionStrategy relationshipResolutionStrategy;

	private ActionOnEtlIssue nullValueBehavior;

	private EtlDataSource dataSource;

	private EtlTransformTarget transformTargetObject;

	private Boolean manuallyConfigured;

	private Boolean srcValueSwitchedToSrcField;

	private String applyCondition;

	private ActionOnEtlIssue incompleteMappingBehavior;

	public FieldsMapping() {
		this.nullValueBehavior = ActionOnEtlIssue.IGNORE;
		this.relationshipResolutionStrategy = RelationshipResolutionStrategy.RESOLVE;

		this.possibleSrc = new ArrayList<>(5);

		this.manuallyConfigured = false;
	}

	private FieldsMapping(EtlTransformTarget target, String srcFieldFullName, String providedDataSourceName,
			String dstField, String providedTransformer)
			throws InvalidDataSourceOnFieldDefifitionException, FieldAvaliableInMultipleDataSources, DBException {

		this(target, srcFieldFullName, providedDataSourceName, dstField, providedTransformer, false);
	}

	private FieldsMapping(EtlTransformTarget target, String srcFieldFullName, String providedDataSourceName,
			String dstField, String providedTransformer, boolean ignoreDataSourceIssues)
			throws InvalidDataSourceOnFieldDefifitionException, FieldAvaliableInMultipleDataSources, DBException {

		this();

		boolean tryToLoadDataSourceAndTransformer = false;
		String srcValueOrField;

		this.setOriginalSrcFieldDefinition(srcFieldFullName);
		this.setTransformer(providedTransformer);
		this.setSrcField(srcFieldFullName);
		this.setDstField(dstField);
		this.setDataSourceName(providedDataSourceName);

		if (!this.hasDstField() && this.hasSrcField()) {
			String[] srcFieldParts = srcFieldFullName.toString().split("\\.");

			this.setDstField(srcFieldParts[srcFieldParts.length - 1]);
		}

		this.init(target);

		srcValueOrField = this.hasSrcField() ? this.getSrcField()
				: this.hasSrcValue() ? this.getSrcValue().toString() : "";

		if (providedTransformer != null || providedDataSourceName != null || (target != null && target.hasDataSource())
				|| srcValueOrField.startsWith("@")) {
			tryToLoadDataSourceAndTransformer = true;
		}

		if (tryToLoadDataSourceAndTransformer) {

			try {
				this.tryToLoadDataSourceAndTransformer();
			} catch (FieldsMappingException | MissingFieldException e) {

				if (!ignoreDataSourceIssues) {
					throw e;
				}
			} catch (Exception e) {

				if (!ignoreDataSourceIssues) {
					throw e;
				}
			}
		}
	}

	public Object getSrcValue() {
		return this.srcValue;
	}

	public void setSrcValue(Object srcValue) {
		this.srcValue = srcValue;
	}

	public Object getDstValue() {
		return this.dstValue;
	}

	public void setDstValue(Object dstValue) {
		this.dstValue = dstValue;
	}

	public String getSrcField() {
		return this.srcField;
	}

	public void setSrcField(String srcField) {
		/*
		 * if (utilities.containsSpace(srcField) && !isTransformerExpression(srcField))
		 * { throw new ForbiddenOperationException("Space found on field " + srcField);
		 * }
		 */

		this.srcField = srcField;
	}

	public String getDataSourceName() {
		return this.dataSourceName;
	}

	public void setDataSourceName(String dataSourceName) {
		this.dataSourceName = dataSourceName;

		if (this.getPossibleSrc().size() == 0) {
			this.getPossibleSrc().add(dataSourceName);
		} else if (this.getPossibleSrc().size() == 1) {
			this.getPossibleSrc().set(0, dataSourceName);
		}
	}

	public String getDstField() {
		return this.dstField;
	}

	public void setDstField(String destField) {

		if (utilities.containsSpace(destField)) {
			throw new ForbiddenOperationException("Space found on field " + destField);
		}
		this.dstField = destField;
	}

	public Boolean isMapToNullValue() {
		return this.mapToNullValue != null && this.mapToNullValue;
	}

	public void setMapToNullValue(Boolean b) {
		this.mapToNullValue = b;
	}

	public String getTransformer() {
		return this.transformer;
	}

	public void setTransformer(String transformer) {
		this.transformer = transformer;
	}

	public EtlFieldTransformer getTransformerInstance() {

		if (!super.isInitialized()) {
			throw new ForbiddenOperationException("The FieldsMapping is not Initialized: " + this);
		}

		return this.transformerInstance;
	}

	public void setTransformerInstance(EtlFieldTransformer transformerInstance) {
		this.transformerInstance = transformerInstance;
	}

	public Boolean isDataTypeLoaded() {
		return this.dataTypeLoaded != null && this.dataTypeLoaded;
	}

	public void setDataTypeLoaded(Boolean dataTypeLoaded) {
		this.dataTypeLoaded = dataTypeLoaded;
	}

	public List<String> getPossibleSrc() {
		return this.possibleSrc;
	}

	public void setPossibleSrc(List<String> possibleSrc) {
		this.possibleSrc = possibleSrc;
	}

	@Override
	public Object getDefaultValue() {
		return this.defaultValue;
	}

	public void setDefaultValue(Object defaultValue) {
		this.defaultValue = defaultValue;
	}

	@Override
	public Object getOverrideTriggerValue() {
		return this.overrideTriggerValue;
	}

	@Override
	public void setOverrideTriggerValue(Object overrideTriggerValue) {
		this.overrideTriggerValue = overrideTriggerValue;
	}

	public String getOriginalSrcFieldDefinition() {
		return this.originalSrcFieldDefinition;
	}

	public void setOriginalSrcFieldDefinition(String originalSrcFieldDefinition) {
		this.originalSrcFieldDefinition = originalSrcFieldDefinition;
	}

	public RelationshipResolutionStrategy getRelationshipResolutionStrategy() {
		return this.relationshipResolutionStrategy;
	}

	public void setRelationshipResolutionStrategy(RelationshipResolutionStrategy relationshipResolutionStrategy) {
		this.relationshipResolutionStrategy = relationshipResolutionStrategy;
	}

	public ActionOnEtlIssue getNullValueBehavior() {
		return this.nullValueBehavior;
	}

	public void setNullValueBehavior(ActionOnEtlIssue nullValueBehavior) {
		this.nullValueBehavior = nullValueBehavior;
	}

	@Override
	public EtlDataSource getDataSource() {
		return this.dataSource;
	}

	public void setDataSource(EtlDataSource dataSource) {
		this.dataSource = dataSource;
	}

	public Boolean getManuallyConfigured() {
		return this.manuallyConfigured;
	}

	public Boolean isManuallyConfigured() {
		return isTrue(this.getManuallyConfigured());
	}

	public void setManuallyConfigured(Boolean manuallyConfigured) {
		this.manuallyConfigured = manuallyConfigured;
	}

	public Boolean getSrcValueSwitchedToSrcField() {
		return this.srcValueSwitchedToSrcField;
	}

	public void setSrcValueSwitchedToSrcField(Boolean srcValueSwitchedToSrcField) {
		this.srcValueSwitchedToSrcField = srcValueSwitchedToSrcField;
	}

	public String getApplyCondition() {
		return this.applyCondition;
	}

	public void setApplyCondition(String applyCondition) {
		this.applyCondition = applyCondition;
	}

	public ActionOnEtlIssue getIncompleteMappingBehavior() {
		return this.incompleteMappingBehavior != null ? this.incompleteMappingBehavior
				: (this.getTransformationTargetObject() != null
						? this.getTransformationTargetObject().getIncompleteMappingBehavior()
						: null);
	}

	public void setIncompleteMappingBehavior(ActionOnEtlIssue incompleteMappingBehavior) {
		this.incompleteMappingBehavior = incompleteMappingBehavior;
	}

	@Override
	public EtlConfiguration getRelatedEtlConf() {
		return this.getTransformationTargetObject() != null ? this.getTransformationTargetObject().getRelatedEtlConf()
				: null;
	}

	@Override
	public String getCondition() {
		return this.getApplyCondition();
	}

	@Override
	public EtlTransformTarget getTransformationTargetObject() {
		return this.transformTargetObject;
	}

	public void setTransformationTargetObject(EtlTransformTarget targetObject) {
		this.transformTargetObject = targetObject;
	}

	public String getSrcFieldAsClassField() {
		return AttDefinedElements.convertTableAttNameToClassAttName(this.srcField);
	}

	public String getDstFieldAsClassField() {
		return AttDefinedElements.convertTableAttNameToClassAttName(this.dstField);
	}

	@Override
	public Object getValueToTransform() {
		return this.getSrcValue();
	}

	@Override
	public String getName() {
		return this.hasSrcField() ? this.getSrcField() : this.getDstField();
	}

	public Boolean isSetToNullValue() {
		return this.hasSrcValue() && this.srcValue.toString().toLowerCase().equals("null");
	}

	public String getFullSrcField() {

		if (this.filedPathernIncludeDataSource()) {
			return this.srcField;
		} else {
			return this.getDataSourceName() != null ? this.getDataSourceName() + "." + this.getSrcField()
					: this.getSrcField();
		}
	}

	private void tryToLoadDataSourceAndTransformer()
			throws FieldAvaliableInMultipleDataSources, InvalidDataSourceOnFieldDefifitionException, DBException {

		EtlTransformTarget target = this.getTransformationTargetObject();

		if (this.hasDataSourceName()) {
			EtlDataSource ds = target.findDataSource(this.getDataSourceName());

			if (ds != null) {
				this.setDataSourceName(ds.getAlias());
			} else {

				if (target instanceof FastEtlTransformingTarget && !target.hasDataSource()) {
					this.setDataSourceName(this.getDataSourceName());
				} else {
					throw new InvalidDataSourceOnFieldDefifitionException(this.getOriginalSrcFieldDefinition(),
							this.getDataSourceName());
				}
			}
		} else {

			try {
				target.tryToLoadDataSourceToFieldMapping(this);
			} catch (FieldNotAvaliableInAnyDataSource e) {

				// If is not likely to be a table column then we have 70% of certainty that it
				// is a text
				if (!SQLUtilities.isValidQueryColumnDefinition(this.getSrcField())) {
					this.setSrcValue(this.getSrcField());
					this.setSrcField(null);
				} else {
					throw e;
				}

			}

		}

		this.tryToLoadTransformer(target);
	}

	@Override
	public ActionOnEtlIssue nullValueBehavior() {
		return this.nullValueBehavior;
	}

	@Override
	public RelationshipResolutionStrategy relationshipResolutionStrategy() {
		return this.relationshipResolutionStrategy;
	}

	public void fullLoad(EtlTransformTarget target, Connection conn)
			throws FieldAvaliableInMultipleDataSources, DBException {

		this.copyFrom(fastCreate(target, this.srcField, this.dstField, conn));

	}

	@Override
	public boolean equals(Object obj) {
		FieldsMapping fm;

		if (!(obj instanceof FieldsMapping)) {
			return false;
		}

		fm = (FieldsMapping) obj;

		return this.dstField.equals(fm.dstField);
	}

	@Override
	public String toString() {
		String str = this.srcField != null ? ("srcField: " + this.srcField) : "";

		String separator = !str.isEmpty() && this.srcValue != null ? ", " : "";

		str += separator + (this.srcValue != null ? ("srcValue: " + this.srcValue) : "");

		separator = !str.isEmpty() && this.dstField != null ? ", " : "";

		str += separator + (this.dstField != null ? ("dstField: " + this.dstField) : "");

		separator = !str.isEmpty() && this.dataSourceName != null ? ", " : "";

		str += separator + (this.dataSourceName != null ? ("dataSourceName: " + this.dataSourceName) : "");

		return "[" + str + "]";
	}

	/**
	 * Parse this mapping to {@link Field}. The parsed field represent the
	 * {@link #dstField}
	 * 
	 * @param srcField the related src field
	 * @return the parsed field
	 */
	public Field parseToField(Field srcField) {
		Field f = (Field) srcField.cloneMe();

		f.setName(this.getDstField());
		f.setDataType(srcField.getDataType());

		return f;
	}

	public Boolean hasSrcField() {
		return utilities.stringHasValue(this.getSrcField());
	}

	public Boolean hasSrcValue() {
		return this.getSrcValue() != null;
	}

	public Boolean hasDstField() {
		return utilities.stringHasValue(this.getDstField());
	}

	public Boolean hasDstValue() {
		return this.getDstValue() != null;
	}

	private Field findSrcFieldInDataSource(List<EtlDataSource> dataSource) {
		return this.findContainingDataSource(dataSource).getField(this.getSrcField());
	}

	private EtlDataSource findContainingDataSource(List<EtlDataSource> dataSource) {

		for (EtlDataSource ds : dataSource) {

			if (ds.getName().equals(this.getDataSourceName()) || ds.getAlias().equals(this.getDataSourceName())) {

				if (ds.getField(this.getSrcField()) == null) {
					throw new ForbiddenOperationException("No field '" + this.getSrcField() + "' found on datasource "
							+ this.getDataSourceName() + "!");
				}

				return ds;
			}
		}

		throw new ForbiddenOperationException(
				"The field '" + this.getSrcField() + "' was not found in any datasource ");

	}

	public Boolean srcValueSwitchedToSrcField() {
		return isTrue(this.srcValueSwitchedToSrcField);
	}

	@Override
	public void init(EtlTransformTarget target) throws IncompleteFieldsMappingException, EtlConfException {
		boolean srcFieldIsTransformer;
		boolean srcValueIsTransformer;

		this.setTransformationTargetObject(target);

		if (this.hasIncompleteMappingBehavior()) {
			this.getIncompleteMappingBehavior().validateOnIncompleteMapping("incompleteMappingBehavior");
		}

		if (!this.hasSrcField() && this.hasSrcValue()) {
			// Try to switch from srcValue to srcField.
			// We force switch if there is no srcField but srcValue follow the pattern
			// srcField

			if (SQLUtilities.isValidQueryColumnDefinition(this.getSrcValue().toString())) {
				String[] srcFieldParts = this.getSrcValue().toString().split("\\.");

				if (srcFieldParts.length == 2) {
					this.tryToReloadSrcFieldAndDataSourceName(this.getSrcValue().toString());
					this.setSrcValue(null);
					this.setSrcValueSwitchedToSrcField(true);
				}
			}
		} else if (this.hasSrcField() && !this.hasSrcValue()) {

			if (SQLUtilities.isValidQueryColumnDefinition(this.getSrcField()) || this.getSrcField().startsWith("@")
					|| utilities.isNumeric(this.getSrcField())) {

				String[] srcFieldParts = this.getSrcField().toString().split("\\.");

				this.tryToReloadSrcFieldAndDataSourceName(this.getSrcField());

				if (srcFieldParts.length == 1) {

					if (this.getSrcField().startsWith("@") || utilities.isNumeric(this.getSrcField())) {
						this.setSrcValue(this.getSrcField());
						this.setSrcField(null);
					} else if (this.getSrcField().equals("null")) {
						this.setMapToNullValue(true);
						this.setSrcField(null);
					}
				}
			}
		}

		srcFieldIsTransformer = this.hasSrcField()
				&& AbstractEtlFieldTransformer.isTransformerExpression(this.getSrcField());

		srcValueIsTransformer = this.hasSrcValue() && this.getSrcValue() != null
				&& AbstractEtlFieldTransformer.isTransformerExpression(this.getSrcValue().toString());

		if (srcFieldIsTransformer && srcValueIsTransformer) {
			throw new EtlConfException("Only one of srcField or srcValue can define a transformer expression.");
		} else if (srcFieldIsTransformer) {
			this.initTransformerFromField(this.getSrcField());
			this.setSrcField(null);
		} else if (srcValueIsTransformer) {
			this.initTransformerFromField(this.getSrcValue().toString());

			this.setSrcValue(null);
		}

		if (!this.hasDstField()) {
			throw new IncompleteFieldsMappingException(target);
		}

		this.markAsInitialized();
	}

	public boolean hasIncompleteMappingBehavior() {
		return this.getIncompleteMappingBehavior() != null || this.getTransformationTargetObject() != null
				&& this.getTransformationTargetObject().hasIncompleteMappingBehavior();
	}

	private void tryToReloadSrcFieldAndDataSourceName(String fullSrcFieldName) throws EtlExceptionImpl {
		String[] srcFieldParts = fullSrcFieldName.split("\\.");

		if (srcFieldParts.length == 2) {

			if (!this.hasDataSourceName()) {
				this.setDataSourceName(srcFieldParts[0]);
			} else {
				String onFieldDataSourceName = srcFieldParts[0];

				if (!onFieldDataSourceName.equals(this.getDataSourceName())) {
					throw new EtlExceptionImpl("Mismatch datasource definition for " + this.srcField
							+ ". On Field datasource definition '" + onFieldDataSourceName
							+ "' difer to defined datasource attribute'" + this.getDataSourceName() + "'");
				}
			}
		}

		this.setSrcField(srcFieldParts[srcFieldParts.length - 1]);
	}

	public void initTransformerFromField(String transformer) {

		if (this.hasTransformer()) {
			throw new FieldsMappingException("The dstField: " + this.getDstField()
					+ " is already using a transformer. You cannot use a dynamic transformer from srcField or srcValue!");
		}

		this.setTransformer(transformer);
	}

	public void tryToLoadDataSourceInfoFromSrcField(EtlTransformTarget dstConf) {

		if (!super.isInitialized()) {
			this.init(dstConf);
		}

		if (this.hasSrcField()) {
			String[] srcFieldParts = this.getSrcField().split("\\.");

			if (srcFieldParts.length > 2) {
				throw new ForbiddenOperationException("Malformed srcField " + this.getSrcField());
			} else if (srcFieldParts.length == 2) {

				if (!this.hasDataSourceName()) {
					this.setDataSourceName(srcFieldParts[0]);
				}

				this.setSrcField(srcFieldParts[1]);
			}
		}

	}

	public Boolean hasDataSourceName() {
		return utilities.stringHasValue(this.getDataSourceName());
	}

	@Override
	public void copyFrom(Field toCotoCOpyFrompyFrom) {
		super.copyFrom(toCotoCOpyFrompyFrom);

		if (toCotoCOpyFrompyFrom instanceof FieldsMapping) {
			FieldsMapping toCopyFormAsFieldsMapping = (FieldsMapping) toCotoCOpyFrompyFrom;

			this.srcValue = toCopyFormAsFieldsMapping.srcValue;
			this.dstValue = toCopyFormAsFieldsMapping.dstValue;
			this.srcField = toCopyFormAsFieldsMapping.srcField;
			this.dataSourceName = toCopyFormAsFieldsMapping.dataSourceName;
			this.dstField = toCopyFormAsFieldsMapping.dstField;
			this.mapToNullValue = toCopyFormAsFieldsMapping.mapToNullValue;
			this.transformer = toCopyFormAsFieldsMapping.transformer;
			this.transformerInstance = toCopyFormAsFieldsMapping.transformerInstance;
			this.extension = toCopyFormAsFieldsMapping.extension;
			this.dataTypeLoaded = toCopyFormAsFieldsMapping.dataTypeLoaded;
			this.possibleSrc = toCopyFormAsFieldsMapping.possibleSrc;
			this.defaultValue = toCopyFormAsFieldsMapping.defaultValue;
			this.overrideTriggerValue = toCopyFormAsFieldsMapping.overrideTriggerValue;
			this.nullValueBehavior = toCopyFormAsFieldsMapping.nullValueBehavior;
			this.relationshipResolutionStrategy = toCopyFormAsFieldsMapping.relationshipResolutionStrategy;
		}
	}

	@Override
	public void tryToReplacePlaceholders(EtlDatabaseObject schemaInfoSrc) {
		super.tryToReplacePlaceholders(schemaInfoSrc);

		this.setSrcValue(utilities.tryToReplacePlaceholders(this.getSrcValue(), schemaInfoSrc));
		this.setDstValue(utilities.tryToReplacePlaceholders(this.getDstValue(), schemaInfoSrc));
		this.setSrcField(utilities.tryToReplacePlaceholders(this.getSrcField(), schemaInfoSrc));
		this.setDataSourceName(utilities.tryToReplacePlaceholders(this.getDataSourceName(), schemaInfoSrc));
		this.setDstField(utilities.tryToReplacePlaceholders(this.getDstField(), schemaInfoSrc));
		super.setDataType(utilities.tryToReplacePlaceholders(super.getDataType(), schemaInfoSrc));
	}

	public boolean overridable() {
		return !this.isManuallyConfigured();
	}

	private boolean filedPathernIncludeDataSource() {
		return this.getSrcField().split("\\.").length > 1;
	}

	public static FieldsMapping createSimpleFieldsMapping(EtlTransformTarget target, String fieldName, Object value,
			Connection conn) throws FieldAvaliableInMultipleDataSources, DBException {

		FieldsMapping map = new FieldsMapping(target, fieldName, null, fieldName, null, true);

		map.setSrcField(null);
		map.setSrcValue(value);
		map.setTransformer(SimpleValueTransformer.class.getCanonicalName());
		map.tryToLoadTransformer(target);

		return map;
	}

	public static FieldsMapping createSimpleFieldsMapping(EtlTransformTarget target, String fieldName, Object value)
			throws FieldAvaliableInMultipleDataSources, DBException {
		return createSimpleFieldsMapping(target, fieldName, value, (Connection) null);
	}

	public static FieldsMapping fastCreate(EtlTransformTarget transformTarget, String srcField)
			throws InvalidDataSourceOnFieldDefifitionException, FieldAvaliableInMultipleDataSources, DBException {
		return fastCreate(transformTarget, srcField, (Connection) null);
	}

	public static FieldsMapping fastCreate(EtlTransformTarget transformTarget, String srcField, String destField)
			throws InvalidDataSourceOnFieldDefifitionException, FieldAvaliableInMultipleDataSources, DBException {
		return fastCreate(transformTarget, srcField, destField, (Connection) null);
	}

	public static FieldsMapping fastCreate(EtlTransformTarget transformTarget, String srcField,
			String providedDataSourceName, String destField)
			throws InvalidDataSourceOnFieldDefifitionException, FieldAvaliableInMultipleDataSources, DBException {
		return fastCreate(transformTarget, srcField, providedDataSourceName, destField, null);
	}

	public static FieldsMapping fastCreateWithTransformer(EtlTransformTarget transformTarget, String dstField,
			String transformer)
			throws InvalidDataSourceOnFieldDefifitionException, FieldAvaliableInMultipleDataSources, DBException {
		return fastCreateWithTransformer(transformTarget, dstField, transformer, null);
	}

	public static FieldsMapping fastCreate(EtlTransformTarget transformTarget, String srcField, Connection conn)
			throws InvalidDataSourceOnFieldDefifitionException, FieldAvaliableInMultipleDataSources, DBException {
		String transformer = null;
		String dstField = null;
		String dataSourceName = null;

		return new FieldsMapping(transformTarget, srcField, dataSourceName, dstField, transformer);
	}

	public static FieldsMapping fastCreate(EtlTransformTarget transformTarget, String srcField, String destField,
			Connection conn)
			throws InvalidDataSourceOnFieldDefifitionException, FieldAvaliableInMultipleDataSources, DBException {

		String providedDataSourceName = null;

		return new FieldsMapping(transformTarget, srcField, providedDataSourceName, destField, null);
	}

	public static FieldsMapping fastCreate(EtlTransformTarget transformTarget, String srcField, String destField,
			boolean ignoreDataSourceIssues, Connection conn)
			throws InvalidDataSourceOnFieldDefifitionException, FieldAvaliableInMultipleDataSources, DBException {

		String providedDataSourceName = null;

		return new FieldsMapping(transformTarget, srcField, providedDataSourceName, destField, null,
				ignoreDataSourceIssues);
	}

	public static FieldsMapping fastCreateWithTransformer(EtlTransformTarget transformTarget, String dstField,
			String transformer, Connection conn)
			throws InvalidDataSourceOnFieldDefifitionException, FieldAvaliableInMultipleDataSources, DBException {

		return new FieldsMapping(transformTarget, null, null, dstField, transformer);
	}

	public static FieldsMapping fastCreate(EtlTransformTarget transformTarget, String srcField,
			String providedDataSourceName, String destField, Connection conn)
			throws InvalidDataSourceOnFieldDefifitionException, FieldAvaliableInMultipleDataSources, DBException {

		return new FieldsMapping(transformTarget, srcField, providedDataSourceName, destField, null);
	}

	public static FieldsMapping fastCreate(EtlTransformTarget transformTarget, TransformableDataSourceField dsF,
			Connection conn) throws FieldAvaliableInMultipleDataSources, DBException {
		FieldsMapping f = null;

		if (dsF instanceof TransformableDataSourceField) {

			if (((TransformableDataSourceField) dsF).hasTransformer()) {

				if (dsF.getParent() instanceof EtlTransformTarget) {

					EtlTransformTarget target = (EtlTransformTarget) dsF.getParent();
					String dstField = ((TransformableDataSourceField) dsF).getDstField();
					String transformer = ((TransformableDataSourceField) dsF).getTransformer();
					String srcField = null;
					String dataSourceName = null;

					f = new FieldsMapping(target, srcField, dataSourceName, dstField, transformer);
				} else {
					throw new ForbiddenOperationException("Only a targed parent is accepted!!");
				}
			} else {
				EtlTransformTarget target = (EtlTransformTarget) dsF.getParent();
				String srcField = dsF.getValue().toString();
				String dstField = dsF.getName();
				String transformer = null;
				String dataSourceName = null;

				f = new FieldsMapping(target, srcField, dataSourceName, dstField, transformer);
			}
		}

		// A field with a transformer keeps its value as the expression to transform
		if (!dsF.hasTransformer() && dsF.getValue() != null && dsF.getValue().toString().startsWith("@")) {

			String fn = dsF.getValue().toString().substring(1);

			Object paramValue = dsF.getParent().getRelatedEtlConf().getParamValue(fn);

			if (f != null) {

				if (paramValue == null) {
					EtlDataSource ds;

					f.setSrcField(fn);

					if (dsF.getParent() instanceof TransformableDataSource) {
						ds = dsF.getParent().getPrimaryDataSource();
					} else if (dsF.getParent() instanceof EtlAdditionalDataSource) {
						ds = ((EtlAdditionalDataSource) dsF.getParent()).getRelatedPrimaryDataSource();
					} else {
						throw new EtlExceptionImpl("Unsupported datasource type " + dsF.getParent());
					}

					f.setDataSourceName(ds.getAlias());
				} else {
					f.setSrcValue(paramValue);
					f.setSrcField(null);
				}
			}
		}

		return f;

	}

	public static List<Field> parseAllToField(List<FieldsMapping> toParse, EtlTransformTarget target,
			List<EtlDataSource> dataSource, Connection conn) {
		List<Field> parsed = new ArrayList<>(toParse.size());

		for (FieldsMapping fm : toParse) {

			Field dstField = null;

			if (fm.hasSrcField()) {
				Field srcField = fm.findSrcFieldInDataSource(dataSource);

				dstField = fm.parseToField(srcField);
			} else {
				// If there is no srcField then there must be a transformer

				fm.loadType(target, null);

				dstField = Field.fastCreateField(fm.getDstField());

				if (!fm.isDataTypeLoaded()) {
					throw new ForbiddenOperationException(
							"The dataType for dstField " + fm.getDstField() + " was not loaded");
				}

				dstField.setDataType(fm.getDataType());
			}

			parsed.add(dstField);

		}

		return parsed;
	}

	public static FieldsMapping converteFromEtlField(EtlField field, EtlTransformTarget target, Connection conn) {

		FieldsMapping fm;

		if (field.getSrcDataSource() == null) {
			throw new ForbiddenOperationException("The EtlField " + field.getName() + " has no datasource!");
		}

		fm = new FieldsMapping();

		fm.setSrcField(field.getSrcField().getName());
		fm.setDataSourceName(field.getSrcDataSource().getName());
		fm.setDstField(field.getName());
		fm.tryToLoadTransformer(target);

		return fm;
	}

	public static List<FieldsMapping> cloneAll(List<FieldsMapping> toClone, Connection conn)
			throws InvalidDataSourceOnFieldDefifitionException, FieldAvaliableInMultipleDataSources, DBException {
		List<FieldsMapping> cloned;

		if (toClone == null) {
			return null;
		}

		cloned = new ArrayList<>(toClone.size());

		for (FieldsMapping f : toClone) {
			FieldsMapping clonedF = new FieldsMapping(f.getTransformationTargetObject(), f.getSrcField(),
					f.getDataSourceName(), f.getDstField(), f.getTransformer());

			clonedF.setSrcValue(f.getSrcValue());
			clonedF.setDstValue(f.getDstValue());

			cloned.add(clonedF);
		}

		return cloned;
	}

	public static FieldsMapping fastCreate(String token, EtlConfParamsAsDataSource paramsAsDataSource, Connection conn)
			throws DBException {

		FieldsMapping fm = new FieldsMapping();

		fm.setDstField(token);
		fm.setSrcValue(paramsAsDataSource.getParamValue(token));

		fm.tryToLoadTransformer(FastEtlTransformingTarget.fastCreate(paramsAsDataSource.getRelatedEtlConf(), null));

		return fm;
	}
}
