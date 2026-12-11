package org.openmrs.module.epts.etl.utilities.db.conn;

import java.sql.SQLException;

import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.etl.model.stage.EtlStageAreaObject;
import org.openmrs.module.epts.etl.exceptions.EtlException;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.base.EtlObject;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.db.DBUtilities;

/**
 * Exception is thrown when any DB error occurs.
 */
public class DBException extends SQLException implements EtlException {

	private static final long serialVersionUID = 1L;

	public static final CommonUtilities utilities = CommonUtilities.getInstance();

	public static final int ORACLE_UNIQUE_CONSTRAINTS_VIOLATED_COD = 1;

	public static final int ORACLE_NAME_IS_ALREADY_USED_BY_AN_EXISTING_OBJECT = 17081;

	public static final int ORACLE_TABLE_OR_VIEW_DOES_NOT_EXIST = 942;

	public static final int ORACLE_INTEGRITY_CONSTRAINT_VIOLATION = 2291;

	public static final int ORACLE_CHECK_CONSTRAINT_VIOLATION = 2290;

	public static final int MYSQL_UNIQUE_CONSTRAINTS_VIOLATED_COD = 1062;

	public static final int MYSQL_INTEGRITY_CONSTRAINT_VIOLATION = 1452;

	public static final int SQLSERVER_UNIQUE_CONSTRAINTS_VIOLATED_COD = 2601;

	public static final int SQLSERVER_PRIMARY_KEY_CONSTRAINTS_VIOLATED_COD = 2627;

	public static final int MYSQL_CHECK_CONSTRAINT_VIOLATION = 3819;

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

	public boolean isMysqlDatabase() {
		return this.dataBaseName.equals(DBUtilities.MYSQL_DATABASE);
	}

	public boolean isOracleDatabase() {
		return this.dataBaseName.equals(DBUtilities.ORACLE_DATABASE);
	}

	public boolean isPostgresSqlDatabase() {
		return this.dataBaseName.equals(DBUtilities.POSTGRESQL_DATABASE);
	}

