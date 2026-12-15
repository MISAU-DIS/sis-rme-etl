package org.openmrs.module.epts.etl.conf.types;

import org.openmrs.module.epts.etl.exceptions.ActionIssueNotAllowed;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;

import com.fasterxml.jackson.annotation.JsonCreator;

public enum ActionOnEtlIssue {
	// @formatter:off
	DISCARD_MAPPING,
	USE_LAST,
	USE_FIRST,
	USE_EMPTY_STRING,
	SET_TO_NULL,
	CREATE_ON_DST,
	USE_INPUT,
	USE_DEFAULT,
	LOG,
	IGNORE,
	MARK_RECORD_AS_FAILED,
	ABORT_PROCESS;
	// @formatter:on

	public static final CommonUtilities utilities = CommonUtilities.getInstance();

	public static final ActionOnEtlIssue[] COMPARABLE = { LOG, IGNORE, MARK_RECORD_AS_FAILED, ABORT_PROCESS };

	public static final ActionOnEtlIssue[] ALLOWED_ON_ETL_CONFIGURATION = { LOG, IGNORE, MARK_RECORD_AS_FAILED,
			ABORT_PROCESS };

	/**
	 * The actions that can be forced through {@code forceExceptionBehavior}.
	 */
	public static final ActionOnEtlIssue[] FORCEABLE_EXCEPTION_BEHAVIOR = { LOG, MARK_RECORD_AS_FAILED, ABORT_PROCESS };

	/**
	 * The actions that tell how an exception must be handled. An exception carrying
	 * any other action (for example an action that only makes sense while
	 * transforming a field) falls back to {@code defaultExceptionBehavior}.
	 */
	public static final ActionOnEtlIssue[] EXCEPTION_HANDLING = { LOG, IGNORE, MARK_RECORD_AS_FAILED, ABORT_PROCESS };

	/**
	 * Name of the removed value that let the exception decide its own handling.
	 * That is now the normal rule.
	 */
	private static final String REMOVED_USE_EXCEPTION_BEHAVIOR = "USE_EXCEPTION_BEHAVIOR";

	public static final ActionOnEtlIssue[] ON_MULTIPLE_DATA_SOURCE_FOUND = { ABORT_PROCESS, USE_LAST, USE_FIRST };

	public static final ActionOnEtlIssue[] ON_NULL = { ABORT_PROCESS, MARK_RECORD_AS_FAILED, IGNORE, USE_EMPTY_STRING };

	public static final ActionOnEtlIssue[] ON_INCONSISTENCY = { ABORT_PROCESS, MARK_RECORD_AS_FAILED, SET_TO_NULL };

	public static final ActionOnEtlIssue[] ON_MISSING_FAST_SRC_PARENT = { ABORT_PROCESS, MARK_RECORD_AS_FAILED,
			CREATE_ON_DST };

	public static final ActionOnEtlIssue[] ON_MISSING_MAPPING = { ABORT_PROCESS, MARK_RECORD_AS_FAILED, USE_INPUT,
			IGNORE };

	public static final ActionOnEtlIssue[] ON_MISSING_FIELDS_MAPPING = { ABORT_PROCESS, IGNORE, USE_DEFAULT };

	public static final ActionOnEtlIssue[] ON_MISSING_REQUIRED_OBJECT = { ABORT_PROCESS, MARK_RECORD_AS_FAILED };

	public static final ActionOnEtlIssue[] IN_SAME_LEVEL = { USE_DEFAULT, USE_INPUT, SET_TO_NULL, USE_LAST, USE_FIRST,
			CREATE_ON_DST };

	public static final ActionOnEtlIssue[] LOGING = { MARK_RECORD_AS_FAILED, LOG };

	public static final ActionOnEtlIssue[] INCOMPLETE_MAPPING_BEHAVIOR = { DISCARD_MAPPING, ABORT_PROCESS };

	public boolean isExceptionHandling() {
		return utilities.existOnArray(EXCEPTION_HANDLING, this);
	}

	public boolean useInputOnMissingMapping() {
		return this.equals(USE_INPUT);
	}

	public boolean ignoreOnMissingMapping() {
		return this.equals(IGNORE);
	}

	public boolean useDefaultOnMissingMapping() {
		return this.equals(USE_DEFAULT);
	}

	public boolean createOnDst() {
		return this.equals(CREATE_ON_DST);
	}

	public boolean setToNull() {
		return this.equals(SET_TO_NULL);
	}

	public boolean log() {
		return this.equals(LOG);
	}

	public boolean abort() {
		return this.equals(ABORT_PROCESS);
	}

	public boolean useEmptyString() {
		return this.equals(USE_EMPTY_STRING);
	}

	public boolean ignore() {
		return this.equals(IGNORE);
	}

