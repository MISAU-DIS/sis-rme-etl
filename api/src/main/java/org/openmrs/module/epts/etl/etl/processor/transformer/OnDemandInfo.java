package org.openmrs.module.epts.etl.etl.processor.transformer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;

import org.openmrs.module.epts.etl.conf.AbstractEtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.EtlItemConfiguration;
import org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.TransformableField;
import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.conf.types.AutoIncrementHandlingType;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.conf.types.FieldMappingResolutionStrategy;
import org.openmrs.module.epts.etl.connector.ConnectorEndpoint;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.conf.ConnectorConfigurationResolver;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;
import org.openmrs.module.epts.etl.controller.conf.tablemapping.FieldsMapping;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.FieldAvaliableInMultipleDataSources;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;

public class OnDemandInfo extends AbstractEtlDataConfiguration {

	public static CommonUtilities utilities = CommonUtilities.getInstance();

	private String parentTableName;

	private String parentSourceField;

	private EtlItemConfiguration onDemandCreateParentItemConf;

	private EtlItemConfiguration existingParentItemConf;

	private FieldsMapping parentSourceIdMapping;

	private List<String> rawParameterDefinitions;

	private List<FieldsMapping> onDemandParentFieldMappings;

	private List<FieldsMapping> overrideFields;

	private String overrideFieldsStr;

	private String onDemandCheckCondition;

	private String templateName;

	private Map<String, Object> templateParams;

	private EtlDestinationConfiguration relatedEtlTransformTarget;

	private TransformableField field;

	private List<Object> originalParameters;

	private ActionOnEtlIssue unmappedFieldBehavior;

	private FieldMappingResolutionStrategy mappingResolutionStrategy;

	private AutoIncrementHandlingType autoIncrementHandlingType;

	private ActionOnEtlIssue onMultipleDataSourceForSameMapping;

	private Map<String, Object> dynamicElements;

	private String tableAlias;

	private List<String> skipRelationshipResolutionForFields;

	private ConnectorResourceConfiguration sourceResource;

	private transient ConnectorResource resolvedSourceResource;

	public String getParentTableName() {
		return this.parentTableName;
	}

	public void setParentTableName(String parentTableName) {
		this.parentTableName = parentTableName;
	}

	public String getParentSourceField() {
		return this.parentSourceField;
	}

	public void setParentSourceField(String parentSourceField) {
		this.parentSourceField = parentSourceField;
	}

	public EtlItemConfiguration getOnDemandCreateParentItemConf() {
		return this.onDemandCreateParentItemConf;
	}

	public void setOnDemandCreateParentItemConf(EtlItemConfiguration onDemandCreateParentItemConf) {
		this.onDemandCreateParentItemConf = onDemandCreateParentItemConf;
	}

	public EtlItemConfiguration getExistingParentItemConf() {
		return this.existingParentItemConf;
	}

	public void setExistingParentItemConf(EtlItemConfiguration existingParentItemConf) {
		this.existingParentItemConf = existingParentItemConf;
	}

	public FieldsMapping getParentSourceIdMapping() {
		return this.parentSourceIdMapping;
	}

	public void setParentSourceIdMapping(FieldsMapping parentSourceIdMapping) {
		this.parentSourceIdMapping = parentSourceIdMapping;
	}

	public List<String> getRawParameterDefinitions() {
		return this.rawParameterDefinitions;
	}

	public void setRawParameterDefinitions(List<String> rawParameterDefinitions) {
		this.rawParameterDefinitions = rawParameterDefinitions;
	}

	public List<FieldsMapping> getOnDemandParentFieldMappings() {
		return this.onDemandParentFieldMappings;
	}

	public void setOnDemandParentFieldMappings(List<FieldsMapping> onDemandParentFieldMappings) {
		this.onDemandParentFieldMappings = onDemandParentFieldMappings;
	}

	public List<FieldsMapping> getOverrideFields() {
		return this.overrideFields;
	}

	public void setOverrideFields(List<FieldsMapping> overrideFields) {
		this.overrideFields = overrideFields;
	}

	public String getOverrideFieldsStr() {
		return this.overrideFieldsStr;
	}

	public void setOverrideFieldsStr(String overrideFieldsStr) {
		this.overrideFieldsStr = overrideFieldsStr;
	}

	public String getOnDemandCheckCondition() {
		return this.onDemandCheckCondition;
	}

	public void setOnDemandCheckCondition(String onDemandCheckCondition) {
		this.onDemandCheckCondition = onDemandCheckCondition;
	}

	public String getTemplateName() {
		return this.templateName;
	}

	public void setTemplateName(String templateName) {
		this.templateName = templateName;
	}

	public Map<String, Object> getTemplateParams() {
		return this.templateParams;
	}

