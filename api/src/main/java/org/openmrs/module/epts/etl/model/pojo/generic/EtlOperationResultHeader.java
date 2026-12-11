package org.openmrs.module.epts.etl.model.pojo.generic;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.openmrs.module.epts.etl.connector.capability.reader.ConnectorRecordReadersAggregator;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorRecordWritersAggregator;
import org.openmrs.module.epts.etl.engine.Engine;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord;
import org.openmrs.module.epts.etl.exceptions.EtlException;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.inconsistenceresolver.model.InconsistenceInfo;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

/**
 * Task-confined accumulator: one category per stable record key, latest update
 * wins. Getters return detached classification snapshots (empty, never null).
 * Domain records and diagnostic objects remain shared. Do not share across
 * writer threads.
 */
public class EtlOperationResultHeader<T extends EtlDatabaseObject> {

	private static CommonUtilities utilities = CommonUtilities.getInstance();

	private final Map<ResultRecordKey, EtlOperationResultItemType> categoryByRecord = new HashMap<>();

	private final Map<EtlDatabaseObject, ResultRecordKey> identityByInstance = new IdentityHashMap<>();

	private final EnumMap<EtlOperationResultItemType, LinkedHashMap<ResultRecordKey, EtlOperationItemResult<T>>> recordsByType = new EnumMap<>(
			EtlOperationResultItemType.class);

	private final List<EtlDatabaseObject> processedRecords = new ArrayList<>();

	private Exception fatalException;

	private IntervalExtremeRecord interval;

	public EtlOperationResultHeader(IntervalExtremeRecord interval) {
		this.interval = interval;
	}

	public EtlOperationResultHeader(IntervalExtremeRecord interval, Exception fatalException) {
		this.interval = interval;
		this.fatalException = fatalException;
	}

	public EtlOperationResultHeader(List<T> recordsWithNoError) {
		this.addSuccessfulRecords(recordsWithNoError);
	}

	public List<EtlDatabaseObject> getProcessedRecords() {
		return Collections.unmodifiableList(new ArrayList<>(this.processedRecords));
	}

	public void setProcessedRecords(List<EtlDatabaseObject> processedRecords) {
		this.processedRecords.clear();
		this.addProcessedRecords(processedRecords);
	}

	public Exception getFatalException() {
		return this.fatalException;
	}

	public void setFatalException(Exception fatalException) {
		this.fatalException = fatalException;
	}

	public IntervalExtremeRecord getInterval() {
		return this.interval;
	}

	public void setInterval(IntervalExtremeRecord interval) {
		this.interval = interval;
	}

	public List<EtlOperationItemResult<T>> getRecordsWithUnexpectedErrors() {
		return this.snapshot(EtlOperationResultItemType.UNEXPECTED_ERRORS);
	}

	public void setRecordsWithUnexpectedErrors(List<EtlOperationItemResult<T>> recordsWithUnexpectedErrors) {
		this.replaceCategory(EtlOperationResultItemType.UNEXPECTED_ERRORS, recordsWithUnexpectedErrors);
	}

	public List<EtlOperationItemResult<T>> getRecordsWithResolvedInconsistences() {
		return this.snapshot(EtlOperationResultItemType.RESOLVED_INCONSISTENCES);
	}

	public void setRecordsWithResolvedInconsistence(List<EtlOperationItemResult<T>> recordsWithResolvedInconsistence) {
		this.replaceCategory(EtlOperationResultItemType.RESOLVED_INCONSISTENCES, recordsWithResolvedInconsistence);
	}

	public List<EtlOperationItemResult<T>> getRecordsWithUnresolvedInconsistences() {
		return this.snapshot(EtlOperationResultItemType.UNRESOLVED_INCONSISTENCES);
	}

	public void setRecordsWithUnresolvedInconsistence(
			List<EtlOperationItemResult<T>> recordsWithUnresolvedInconsistence) {
		this.replaceCategory(EtlOperationResultItemType.UNRESOLVED_INCONSISTENCES, recordsWithUnresolvedInconsistence);
	}

