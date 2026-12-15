package fgh.sp.openmrs_changed_records_action.eip.model;

public class SenderRetryQueueItem extends BaseRetryQueueItem {

	public static final long serialVersionUID = 1;

	private Event event;

	private String destination;

	/**
	 * Gets the event
	 *
	 * @return the event
	 */
	public Event getEvent() {
		return this.event;
	}

	/**
	 * Sets the event
	 *
	 * @param event the event to set
	 */
	public void setEvent(Event event) {
		this.event = event;
	}

	public String getDestination() {
		return this.destination;
	}

	public void setDestination(String destination) {
		this.destination = destination;
	}

	@Override
	public String toString() {
		return this.getClass().getSimpleName() + " {destination=" + this.destination + ", attemptCount="
				+ super.getAttemptCount() + ", " + this.event + "}";
	}

	@Override
	public void setFieldValue(String fieldName, Object value) {
		// TODO Auto-generated method stub

	}

}
