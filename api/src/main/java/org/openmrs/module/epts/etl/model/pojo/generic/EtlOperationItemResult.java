package org.openmrs.module.epts.etl.model.pojo.generic;

import java.util.ArrayList;
import java.util.List;

import org.openmrs.module.epts.etl.exceptions.EtlException;
import org.openmrs.module.epts.etl.inconsistenceresolver.model.InconsistenceInfo;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;

public class EtlOperationItemResult<T extends EtlDatabaseObject> {

	private static final CommonUtilities utilities = CommonUtilities.getInstance();

	private T record;

	private EtlException exception;

	private List<InconsistenceInfo> inconsistenceInfo;

	private EtlOperationResultItemType type;

	public EtlOperationItemResult(T record) {
		this.record = record;

		this.type = EtlOperationResultItemType.NO_ERROR;
	}

	public EtlOperationItemResult(T record, List<InconsistenceInfo> inconsistence) {
		this.record = record;
		this.inconsistenceInfo = inconsistence;

		this.tryToDetermineType();
	}

	public EtlOperationItemResult(T record, InconsistenceInfo inconsistence) {
		this.record = record;
		this.inconsistenceInfo = utilities.parseToList(inconsistence);
		this.tryToDetermineType();
	}

	public EtlOperationItemResult(T record, EtlException exception) {
		this.record = record;
		this.exception = exception;
		this.type = EtlOperationResultItemType.UNEXPECTED_ERRORS;
	}

	public T getRecord() {
		return this.record;
	}

	public EtlException getException() {
		return this.exception;
	}

	public void setException(EtlException exception) {
		this.exception = exception;
		this.tryToDetermineType();
	}

	public List<InconsistenceInfo> getInconsistenceInfo() {
		return this.inconsistenceInfo;
	}

	public void setInconsistenceInfo(List<InconsistenceInfo> inconsistenceInfo) {
		this.inconsistenceInfo = inconsistenceInfo;

		this.tryToDetermineType();
	}

	public EtlOperationResultItemType getType() {
		return this.type;
	}

	public void setType(EtlOperationResultItemType type) {
		this.type = type;
	}

	public void addInconsistence(InconsistenceInfo info) {

		if (this.inconsistenceInfo == null) {
			this.inconsistenceInfo = new ArrayList<>();
		}

		this.inconsistenceInfo.add(info);

		this.tryToDetermineType();
	}

	/**
	 * Detached classification snapshot; domain records and diagnostic objects
	 * remain shared.
	 */
	EtlOperationItemResult<T> copyWithType(EtlOperationResultItemType type) {
		EtlOperationItemResult<T> copy = new EtlOperationItemResult<>(this.record);

		copy.exception = this.exception;
		copy.inconsistenceInfo = this.inconsistenceInfo == null ? null : new ArrayList<>(this.inconsistenceInfo);
		copy.type = java.util.Objects.requireNonNull(type, "type");
		return copy;
	}

	public boolean hasInconsistences() {
		return utilities.listHasElement(this.getInconsistenceInfo());
	}

	public boolean hasUnresolvedInconsistences() {

		if (this.hasInconsistences()) {

			for (InconsistenceInfo i : this.getInconsistenceInfo()) {

				if (i.getDefaultParentId() == null) {
					return true;
				}
			}
		}

		return false;
	}

	@Override
	public boolean equals(Object obj) {

		if (!(obj instanceof EtlOperationItemResult)) {
			return false;
		}

		@SuppressWarnings("unchecked")
		EtlOperationItemResult<T> r = (EtlOperationItemResult<T>) obj;

		return this.getRecord().equals(r.getRecord());
	}

	public boolean hasException() {
		return this.getException() != null;
	}

	public void tryToDetermineType() {

		if (this.hasException()) {
			this.setType(EtlOperationResultItemType.UNEXPECTED_ERRORS);
		} else if (this.hasUnresolvedInconsistences()) {
			this.setType(EtlOperationResultItemType.UNRESOLVED_INCONSISTENCES);
		} else if (this.hasInconsistences()) {
			this.setType(EtlOperationResultItemType.RESOLVED_INCONSISTENCES);
		} else if (!this.hasException()) {
			this.setType(EtlOperationResultItemType.NO_ERROR);
		}
	}

	public boolean hasType() {
		return this.getType() != null;
	}

	public static <T extends EtlDatabaseObject> List<EtlOperationItemResult<T>> parseFromEtlDatabaseObject(
			List<T> etlObjects) {

		List<EtlOperationItemResult<T>> converted;

		if (!utilities.listHasElement(etlObjects)) {
			return null;
		}

		converted = new ArrayList<>(etlObjects.size());

		for (T record : etlObjects) {
			converted.add(new EtlOperationItemResult<T>(record));
		}

		return converted;
	}

	public static <T extends EtlDatabaseObject> List<T> parseToEtlDatabaseObject(
			List<EtlOperationItemResult<T>> etlObjects) {

		List<T> converted;

		if (!utilities.listHasElement(etlObjects)) {
			return null;
		}

		converted = new ArrayList<>(etlObjects.size());

		for (EtlOperationItemResult<T> record : etlObjects) {
			converted.add(record.getRecord());
		}

		return converted;
	}

	public static EtlOperationItemResult<EtlDatabaseObject> fastCreateRecordWithRecursiveRelationship(
			EtlDatabaseObject rec) {

		EtlOperationItemResult<EtlDatabaseObject> result = new EtlOperationItemResult<EtlDatabaseObject>(rec);

		result.setType(EtlOperationResultItemType.RECURSIVE_RELATIONSHIPS);

		return result;
	}

}