	public List<EtlOperationItemResult<T>> getRecordsWithRecursiveRelashionship() {
		return this.snapshot(EtlOperationResultItemType.RECURSIVE_RELATIONSHIPS);
	}

	public void setRecordsWithRecursiveRelashionship(
			List<EtlOperationItemResult<T>> recordsWithRecursiveRelashionship) {
		this.replaceCategory(EtlOperationResultItemType.RECURSIVE_RELATIONSHIPS, recordsWithRecursiveRelashionship);
	}

	public List<EtlOperationItemResult<T>> getRecordsWithNoError() {
		return this.snapshot(EtlOperationResultItemType.NO_ERROR);
	}

	public void setRecordsWithNoError(List<EtlOperationItemResult<T>> recordsWithNoError) {
		this.replaceCategory(EtlOperationResultItemType.NO_ERROR, recordsWithNoError);
	}

	public boolean hasFatalException() {
		return this.getFatalException() != null;
	}

	public boolean hasRecordsWithUnexpectedErrors() {
		return !this.bucket(EtlOperationResultItemType.UNEXPECTED_ERRORS).isEmpty();
	}

	public boolean hasRecordsWithRecursiveRelashionships() {
		return !this.bucket(EtlOperationResultItemType.RECURSIVE_RELATIONSHIPS).isEmpty();
	}

	public boolean hasRecordsWithResolvedInconsistences() {
		return !this.bucket(EtlOperationResultItemType.RESOLVED_INCONSISTENCES).isEmpty();
	}

	public boolean hasRecordsWithUnresolvedInconsistences() {
		return !this.bucket(EtlOperationResultItemType.UNRESOLVED_INCONSISTENCES).isEmpty();
	}

	public boolean hasRecordsWithNoError() {
		return !this.bucket(EtlOperationResultItemType.NO_ERROR).isEmpty();
	}

	public boolean hasFatalError() throws DBException {

		if (this.getFatalException() != null) {
			return true;
		} else {

			return this.hasRecordsWithUnexpectedErrors();
		}
	}

	/**
	 * Incoming classifications win; the receiver retains its interval and
	 * processed-input scope. Its first fatal exception is preserved, or the
	 * incoming one adopted.
	 */
	public void addAllFromOtherResult(EtlOperationResultHeader<T> otherResult) {

		if (otherResult == null || otherResult == this) {
			return;
		}

		for (EtlOperationResultItemType type : EtlOperationResultItemType.values()) {

			for (Map.Entry<ResultRecordKey, EtlOperationItemResult<T>> entry : otherResult.bucket(type).entrySet()) {
				EtlOperationItemResult<T> item = entry.getValue();
				ResultRecordKey key = this.identityByInstance.get(item.getRecord());

				if (key == null) {
					key = entry.getKey();
				}
				this.put(key, item, type);
			}
		}

		if (this.fatalException == null) {
			this.fatalException = otherResult.fatalException;
		}
	}

	public void addSuccessfulRecords(Collection<? extends T> records) {

		if (records != null) {

			for (T record : records)
				this.addToRecordsWithNoError(record);
		}
	}

	public void addProcessedRecords(Collection<? extends EtlDatabaseObject> records) {

		if (records != null) {
			this.processedRecords.addAll(records);
		}
	}

	public void addAllToRecordsWithNoError(List<EtlOperationItemResult<T>> records) {
		this.addAll(records, EtlOperationResultItemType.NO_ERROR);
	}

	private void addToRecordsWithNoError(EtlOperationItemResult<T> record) {
		this.add(record, EtlOperationResultItemType.NO_ERROR);
	}

	private void addToRecordsWithUnresolvedErrors(EtlOperationItemResult<T> records) {
		this.add(records, EtlOperationResultItemType.UNEXPECTED_ERRORS);
	}

	public void addAllToRecordsWithResolvedInconsistences(EtlOperationItemResult<T> records) {
		this.add(records, EtlOperationResultItemType.RESOLVED_INCONSISTENCES);
	}

	public void addAllToRecordsWithUnresolvedInconsistences(EtlOperationItemResult<T> records) {
		this.add(records, EtlOperationResultItemType.UNRESOLVED_INCONSISTENCES);
	}

