package fgh.sp.openmrs_changed_records_action.eip.model;

import java.io.Serializable;

public class Event implements Serializable {

	public static final long serialVersionUID = 1;

	// Unique identifier for the entity usually a uuid or name for an entity like a
	// privilege that has no uuid
	private String identifier;

	// The primary key value of the affected row
	private String primaryKeyId;

	private String tableName;

	private String operation;

	private Boolean snapshot = Boolean.FALSE;

	/**
	 * Gets the identifier
	 *
	 * @return the identifier
	 */
	public String getIdentifier() {
		return this.identifier;
	}

	/**
	 * Sets the identifier
	 *
	 * @param identifier the identifier to set
	 */
	public void setIdentifier(String identifier) {
		this.identifier = identifier;
	}

	/**
	 * Gets the primaryKeyId
	 *
	 * @return the primaryKeyId
	 */
	public String getPrimaryKeyId() {
		return this.primaryKeyId;
	}

	/**
	 * Sets the primaryKeyId
	 *
	 * @param primaryKeyId the primaryKeyId to set
	 */
	public void setPrimaryKeyId(String primaryKeyId) {
		this.primaryKeyId = primaryKeyId;
	}

	/**
	 * Gets the tableName
	 *
	 * @return the tableName
	 */
	public String getTableName() {
		return this.tableName;
	}

	/**
	 * Sets the tableName
	 *
	 * @param tableName the tableName to set
	 */
	public void setTableName(String tableName) {
		this.tableName = tableName;
	}

	/**
	 * Gets the operation
	 *
	 * @return the operation
	 */
	public String getOperation() {
		return this.operation;
	}

	/**
	 * Sets the operation
	 *
	 * @param operation the operation to set
	 */
	public void setOperation(String operation) {
		this.operation = operation;
	}

	/**
	 * Gets the snapshot
	 *
	 * @return the snapshot
	 */
	public Boolean getSnapshot() {
		return this.snapshot;
	}

	/**
	 * Sets the snapshot
	 *
	 * @param snapshot the snapshot to set
	 */
	public void setSnapshot(Boolean snapshot) {
		this.snapshot = snapshot;
	}

	@Override
	public String toString() {
		return "Event {tableName=" + this.tableName + ", primaryKeyId=" + this.primaryKeyId + ", identifier="
				+ this.identifier + ", operation=" + this.operation + ", snapshot=" + this.snapshot + "}";
	}

}