	public boolean discardmapping() {
		return this.equals(DISCARD_MAPPING);
	}

	public boolean useLast() {
		return this.equals(USE_LAST);
	}

	public boolean abortProcess() {
		return this.equals(ABORT_PROCESS);
	}

	public boolean useFirst() {
		return this.equals(USE_FIRST);
	}

	public boolean markRecordAsFailed() {
		return this.equals(MARK_RECORD_AS_FAILED);
	}

	public boolean allowedAsForcedExceptionBehavior() {
		return utilities.existOnArray(FORCEABLE_EXCEPTION_BEHAVIOR, this);
	}

	public boolean allowedOnincompleteMappingBehavior() {
		return utilities.existOnArray(INCOMPLETE_MAPPING_BEHAVIOR, this);
	}

	public boolean allowedOnMultipleDataSourceFound() {
		return utilities.existOnArray(ON_MULTIPLE_DATA_SOURCE_FOUND, this);
	}

	public boolean allowedOnNull() {
		return utilities.existOnArray(ON_NULL, this);
	}

	public boolean allowedOnInconsisteny() {
		return utilities.existOnArray(ON_INCONSISTENCY, this);
	}

	public boolean allowedOnMissingFastSrcParent() {
		return utilities.existOnArray(ON_MISSING_FAST_SRC_PARENT, this);
	}

	public boolean allowedOnMissingMapping() {
		return utilities.existOnArray(ON_MISSING_MAPPING, this);
	}

	public boolean allowedOnMissingFieldsMapping() {
		return utilities.existOnArray(ON_MISSING_FIELDS_MAPPING, this);
	}

	public boolean comparable(ActionOnEtlIssue otherAction) {
		return utilities.existOnArray(COMPARABLE, this) && utilities.existOnArray(COMPARABLE, otherAction);
	}

	public boolean allowedOnEtlConfiguration() {
		return utilities.existOnArray(ALLOWED_ON_ETL_CONFIGURATION, this);
	}

	public boolean logging() {
		return utilities.existOnArray(LOGING, this);
	}

	public void validateAllowedOnEtlConfiguration(String field) throws EtlConfException {
		this.validate(field, ALLOWED_ON_ETL_CONFIGURATION);
	}

	public void validateAllowedAsForcedExceptionBehavior(String field) throws EtlConfException {
		this.validate(field, FORCEABLE_EXCEPTION_BEHAVIOR);
	}

	public void validateOnMultipleDataSourceFound(String field) throws EtlConfException {
		this.validate(field, ON_MULTIPLE_DATA_SOURCE_FOUND);
	}

	public void validateOnNull(String field) throws EtlConfException {
		this.validate(field, ON_NULL);
	}

	public void validateOnInconsistency(String field) throws EtlConfException {
		this.validate(field, ON_INCONSISTENCY);
	}

	public void validateOnMissingFastSrcParent(String field) throws EtlConfException {
		this.validate(field, ON_MISSING_FAST_SRC_PARENT);
	}

	public void validateOnMissingMapping(String field) throws EtlConfException {
		this.validate(field, ON_MISSING_MAPPING);
	}

	public void validateOnMissingFieldsMapping(String field) throws EtlConfException {
		this.validate(field, ON_MISSING_FIELDS_MAPPING);
	}

	public void validateOnMissingRequiredObject(String field) throws EtlConfException {
		this.validate(field, ON_MISSING_REQUIRED_OBJECT);
	}

	public void validateOnIncompleteMapping(String field) throws EtlConfException {
		this.validate(field, INCOMPLETE_MAPPING_BEHAVIOR);
	}

	private void validate(String field, ActionOnEtlIssue[] against) throws EtlConfException {

		if (!utilities.existOnArray(against, this)) {
			throw new ActionIssueNotAllowed(field, this, against);
		}
	}

	/**
	 * Reads an action from the configuration, giving a clear message for removed
	 * values.
	 */
	@JsonCreator
	public static ActionOnEtlIssue fromConfigValue(String value) {

		String trimmed;

		if (value == null) {
			return null;
		}

		trimmed = value.trim();

		if (REMOVED_USE_EXCEPTION_BEHAVIOR.equalsIgnoreCase(trimmed)) {
			throw new IllegalArgumentException(REMOVED_USE_EXCEPTION_BEHAVIOR
					+ " was removed. The behavior configured on the ETL elements (for example missingRequiredObjectBehavior"
					+ " or nullValueBehavior) now always takes precedence over defaultExceptionBehavior, which only applies"
					+ " to exceptions that carry no behavior. Use ABORT_PROCESS to keep the previous result, or"
					+ " forceExceptionBehavior to override every element.");
		}

		return ActionOnEtlIssue.valueOf(trimmed);
	}
}