	public void addAllToRecordsWithRecursiveRelashionship(EtlOperationItemResult<T> records) {
		this.add(records, EtlOperationResultItemType.RECURSIVE_RELATIONSHIPS);
	}

	public void addToRecordsWithNoError(T record) {
		this.addToRecordsWithNoError(new EtlOperationItemResult<T>(record));
	}

	public void addToRecordsWithUnresolvedErrors(T record) {
		this.addToRecordsWithUnresolvedErrors(new EtlOperationItemResult<T>(record));
	}

	public void addToRecordsWithUnresolvedErrors(T records, EtlException e) {
		this.add(records, e);
	}

	public void addToRecordsWithRecursiveRelashionship(T record) {
		this.addAllToRecordsWithRecursiveRelashionship(new EtlOperationItemResult<T>(record));
	}

	public void addToRecordsWithResolvedErrors(T record, InconsistenceInfo i) {
		this.addOrUpdate(new EtlOperationItemResult<T>(record, i));
	}

	private void addAll(List<EtlOperationItemResult<T>> toAdd, EtlOperationResultItemType type) {

		if (utilities.listHasElement(toAdd)) {

			for (EtlOperationItemResult<T> rec : toAdd) {
				this.add(rec, type);
			}
		}
	}

	private void add(EtlOperationItemResult<T> record, EtlOperationResultItemType type) {
		ResultRecordKey key = this.identityByInstance.get(record.getRecord());

		if (key == null) {
			key = ResultRecordKey.of(record.getRecord());
		}
		this.put(key, record, type);
	}

	private void put(ResultRecordKey key, EtlOperationItemResult<T> record, EtlOperationResultItemType type) {
		EtlOperationItemResult<T> stored = record.copyWithType(type);
		EtlOperationResultItemType previous = this.categoryByRecord.put(key, type);

		if (previous != null) {
			this.bucket(previous).remove(key);
		}
		this.bucket(type).put(key, stored);
		this.identityByInstance.put(record.getRecord(), key);
	}

	private LinkedHashMap<ResultRecordKey, EtlOperationItemResult<T>> bucket(EtlOperationResultItemType type) {
		return this.recordsByType.computeIfAbsent(type, ignored -> new LinkedHashMap<>());
	}

	private List<EtlOperationItemResult<T>> snapshot(EtlOperationResultItemType type) {
		List<EtlOperationItemResult<T>> result = new ArrayList<>(this.bucket(type).size());

		for (EtlOperationItemResult<T> item : this.bucket(type).values())
			result.add(item.copyWithType(type));
		return Collections.unmodifiableList(result);
	}

	private void replaceCategory(EtlOperationResultItemType type, List<EtlOperationItemResult<T>> records) {
		for (ResultRecordKey key : this.bucket(type).keySet())
			this.categoryByRecord.remove(key);
		this.bucket(type).clear();
		this.addAll(records, type);
	}

	private void add(T record, EtlException e) {
		this.add(new EtlOperationItemResult<T>(record, e), EtlOperationResultItemType.UNEXPECTED_ERRORS);
	}

	public void addOrUpdate(EtlOperationItemResult<T> resultItem) {

		if (!resultItem.hasType()) {
			throw new ForbiddenOperationException("No type defined for item");
		}

		this.add(resultItem, resultItem.getType());
	}

	public void documentErrors(ConnectorRecordReadersAggregator readers, ConnectorRecordWritersAggregator writers)
			throws DBException {

		EtlResultErrorDocumenter.document(this.getAllRecordsWithErros(), readers.getEtlSrcConn());
	}

	public void printStackErrorOfFatalErrors() {

		if (this.getFatalException() != null) {
			this.getFatalException().printStackTrace();
		} else {

			for (EtlOperationItemResult<T> r : this.getRecordsWithUnexpectedErrors()) {

				if (r.hasException()) {
					r.getException().printStackTrace();
				}
			}
		}
	}

