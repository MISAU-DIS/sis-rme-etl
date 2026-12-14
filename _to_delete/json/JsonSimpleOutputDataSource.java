package org.openmrs.module.epts.etl.conf.datasource;

import java.sql.Connection;
import java.util.List;

import org.openmrs.module.epts.etl.conf.AbstractEtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.ChildTable;
import org.openmrs.module.epts.etl.conf.RecordSchemaConfiguration;
import org.openmrs.module.epts.etl.conf.UniqueKeyInfo;
import org.openmrs.module.epts.etl.conf.datasource.json.JsonEtlObjectParent;
import org.openmrs.module.epts.etl.conf.interfaces.EtlAdditionalDataSource;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlSrcConf;
import org.openmrs.module.epts.etl.conf.interfaces.ParentTable;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;
import org.openmrs.module.epts.etl.etl.processor.EtlProcessor;
import org.openmrs.module.epts.etl.exceptions.DatabaseResourceDoesNotExists;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.pojo.generic.DatabaseObjectLoaderHelper;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

import com.fasterxml.jackson.annotation.JsonIgnore;

public class JsonSimpleOutputDataSource extends AbstractEtlDataConfiguration
		implements EtlAdditionalDataSource, EtlSrcConf {

	private ConnectorResourceConfiguration resource;

	private transient ConnectorResource resolvedResource;

	private final Object LOCK = new Object();

	private String name;

	private PrimaryDataSourceConfiguration parent;

	private List<String> fields;

	private RecordSchemaConfiguration recordSchema;

	private List<Field> dataSourceFields;

	private String childField;

	private List<String> excludedFieldsFromObjectDesc;

	@Override
	public ConnectorResourceConfiguration getResource() {
		return this.resource;
	}

	@Override
	public void setResource(ConnectorResourceConfiguration resource) {
		this.resource = resource;
	}

	@Override
	@JsonIgnore
	public ConnectorResource getResolvedResource() {
		return this.resolvedResource;
	}

	@Override
	@JsonIgnore
	public void setResolvedResource(ConnectorResource resolvedResource) {
		this.resolvedResource = resolvedResource;
	}

	@Override
	public String getName() {
		return this.name;
	}

	public void setName(String name) {
		this.name = name;
	}

	@SuppressWarnings("unchecked")
	@Override
	public <T extends Field> List<T> getFields() {
		return (List<T>) this.dataSourceFields;
	}

	public void setFields(List<Field> fields) {
		this.dataSourceFields = fields;
	}

	public RecordSchemaConfiguration getRecordSchema() {
		return this.recordSchema;
	}

	public void setRecordSchema(RecordSchemaConfiguration recordSchema) {
		this.recordSchema = recordSchema;
	}

	public String getChildField() {
		return this.childField;
	}

	public void setChildField(String childField) {
		this.childField = childField;
	}

	@Override
	public List<String> getExcludedFieldsFromObjectDesc() {
		return this.excludedFieldsFromObjectDesc;
	}

	public void setExcludedFieldsFromObjectDesc(List<String> excludedFieldsFromObjectDesc) {
		this.excludedFieldsFromObjectDesc = excludedFieldsFromObjectDesc;
	}

	@Override
	public PreparedQuery getDefaultPreparedQuery() {
		throw new ForbiddenOperationException("Forbiden Method!");
	}

	@Override
	public void setDefaultPreparedQuery(PreparedQuery defaultPreparedQuery) {
		throw new ForbiddenOperationException("Forbiden Method!");
	}

	@Override
	public String getQuery() {
		throw new ForbiddenOperationException("Forbiden Method!");
	}

	@Override
	public PrimaryDataSourceConfiguration getParentConf() {
		return this.parent;
	}

	@Override
	public void setParentConf(EtlDataConfiguration relatedParent) {

		if (relatedParent instanceof PrimaryDataSourceConfiguration) {
			this.parent = (PrimaryDataSourceConfiguration) relatedParent;
		} else {
			throw new ForbiddenOperationException("The parent of JsonOutputDataSource must be a primary data source!");
		}
	}

	@Override
	public Boolean isFullLoaded() {
		return this.dataSourceFields != null;
	}

	@Override
	public String getObjectName() {
		return this.getName();
	}

	@Override
	public UniqueKeyInfo getPrimaryKey() {
		return null;
	}

	@Override
	public String getSharePkWith() {
		return null;
	}

	@Override
	public Boolean isMetadata() {
		return false;
	}

	@Override
	public DBConnectionInfo getRelatedConnInfo() {
		return this.getRelatedPrimaryDataSource().getRelatedConnInfo();
	}

	@Override
	public void setEtlRecordClass(Class<? extends EtlDatabaseObject> syncRecordClass) {
	}

	@Override
	public Boolean isDestinationInstallationType() {
		return null;
	}

	@Override
	public List<ParentTable> getParentRefInfo() {
		return null;
	}

	@Override
	public List<ChildTable> getChildRefInfo() {
		return null;
	}

	@Override
	public DatabaseObjectLoaderHelper getLoadHealper() {
		return null;
	}

	@Override
	public Boolean isMustLoadChildrenInfo() {
		return false;
	}

	@Override
	public String getAlias() {
		return this.getName();
	}

	@Override
	public Boolean isRequired() {
		return false;
	}

	@Override
	public PrimaryDataSourceConfiguration getRelatedPrimaryDataSource() {
		return this.parent;
	}

	@Override
	public void setRelatedPrimaryDataSource(PrimaryDataSourceConfiguration primaryDataSource) {
		this.parent = primaryDataSource;
	}

	@Override
	public String getCondition() {
		return null;
	}

	@Override
	public List<String> getIgnorableFields() {
		return null;
	}

	@Override
	public void init(EtlDataConfiguration relatedParent, EtlDatabaseObject etlSchemaObject, Connection srcConn,
			Connection dstConn) throws DBException {

		EtlAdditionalDataSource.super.init(relatedParent, etlSchemaObject, srcConn, dstConn);
	}

	@Override
	public void tryToLoadSchemaInfo(EtlDatabaseObject schemaInfoSrc, Connection conn)
			throws DBException, ForbiddenOperationException, DatabaseResourceDoesNotExists {
	}

	@Override
	public void fullLoad() throws DBException {
		this.fullLoad(null);
	}

	@Override
	public void fullLoad(Connection conn) throws DBException {

		if (this.isFullLoaded()) {
			return;
		}

		synchronized (this.LOCK) {
			RecordSchemaConfiguration schema;

			if (this.isFullLoaded()) {
				return;
			}

			if (!utilities.stringHasValue(this.getName())) {
				throw new EtlConfException("Name is required for outputDatasource.");
			}

			if (this.recordSchema == null && utilities.listHasNoElement(this.fields)) {
				throw new EtlConfException("The fields list cannot be null in the Datasource " + this.getName());
			}

			schema = this.recordSchema != null ? this.recordSchema
					: RecordSchemaConfiguration.fromFieldNames(this.fields);
			this.dataSourceFields = schema.resolveFields("JSON data source '" + this.getName() + "'");

		}

	}

	@Override
	public TableConfiguration findFullConfiguredConfInAllRelatedTable(String fullTableName,
			List<Integer> alreadyCheckedObjects) {

		return null;
	}

	@Override
	public String generateClassName() {
		return null;
	}

	@Override
	public Boolean hasPK() {
		return null;
	}

	@Override
	public Boolean hasPK(Connection conn) throws DBException {
		return null;
	}

	@Override
	public void generateRelatedPojoClass(EtlSide connInfo, Boolean fullClass) {
	}

	@Override
	public String generateSelectFromQuery() {
		return null;
	}

	@Override
	public void tryToReplacePlaceholders(EtlDatabaseObject schemaInfoSrc) {
	}

	@Override
	public EtlDatabaseObject loadRelatedSrcObject(EtlProcessor processor, EtlDatabaseObject srcObject,
			EtlDatabaseObject dstObject, List<EtlDatabaseObject> avaliableSrcObjects, ConnectorRecordReader<?> reader)
			throws DBException {

		return null;
	}

	public JsonEtlObjectParent select(List<JsonEtlObjectParent> parents) {

		if (parents == null) {
			return null;
		}

		for (JsonEtlObjectParent p : parents) {

			if (this.childField.equals(p.getChild_field())) {
				return p;
			}
		}

		return null;
	}

	@Override
	public String toString() {
		return this.name;
	}

	@Override
	public TableConfiguration retrieveRelatedTableConf() {
		return null;
	}
}
