package org.openmrs.module.epts.etl.engine;

import java.util.Date;

import org.openmrs.module.epts.etl.conf.types.EtlOperationStatus;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.DateAndTimeUtilities;
import org.openmrs.module.epts.etl.utilities.ObjectMapperProvider;
import org.openmrs.module.epts.etl.utilities.concurrent.TimeController;
import org.openmrs.module.epts.etl.utilities.concurrent.TimeCountDown;
import org.openmrs.module.epts.etl.utilities.concurrent.TimeCountDownInitializer;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.core.JsonProcessingException;

public class EtlProgressMeter implements TimeCountDownInitializer {

	// private boolean _default;

	private CommonUtilities utilities = CommonUtilities.getInstance();

	public final Object LOCK = new Object();

	private String id;

	private String designation;

	/**
	 * Total de registos
	 */
	private int total;

	private long minRecordId;

	private long maxRecordId;

	/**
	 * The last analyzed record in interval {@link #minRecordId} -
	 * {@link #maxRecordId}
	 */
	private long lastAnalyzedRecordId;

	/**
	 * Estado corrente
	 */
	private EtlOperationStatus status;

	/**
	 * Registos processados
	 */
	private int processed;

	/**
	 * Mensagem do estado corrente da migracao
	 */
	private String statusMsg;

	/**
	 * Indica se existe um erro
	 */
	private boolean statusError;

	private TimeCountDown updateControl;

	/**
	 * Indica se este {@link MigrationProgressMeter} encontra-se actualizado ou nao.
	 * <p>
	 * Com base no valor deste atributo pode se evitar o "refresh" sempre que o
	 * mesmo se encontrar updated
	 */
	private boolean updated;

	/**
	 * Indica o intervalo de tempo durante o qual este {@link EtlProgressMeter} sera
	 * considerado updated
	 */
	private int refreshInterval;

	private Date startTime;

	private Date finishTime;

	private TimeController processingTimer;

	private TimeController pauseTimer;

	private TimeController totalTimer;

	private volatile Exception lastException;

	public EtlProgressMeter() {
		this.status = EtlOperationStatus.NOT_INITIALIZED;
	}

	public EtlProgressMeter(String statusMsg, long minRecordId, long maxRecordId, int total, int processed,
			long lastAnalyzedRecordId) {

		this();

		this.minRecordId = minRecordId;
		this.maxRecordId = maxRecordId;
		this.lastAnalyzedRecordId = lastAnalyzedRecordId;

		this.refresh(statusMsg, total, processed, lastAnalyzedRecordId);

		this.id = "meter_default_id" + this.hashCode();

		// Assume-se que por omissao qualquer meter encontra-se desactualizado, de tal
		// maneiras que
		// qualquer chamada ao refresh deve ser executada
		this.updated = false;
	}

	private EtlProgressMeter(String id) {
		this();

		this.id = id;
	}

	/**
	 * @return o valor do atributo {@link #id}
	 */
	public String getId() {
		return this.id;
	}

	/**
	 * Modifica o valor do atributo {@link #id} para o valor fornecido pelo
	 * parâmetro <code>id</code>
	 * 
	 * @param id novo valor para o atributo {@link #id}
	 */
	public void setId(String id) {
		this.id = id;
	}

	/**
	 * @return o valor do atributo {@link #designation}
	 */
	public String getDesignation() {
		return this.designation;
	}

	/**
	 * Modifica o valor do atributo {@link #designation} para o valor fornecido pelo
	 * parâmetro <code>designation</code>
	 * 
	 * @param designation novo valor para o atributo {@link #designation}
	 */
	public void setDesignation(String designation) {
		this.designation = designation;
	}

	/**
	 * @return the total
	 */
	public int getTotal() {
		return (int) this.total;
	}

	public long getMinRecordId() {
		return this.minRecordId;
	}

	public void setMinRecordId(long minRecordId) {
		this.minRecordId = minRecordId;
	}

	public long getMaxRecordId() {
		return this.maxRecordId;
	}

	public void setMaxRecordId(long maxRecordId) {
		this.maxRecordId = maxRecordId;
	}

	public long getLastAnalyzedRecordId() {
		return this.lastAnalyzedRecordId;
	}

