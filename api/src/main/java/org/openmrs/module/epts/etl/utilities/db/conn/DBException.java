package org.openmrs.module.epts.etl.utilities.db.conn;

import java.sql.SQLException;

import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.conf.types.DbmsType;
import org.openmrs.module.epts.etl.etl.model.stage.EtlStageAreaObject;
import org.openmrs.module.epts.etl.exceptions.EtlException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.base.EtlObject;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.db.DBUtilities;
import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseDialect;
import org.openmrs.module.epts.etl.utilities.db.dialect.DatabaseDialects;

/**
 * Exception is thrown when any DB error occurs.
 */
public class DBException extends SQLException implements EtlException {

	private static final long serialVersionUID = 1L;

	public static final CommonUtilities utilities = CommonUtilities.getInstance();

	/**
	 * Os atributos abaixo só se aplicam no caso de
	 */
	private int SQLCodeError;

	private String SQLState;

	private String dataBaseName;

	private EtlDatabaseObject etlObject;

	public DBException(String errorMessage, SQLException e) {
		super(errorMessage, e);

		if (e != null) {
			this.SQLState = e.getSQLState();

			this.SQLCodeError = e.getErrorCode();

			this.dataBaseName = DBUtilities.determineDataBaseFromException(e);
		}

		/*
		 * if (this.SQLCodeError == 0) { throw new
		 * ForbiddenOperationException("The SQLCodeError could not be zero", e); }
		 */
	}

	public DBException(SQLException e) {
		this(e.getMessage(), e);
	}

	public String getDataBaseName() {
		return this.dataBaseName;
	}

	public void setDataBaseName(String dataBaseName) {
		this.dataBaseName = dataBaseName;
	}

	@Override
	public EtlObject getEtlObject() {
		return this.etlObject;
	}

	public void setEtlObject(EtlDatabaseObject etlObject) {
		this.etlObject = etlObject;
	}

	@Override
	public Throwable getException() {
		return this;
	}

	public int getSQLCodeError() {
		return this.SQLCodeError;
	}

	public void setSQLCodeError(int codeError) {
		this.SQLCodeError = codeError;
	}

	public String getSQLState() {
		return this.SQLState;
	}

	public void setSQLState(String state) {
		this.SQLState = state;
	}

	public boolean isTemporaryDBErrr() throws DBException {
		return this.isDeadLock() || this.isLockWaitTimeExceded();
	}

	public boolean isConnectionClosedException() {
		return super.getMessage().contains("The connection is closed");
	}

	@Override
	public ActionOnEtlIssue getAction() {
		return ActionOnEtlIssue.ABORT_PROCESS;
	}

	@Override
	public String getSuperLocalizedMessage() {
		return this.getLocalizedMessage();
	}

	private DatabaseDialect getDialect() {
		return this.dataBaseName == null || this.dataBaseName.isEmpty() ? null
				: DatabaseDialects.of(DbmsType.valueOf(this.dataBaseName));
	}

	public boolean isDuplicatePrimaryOrUniqueKeyException() throws DBException {
		return this.matches(DatabaseDialect::isDuplicateKey);
	}

	public boolean isIntegrityConstraintViolationException() throws DBException {
		return this.matches(DatabaseDialect::isForeignKeyViolation);
	}

	public boolean isAlredyExistTableException() throws DBException {
		return this.matches(DatabaseDialect::isObjectAlreadyExists);
	}

	public boolean isTableOrViewDoesNotExistException() throws DBException {
		return this.matches(DatabaseDialect::isObjectNotFound);
	}

	public boolean isNotNullViolationException() {
		return this.matches(DatabaseDialect::isNotNullViolation);
	}

	/**
	 * @return true if the user is not allowed to execute the command
	 */
	public boolean isAccessDeniedException() {
		return this.matches(DatabaseDialect::isAccessDenied);
	}

	public boolean isUnknownDatabaseException() {
		return this.matches(DatabaseDialect::isUnknownDatabase);
	}

	public boolean isDeadLock() throws DBException {
		return this.matches(DatabaseDialect::isDeadlock);
	}

	public boolean isLockWaitTimeExceded() throws DBException {
		return this.matches(DatabaseDialect::isLockTimeout);
	}

	public boolean isInconsistentDataException() {
		return this.matches(DatabaseDialect::isForeignKeyViolation) || this.matches(DatabaseDialect::isCheckViolation);
	}

	/**
	 * Classifies the original error with the rules of the database where it
	 * happened. The errors not reported by a database have no classification.
	 */
	private boolean matches(ErrorRule rule) {
		DatabaseDialect dialect = this.getDialect();

		return dialect != null && rule.matches(dialect, this.SQLCodeError, this.SQLState);
	}

	public RuntimeException parseToRuntimeException() {
		return new RuntimeException(this);
	}

	public boolean isEtlStageAreaIssue(EtlDatabaseObject object) throws DBException {

		if (object instanceof EtlStageAreaObject) {
			return this.isNotNullViolationException() && this.messageContains("stage_record_id")
					|| this.messageContains("dst_stage_dst_unique_keys");
		} else {
			return false;
		}
	}

	public boolean messageContains(String... msg) {

		if (this.getLocalizedMessage() == null) {
			return false;
		}

		if (msg != null && msg.length > 0) {

			for (String m : msg) {

				if (!super.getLocalizedMessage().contains(m)) {
					return false;
				}
			}

			return true;
		} else {
			return false;
		}

	}

	public static long getSerialVersionUID() {
		return serialVersionUID;
	}

	public static boolean checkIfExceptionContainsMessage(Throwable e, String msg) {

		if (e.getLocalizedMessage() != null && e.getLocalizedMessage().contains(msg)) {
			return true;
		} else if (e.getCause() != null) {
			return checkIfExceptionContainsMessage(e.getCause(), msg);
		}

		return false;
	}

	@FunctionalInterface
	private interface ErrorRule {

		boolean matches(DatabaseDialect dialect, int errorCode, String sqlState);
	}
}
