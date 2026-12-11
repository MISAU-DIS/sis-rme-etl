package org.openmrs.module.epts.etl.conf;

import java.util.List;

import org.openmrs.module.epts.etl.conf.interfaces.EtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.controller.conf.tablemapping.FieldsMapping;
import org.openmrs.module.epts.etl.etl.processor.transformer.FieldTransformerType;
import org.openmrs.module.epts.etl.exceptions.FieldAvaliableInMultipleDataSources;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

import com.fasterxml.jackson.annotation.JsonIgnore;

public abstract class AbstractEtlDataConfiguration extends AbstractBaseConfiguration implements EtlDataConfiguration {

	private EtlTemplateInfo template;

	private transient java.util.Map<String, Object> effectiveTemplateParameters;

	private List<EtlFragmentInclude> include;

	private List<String> dynamicElements;

	private Boolean initialized;

	private transient EtlSide etlSide;

	@Override
	public EtlTemplateInfo getTemplate() {
		return this.template;
	}

	@Override
	public void setTemplate(EtlTemplateInfo template) {
		this.template = template;
	}

	@JsonIgnore
	public java.util.Map<String, Object> getEffectiveTemplateParameters() {
		return this.effectiveTemplateParameters;
	}

	public void setEffectiveTemplateParameters(java.util.Map<String, Object> parameters) {
		this.effectiveTemplateParameters = parameters == null ? null : new java.util.HashMap<>(parameters);
	}

	@Override
	public List<EtlFragmentInclude> getInclude() {
		return this.include;
	}

	public void setInclude(List<EtlFragmentInclude> include) {
		this.include = include;
	}

	@Override
	public List<String> getDynamicElements() {
		return this.dynamicElements;
	}

	public void setDynamicElements(List<String> dynamicElements) {
		this.dynamicElements = dynamicElements;
	}

	public Boolean isInitialized() {
		return isTrue(this.initialized);
	}

	public Boolean getInitialized() {
		return isTrue(this.initialized);
	}

	public void setInitialized(Boolean initialized) {
		this.initialized = initialized;
	}

	@JsonIgnore
	public EtlSide getEtlSide() {
		return this.etlSide;
	}

	public void setEtlSide(EtlSide etlSide) {
		this.etlSide = etlSide;
	}

	@Override
	public ActionOnEtlIssue getGeneralBehaviourOnEtlException() {
		return this.getRelatedEtlConf().getGeneralBehaviourOnEtlException();
	}

	public void markAsInitialized() {
		this.setInitialized(true);
	}

	public static boolean isTransformerExpression(EtlConfiguration etlConfiguration, String value)
			throws FieldAvaliableInMultipleDataSources, DBException {
		String transformer;
		FieldsMapping map;
		FieldTransformerType type = null;

		if (value == null) {
			return false;
		}

		transformer = value.contains("(") ? value.split("\\(")[0] : "";

		transformer = transformer.trim().strip();

		if (!utilities.stringHasValue(transformer)) {
			return false;
		}

		map = FieldsMapping.fastCreate(FastEtlTransformingTarget.fastCreate(etlConfiguration, null, null), "tmp");

		map.setTransformer(transformer);

		try {
			type = FieldTransformerType.resolveType(map);
		} catch (Exception e) {
		}

		return type != null;
	}
}
