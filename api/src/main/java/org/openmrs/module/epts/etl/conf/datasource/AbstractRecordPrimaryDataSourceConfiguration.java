package org.openmrs.module.epts.etl.conf.datasource;

import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.openmrs.module.epts.etl.conf.AbstractEtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.ChildTable;
import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.PrimaryKey;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataSource;
import org.openmrs.module.epts.etl.conf.interfaces.ParentTable;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;
import org.openmrs.module.epts.etl.databasemodelgeneration.model.DatabaseModelGenerationContext;
import org.openmrs.module.epts.etl.exceptions.DatabaseResourceDoesNotExists;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.exceptions.PojoNotFoundException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.pojo.generic.DatabaseObjectLoaderHelper;
import org.openmrs.module.epts.etl.model.pojo.generic.GenericDatabaseObject;
import org.openmrs.module.epts.etl.utilities.DatabaseEntityPOJOGenerator;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

import com.fasterxml.jackson.annotation.JsonIgnore;

/** Common ETL record-model capabilities for non-JDBC primary sources. */
public abstract class AbstractRecordPrimaryDataSourceConfiguration extends AbstractEtlDataConfiguration
		implements PrimaryDataSourceConfiguration, EtlDataSource {

	private String name;
	private String alias;
	private PrimaryKey primaryKey;
	private List<String> excludedFieldsFromObjectDesc;
	private ConnectorResourceConfiguration resource;
	private transient ConnectorResource resolvedResource;
	@JsonIgnore
	private transient EtlSourceConfiguration parentSource;
	@JsonIgnore
	private transient Boolean fullLoaded;
	@JsonIgnore
	private transient Class<? extends EtlDatabaseObject> etlRecordClass;
	@JsonIgnore
	private transient DatabaseObjectLoaderHelper loadHelper = new DatabaseObjectLoaderHelper(this);
	@JsonIgnore
	private transient PreparedQuery defaultPreparedQuery;

	protected AbstractRecordPrimaryDataSourceConfiguration() {
		super.setEtlSide(EtlSide.SRC);
	}

	@Override
	public String getName() {
		return this.name;
	}

	public void setName(String name) {
		this.name = name;
	}

	@Override
	public String getAlias() {
		return utilities.stringHasValue(this.alias) ? this.alias : this.getObjectName();
	}

	@Override
	public void setAlias(String alias) {
		this.alias = alias;
	}

	@Override
	public PrimaryKey getPrimaryKey() {
		return this.primaryKey;
	}

	public void setPrimaryKey(PrimaryKey primaryKey) {
		this.primaryKey = primaryKey;
	}

	@Override
	public List<String> getExcludedFieldsFromObjectDesc() {
		return this.excludedFieldsFromObjectDesc;
	}

	public void setExcludedFieldsFromObjectDesc(List<String> excludedFieldsFromObjectDesc) {
		this.excludedFieldsFromObjectDesc = excludedFieldsFromObjectDesc;
	}

	@Override
	public ConnectorResourceConfiguration getResource() {
		return this.resource;
	}

	@Override
	public void setResource(ConnectorResourceConfiguration resource) {
		this.resource = resource;
	}

	@Override
	public ConnectorResource getResolvedResource() {
		return this.resolvedResource;
	}

	@Override
	public void setResolvedResource(ConnectorResource resource) {
		this.resolvedResource = resource;
	}

	@Override
	public EtlSourceConfiguration getParentSource() {
		return this.parentSource;
	}

	@Override
	public void setParentSource(EtlSourceConfiguration parentSource) {
		this.parentSource = parentSource;
	}

	@Override
	public Boolean isFullLoaded() {
		return isTrue(this.fullLoaded);
	}

	@Override
	public Class<? extends EtlDatabaseObject> getEtlRecordClass() {
		return this.etlRecordClass;
	}

	@Override
	public void setEtlRecordClass(Class<? extends EtlDatabaseObject> etlRecordClass) {
		this.etlRecordClass = etlRecordClass;
	}

	@Override
	public PreparedQuery getDefaultPreparedQuery() {
		return this.defaultPreparedQuery;
	}

	@Override
	public void setDefaultPreparedQuery(PreparedQuery defaultPreparedQuery) {
		this.defaultPreparedQuery = defaultPreparedQuery;
	}

	public abstract void setFields(List<Field> fields);

	protected abstract String getSourceTypeName();

	@Override
	public String getQuery() {
		return null;
	}

	@Override
	public String getSharePkWith() {
		return null;
	}

	@Override
	public Boolean isMetadata() {
		return Boolean.FALSE;
	}

	@Override
	public DBConnectionInfo getRelatedConnInfo() {
		return null;
	}

	@Override
	public Boolean isDestinationInstallationType() {
		return Boolean.FALSE;
	}

	@Override
	public List<ParentTable> getParentRefInfo() {
		return Collections.emptyList();
	}

	@Override
	public List<ChildTable> getChildRefInfo() {
		return Collections.emptyList();
	}

	@Override
	public DatabaseObjectLoaderHelper getLoadHealper() {
		return this.loadHelper;
	}

	@Override
	public Boolean isMustLoadChildrenInfo() {
		return Boolean.FALSE;
	}

	@Override
	public EtlConfiguration getRelatedEtlConf() {
		return this.parentSource == null ? null : this.parentSource.getRelatedEtlConf();
	}

	@Override
	public EtlDataConfiguration getParentConf() {
		return this.parentSource;
	}

	@Override
	public List<String> getIgnorableFields() {
		return null;
	}

	@Override
	public void fullLoad() throws DBException {
		this.fullLoad(null);
	}

	@Override
	public void fullLoad(Connection conn) throws DBException {
		this.validateFields();

		try {
			this.etlRecordClass = this.generateEtlRecordClass(this.requireEtlSide());
		} catch (PojoNotFoundException exception) {
			// The POJO may legitimately not exist yet while DATABASE_MODEL_GENERATION is
			// creating it. Strict PRECOMPILED_POJO mode will fail later if no class is
			// generated or made available before records are instantiated.
			this.etlRecordClass = null;
		}
		this.fullLoaded = true;
	}

	private void validateFields() {

		Set<String> names;

		if (this.getFields() == null || this.getFields().isEmpty()) {
			throw new EtlConfException("source." + this.getSourceTypeName() + ".fields is required");
		}

		names = new HashSet<>();

		for (Field field : this.getFields()) {

			if (field == null || field.getName() == null || field.getName().trim().isEmpty()) {
				throw new EtlConfException("Every source." + this.getSourceTypeName() + " field must have a name");
			}

			if (!names.add(field.getName().trim().toLowerCase(Locale.ROOT))) {
				throw new EtlConfException(
						"Duplicated source field '" + field.getName() + "' in source." + this.getSourceTypeName());
			}
		}
	}

	@Override
	public TableConfiguration findFullConfiguredConfInAllRelatedTable(String fullTableName,
			List<Integer> alreadyCheckedObjects) {
		return null;
	}

	@Override
	public String generateClassName() {
		String objectName = this.getObjectName();
		String normalized = objectName == null ? this.getSourceTypeName() + "_record"
				: objectName.replaceFirst("\\.[^.]+$", "").replaceAll("[^A-Za-z0-9]+", "_");
		StringBuilder className = new StringBuilder();

		for (String part : normalized.split("_")) {

			if (!part.isEmpty()) {
				className.append(utilities.capitalize(part));
			}
		}
		return className.append("VO").toString();
	}

	@Override
	public String getObjectName() {

		if (utilities.stringHasValue(this.name)) {
			return this.name;
		}
		return this.getSourceTypeName() + "_record";
	}

	@Override
	public Boolean hasPK() {
		return this.primaryKey != null && this.primaryKey.hasFields();
	}

	@Override
	public Boolean hasPK(Connection conn) {
		return this.hasPK();
	}

	@Override
	public Class<? extends EtlDatabaseObject> generateEtlRecordClass(EtlSide side) {

		if (this.getRelatedEtlConf() == null) {
			this.setEtlRecordClass(GenericDatabaseObject.class);
			return this.getEtlRecordClass();
		}

		return this.generateEtlRecordClass(this.getSourceModelContext());
	}

	private DatabaseModelGenerationContext getSourceModelContext() {

		if (this.getRelatedEtlConf() == null) {
			throw new EtlConfException("The record primary data source is not attached to an ETL configuration");
		}

		return DatabaseModelGenerationContext.source(this.getRelatedEtlConf().getDataModel(), null);
	}

	@Override
	public void generateRelatedPojoClass(EtlSide side, Boolean fullClass) {

		try {
			this.setEtlRecordClass(fullClass ? DatabaseEntityPOJOGenerator.generate(this, side)
					: DatabaseEntityPOJOGenerator.generateSkeleton(this, side));
		} catch (IOException | SQLException | ClassNotFoundException exception) {
			throw new RuntimeException(exception);
		}
	}

	@Override
	public String generateSelectFromQuery() {
		throw new ForbiddenOperationException("A " + this.getSourceTypeName() + " source does not generate SQL");
	}

	@Override
	public void setParentConf(EtlDataConfiguration relatedParent) {

		if (!(relatedParent instanceof EtlSourceConfiguration)) {
			throw new EtlConfException("A record primary source must belong to SourceConfiguration");
		}
		this.parentSource = (EtlSourceConfiguration) relatedParent;
	}

	@Override
	public void tryToLoadSchemaInfo(EtlDatabaseObject schemaInfoSrc, Connection conn)
			throws DBException, ForbiddenOperationException, DatabaseResourceDoesNotExists {
		// The record schema is declared by this source configuration.
	}

	@Override
	public void tryToReplacePlaceholders(EtlDatabaseObject schemaInfoSrc) {

		if (this.name != null) {
			this.name = utilities.tryToReplacePlaceholders(this.name, schemaInfoSrc);
		}

		if (this.alias != null) {
			this.alias = utilities.tryToReplacePlaceholders(this.alias, schemaInfoSrc);
		}
	}

	@Override
	public String toString() {
		return this.getClass().getSimpleName() + " [sourceType=" + this.getSourceTypeName() + ", name=" + this.name
				+ ", fields=" + this.getFields() + ", primaryKey=" + this.primaryKey + ", excludedFieldsFromObjectDesc="
				+ this.excludedFieldsFromObjectDesc + ", fullLoaded=" + this.isFullLoaded() + "]";
	}
}
