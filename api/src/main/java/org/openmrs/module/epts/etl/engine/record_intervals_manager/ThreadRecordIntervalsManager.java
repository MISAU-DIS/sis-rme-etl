package org.openmrs.module.epts.etl.engine.record_intervals_manager;

import java.io.File;
import java.io.FilenameFilter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.util.List;

import org.openmrs.module.epts.etl.controller.OperationController;
import org.openmrs.module.epts.etl.engine.Engine;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.processor.TaskProcessor;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.io.FileUtilities;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * The manager of records intervals for any {@link Engine}. An instance of
 * {@link ThreadRecordIntervalsManager} define the extreme records as stated on
 * {@link IntervalExtremeRecord}. For each processing iteration, there is
 * current processing interval defined by {@link ThreadCurrentIntervals} and
 * this allow easy moving to the next interval
 * 
 * @author jpboane
 */
public class ThreadRecordIntervalsManager<T extends EtlDatabaseObject> extends IntervalExtremeRecord
		implements Comparable<ThreadRecordIntervalsManager<T>> {

	protected static CommonUtilities utilities = CommonUtilities.getInstance();

	protected String threadCode;

	private Engine<T> engine;

	private boolean loadedFromFile;

	private String lastSavedOn;

	protected int qtyRecordsPerProcessing;

	protected int maxSupportedProcessors;

	private ThreadCurrentIntervals currentLimits;

	private List<IntervalExtremeRecord> excludedIntervals;

	private ThreadIntervalsManagerStatusType status;

	private FinalizerThreadRecordIntervalsManager<T> finalCheckIntervalsManager;

	/**
	 * Written when the related etl item is finished. Used by quickStatusCheck.
	 */
	private FinishedProgressSnapshot finishedProgress;

	/**
	 * True when the related etl item was finished by the intro mode: the saved
	 * intervals mark where the processing stopped, so it can be resumed from there.
	 */
	private boolean introModeFinished;

	public ThreadRecordIntervalsManager() {
		this.status = ThreadIntervalsManagerStatusType.NOT_INITIALIZED;

		this.setCurrentLimits(new ThreadCurrentIntervals());
	}

	public ThreadRecordIntervalsManager(Engine<T> engine, long firstRecordId, long lastRecordId,
			int qtyRecordsPerProcessing, int maxAllowedProcessors) {

		super(firstRecordId, lastRecordId);

		if (engine == null) {
			throw new ForbiddenOperationException("The Engine cannot be null!");
		}

		this.engine = engine;

		this.setCurrentLimits(new ThreadCurrentIntervals());

		this.qtyRecordsPerProcessing = qtyRecordsPerProcessing;
		this.maxSupportedProcessors = maxAllowedProcessors;

		this.reset();
	}

	public ThreadRecordIntervalsManager(Engine<T> engine, int maxSupportedProcessors) {
		this(engine, engine.getMinRecordId(), maxSupportedProcessors);
	}

	/**
	 * Creates a manager covering [firstRecordId, engine.getMaxRecordId()]. Used to
	 * process only the new records of a reopened finished operation.
	 */
	public ThreadRecordIntervalsManager(Engine<T> engine, long firstRecordId, int maxSupportedProcessors) {
		this(engine, firstRecordId, engine.getMaxRecordId(), engine.getMaxRecordsPerProcessing(),
				maxSupportedProcessors);

		this.engine = engine;

		this.threadCode = engine.getEngineId();
	}

	public String getThreadCode() {
		return this.threadCode;
	}

	public void setThreadCode(String threadCode) {
		this.threadCode = threadCode;
	}

	@JsonIgnore
	public Engine<T> getEngine() {
		return this.engine;
	}

	public void setEngine(Engine<T> engine) {
		this.engine = engine;
	}

	@JsonIgnore
	public boolean isLoadedFromFile() {
		return this.loadedFromFile;
	}

	public String getLastSavedOn() {
		return this.lastSavedOn;
	}

	public void setLastSavedOn(String lastSavedOn) {
		this.lastSavedOn = lastSavedOn;
	}

	public int getQtyRecordsPerProcessing() {
		return this.qtyRecordsPerProcessing;
	}

	public void setQtyRecordsPerProcessing(int qtyRecordsPerProcessing) {
		this.qtyRecordsPerProcessing = qtyRecordsPerProcessing;
	}

	public int getMaxSupportedProcessors() {
		return this.maxSupportedProcessors;
	}

	public void setMaxSupportedProcessors(int maxSupportedProcessors) {
		this.maxSupportedProcessors = maxSupportedProcessors;
	}

	public ThreadCurrentIntervals getCurrentLimits() {
		return this.currentLimits;
	}

	public void setCurrentLimits(ThreadCurrentIntervals currentLimits) {
		this.currentLimits = currentLimits;
	}

	public List<IntervalExtremeRecord> getExcludedIntervals() {
		return this.excludedIntervals;
	}

	public void setExcludedIntervals(List<IntervalExtremeRecord> excludedIntervals) {
		this.excludedIntervals = excludedIntervals;
	}

	public ThreadIntervalsManagerStatusType getStatus() {
		return this.status;
	}

	public void setStatus(ThreadIntervalsManagerStatusType status) {
		this.status = status;
	}

	public FinalizerThreadRecordIntervalsManager<T> getFinalCheckIntervalsManager() {
		return this.finalCheckIntervalsManager;
	}

	public void setFinalCheckIntervalsManager(FinalizerThreadRecordIntervalsManager<T> finalCheckIntervalsManager) {
		this.finalCheckIntervalsManager = finalCheckIntervalsManager;
	}

	public FinishedProgressSnapshot getFinishedProgress() {
		return this.finishedProgress;
	}

	public void setFinishedProgress(FinishedProgressSnapshot finishedProgress) {
		this.finishedProgress = finishedProgress;
	}

	public boolean isIntroModeFinished() {
		return this.introModeFinished;
	}

	public void setIntroModeFinished(boolean introModeFinished) {
		this.introModeFinished = introModeFinished;
	}

	@JsonIgnore
	public long getCurrentFirstRecordId() {
		return this.getCurrentLimits().getMinRecordId();
	}

	@JsonIgnore
	public long getCurrentLastRecordId() {
		return this.getCurrentLimits().getMaxRecordId();
	}

	@JsonIgnore
	public boolean isInitialized() {
		return this.getStatus().isInitialized();
	}

	@JsonIgnore
	public boolean isNotInitialized() {
		return this.getStatus().isNotInitialized();
	}

	@JsonIgnore
	public boolean isBetweenLimits() {
		return this.getStatus().isBetweenLimits();
	}

	@JsonIgnore
	public boolean isOutOfLimits() {
		return this.getStatus().isOutOfLimits();
	}

	/**
	 * Put the currentLimits#minRecord to maxLimits#minRecordId
	 */
	public void reset() {
		this.defineCurrentLimits(this.getMinRecordId());

		this.setStatus(ThreadIntervalsManagerStatusType.BETWEEN_LIMITS);
	}

	@JsonIgnore
	public boolean hasExcludedIntervals() {
		return utilities.listHasElement(this.getExcludedIntervals());
	}

	private void defineCurrentLimits(long currentFirstRecordId) {
		long currentLastRecordId = -1;

		if (this.hasExcludedIntervals()) {

			for (IntervalExtremeRecord intervalExtremeRecord : this.getExcludedIntervals()) {

				if (currentFirstRecordId >= intervalExtremeRecord.getMinRecordId()) {

					// Try to go out of already processed intervals
					while (currentFirstRecordId <= intervalExtremeRecord.getMaxRecordId()) {
						currentFirstRecordId++;
					}
				}
			}
		}

		if (currentFirstRecordId > this.getMaxRecordId()) {
			this.setStatus(ThreadIntervalsManagerStatusType.OUT_OF_LIMITS);
		} else {
			currentLastRecordId = currentFirstRecordId + this.getQtyRecordsPerProcessing() - 1;

			if (currentLastRecordId > this.getMaxRecordId()) {
				currentLastRecordId = this.getMaxRecordId();
			}

			if (this.hasExcludedIntervals()) {

				for (IntervalExtremeRecord intervalExtremeRecord : this.getExcludedIntervals()) {

					if (currentLastRecordId < intervalExtremeRecord.getMaxRecordId()) {

						// Try to go out of already processed intervals
						while (currentLastRecordId >= intervalExtremeRecord.getMinRecordId()) {
							currentLastRecordId--;
						}
					}
				}
			}

			if (currentLastRecordId < currentFirstRecordId) {
				this.setStatus(ThreadIntervalsManagerStatusType.OUT_OF_LIMITS);
			} else {
				this.setCurrentLimits(new ThreadCurrentIntervals(currentFirstRecordId, currentLastRecordId,
						this.getEngine().getParallelProcessingStrategy().usesSharedTransformationQueue()
								|| this.getEngine().getParallelProcessingStrategy().isSingleThread() ? 1
										: this.maxSupportedProcessors));
			}
		}
	}

	public synchronized void save() {

		if (this.engine == null) {
			throw new ForbiddenOperationException("You cannot save limits without processor");
		}

		if (!this.hasThreadCode()) {
			throw new ForbiddenOperationException("You cannot save limits without threadCode");
		}

		if (this.isOutOfLimits() || this.isNotInitialized()) {
			this.engine.logWarn("You cannot save out of limit/not initialized thread limits manager");
		} else {
			String fileName = this.generateFilePath(this.engine);
			String desc;

			if (new File(fileName).exists()) {
				FileUtilities.removeFile(fileName);
			}

			this.setLastSavedOn(
					TaskProcessor.utilities.formatDateToDDMMYYYY_HHMISS(TaskProcessor.utilities.getCurrentDate()));

			desc = this.parseToJSON();

			FileUtilities.tryToCreateDirectoryStructureForFile(fileName);

			FileUtilities.write(fileName, desc);

			this.loadedFromFile = true;
		}
	}

	public String generateFilePath(Engine<T> monitor) {
		return generateFilePath(this.getThreadCode(), monitor);
	}

	@JsonIgnore
	public String parseToJSON() {
		return utilities.parseToJSON(this);
	}

	@SuppressWarnings("unchecked")
	@Override
	public boolean equals(Object obj) {
		ThreadRecordIntervalsManager<T> cr;

		if (!(obj instanceof ThreadRecordIntervalsManager) || obj == null) {
			return false;
		}

		cr = (ThreadRecordIntervalsManager<T>) obj;

		return this.getThreadCode().equals(cr.getThreadCode());
	}

	/**
	 * @return true if this manager holds processing intervals. A file written only
	 *         to keep the finished progress has none.
	 */
	@JsonIgnore
	boolean hasUsableCurrentLimits() {
		return this.getCurrentLimits() != null && this.getCurrentLimits().getInternalIntervals() != null;
	}

	/**
	 * Verifica se os limites ainda permitem pesquisa. Os limites deixam de permitir
	 * pesquisa quando o valor de {@link #getCurrentFirstRecordId()} for inferior ou
	 * igual ao valor de {@link #getCurrentLastRecordId()}
	 * 
	 * @return
	 */
	public boolean canGoNext() {
		return !this.isOutOfLimits() && this.getCurrentLastRecordId() < this.getMaxRecordId();
	}

	public synchronized void moveNext() {

		if (this.canGoNext()) {
			this.defineCurrentLimits(this.getCurrentLastRecordId() + 1);
		} else {
			throw new ForbiddenOperationException("You reached the max dstRecord. Curr Status: ["
					+ this.getMinRecordId() + " - " + this.getMaxRecordId() + "] Curr ["
					+ this.getCurrentFirstRecordId() + " - " + this.getCurrentLastRecordId() + "]");
		}
	}

	public boolean hasThreadCode() {
		return TaskProcessor.utilities.stringHasValue(this.getThreadCode());
	}

	public void copy(ThreadRecordIntervalsManager<T> copyFrom) {
		this.finishedProgress = copyFrom.finishedProgress;
		this.introModeFinished = copyFrom.introModeFinished;
		this.threadCode = copyFrom.threadCode;
		this.engine = copyFrom.engine;
		this.loadedFromFile = copyFrom.loadedFromFile;
		this.lastSavedOn = copyFrom.lastSavedOn;
		this.qtyRecordsPerProcessing = copyFrom.qtyRecordsPerProcessing;
		this.excludedIntervals = copyFrom.excludedIntervals;
		this.status = copyFrom.status;
		this.currentLimits = copyFrom.getCurrentLimits().cloneMe();
		this.maxSupportedProcessors = copyFrom.maxSupportedProcessors;
		this.finalCheckIntervalsManager = copyFrom.finalCheckIntervalsManager;

		this.setMinRecordId(copyFrom.getMinRecordId());
		this.setMaxRecordId(copyFrom.getMaxRecordId());
	}

	@Override
	public String toString() {
		return this.getThreadCode() + " : Thread [" + this.getMinRecordId() + " - " + this.getMaxRecordId() + "] Curr ["
				+ this.getCurrentLimits() + "]";
	}

	@JsonIgnore
	public boolean hasFinalCheckIntervalsManager() {
		return this.getFinalCheckIntervalsManager() != null;
	}

	public void refreshCode() {
		this.threadCode = null;

		if (this.engine != null) {
			this.threadCode = this.engine.getEngineId();
		}
	}

	public void remove(Engine<T> monitor) {
		String fileName = this.generateFilePath(monitor);

		if (new File(fileName).exists()) {
			FileUtilities.removeFile(fileName);
		}
	}

	@Override
	public int compareTo(ThreadRecordIntervalsManager<T> other) {
		return this.getThreadCode().compareTo(other.getThreadCode());
	}

	public void initializeFinalCheckIntervalManager() {
		this.finalCheckIntervalsManager = new FinalizerThreadRecordIntervalsManager<>(this, this.getMinRecordId(),
				this.getMaxRecordId(), this.getQtyRecordsPerProcessing(), 1);
	}

	public static <T extends EtlDatabaseObject> String generateFilePath(String threadCode, Engine<T> monitor) {
		return generateFilePath(threadCode, monitor.getRelatedOperationController());
	}

	public static String generateFilePath(String threadCode,
			OperationController<? extends EtlDatabaseObject> controller) {
		String subFolder = controller.generateOperationStatusFolder();

		subFolder += FileUtilities.getPathSeparator() + "threads";

		return subFolder + FileUtilities.getPathSeparator() + threadCode;
	}

	/**
	 * Tries to load data for this processor from file. If there is no saved limits
	 * then will keeped the current limits info
	 * 
	 * @param file
	 * @param processor
	 */
	public static <T extends EtlDatabaseObject> ThreadRecordIntervalsManager<T> tryToLoadFromFile(String threadCode,
			Engine<T> engine) {

		ThreadRecordIntervalsManager<T> limits = null;

		File file = new File(generateFilePath(threadCode, engine));

		try {
			limits = loadFromJSON(new String(Files.readAllBytes(file.toPath())));

			if (limits != null && !limits.hasUsableCurrentLimits()) {
				// The file holds no processing intervals (e.g. it only keeps the finished
				// progress written by quickStatusCheck). A fresh manager must be created.
				engine.logDebug("Ignoring the intervals file {} as it has no usable current limits", file);

				limits = null;
			}

			if (limits != null) {
				int qtyRecordsPerProcessing = engine.getMaxRecordsPerProcessing();

				limits.setQtyRecordsPerProcessing(qtyRecordsPerProcessing);

				limits.loadedFromFile = true;
				limits.setExcludedIntervals(engine.getExcludedRecordsIntervals());

				limits.setEngine(engine);

				limits.setMaxSupportedProcessors(engine.getMaxSupportedProcessors());
				limits.setQtyRecordsPerProcessing(engine.getMaxRecordsPerProcessing());

				if (limits.hasFinalCheckIntervalsManager()) {
					limits.getFinalCheckIntervalsManager().setEngine(engine);
					limits.getFinalCheckIntervalsManager().setParent(limits);

					limits.getFinalCheckIntervalsManager()
							.setMaxSupportedProcessors(engine.getMaxSupportedProcessors());
					limits.getFinalCheckIntervalsManager()
							.setQtyRecordsPerProcessing(engine.getMaxRecordsPerProcessing());
				}
			}

		} catch (NoSuchFileException e) {
		} catch (IOException e) {
			throw new RuntimeException();
		}

		return limits;
	}

	/**
	 * @return true if the item file under the "threads" folder says the item was
	 *         finished by the intro mode
	 */
	public static boolean isIntroModeFinished(OperationController<? extends EtlDatabaseObject> controller,
			String threadCode) {
		return isIntroModeFinished(generateFilePath(threadCode, controller));
	}

	static boolean isIntroModeFinished(String fileName) {

		try {
			File file = new File(fileName);
			ThreadRecordIntervalsManager<EtlDatabaseObject> limits;

			if (!file.exists()) {
				return false;
			}

			limits = loadFromJSON(new String(Files.readAllBytes(file.toPath())));

			return limits != null && limits.isIntroModeFinished();
		} catch (Exception e) {
			return false;
		}
	}

	/**
	 * Writes the finished progress of an etl item on its file under the "threads"
	 * folder, keeping the intervals already saved there.
	 */
	public static void writeFinishedProgress(OperationController<? extends EtlDatabaseObject> controller,
			String threadCode, FinishedProgressSnapshot finishedProgress) {
		writeFinishedProgress(generateFilePath(threadCode, controller), threadCode, finishedProgress);
	}

	static void writeFinishedProgress(String fileName, String threadCode, FinishedProgressSnapshot finishedProgress) {
		ThreadRecordIntervalsManager<EtlDatabaseObject> limits = null;
		String desc;

		try {
			limits = loadFromJSON(new String(Files.readAllBytes(new File(fileName).toPath())));
		} catch (NoSuchFileException e) {
		} catch (Exception e) {
			// Unreadable file: it is replaced by a file holding only the finished progress
		}

		if (limits == null) {
			limits = new ThreadRecordIntervalsManager<>();
		}

		limits.setThreadCode(threadCode);
		limits.setFinishedProgress(finishedProgress);
		limits.setLastSavedOn(
				TaskProcessor.utilities.formatDateToDDMMYYYY_HHMISS(TaskProcessor.utilities.getCurrentDate()));

		desc = limits.parseToJSON();

		if (new File(fileName).exists()) {
			FileUtilities.removeFile(fileName);
		}

		FileUtilities.tryToCreateDirectoryStructureForFile(fileName);
		FileUtilities.write(fileName, desc);
	}

	/**
	 * @return the finished progress saved on the item file under the "threads"
	 *         folder, or null if there is no file, no finished progress or the file
	 *         cannot be read
	 */
	public static FinishedProgressSnapshot tryToLoadFinishedProgress(
			OperationController<? extends EtlDatabaseObject> controller, String threadCode) {
		return tryToLoadFinishedProgress(generateFilePath(threadCode, controller));
	}

	static FinishedProgressSnapshot tryToLoadFinishedProgress(String fileName) {

		try {
			File file = new File(fileName);
			ThreadRecordIntervalsManager<EtlDatabaseObject> limits;
			FinishedProgressSnapshot snapshot;

			if (!file.exists()) {
				return null;
			}

			limits = loadFromJSON(new String(Files.readAllBytes(file.toPath())));

			snapshot = limits != null ? limits.getFinishedProgress() : null;

			return snapshot != null && snapshot.isFinished() ? snapshot : null;
		} catch (Exception e) {
			return null;
		}
	}

	@SuppressWarnings("unchecked")
	private static <T extends EtlDatabaseObject> ThreadRecordIntervalsManager<T> loadFromJSON(String json) {
		return utilities.loadObjectFormJSON(ThreadRecordIntervalsManager.class, json);
	}

	public static <T extends EtlDatabaseObject> void removeAll(List<ThreadRecordIntervalsManager<T>> generatedLimits,
			Engine<T> monitor) {

		if (generatedLimits != null) {

			for (ThreadRecordIntervalsManager<T> limits : generatedLimits) {
				limits.remove(monitor);
			}
		}
	}
}

class LimitSearcher implements FilenameFilter {

	Engine<? extends EtlDatabaseObject> monitor;

	public LimitSearcher(Engine<? extends EtlDatabaseObject> monitor) {
		this.monitor = monitor;
	}

	@Override
	public boolean accept(File dir, String name) {
		return name.toLowerCase().startsWith(this.monitor.getEngineId());
	}
}
