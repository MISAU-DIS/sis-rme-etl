package org.openmrs.module.epts.etl.conf.datasource;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlAdditionalDataSource;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataSource;
import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.ConnectorReadRequest;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader;
import org.openmrs.module.epts.etl.connector.capability.reader.ConnectorRecordReaderFactory;
import org.openmrs.module.epts.etl.controller.conf.tablemapping.FieldsMapping;
import org.openmrs.module.epts.etl.etl.model.EtlDatabaseObjectSearchParams;
import org.openmrs.module.epts.etl.etl.processor.EtlProcessor;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.pojo.generic.GenericDatabaseObject;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * Extra data source whose records come from a CSV file read through a FILE connector.
 * <p>
 * The file is read once, when the first record is needed, and its records are indexed by the {@link #getJoinFields()
 * joinFields}. Each join field relates a column of the CSV file ({@code srcField}) to a field of the records already
 * available in the transformation context ({@code dstField}), such as a field of the main source record. A
 * {@code dstField} may be qualified with the name or alias of the data source that holds it ({@code employer.id}).
 */
public class CsvRecordDataSourceConfiguration extends CsvPrimaryDataSourceConfiguration
		implements EtlAdditionalDataSource {

	private List<FieldsMapping> joinFields;

	private Boolean required;

	private String condition;

	private ActionOnEtlIssue onMultipleSrcObjectsFound;

	@JsonIgnore
	private transient PrimaryDataSourceConfiguration relatedPrimaryDataSource;

	@JsonIgnore
	private transient Map<List<String>, List<EtlDatabaseObject>> recordsIndex;

	public CsvRecordDataSourceConfiguration() {
		super();
	}

	public List<FieldsMapping> getJoinFields() {
		return this.joinFields;
	}

	public void setJoinFields(List<FieldsMapping> joinFields) {
		this.joinFields = joinFields;
	}

	@Override
	public Boolean isRequired() {
		return isTrue(this.required);
	}

	public void setRequired(Boolean required) {
		this.required = required;
	}

	@Override
	public String getCondition() {
		return this.condition;
	}

	public void setCondition(String condition) {
		this.condition = condition;
	}

	public ActionOnEtlIssue getOnMultipleSrcObjectsFound() {
		return this.onMultipleSrcObjectsFound;
	}

	public void setOnMultipleSrcObjectsFound(ActionOnEtlIssue onMultipleSrcObjectsFound) {
		this.onMultipleSrcObjectsFound = onMultipleSrcObjectsFound;
	}

	@Override
	public ActionOnEtlIssue onMultipleSrcObjectsFound() {
		return this.onMultipleSrcObjectsFound != null ? this.onMultipleSrcObjectsFound
				: ActionOnEtlIssue.ABORT_PROCESS;
	}

	@Override
	public PrimaryDataSourceConfiguration getRelatedPrimaryDataSource() {
		return this.relatedPrimaryDataSource;
	}

	@Override
	public void setRelatedPrimaryDataSource(PrimaryDataSourceConfiguration primaryDataSource) {
		this.relatedPrimaryDataSource = primaryDataSource;
		super.setParentSource(primaryDataSource == null ? null : primaryDataSource.getParentSource());
	}

	@Override
	protected String getSourceTypeName() {
		return "extraCsvDataSource";
	}

	@Override
	public EtlDataConfiguration getParentConf() {
		return this.relatedPrimaryDataSource;
	}

	@Override
	public void setParentConf(EtlDataConfiguration relatedParent) {

		if (!(relatedParent instanceof PrimaryDataSourceConfiguration)) {
			throw new EtlConfException("An extra CSV data source must belong to a primary data source");
		}

		this.setRelatedPrimaryDataSource((PrimaryDataSourceConfiguration) relatedParent);
	}

	@Override
	public EtlConfiguration getRelatedEtlConf() {

		if (this.relatedPrimaryDataSource != null) {
			return this.relatedPrimaryDataSource.getRelatedEtlConf();
		}

		return super.getRelatedEtlConf();
	}

	public boolean hasJoinFields() {
		return utilities.listHasElement(this.joinFields);
	}

	/**
	 * Checks the parts of the definition that do not depend on the connector catalog.
	 */
	public void validateDefinition() {
		String description;

		description = "extraCsvDataSource '" + this.getName() + "'";

		if (!utilities.stringHasValue(this.getName())) {
			throw new EtlConfException("Every extraCsvDataSource must have a name");
		}

		if (this.getResource() == null || !utilities.stringHasValue(this.getResource().getName())) {
			throw new EtlConfException(description + " must define resource.name (the CSV file)");
		}

		if (!this.hasJoinFields()) {
			throw new EtlConfException(description + " must define joinFields");
		}

		for (FieldsMapping joinField : this.joinFields) {

			if (!isTrue(joinField.hasSrcField()) || !isTrue(joinField.hasDstField())) {
				throw new EtlConfException(description + " has an invalid join field (srcField="
						+ joinField.getSrcField() + ", dstField=" + joinField.getDstField()
						+ "): both srcField (CSV column) and dstField (field of the available records) are required");
			}
		}
	}

	@Override
	public void fullLoad(Connection conn) throws DBException {
		this.validateDefinition();

		super.fullLoad(conn);
	}

	@Override
	public Class<? extends EtlDatabaseObject> generateEtlRecordClass(EtlSide side) {
		this.setEtlRecordClass(GenericDatabaseObject.class);

		return GenericDatabaseObject.class;
	}

	@Override
	public void generateRelatedPojoClass(EtlSide side, Boolean fullClass) {
		this.setEtlRecordClass(GenericDatabaseObject.class);
	}

	@Override
	public EtlDatabaseObject loadRelatedSrcObject(EtlProcessor processor, EtlDatabaseObject srcObject,
			EtlDatabaseObject dstObject, List<EtlDatabaseObject> avaliableSrcObjects, ConnectorRecordReader<?> reader)
			throws DBException {
		List<String> key;
		List<EtlDatabaseObject> related;

		this.loadRecordsIndex();

		key = new ArrayList<>();

		for (FieldsMapping joinField : this.joinFields) {
			Object value;

			value = this.findValue(joinField.getDstField(), srcObject, avaliableSrcObjects);

			if (value == null) {
				return null;
			}

			key.add(CsvRecordDataSourceConfiguration.normalizeKeyValue(value));
		}

		related = this.recordsIndex.get(key);

		if (related == null || related.isEmpty()) {
			return null;
		}

		if (related.size() > 1 && this.onMultipleSrcObjectsFound() == ActionOnEtlIssue.ABORT_PROCESS) {
			throw new EtlConfException("extraCsvDataSource '" + this.getName() + "' found " + related.size()
					+ " records for the join values " + key);
		}

		return related.get(0);
	}

	private synchronized void loadRecordsIndex() throws DBException {
		ConnectorRecordReader<EtlDatabaseObject> fileReader;
		List<EtlDatabaseObject> records;
		Map<List<String>, List<EtlDatabaseObject>> index;

		if (this.recordsIndex != null) {
			return;
		}

		if (this.getResolvedResource() == null
				|| this.getResolvedResource().getEndpoint().getType() != ConnectorType.FILE) {
			throw new EtlConfException("extraCsvDataSource '" + this.getName() + "' requires a FILE connector");
		}

		fileReader = ConnectorRecordReaderFactory.create(this.getResolvedResource(),
				new EtlDatabaseObjectSearchParams(this, null), null);

		records = fileReader.read(new ConnectorReadRequest<>(null, null, null, false));
		index = new HashMap<>();

		if (records != null) {

			for (EtlDatabaseObject record : records) {
				List<String> key;

				key = this.buildKey(record);

				if (key != null) {
					index.computeIfAbsent(key, k -> new ArrayList<>()).add(record);
				}
			}
		}

		this.recordsIndex = index;
	}

	private List<String> buildKey(EtlDatabaseObject record) {
		List<String> key;

		key = new ArrayList<>();

		for (FieldsMapping joinField : this.joinFields) {
			Object value;

			value = CsvRecordDataSourceConfiguration.tryGetFieldValue(record, joinField.getSrcField());

			if (value == null) {
				return null;
			}

			key.add(CsvRecordDataSourceConfiguration.normalizeKeyValue(value));
		}

		return key;
	}

	private Object findValue(String reference, EtlDatabaseObject srcObject,
			List<EtlDatabaseObject> availableObjects) {
		String dataSourceName;
		String fieldName;
		List<EtlDatabaseObject> candidates;
		int separator;

		separator = reference.lastIndexOf('.');
		dataSourceName = separator > 0 ? reference.substring(0, separator) : null;
		fieldName = separator > 0 ? reference.substring(separator + 1) : reference;

		candidates = new ArrayList<>();

		if (srcObject != null) {
			candidates.add(srcObject);
		}

		if (availableObjects != null) {
			candidates.addAll(availableObjects);
		}

		for (EtlDatabaseObject candidate : candidates) {
			Object value;

			if (candidate == null || candidate.getRelatedConfiguration() == this) {
				continue;
			}

			if (dataSourceName != null && !CsvRecordDataSourceConfiguration.belongsTo(candidate, dataSourceName)) {
				continue;
			}

			value = CsvRecordDataSourceConfiguration.tryGetFieldValue(candidate, fieldName);

			if (value != null) {
				return value;
			}
		}

		return null;
	}

	private static boolean belongsTo(EtlDatabaseObject candidate, String dataSourceName) {
		Object configuration;

		configuration = candidate.getRelatedConfiguration();

		if (!(configuration instanceof EtlDataSource)) {
			return false;
		}

		return dataSourceName.equalsIgnoreCase(((EtlDataSource) configuration).getName())
				|| dataSourceName.equalsIgnoreCase(((EtlDataSource) configuration).getAlias());
	}

	private static Object tryGetFieldValue(EtlDatabaseObject record, String fieldName) {

		if (record == null) {
			return null;
		}

		try {
			return record.getFieldValue(fieldName);
		} catch (RuntimeException e) {
			return null;
		}
	}

	private static String normalizeKeyValue(Object value) {

		if (value instanceof Number) {
			double number;

			number = ((Number) value).doubleValue();

			if (number == Math.rint(number) && !Double.isInfinite(number)) {
				return Long.toString((long) number);
			}
		}

		return value.toString().trim();
	}
}
