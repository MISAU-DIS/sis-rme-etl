package org.openmrs.module.epts.etl.dbsync.model;

import java.time.LocalDateTime;

/**
 * Encapsulates descriptive data about a sync payload i.e. the unique ID of the
 * site sending the. payload, the date it was sent, snapshot and request uuid in
 * case of a message sent in response to sync request.
 */
public class SyncMetadata {

	private String sourceIdentifier;

	private String operation;

	private LocalDateTime dateSent;

	private String requestUuid;

	private String messageUuid;

	private Boolean snapshot = false;

	private String syncVersion;

	/**
	 * Gets the sourceIdentifier
	 *
	 * @return the sourceIdentifier
	 */
	public String getSourceIdentifier() {
		return this.sourceIdentifier;
	}

	/**
	 * Sets the sourceIdentifier
	 *
	 * @param sourceIdentifier the sourceIdentifier to set
	 */
	public void setSourceIdentifier(String sourceIdentifier) {
		this.sourceIdentifier = sourceIdentifier;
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
	 * Gets the dateSent
	 *
	 * @return the dateSent
	 */
	public LocalDateTime getDateSent() {
		return this.dateSent;
	}

	/**
	 * Sets the dateSent
	 *
	 * @param dateSent the dateSent to set
	 */
	public void setDateSent(LocalDateTime dateSent) {
		this.dateSent = dateSent;
	}

	/**
	 * Gets the requestUuid
	 *
	 * @return the requestUuid
	 */
	public String getRequestUuid() {
		return this.requestUuid;
	}

	/**
	 * Sets the requestUuid
	 *
	 * @param requestUuid the requestUuid to set
	 */
	public void setRequestUuid(String requestUuid) {
		this.requestUuid = requestUuid;
	}

	public String getMessageUuid() {
		return this.messageUuid;
	}

	public void setMessageUuid(String messageUuid) {
		this.messageUuid = messageUuid;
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

	public String getSyncVersion() {
		return this.syncVersion;
	}

	public void setSyncVersion(String syncVersion) {
		this.syncVersion = syncVersion;
	}

	@Override
	public String toString() {
		return this.getClass().getSimpleName() + "{sourceIdentifier=" + this.sourceIdentifier + ", operation="
				+ this.operation + ", dateSent=" + this.dateSent + ", requestUuid=" + this.requestUuid
				+ ", messageUuid=" + this.messageUuid + ", snapshot=" + this.snapshot + "}";
	}

}