	public void setLastAnalyzedRecordId(long lastAnalyzedRecordId) {
		this.lastAnalyzedRecordId = lastAnalyzedRecordId;
	}

	public EtlOperationStatus getStatus() {
		return this.status;
	}

	/**
	 * @return Quantidade de registos processados
	 */
	public int getProcessed() {
		return (int) this.processed;
	}

	public void setProcessed(int processed) {
		this.processed = processed;
	}

	/**
	 * @return the statusMsg
	 */
	public String getStatusMsg() {
		return this.statusMsg;
	}

	/**
	 * @return the statusError
	 */
	public boolean isStatusError() {
		return this.statusError;
	}

	/**
	 * Indica se este meter esta actualizado ou nao.
	 * <p>
	 * Cada meter pode definir um intervalo dentro do qual o mesmo pode ser
	 * actualizado Qualquer tentativa de "actualizacao" de um meter que esteja
	 * "actualizado" podera ser ignorado evitando dessa forma consumo de recursos
	 * desnecessario
	 * 
	 * @return true se este meter se encontrar actualizado ou false no caso
	 *         contrario
	 */
	public boolean isUpdated() {
		return this.updated;
	}

	/**
	 * @return a hora de inicio da migracao
	 */
	public Date getStartTime() {
		return this.startTime;
	}

	private void setStartTime(Date startTime) {
		this.startTime = startTime;
	}

	public Date getFinishTime() {
		return this.finishTime;
	}

	public void setFinishTime(Date finishTime) {
		this.finishTime = finishTime;
	}

	public TimeController getProcessingTimer() {
		return this.processingTimer;
	}

	public TimeController getPauseTimer() {
		return this.pauseTimer;
	}

	public TimeController getTotalTimer() {
		return this.totalTimer;
	}

	@JsonIgnore
	public Exception getLastException() {
		return this.lastException;
	}

	public void setLastException(Exception lastException) {
		this.lastException = lastException;
	}

	@JsonIgnore
	public String getHumanReadbleProcessingTime() {
		return this.getProcessingTimer() != null ? this.getProcessingTimer().toString() : "00:00:00";
	}

	@JsonIgnore
	public String getHumanReadblePauseTime() {
		return this.getPauseTimer() != null ? this.getPauseTimer().toString() : "00:00:00";
	}

	@JsonIgnore
	public String getHumanReadbleTotalTime() {
		return this.getTotalTimer() != null ? this.getTotalTimer().toString() : "00:00:00";
	}

	@JsonIgnore
	public String getHumanReadbleEstimatedRemainingTime() {

		if (this.getProcessed() == 0) {
			return "CALCULATING...";
		} else {

			double eta = (this.getTotal() * this.getProcessingTimer().getElapsedSeconds()) / this.getProcessed();

			TimeController tc = new TimeController(eta);

			return tc.toString();
		}
	}

	/**
	 * @return a hora de inicio da migracao formatada
	 */
	public String getFormatedStartTime() {
		return this.getStartTime() != null ? DateAndTimeUtilities.formatToDDMMYYYY_HHMISS(this.getStartTime()) : null;
	}

	public int getRemain() {
		return this.total - this.processed;
	}

	public int getTotalToAnalyze() {
		return (int) Math.min(Integer.MAX_VALUE, this.maxRecordId - this.minRecordId);
	}

	public int getTotalAnalyzed() {
		return (int) Math.min(Integer.MAX_VALUE, this.lastAnalyzedRecordId - this.minRecordId + 1);
	}

	public int getRemainToAnalyze() {
		return this.getTotalToAnalyze() - this.getTotalAnalyzed();
	}

	public boolean isRunning() {
		return this.status.running();
	}

	public boolean isPaused() {
		return this.status.paused();
	}

	public boolean isStopped() {
		return this.status.stopped();
	}

	public boolean isSleeping() {
		return this.status.slepping();
	}

	public boolean isFinished() {
		return this.status.finished();
	}

	public String getDetailedProgress() {
		return this.identQty(this.utilities.generateCommaSeparetedNumber(this.processed)) + "("
				+ this.identPercentage("" + this.formatPercentage(this.getProgress())) + "%)";
	}

