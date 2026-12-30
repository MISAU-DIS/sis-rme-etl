package org.openmrs.module.epts.etl.exceptions;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.model.base.EtlObject;

public class EtlExceptionImpl extends RuntimeException implements EtlException {

	private static final long serialVersionUID = 1L;

	/** Maximum number of exceptions of a cause chain included in a description. */
	public static final int MAX_DESCRIBED_CAUSES = 20;

	/**
	 * Maximum length of the message of each exception included in a description.
	 */
	public static final int MAX_DESCRIBED_MESSAGE_LENGTH = 2000;

	private EtlObject etlObject;

	private ActionOnEtlIssue action;

	public EtlExceptionImpl() {
		this.action = ActionOnEtlIssue.ABORT_PROCESS;
	}

	public EtlExceptionImpl(String msg) {
		super(msg);
	}

	public EtlExceptionImpl(String msg, EtlObject etlObject, ActionOnEtlIssue action) {
		super(msg);

		this.action = action;
		this.etlObject = etlObject;
	}

	public EtlExceptionImpl(String msg, Exception e) {
		super(msg, e);

		this.action = ActionOnEtlIssue.ABORT_PROCESS;
	}

	public EtlExceptionImpl(String msg, Exception e, EtlObject etlObject, ActionOnEtlIssue action) {
		super(msg, e);

		this.action = action;
		this.etlObject = etlObject;
	}

	public EtlExceptionImpl(Exception e) {
		this(e.getLocalizedMessage(), e);

		this.action = ActionOnEtlIssue.ABORT_PROCESS;

	}

	public EtlExceptionImpl(Exception e, EtlObject etlObject, ActionOnEtlIssue action) {
		this(e.getLocalizedMessage(), e);

		this.action = action;
		this.etlObject = etlObject;
	}

	@Override
	public EtlObject getEtlObject() {
		return this.etlObject;
	}

	public void setEtlObject(EtlObject etlObject) {
		this.etlObject = etlObject;
	}

	@Override
	public ActionOnEtlIssue getAction() {
		return this.action;
	}

	@Override
	public Throwable getException() {
		return this;
	}

	@Override
	public String getLocalizedMessage() {
		return (this.etlObject != null ? "Error ocurred o while processing record: " + this.etlObject + "\n" : "")
				+ super.getLocalizedMessage();
	}

	public String getSuperLocalizedMessage() {
		return super.getLocalizedMessage();
	}

	/**
	 * Returns the error message without the "Error ocurred o while processing
	 * record: ..." prefix (and therefore without the record details). Useful when
	 * the message is persisted together with the record itself, e.g. on the
	 * processing_error tracking field.
	 * <p>
	 * When an {@link EtlExceptionImpl} wraps another one and reuses its message,
	 * the wrapped exception is inspected recursively so that its record details are
	 * also dropped.
	 * </p>
	 */
	public static String messageWithoutRecordDetails(Throwable e) {
		String msg;
		Throwable cause;

		if (e == null) {
			return null;
		}

		if (!(e instanceof EtlExceptionImpl)) {
			return e.getLocalizedMessage();
		}

		msg = ((EtlExceptionImpl) e).getSuperLocalizedMessage();
		cause = e.getCause();

		if (cause instanceof EtlExceptionImpl && cause != e && msg != null && msg.equals(cause.getLocalizedMessage())) {
			return messageWithoutRecordDetails(cause);
		}

		return msg;
	}

	/**
	 * Describes an exception together with its causes, one per line ("Caused by:
	 * ..."), so that the root cause of the error is visible where only a message
	 * can be shown, such as the monitor of the module.
	 * <p>
	 * The messages are taken without the record details. A cause whose message is
	 * already part of the message of the exception that wraps it is omitted, and
	 * each message is limited to {@value #MAX_DESCRIBED_MESSAGE_LENGTH} characters.
	 * </p>
	 *
	 * @param e the exception to describe
	 * @return the description; null when the exception is null
	 */
	public static String describeWithCauses(Throwable e) {
		StringBuilder description;
		Set<Throwable> visited;
		String previousMessage;
		Throwable current;

		if (e == null) {
			return null;
		}

		description = new StringBuilder();
		visited = Collections.newSetFromMap(new IdentityHashMap<>());
		previousMessage = null;
		current = e;

		while (current != null && visited.size() < MAX_DESCRIBED_CAUSES && visited.add(current)) {
			String message;
			String text;

			message = rawMessage(current);

			if (message == null || previousMessage == null || !previousMessage.contains(message)) {
				text = message == null ? current.getClass().getSimpleName()
						: current instanceof EtlExceptionImpl ? message
								: current.getClass().getSimpleName() + ": " + message;

				if (description.length() > 0) {
					description.append("\nCaused by: ");
				}

				description.append(text.length() > MAX_DESCRIBED_MESSAGE_LENGTH
						? text.substring(0, MAX_DESCRIBED_MESSAGE_LENGTH) + "..."
						: text);
			}

			previousMessage = message;
			current = current.getCause();
		}

		return description.toString();
	}

	/**
	 * @return the message of the exception without the record details; null when it
	 *         has no message
	 */
	private static String rawMessage(Throwable e) {
		String message;

		message = e instanceof EtlExceptionImpl ? ((EtlExceptionImpl) e).getSuperLocalizedMessage()
				: e.getLocalizedMessage();

		return message == null || message.trim().isEmpty() ? null : message.trim();
	}

}
