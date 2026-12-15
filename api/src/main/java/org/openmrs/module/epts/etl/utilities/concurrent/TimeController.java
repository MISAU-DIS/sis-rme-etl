package org.openmrs.module.epts.etl.utilities.concurrent;

import java.io.Serializable;

import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;

import com.fasterxml.jackson.annotation.JsonIgnore;

public class TimeController implements Serializable {

	private static final long serialVersionUID = 1L;

	public static final String DURACAO_IN_MINUTES = "MINUTES";

	public static final String DURACAO_IN_SECONDS = "SECONDS";

	public static final String DURACAO_IN_HOURS = "HOURS";

	public static final String DURACAO_IN_DAYS = "DAYS";

	private long startedAtNanos;

	private long accumulatedNanos;

	private boolean running;

	public TimeController() {
		this.accumulatedNanos = 0;
		this.running = false;
	}

	public TimeController(double elapsedTimeInSeconds) {
		this.accumulatedNanos = (long) (elapsedTimeInSeconds * 1_000_000_000L);
		this.running = false;
	}

	public synchronized boolean isRunning() {
		return this.running;
	}

	public synchronized double getCurrentTakenTime() {
		return this.getElapsedSeconds();
	}

	public synchronized double getElapsedSeconds() {
		return this.getElapsedNanos() / 1_000_000_000.0;
	}

	public synchronized void start() {

		if (!this.running) {
			this.startedAtNanos = System.nanoTime();
			this.running = true;
		}
	}

	public synchronized void restart() {
		this.accumulatedNanos = 0;
		this.startedAtNanos = System.nanoTime();
		this.running = true;
	}

	public synchronized void stop() {

		if (this.running) {
			this.accumulatedNanos += System.nanoTime() - this.startedAtNanos;
			this.running = false;
		}
	}

	private long getElapsedNanos() {

		if (this.running) {
			return this.accumulatedNanos + (System.nanoTime() - this.startedAtNanos);
		}

		return this.accumulatedNanos;
	}

	public synchronized double getDuration(String durationType) {
		double totalInSeconds = this.getElapsedSeconds();

		switch (durationType) {
		case DURACAO_IN_SECONDS:
			return totalInSeconds;

		case DURACAO_IN_MINUTES:
			return totalInSeconds / 60;

		case DURACAO_IN_HOURS:
			return totalInSeconds / 3600;

		case DURACAO_IN_DAYS:
			return totalInSeconds / 86400;

		default:
			throw new EtlExceptionImpl("Unsupported durationType: '" + durationType + "'!");
		}
	}

	@JsonIgnore
	@Override
	public String toString() {
		return this.formatToHumanReadbleTime();
	}

	@JsonIgnore
	public synchronized String formatToHumanReadbleTime() {
		long totalSeconds = (long) this.getElapsedSeconds();

		long days = totalSeconds / 86400;
		long remaining = totalSeconds % 86400;

		long hours = remaining / 3600;
		long minutes;
		long seconds;

		remaining %= 3600;

		minutes = remaining / 60;
		seconds = remaining % 60;

		if (days > 0) {
			return days + "d " + this.pad(hours) + ":" + this.pad(minutes) + ":" + this.pad(seconds);
		}

		return this.pad(hours) + ":" + this.pad(minutes) + ":" + this.pad(seconds);
	}

	private String pad(long value) {
		return value < 10 ? "0" + value : String.valueOf(value);
	}

	public static TimeController retrieveTimer(double elapsedTimeInSeconds) {
		return new TimeController(elapsedTimeInSeconds);
	}
}