	public String getDetailedProgressOfAnalyzedRecords() {
		return this.identQty(this.utilities.generateCommaSeparetedNumber(this.getTotalAnalyzed())) + "("
				+ this.identPercentage("" + this.formatPercentage(this.getProgressOfAnalyzedRecords())) + "%)";
	}

	/**
	 * Refresca a informacao do estado actual da migracao, recalcunlando a
	 * percentagem de progresso
	 * 
	 * @param statusMsg            Mensagem do corrente estado da migracao
	 * @param total                de registos em migracao
	 * @param processed            Registos processados
	 * @param timer                Temporizador da migracao
	 * @param lastAnalyzedRecordId the last Analyzed recordId
	 */
	public synchronized void refresh(String statusMsg, int total, int processed, long lastAnalyzedRecordId) {
		this.total = total;
		this.processed = processed;
		this.lastAnalyzedRecordId = lastAnalyzedRecordId;

		this.statusMsg = statusMsg;

		if (this.refreshInterval > 0 && this.updateControl == null) {
			this.updateControl = TimeCountDown.wait(this, 60 * this.refreshInterval, "");
			this.updated = true;
		} else if (this.updateControl != null) {
			this.updated = true;

			this.updateControl.restart();
		}
	}

	public void changeRefreshInterval(int refreshInterval) {
		this.refreshInterval = refreshInterval;

		if (refreshInterval > 0) {
		} else {
			this.updateControl = null;
			this.updated = false;
		}
	}

	/**
	 * @param exception de erro na migracao
	 */
	public void reportError(Exception exception) {
		this.statusMsg = exception.getLocalizedMessage();
		this.statusError = true;
	}

	public void resetTotal() {
		this.total = 0;
	}

	public double getProgressOfAnalyzedRecords() {
		double progress = 0;

		if (this.getTotalAnalyzed() > 0) {

			double processedAsDouble = this.getTotalAnalyzed();
			double totalAsDouble = this.getTotalToAnalyze();

			progress = Double
					.parseDouble(this.utilities.getNumberInXPrecision((processedAsDouble / totalAsDouble) * 100, 2));
		}

		return progress;
	}

	/**
	 * @return a percentagem de progresso da migracao
	 */
	public double getProgress() {
		double progress = 0;

		if (this.total > 0) {

			double processedAsDouble = this.processed;
			double totalAsDouble = this.total;

			progress = Double
					.parseDouble(this.utilities.getNumberInXPrecision((processedAsDouble / totalAsDouble) * 100, 2));
		}

		return progress;
	}

	public void changeStatusToSleeping() {
		this.status = EtlOperationStatus.SLEEPING;
		this.statusMsg = EtlOperationStatus.SLEEPING.getDsc();

	}

	public void changeStatusToRunning() {
		this.status = EtlOperationStatus.RUNNING;
		this.statusMsg = EtlOperationStatus.RUNNING.getDsc();

		this.tryToInitializeTimeControllers();

		this.getProcessingTimer().start();
		this.getTotalTimer().start();
		// this.getPauseTimer().stop();
	}

	public void changeStatusToStopping() {
		this.status = EtlOperationStatus.STOPPED;
		this.statusMsg = EtlOperationStatus.STOPPED.getDsc();
	}

	public void changeStatusToStopped() {
		this.status = EtlOperationStatus.STOPPED;
		this.statusMsg = EtlOperationStatus.STOPPED.getDsc();

		this.tryToInitializeTimeControllers();

		this.getProcessingTimer().stop();
		this.getTotalTimer().stop();
		// this.getPauseTimer().start();
	}

	public void changeStatusToFinished() {
		this.status = EtlOperationStatus.FINISHED;
		this.statusMsg = EtlOperationStatus.FINISHED.getDsc();

		this.finishTime = DateAndTimeUtilities.getCurrentDate();

		this.tryToInitializeTimeControllers();

		this.getTotalTimer().stop();
		this.getProcessingTimer().stop();
	}

	private void tryToInitializeTimeControllers() {

		synchronized (this.LOCK) {

			if (this.totalTimer == null) {
				this.totalTimer = new TimeController();
			}

			if (this.processingTimer == null) {
				this.processingTimer = new TimeController();
			}

			if (this.pauseTimer == null) {
				this.pauseTimer = new TimeController();
			}

			if (this.getStartTime() == null) {
				this.setStartTime(DateAndTimeUtilities.getCurrentDate());
			}
		}
	}