	public void throwDefaultExcetions(Engine<T> engine) throws Exception {

		if (this.hasFatalException()) {

			String msg = "Error happened on etl '" + engine.getEngineId();

			if (this.getFatalException() instanceof EtlException) {
				EtlException e = (EtlException) this.getFatalException();

				if (e.getEtlObject() != null) {
					msg += " while processing object: " + e.getEtlObject();
				}
			}

			throw new EtlExceptionImpl(msg, this.getFatalException());
		}

		for (EtlOperationItemResult<T> o : this.getRecordsWithUnexpectedErrors()) {

			if (o.getException() != null) {

				try {
					throw o.getException().getException();
				} catch (Throwable e) {
					throw new RuntimeException(o.getException().getException());
				}
			}
		}

		throw new ForbiddenOperationException("No exception found");
	}

	/**
	 * Legacy input progress: processed inputs minus unresolved and unexpected
	 * results.
	 */
	public int countAllSuccessfulyProcessedRecords() {
		int allRecords = this.processedRecords.size();

		int recordsWithUnresolvedInconsistences = this.bucket(EtlOperationResultItemType.UNRESOLVED_INCONSISTENCES)
				.size();
		int recordsWithUnexpectedErrors = this.bucket(EtlOperationResultItemType.UNEXPECTED_ERRORS).size();

		return allRecords - recordsWithUnresolvedInconsistences - recordsWithUnexpectedErrors;
	}

	/**
	 * Classified output successes, unlike the legacy input progress count above.
	 */
	public List<T> getAllSuccessfulyProcessedRecords() {
		List<T> success = new ArrayList<>(this.bucket(EtlOperationResultItemType.NO_ERROR).size()
				+ this.bucket(EtlOperationResultItemType.RESOLVED_INCONSISTENCES).size());

		for (EtlOperationItemResult<T> item : this.bucket(EtlOperationResultItemType.NO_ERROR).values())
			success.add(item.getRecord());
		for (EtlOperationItemResult<T> item : this.bucket(EtlOperationResultItemType.RESOLVED_INCONSISTENCES).values())
			success.add(item.getRecord());
		return success;
	}

	public boolean hasRecordsWithErrors() {
		return this.hasRecordsWithResolvedInconsistences() || this.hasRecordsWithUnresolvedInconsistences()
				|| this.hasRecordsWithUnexpectedErrors();
	}

	public List<EtlOperationItemResult<T>> getAllRecordsWithErros() {

		List<EtlOperationItemResult<T>> recordsWithErros = new ArrayList<>();

		if (this.hasRecordsWithUnexpectedErrors()) {
			recordsWithErros.addAll(this.getRecordsWithUnexpectedErrors());
		}

		if (this.hasRecordsWithResolvedInconsistences()) {
			recordsWithErros.addAll(this.getRecordsWithResolvedInconsistences());
		}

		if (this.hasRecordsWithUnresolvedInconsistences()) {
			recordsWithErros.addAll(this.getRecordsWithUnresolvedInconsistences());
		}

		return recordsWithErros;
	}

	public List<T> getRecordsWithErrorsAsEtlDatabaseObject() {

		if (this.hasRecordsWithErrors()) {
			return EtlOperationItemResult.parseToEtlDatabaseObject(this.getAllRecordsWithErros());
		}

		return null;
	}

	public static <T extends EtlDatabaseObject> boolean hasAtLeastOneFatalError(
			List<EtlOperationResultHeader<T>> results) throws DBException {

		for (EtlOperationResultHeader<T> result : results) {

			if (result.hasFatalError()) {
				return true;
			}
		}

		return false;

	}

	public static <T extends EtlDatabaseObject> EtlOperationResultHeader<T> getDefaultResultWithFatalError(
			List<EtlOperationResultHeader<T>> results) throws DBException {

		for (EtlOperationResultHeader<T> result : results) {

			if (result.hasFatalError()) {
				return result;
			}
		}

		return null;
	}

	public static <T extends EtlDatabaseObject> boolean hasAtLeastOneRecordsWithRecursiveRelashionships(
			List<EtlOperationResultHeader<T>> results) {

		for (EtlOperationResultHeader<T> result : results) {

			if (result.hasRecordsWithRecursiveRelashionships()) {
				return true;
			}
		}

		return false;
	}

}
