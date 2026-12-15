package org.openmrs.module.epts.etl.conf;

public class EtlCounter {

	Integer counter;

	public EtlCounter() {
		this.counter = 0;
	}

	public Integer getCounter() {
		return this.counter;
	}

	public synchronized void increase() {
		this.counter++;
	}

	@Override
	public String toString() {
		return "Counter = " + this.counter;
	}

	public synchronized void reset() {
		this.counter = 0;
	}
}