	@JsonIgnore
	public String parseToJSON() {

		try {
			return new ObjectMapperProvider().getContext(EtlProgressMeter.class).writeValueAsString(this);
		} catch (JsonProcessingException e) {
			throw new RuntimeException(e);
		}
	}

	@Override
	public boolean equals(Object obj) {

		EtlProgressMeter otherMeter;

		if (obj instanceof String) {
			return this.utilities.isStringIn(this.id, obj.toString());
		}

		if (!(obj instanceof EtlProgressMeter)) {
			return false;
		}

		otherMeter = (EtlProgressMeter) obj;

		if (this.utilities.isStringIn(this.id, otherMeter.id)) {
			return true;
		}

		return false;
	}

	public String getDetailedRemaining() {
		int remaining = this.total - this.processed;

		return this.identQty(this.utilities.generateCommaSeparetedNumber(remaining)) + "("
				+ this.identPercentage("" + this.formatPercentage((100 - this.getProgress()))) + "%)";
	}

	public String getDetailedRemainingToAnalize() {
		int remaining = this.getRemainToAnalyze();

		return this.identQty(this.utilities.generateCommaSeparetedNumber(remaining)) + "("
				+ this.identPercentage("" + this.formatPercentage((100 - this.getProgressOfAnalyzedRecords()))) + "%)";
	}

	@Override
	@JsonIgnore
	public String getThreadNamingPattern() {
		String pathern = "[" + this.getClass().getCanonicalName() + "]" + "[%d]";

		pathern = "[ProgressMeter]" + pathern;

		return pathern;
	}

	@Override
	public void onFinish() {
		this.updated = false;
	}

	String identQty(String qty) {
		return this.utilities.ident(qty, 12);
	}

	String identPercentage(String percentage) {
		return this.utilities.ident(percentage, 6);
	}

	String formatPercentage(double percentage) {
		return this.utilities.getNumberInXPrecision(percentage, 2);
	}

	public void changeStatus(EtlOperationStatus status) {

		switch (status) {
		case RUNNING:
			this.changeStatusToRunning();
			break;

		case STOPPED:
			this.changeStatusToStopped();
			break;

		case FINISHED:
			this.changeStatusToFinished();
			break;

		case SLEEPING:
			this.changeStatusToSleeping();
			break;

		case STOPPED_DUE_ERROR:
			this.changeStatusToStopped();
			break;

		case STOPPING:
			this.changeStatusToStopped();
			break;

		default:
			throw new EtlExceptionImpl("Unsupported status " + status);
		}

	}

	public static EtlProgressMeter defaultProgressMeter(String id) {
		return new EtlProgressMeter(id);
	}

	public static EtlProgressMeter fullInit(EtlOperationStatus status, Date startTime, Date lastStopTime,
			double processingTime, double pauseTime, long minRecordId, long maxRecordId, int total, int processed) {

		EtlProgressMeter progressMeter = new EtlProgressMeter();
		double currentPauseTime;
		double totalTime;

		progressMeter.status = status;
		progressMeter.startTime = startTime;
		progressMeter.minRecordId = minRecordId;
		progressMeter.maxRecordId = maxRecordId;
		progressMeter.total = total;
		progressMeter.processed = processed;

		currentPauseTime = pauseTime;

		if (lastStopTime != null && shouldAccumulatePauseTime(status)) {
			double elapsedPauseTime = DateAndTimeUtilities.dateDiff(DateAndTimeUtilities.getCurrentDate(), lastStopTime,
					DateAndTimeUtilities.SECOND_FORMAT);

			if (elapsedPauseTime > 0) {
				currentPauseTime += elapsedPauseTime;
			}
		}

		totalTime = processingTime + currentPauseTime;

		progressMeter.totalTimer = new TimeController(totalTime);
		progressMeter.processingTimer = new TimeController(processingTime);
		progressMeter.pauseTimer = new TimeController(currentPauseTime);

		if (progressMeter.isFinished()) {
			progressMeter.finishTime = lastStopTime;
		}

		return progressMeter;
	}

	private static boolean shouldAccumulatePauseTime(EtlOperationStatus status) {
		return status != null && !status.finished();
	}
}
