package org.openmrs.module.epts.etl.utilities.concurrent;

import java.util.concurrent.ExecutorService;

public abstract class BackgroundRunner implements Runnable {
	private boolean running;
	private ExecutorService executorService;
	private String taskName;
	private TimeController timer;

	public BackgroundRunner(String taskName) {
		this.taskName = taskName;
	}

	public boolean isRunning() {
		return this.running;
	}

	public TimeController getTimer() {
		return this.timer;
	}

	public void runInBackground() {
		this.running = true;

		this.executorService = ThreadPoolService.getInstance().createNewThreadPoolExecutor(this.taskName);

		this.executorService.execute(this);
	}

	@Override
	public void run() {
		this.timer = new TimeController();
		this.timer.start();

		this.doRun();
		this.running = false;

		this.timer.stop();
	}

	public abstract void doRun();

}