	public void setTemplateParams(Map<String, Object> templateParams) {
		this.templateParams = templateParams;
	}

	public EtlDestinationConfiguration getRelatedEtlTransformTarget() {
		return this.relatedEtlTransformTarget;
	}

	public void setRelatedEtlTransformTarget(EtlDestinationConfiguration relatedEtlTransformTarget) {
		this.relatedEtlTransformTarget = relatedEtlTransformTarget;
	}

	public TransformableField getField() {
		return this.field;
	}

	public void setField(TransformableField field) {
		this.field = field;
	}

	public List<Object> getOriginalParameters() {
		return this.originalParameters;
	}

	public void setOriginalParameters(List<Object> originalParameters) {
		this.originalParameters = originalParameters;
	}

	public FieldMappingResolutionStrategy getMappingResolutionStrategy() {
		return this.mappingResolutionStrategy;
	}

	public void setMappingResolutionStrategy(FieldMappingResolutionStrategy mappingResolutionStrategy) {
		this.mappingResolutionStrategy = mappingResolutionStrategy;
	}

	public AutoIncrementHandlingType getAutoIncrementHandlingType() {
		return this.autoIncrementHandlingType;
	}

	public String getTableAlias() {
		return this.tableAlias;
	}

	public List<String> getSkipRelationshipResolutionForFields() {
		return this.skipRelationshipResolutionForFields;
	}

	public void setSkipRelationshipResolutionForFields(List<String> skipRelationshipResolutionForFields) {
		this.skipRelationshipResolutionForFields = skipRelationshipResolutionForFields;
	}

	public ConnectorResourceConfiguration getSourceResource() {
		return this.sourceResource();
	}

	@Override
	public EtlConfiguration getRelatedEtlConf() {
		return this.relatedEtlTransformTarget.getRelatedEtlConf();
	}

	public String getTransformerDsc() {
		return this.field.getTransformer();
	}

	@Override
	public EtlDataConfiguration getParentConf() {
		return null;
	}

