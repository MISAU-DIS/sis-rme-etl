package org.openmrs.module.epts.etl.exceptions;

import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.model.base.EtlObject;

public class MissingEtlSideException extends EtlExceptionImpl {
	
	private static final long serialVersionUID = 1L;
	
	public MissingEtlSideException() {
	}
	
	public MissingEtlSideException(String msg) {
		super(msg);
	}
	
	public MissingEtlSideException(String msg, EtlObject etlObject) {
		super(msg, etlObject, ActionOnEtlIssue.ABORT_PROCESS);
	}
	
	public MissingEtlSideException(String msg, Exception e) {
		this(msg, e, null);
	}
	
	public MissingEtlSideException(String msg, Exception e, EtlObject etlObject) {
		super(msg, e, etlObject, ActionOnEtlIssue.ABORT_PROCESS);
	}
	
	public MissingEtlSideException(Exception e) {
		super(e);
	}
	
	public MissingEtlSideException(Exception e, EtlObject etlObject) {
		super(e, etlObject, ActionOnEtlIssue.ABORT_PROCESS);
	}
	
}
