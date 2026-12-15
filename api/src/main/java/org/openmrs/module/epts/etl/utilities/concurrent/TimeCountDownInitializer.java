/**
 * 
 */
package org.openmrs.module.epts.etl.utilities.concurrent;

/**
 * @author jpboane
 *
 */
public interface TimeCountDownInitializer {
	public String getThreadNamingPattern();

	public void onFinish();
}