	@SuppressWarnings({ "rawtypes", "unchecked" })
	public void init(List<Object> parameters, EtlDestinationConfiguration relatedEtlTransformTarget,
			TransformableField field) throws FieldAvaliableInMultipleDataSources, DBException {

		Map<String, Object> params;
		OpenConnection conn;

		this.relatedEtlTransformTarget = relatedEtlTransformTarget;
		this.field = field;
		this.originalParameters = parameters;

		if (parameters == null || parameters.size() < 1) {
			throw new ForbiddenOperationException("A ParentOnDemandLoadTransformer needs at least 1 parameters.\n"
					+ "ParentOnDemandLoadTransformer(parentTableName)");
		}

		this.templateParams = new HashMap<>();
		this.dynamicElements = new HashMap<>();
		this.parentTableName = parameters.get(0).toString();

		this.rawParameterDefinitions = parameters.size() > 1 ? parameters.subList(1, parameters.size()).stream()
				.map(Object::toString).collect(java.util.stream.Collectors.toList()) : null;

		if (utilities.listHasElement(this.rawParameterDefinitions)) {
			String previousParam = null;
			Object previousValue = null;

			for (String fieldData : this.rawParameterDefinitions) {
				String[] mapping = fieldData.split(":", 2);

				if (mapping.length != 2) {

					if (this.isListOfStringsParam(previousParam)) {
						// Use case: skip_relationship_resolution_for_fields:value_coded,concept_id

						((List) previousValue).add(mapping[0]);

						continue;
					} else if (this.isOverrideField(previousParam)) {
						this.overrideFieldsStr += "," + mapping[0];
					} else {
						throw new EtlExceptionImpl("Wrong format for newObjectData(" + fieldData + ") within the "
								+ this.getTransformerDsc() + "\n"
								+ "Each object param must be specified as filedName:srcFieldOrValue");
					}
				} else {
					String dstField = mapping[0];
					String srcFieldOrValue = mapping[1];

					if (dstField.equals("parent_field_in_datasource_object")) {

						if (!utilities.stringHasValue(srcFieldOrValue)) {
							throw new ForbiddenOperationException("The parent_field_in_datasource_object has no value");
						}

						this.parentSourceField = srcFieldOrValue;

						if (utilities.stringHasValue(this.parentSourceField)) {

							String srcField = this.parentSourceField;
							String dstField1 = field.getDstField();
							String dataSourceName = relatedEtlTransformTarget.getPrimaryDataSource().getAlias();

							this.parentSourceIdMapping = FieldsMapping.fastCreate(relatedEtlTransformTarget, srcField,
									dataSourceName, dstField1);
						} else {
							this.parentSourceIdMapping = null;
						}

					} else if (dstField.equals("on_demand_check_condition")) {

						if (!utilities.stringHasValue(srcFieldOrValue)) {
							throw new ForbiddenOperationException("The on_demand_check_condition has no value");
						}

						this.onDemandCheckCondition = srcFieldOrValue;
					} else if (dstField.equals("template")) {

						if (!utilities.stringHasValue(srcFieldOrValue)) {
							throw new ForbiddenOperationException("The template has no value");
						}

						this.templateName = srcFieldOrValue;
					} else if (dstField.equals("unmapped_field_behavior")) {

						if (!utilities.stringHasValue(srcFieldOrValue)) {
							throw new ForbiddenOperationException("The unmapped_field_behavior has no value");
						}

						this.unmappedFieldBehavior = ActionOnEtlIssue.valueOf(srcFieldOrValue.toUpperCase());
					} else if (dstField.equals("on_multiple_data_source_for_same_mapping")) {

						if (!utilities.stringHasValue(srcFieldOrValue)) {
							throw new ForbiddenOperationException(
									"The on_multiple_data_source_for_same_mapping has no value");
						}

						this.onMultipleDataSourceForSameMapping = ActionOnEtlIssue
								.valueOf(srcFieldOrValue.toUpperCase());
					} else if (dstField.equals("mapping_resolution_strategy")) {

						if (!utilities.stringHasValue(srcFieldOrValue)) {
							throw new ForbiddenOperationException("The mapping_resolution_strategy has no value");
						}

						this.mappingResolutionStrategy = FieldMappingResolutionStrategy
								.valueOf(srcFieldOrValue.toUpperCase());
					} else if (dstField.startsWith("template_param_")) {

						String paramName = dstField.substring("template_param_".length());

						if (!utilities.stringHasValue(paramName)) {
							throw new ForbiddenOperationException("Invalid template_param key: " + dstField);
						}

						this.templateParams.put(paramName, srcFieldOrValue);
					} else if (dstField.equals("override_fields")) {
						this.overrideFieldsStr = srcFieldOrValue;
					} else if (dstField.equals("auto_increment_handling_type")) {
						this.autoIncrementHandlingType = AutoIncrementHandlingType
								.valueOf(srcFieldOrValue.toUpperCase());
					} else if (dstField.equals("table_alias")) {
						this.tableAlias = srcFieldOrValue;
					} else if (dstField.equals("source_connector")) {
						this.sourceResource().setConnector(srcFieldOrValue);
					} else if (dstField.equals("source_resource_name")) {
						this.sourceResource().setName(srcFieldOrValue);
					} else if (dstField.equals("source_resource_alias")) {
						this.sourceResource().setAlias(srcFieldOrValue);

					} else if (dstField.equals("skip_relationship_resolution_for_fields")) {
						this.skipRelationshipResolutionForFields = utilities
								.parseArrayToList(srcFieldOrValue.split(","));

						previousValue = this.skipRelationshipResolutionForFields;
					} else {

						if (!utilities.stringHasValue(srcFieldOrValue)
								|| srcFieldOrValue.toLowerCase().equals("null")) {
							srcFieldOrValue = null;
						}

						this.dynamicElements.put(dstField, srcFieldOrValue);

						try {
							FieldsMapping fm;

							if (isTransformerExpression(relatedEtlTransformTarget.getRelatedEtlConf(),
									srcFieldOrValue)) {
								fm = FieldsMapping.fastCreateWithTransformer(relatedEtlTransformTarget, dstField,
										srcFieldOrValue);
							} else {
								fm = this.fastCreateFieldMap(srcFieldOrValue, dstField, relatedEtlTransformTarget);
							}

							if (srcFieldOrValue == null) {
								fm.resetAndLoadTransformer(relatedEtlTransformTarget,
										FieldTransformerType.NULL_VALUE_TRANSFORMER);
							}

							if (this.onDemandParentFieldMappings == null) {
								this.onDemandParentFieldMappings = new ArrayList<>();
							}

							this.onDemandParentFieldMappings.add(fm);
						} catch (FieldAvaliableInMultipleDataSources e) {

							if (this.onMultipleDataSourceForSameMapping != null
									&& this.onMultipleDataSourceForSameMapping.ignore()) {

							} else {
								throw e;
							}
						}
					}
				}

				previousParam = fieldData;
			}
		}

		if (!utilities.stringHasValue(this.onDemandCheckCondition) && !utilities.stringHasValue(this.parentSourceField))

		{
			throw new ForbiddenOperationException(
					"At least on_demand_check_condition or parent_field_in_datasource_object must be specified");
		}

		if (!this.templateParams.isEmpty() && !utilities.stringHasValue(this.templateName)) {
			throw new ForbiddenOperationException(
					"Template parameters specified but no templated was defined with transformer: \n"
							+ this.getTransformerDsc());
		}

		params = relatedEtlTransformTarget.retrieveAllAvailableTemplateParameters();

		if (this.tableAlias != null) {
			this.dynamicElements.put("table_alias", this.tableAlias);
		}

		if (params != null && !params.isEmpty()) {

			for (Entry<String, Object> p : params.entrySet()) {
				this.dynamicElements.put(p.getKey(), p.getValue());
			}
		}

		if (this.templateParams != null && !this.templateParams.isEmpty()) {

			for (Entry<String, Object> p : this.templateParams.entrySet()) {
				this.dynamicElements.put(p.getKey(), p.getValue());
			}
		}

		conn = relatedEtlTransformTarget.openConnection(this);

		try {
			this.tryToLoadDumpScriptContentToFieldAndValidate("onDemandCheckCondition", this.dynamicElements, conn);
		} finally {
			conn.finalizeConnection(this);
		}
	}

