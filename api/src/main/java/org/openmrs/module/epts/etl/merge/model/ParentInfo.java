package org.openmrs.module.epts.etl.merge.model;

import org.openmrs.module.epts.etl.common.model.EtlStageRecordVO;
import org.openmrs.module.epts.etl.conf.interfaces.ParentTable;

public class ParentInfo {
	private EtlStageRecordVO parentStageInfo;
	private ParentTable refInfo;

	public ParentInfo(ParentTable refInfo, EtlStageRecordVO parentStageInfo) {
		this.refInfo = refInfo;
		this.parentStageInfo = parentStageInfo;
	}

	public EtlStageRecordVO getParentStageInfo() {
		return this.parentStageInfo;
	}

	public ParentTable getRefInfo() {
		return this.refInfo;
	}
}