	public boolean isSqlServerDatabase() {
		return this.dataBaseName.equals(DBUtilities.SQLSERVER_DATABASE);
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

	/**
	 * Determina se o erro foi causado pela tentativa de duplicação de dados num
	 * campo chave ATENCAO: Este método é limitado, apenas retorna resultados se a
	 * base de dados for ORACLE, MYSQL, POSTGRES ou SQL Server
	 * 
	 * @author JPBOANE. 17/12/2012, Updated 10/08/2022
	 * @return
	 * @throws DBException
	 */
	public boolean isDuplicatePrimaryOrUniqueKeyException() throws DBException {

		if (this.dataBaseName == null || this.dataBaseName.isEmpty()) {
			throw new ForbiddenOperationException(
					"Impossivel determinar o tipo de erro pois o nome da base de dados nao foi definido");
		}

		if (this.isOracleDatabase()) {
			return this.SQLCodeError == ORACLE_UNIQUE_CONSTRAINTS_VIOLATED_COD;
		}

		if (this.isMysqlDatabase()) {
			return this.SQLCodeError == MYSQL_UNIQUE_CONSTRAINTS_VIOLATED_COD;
		}

		if (this.isSqlServerDatabase()) {
			return utilities.isStringIn("" + this.SQLCodeError, "" + SQLSERVER_PRIMARY_KEY_CONSTRAINTS_VIOLATED_COD,
					"" + SQLSERVER_UNIQUE_CONSTRAINTS_VIOLATED_COD);
		}

		if (this.isPostgresSqlDatabase()) {
			return this.getMessage().contains("duplicate");
		}

		return false;

	}

	/**
	 * @author JPBOANE. 10/08/2022
	 * @return
	 * @throws DBException
	 */
	public boolean isIntegrityConstraintViolationException() throws DBException {

		if (this.dataBaseName == null || this.dataBaseName.isEmpty()) {
			throw new ForbiddenOperationException(
					"Impossivel determinar o tipo de erro pois o nome da base de dados nao foi definido");
		}

		if (this.dataBaseName.equals(DBUtilities.ORACLE_DATABASE)) {
			return this.SQLCodeError == ORACLE_INTEGRITY_CONSTRAINT_VIOLATION;
		}

		if (this.dataBaseName.equals(DBUtilities.MYSQL_DATABASE)) {
			return this.SQLCodeError == MYSQL_INTEGRITY_CONSTRAINT_VIOLATION;
		}
		// SQL Error [1062] [23000]: Duplicate entry '1' for key 'tmp_unq'
		// SQL Error [1062] [23000]: Duplicate entry '1' for key 'PRIMARY'

		DBConnectionInfo.logWarn("Nao foi possivel determinar a base de dados");
		return false;
	}

	/**
	 * Determina se o erro foi causado pela tentativa de duplicação de dados num
	 * campo chave ATENCAO: Este método é limitado, apenas retorna resultados se a
	 * base de dados for ORACLE
	 * 
	 * @author JPBOANE. 17/12/2012
	 * @return
	 * @throws DBException
	 */
	public boolean isAlredyExistTableException() throws DBException {

		if (this.dataBaseName == null || this.dataBaseName.isEmpty()) {
			throw new ForbiddenOperationException(
					"Impossivel determinar o tipo de erro pois o nome da base de dados nao foi definido");
		}

		if (this.dataBaseName.equals(DBUtilities.ORACLE_DATABASE)) {
			return this.SQLCodeError == ORACLE_NAME_IS_ALREADY_USED_BY_AN_EXISTING_OBJECT;
		}

		return false;
	}

	/**
	 * Determina se o erro foi causado pela tentativa de duplicação de dados num
	 * campo chave ATENCAO: Este método é limitado, apenas retorna resultados se a
	 * base de dados for ORACLE
	 * 
	 * @author JPBOANE. 17/12/2012
	 * @return
	 * @throws DBException
	 */
	public boolean isTableOrViewDoesNotExistException() throws DBException {

		if (this.dataBaseName == null || this.dataBaseName.isEmpty()) {
			throw new ForbiddenOperationException(
					"Impossivel determinar o tipo de erro pois o nome da base de dados nao foi definido");
		}

		if (this.dataBaseName.equals(DBUtilities.ORACLE_DATABASE)) {
			return this.SQLCodeError == ORACLE_TABLE_OR_VIEW_DOES_NOT_EXIST;
		}

		if (this.dataBaseName.equals(DBUtilities.MYSQL_DATABASE)) {
			boolean containsTable = this.getMessage().toUpperCase().contains("TABLE");
			boolean containsDoesNotExists = this.getMessage().toUpperCase().contains("DOESN'T EXIST");

			return containsTable && containsDoesNotExists;
		}

		return false;
	}

	public boolean isDeadLock() throws DBException {

		if (!CommonUtilities.getInstance().stringHasValue(super.getMessage())) {
			return false;
		}

		if (super.getMessage().contains("ORA-00060")) {
			return true;
		} else if (super.getMessage().toLowerCase().contains("deadlock")) {
			return true;
		} else {
			return false;
		}
	}

	public boolean isLockWaitTimeExceded() throws DBException {

		if (!CommonUtilities.getInstance().stringHasValue(super.getMessage())) {
			return false;
		}

		if (super.getMessage().toLowerCase().contains("lock wait timeout exceeded")) {
			return true;
		}

		return false;
	}

	public RuntimeException parseToRuntimeException() {
		return new RuntimeException(this);
	}

	public boolean isInconsistentDataException() {

		if (this.dataBaseName == null || this.dataBaseName.isEmpty()) {
			throw new ForbiddenOperationException(
					"Impossivel determinar o tipo de erro pois o nome da base de dados nao foi definido");
		}

		if (this.dataBaseName.equals(DBUtilities.ORACLE_DATABASE)) {
			return this.SQLCodeError == ORACLE_CHECK_CONSTRAINT_VIOLATION
					|| this.SQLCodeError == ORACLE_INTEGRITY_CONSTRAINT_VIOLATION;
		}

		if (this.dataBaseName.equals(DBUtilities.MYSQL_DATABASE)) {
			return this.SQLCodeError == MYSQL_CHECK_CONSTRAINT_VIOLATION
					|| this.SQLCodeError == MYSQL_INTEGRITY_CONSTRAINT_VIOLATION;
		}

		DBConnectionInfo.logWarn("Nao foi possivel determinar a base de dados");

		return false;
	}

	public boolean isEtlStageAreaIssue(EtlDatabaseObject object) throws DBException {

		if (object instanceof EtlStageAreaObject) {
			return this.messageContains("stage_record_id", "cannot be null")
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
}