	private boolean isListOfStringsParam(String previusParam) {
		return utilities.isStringIn(previusParam, "skip_relationship_resolution_for_fields");
	}

	private ConnectorResourceConfiguration sourceResource() {

		if (this.sourceResource == null) {
			this.sourceResource = new ConnectorResourceConfiguration();
		}

		if (!utilities.stringHasValue(this.sourceResource.getName())) {
			this.sourceResource.setName(this.parentTableName);
		}
		return this.sourceResource;
	}

	public synchronized ConnectorResource resolveSourceResource() {

		ConnectorResourceConfiguration configured;
		EtlConfiguration etl;
		String connectorId;
		String defaultConnector;
		ConnectorEndpoint endpoint = null;

		if (this.resolvedSourceResource != null) {
			return this.resolvedSourceResource;
		}

		configured = this.sourceResource();
		etl = this.getRelatedEtlConf();
		connectorId = configured.getConnector();
		defaultConnector = etl.getDefaultSourceConnector();

		if (!utilities.stringHasValue(connectorId) && this.relatedEtlTransformTarget.getParentEtlItemConf() != null) {
			ConnectorResource primaryResource = this.relatedEtlTransformTarget.getParentEtlItemConf()
					.getResolvedSrcResource();

			if (primaryResource != null && primaryResource.getEndpoint().getType() == ConnectorType.JDBC) {
				endpoint = primaryResource.getEndpoint();
			}
		}

		if (endpoint == null) {
			endpoint = etl.getInitializedConnectorRegistry().select(connectorId, defaultConnector, EtlSide.SRC, false);
		}

		if (endpoint.getType() != ConnectorType.JDBC) {
			throw new EtlConfException("Parent-on-demand source resource '" + configured.getName()
					+ "' requires a JDBC connector; resolved " + endpoint.getType());
		}

		this.resolvedSourceResource = ConnectorConfigurationResolver.resolveResource(configured, null, EtlSide.SRC,
				endpoint);
		return this.resolvedSourceResource;
	}

	public ActionOnEtlIssue unmappedFieldBehavior() {
		return this.unmappedFieldBehavior;
	}

	private boolean isOverrideField(String fieldData) {
		String[] map;

		if (fieldData == null) {
			return false;
		}

		map = fieldData.split(":");

		return "override_fields".equals(map[0]);
	}

	private FieldsMapping fastCreateFieldMap(String parentFieldName, String dstField,
			EtlDestinationConfiguration transformTarget) throws FieldAvaliableInMultipleDataSources, DBException {
		FieldsMapping fieldMap = FieldsMapping.fastCreate(transformTarget, parentFieldName, dstField);

		if (!fieldMap.hasDataSourceName() && !fieldMap.isMapToNullValue()) {

			if (utilities.isNumeric(parentFieldName)) {
				fieldMap.setSrcValue(parentFieldName);
			} else {
				fieldMap.setSrcValue(parentFieldName);

				/*
				 * throw new EtlExceptionImpl("The value '" + parentFieldName + "' on " +
				 * getTransformerDsc() + " must be either a valid field datasource or number");
				 */
			}
		}

		return fieldMap;
	}

	public boolean usesTemplate() {
		return this.templateName != null;
	}

	public boolean sourceParentMayExists() {
		return this.parentSourceIdMapping != null;
	}

	@Override
	public void tryToReplacePlaceholders(EtlDatabaseObject schemaInfoSrc) {
	}

	public static OnDemandInfo create(List<Object> parameters, EtlDestinationConfiguration relatedEtlTransformTarget,
			TransformableField field) throws FieldAvaliableInMultipleDataSources, DBException {

		OnDemandInfo o = new OnDemandInfo();

		o.init(parameters, relatedEtlTransformTarget, field);

		return o;
	}
}
