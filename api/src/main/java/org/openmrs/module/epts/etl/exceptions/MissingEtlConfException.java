package org.openmrs.module.epts.etl.exceptions;

public class MissingEtlConfException extends EtlConfException {

	private static final long serialVersionUID = 1L;

	public MissingEtlConfException() {
	}

	public MissingEtlConfException(String msg) {
		super(msg);
	}

	public MissingEtlConfException(String msg, Exception e) {
		super(msg, e);
	}

	public MissingEtlConfException(Exception e) {
		super(e);
	}
}
