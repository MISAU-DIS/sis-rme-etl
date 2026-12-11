package org.openmrs.module.epts.etl.utilities;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.event.Level;

public class EtlLogger {

	// private final Level level;

	private static final CommonUtilities utilities = CommonUtilities.getInstance();

	private final Map<String, AtomicLong> lastLogByKey = new ConcurrentHashMap<>();

	private final AtomicLong lastEffectiveLogTimeMillis = new AtomicLong(-1);

	private final Logger logger;

	private volatile boolean blocked;

	private Class<?> clazz;

	public <T> EtlLogger(Class<T> clazz) {
		this(LoggerFactory.getLogger(clazz));

		this.clazz = clazz;
	}

	public EtlLogger(Logger logger) {
		this.logger = logger;
		// this.level = determineLogLevel();
		this.blocked = false;
	}

	/*
	 * public Level getLevel() { return level; }
	 */
	public Logger getLogger() {
		return this.logger;
	}

	public boolean isBlocked() {
		return this.blocked;
	}

	public Class<?> getClazz() {
		return this.clazz;
	}

	public double getElapsedTimeSinceLastEffectiveLogInSeconds() {
		long last = this.lastEffectiveLogTimeMillis.get();

		if (last < 0) {
			return -1;
		}

		return (System.currentTimeMillis() - last) / 1000.0;
	}

	public void warn(String msg, double logIntervalInSeconds, boolean suppressIfAnyRecentLog) {
		this.warn(msg, msg, logIntervalInSeconds, suppressIfAnyRecentLog);
	}

	public void warn(String msg, Object... arguments) {
		this.log(Level.WARN, msg, null, arguments);
	}

	public void warn(String key, String msg, double logIntervalInSeconds, boolean suppressIfAnyRecentLog) {

		long now;
		long intervalMillis;
		AtomicLong lastLogTime;

		if (!this.isEnabled(Level.WARN)) {
			return;
		}

		now = System.currentTimeMillis();
		intervalMillis = (long) (logIntervalInSeconds * 1000);

		lastLogTime = this.lastLogByKey.computeIfAbsent(key, k -> new AtomicLong(-1));

		while (true) {

			long lastForThisKey = lastLogTime.get();

			// 1. suprimir se esta mesma mensagem foi exibida recentemente
			if (lastForThisKey > 0 && now - lastForThisKey < intervalMillis) {
				return;
			}

			// 2. opcionalmente suprimir se QUALQUER log foi exibido recentemente
			if (suppressIfAnyRecentLog) {
				long lastGlobalLog = this.lastEffectiveLogTimeMillis.get();

				if (lastGlobalLog > 0 && now - lastGlobalLog < intervalMillis) {
					return;
				}
			}

			if (lastLogTime.compareAndSet(lastForThisKey, now)) {
				this.warn(msg);
				return;
			}
		}
	}

	public void warn(String msg) {
		this.log(Level.WARN, msg, null);
	}

	public void info(String msg) {
		this.log(Level.INFO, msg, null);
	}

	public void err(String msg, Exception e) {
		this.log(Level.ERROR, msg, e);
	}

	public void debug(String msg) {
		this.log(Level.DEBUG, msg, null);
	}

	public void trace(String msg) {
		this.log(Level.TRACE, msg, null);
	}

	public void err(String msg, Object... arguments) {
		this.log(Level.ERROR, msg, null, arguments);
	}

	public void info(String msg, Object... arguments) {
		this.log(Level.INFO, msg, null, arguments);
	}

	public void trace(String msg, Object... arguments) {
		this.log(Level.TRACE, msg, null, arguments);
	}

	public void debug(String msg, Object... arguments) {
		this.log(Level.DEBUG, msg, null, arguments);
	}

	private boolean log(Level msgLevel, String msg, Throwable throwable) {
		Object[] arguments = null;

		return this.log(msgLevel, msg, throwable, arguments);
	}

	private boolean log(Level msgLevel, String msg, Throwable throwable, Object... arguments) {

		String finalMsg;

		if (!this.isEnabled(msgLevel)) {
			return false;
		}

		finalMsg = this.putAdditionalInfoOnLog(msg);

		switch (msgLevel) {
		case ERROR:
			if (throwable == null && arguments == null) {
				throw new EtlExceptionImpl("You should specify throwable or arguments on error logging!");
			}

			if (arguments != null) {
				this.logger.error(finalMsg, arguments);
			} else {
				this.logger.error(finalMsg, throwable);
			}

			break;

		case WARN:
			this.logger.warn(finalMsg, arguments);
			break;

		case INFO:
			this.logger.info(finalMsg, arguments);
			break;

		case DEBUG:
			this.logger.debug(finalMsg, arguments);
			break;

		case TRACE:
			this.logger.trace(finalMsg, arguments);
			break;

		default:
			return false;
		}

		this.lastEffectiveLogTimeMillis.set(System.currentTimeMillis());

		return true;

	}

	private boolean isEnabled(Level msgLevel) {

		if (this.blocked) {
			return false;
		}

		switch (msgLevel) {
		case ERROR:
			return this.logger.isErrorEnabled();

		case WARN:
			return this.logger.isWarnEnabled();

		case INFO:
			return this.logger.isInfoEnabled();

		case DEBUG:
			return this.logger.isDebugEnabled();

		case TRACE:
			return this.logger.isTraceEnabled();

		default:
			return false;
		}
	}

	String putAdditionalInfoOnLog(String msg) {
		return msg;
	}

	public void block() {
		this.blocked = true;
	}

	public void unblock() {
		this.blocked = false;
	}

	public static <T> EtlLogger getLogger(Class<T> clazz) {
		return new EtlLogger(clazz);
	}

	public static Level determineLogLevel() {
		String log = System.getProperty("log.level");

		if (!utilities.stringHasValue(log)) {
			return Level.INFO;
		}

		try {
			return Level.valueOf(log.trim().toUpperCase());
		} catch (Exception e) {
			throw new ForbiddenOperationException("Unsupported Log Level [" + log + "]");
		}
	}
}
