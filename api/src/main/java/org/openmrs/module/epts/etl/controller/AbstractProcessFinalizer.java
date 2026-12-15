package org.openmrs.module.epts.etl.controller;

import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.ProcessFinalizerConf;

public abstract class AbstractProcessFinalizer implements ProcessFinalizer {

	protected ProcessController relatedProcessController;

	public AbstractProcessFinalizer(ProcessController relatedProcessController) {
		this.relatedProcessController = relatedProcessController;
	}

	public ProcessController getRelatedProcessController() {
		return this.relatedProcessController;
	}

	public void setRelatedProcessController(ProcessController relatedProcessController) {
		this.relatedProcessController = relatedProcessController;
	}

	public EtlConfiguration getConfiguration() {
		return this.getRelatedProcessController().getRelatedEtlConf();
	}

	@Override
	public ProcessFinalizerConf getRelatedFinalizerConf() {
		return this.hasRelatedController() ? this.getRelatedProcessController().getRelatedEtlConf().getFinalizer()
				: null;
	}

	boolean hasRelatedController() {
		return this.relatedProcessController != null;
	}
}
