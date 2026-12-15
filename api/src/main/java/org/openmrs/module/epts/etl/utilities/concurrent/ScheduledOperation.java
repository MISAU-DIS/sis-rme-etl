package org.openmrs.module.epts.etl.utilities.concurrent;

public abstract class ScheduledOperation implements Runnable {

	protected boolean inExecution;

	protected boolean aborted;

	/**
	 * Se a operacao foi executada com sucesso, isto é, se foi executada até ao fim.
	 * Ou por outras Se a operacaoo nao foi cancelada
	 */
	protected boolean executedSuccessfully;

	public ScheduledOperation() {
		this.inExecution = true;
		this.aborted = false;
		this.executedSuccessfully = false;
	}

	public boolean isInExecution() {
		return this.inExecution;
	}

	public boolean isAborted() {
		return this.aborted;
	}

	public boolean isExecutedSuccessfully() {
		return this.executedSuccessfully;
	}

	/**
	 * Destroi a operacao
	 * 
	 * @param conn
	 * @throws Exception
	 */
	public abstract void destruct();
}
