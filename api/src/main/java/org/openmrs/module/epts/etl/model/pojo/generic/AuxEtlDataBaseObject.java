package org.openmrs.module.epts.etl.model.pojo.generic;

import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;

public class AuxEtlDataBaseObject extends GenericDatabaseObject {

	private String param;

	public AuxEtlDataBaseObject() {
	}

	public String getParam() {
		return this.param;
	}

	public void setParam(String param) {
		this.param = param;
	}

	@Override
	public Object getFieldValue(String fieldName) {

		if (fieldName.equals("param")) {
			return this.param;
		}

		throw new ForbiddenOperationException("Uknown field " + this.param);
	}
}
