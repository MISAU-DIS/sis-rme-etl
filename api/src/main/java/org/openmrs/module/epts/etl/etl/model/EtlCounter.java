package org.openmrs.module.epts.etl.etl.model;

public class EtlCounter {

	private int count;

	public int getCurrentCount() {
		return this.count;
	}

	public synchronized void increese() {
		this.count++;
	}

}
