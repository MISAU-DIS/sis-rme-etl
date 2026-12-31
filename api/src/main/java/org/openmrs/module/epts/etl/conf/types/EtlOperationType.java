package org.openmrs.module.epts.etl.conf.types;

import org.openmrs.module.epts.etl.utilities.CommonUtilities;

/**
 * Suported operation type in sync process
 * 
 * @author jpboane
 */
public enum EtlOperationType {
	// @formatter:off
	CONSOLIDATION,
	EXPORT,
	LOAD,
	DB_MERGE_FROM_JSON,
	TRANSPORT,
	PREPARATION,
	DATABASE_MODEL_GENERATION,
	INCONSISTENCY_SOLVER,
	CHANGED_RECORDS_DETECTOR,
	NEW_RECORDS_DETECTOR,
	QUICK_EXPORT,
	QUICK_LOAD,
	MISSING_RECORDS_DETECTOR,
	OUTDATED_RECORDS_DETECTOR,
	PHANTOM_RECORDS_DETECTOR,
	RESOLVE_CONFLICTS,
	DB_MERGE_FROM_SOURCE_DB,
	GENERIC_OPERATION,
	DETECT_GAPES,
	ETL,
	DETECT_MISSING_RECORDS,
	DB_EXTRACT,
	DB_PREPARATION;
	// @formatter:on

	public boolean isPojoGeneration() {
		return this.isDatabaseModelGeneration();
	}

	public boolean isDatabaseModelGeneration() {
		return this == DATABASE_MODEL_GENERATION;
	}

	public boolean isInconsistencySolver() {
		return this.equals(INCONSISTENCY_SOLVER);
	}

	public boolean isExport() {
		return this.equals(EXPORT);
	}

	public boolean isSynchronization() {
		return this.equals(DB_MERGE_FROM_JSON);
	}

	public boolean isLoad() {
		return this.equals(LOAD);
	}

	public boolean isTransport() {
		return this.equals(TRANSPORT);
	}

	public boolean isConsolidation() {
		return this.equals(CONSOLIDATION);
	}

	public boolean isChangedRecordsDetector() {
		return this.equals(CHANGED_RECORDS_DETECTOR);
	}

	public boolean isNewRecordsDetector() {
		return this.equals(NEW_RECORDS_DETECTOR);
	}

	public boolean isDbQuickExport() {
		return this.equals(QUICK_EXPORT);
	}

	public boolean isDbQuickLoad() {
		return this.equals(QUICK_LOAD);
	}

	public boolean isResolveConflicts() {
		return this.equals(RESOLVE_CONFLICTS);
	}

	public boolean isMissingRecordsDetector() {
		return this.equals(MISSING_RECORDS_DETECTOR);
	}

	public boolean isOutdatedRecordsDetector() {
		return this.equals(OUTDATED_RECORDS_DETECTOR);
	}

	public boolean isPhantomRecordsDetector() {
		return this.equals(PHANTOM_RECORDS_DETECTOR);
	}

	public boolean isDbMergeFromSourceDB() {
		return this.equals(DB_MERGE_FROM_SOURCE_DB);
	}

	public boolean isGenericOperation() {
		return this.equals(GENERIC_OPERATION);
	}

	public boolean isDetectGapesOperation() {
		return this.equals(DETECT_GAPES);
	}

	public boolean isDatabasePreparation() {
		return this.equals(DB_PREPARATION);
	}

	public boolean isEtl() {
		return this.equals(ETL) || this.equals(DB_EXTRACT);
	}

	public boolean isDetectMIssingRecords() {
		return this.equals(DETECT_MISSING_RECORDS);
	}

	public boolean isSupportedOperation() {
		return CommonUtilities.getInstance().getPosOnArray(EtlOperationType.values(), this) >= 0;
	}

	/**
	 * @return false if the operation only works on MySQL, with the stage area on
	 *         the source database
	 */
	public boolean isSupportedOnAllEngines() {
		return this.isEtl() || this.isDatabaseModelGeneration() || this.isDatabasePreparation() || this == PREPARATION
				|| this.isGenericOperation();
	}

	public boolean isDbExtract() {
		return this.equals(DB_EXTRACT);
	}

	// @formatter:on
	public static boolean isDetectMIssingRecords(String operationType) {
		return EtlOperationType.valueOf(operationType).isDetectMIssingRecords();
	}

	public static boolean isEtl(String operationType) {
		return EtlOperationType.valueOf(operationType).isEtl();
	}

	public static boolean isDetectGapesOperation(String operationType) {
		return EtlOperationType.valueOf(operationType).isDetectGapesOperation();
	}

	public static boolean isGenericOperation(String operationType) {
		return EtlOperationType.valueOf(operationType).isGenericOperation();
	}

	public static boolean isDBMerge(String operationType) {
		return EtlOperationType.valueOf(operationType).isDbMergeFromSourceDB();
	}

	public static boolean isPojoGeneration(String operationType) {
		return isDatabaseModelGeneration(operationType);
	}

	public static boolean isDatabaseModelGeneration(String operationType) {
		return EtlOperationType.valueOf(operationType).isDatabaseModelGeneration();
	}

	public static boolean isInconsistencySolver(String operationType) {
		return EtlOperationType.valueOf(operationType).isInconsistencySolver();
	}

	public static boolean isExport(String operationType) {
		return EtlOperationType.valueOf(operationType).isExport();
	}

	public static boolean isSynchronization(String operationType) {
		return EtlOperationType.valueOf(operationType).isDbMergeFromSourceDB();
	}

	public static boolean isLoad(String operationType) {
		return EtlOperationType.valueOf(operationType).isLoad();
	}

	public static boolean isTransport(String operationType) {
		return EtlOperationType.valueOf(operationType).isTransport();
	}

	public static boolean isConsolidation(String operationType) {
		return EtlOperationType.valueOf(operationType).isConsolidation();
	}

	public static boolean isChangedRecordsDetector(String operationType) {
		return EtlOperationType.valueOf(operationType).isChangedRecordsDetector();
	}

	public static boolean isNewRecordsDetector(String operationType) {
		return EtlOperationType.valueOf(operationType).isNewRecordsDetector();
	}

	public static boolean isDbQuickExport(String operationType) {
		return EtlOperationType.valueOf(operationType).isDbQuickExport();
	}

	public static boolean isDbQuickLoad(String operationType) {
		return EtlOperationType.valueOf(operationType).isDbQuickLoad();
	}

	public static boolean isResolveConflicts(String operationType) {
		return EtlOperationType.valueOf(operationType).isResolveConflicts();
	}

	public static boolean isMissingRecordsDetector(String operationType) {
		return EtlOperationType.valueOf(operationType).isMissingRecordsDetector();
	}

	public static boolean isOutdatedRecordsDetector(String operationType) {
		return EtlOperationType.valueOf(operationType).isOutdatedRecordsDetector();
	}

	public static boolean isPhantomRecordsDetector(String operationType) {
		return EtlOperationType.valueOf(operationType).isPhantomRecordsDetector();
	}

	public static boolean isSupportedOperation(String operationType) {
		return CommonUtilities.getInstance().getPosOnArray(EtlOperationType.values(),
				EtlOperationType.valueOf(operationType)) >= 0;
	}
}
