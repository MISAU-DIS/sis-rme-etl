package org.openmrs.module.epts.etl.conf.datasource;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import org.openmrs.module.epts.etl.conf.AbstractEtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.ChildTable;
import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.EtlTemplateInfo;
import org.openmrs.module.epts.etl.conf.PrimaryKey;
import org.openmrs.module.epts.etl.conf.interfaces.ConditionalEtlElement;
import org.openmrs.module.epts.etl.conf.interfaces.EtlAdditionalDataSource;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataSource;
import org.openmrs.module.epts.etl.conf.interfaces.EtlSrcConf;
import org.openmrs.module.epts.etl.conf.interfaces.EtlTransformTarget;
import org.openmrs.module.epts.etl.conf.interfaces.ParentTable;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.conf.types.DbmsType;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.conf.types.RelationshipResolutionStrategy;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;
import org.openmrs.module.epts.etl.controller.conf.tablemapping.FieldsMapping;
import org.openmrs.module.epts.etl.databasemodelgeneration.model.DatabaseModelGenerationContext;
import org.openmrs.module.epts.etl.etl.processor.EtlProcessor;
import org.openmrs.module.epts.etl.etl.processor.transformer.FieldTransformingInfo;
import org.openmrs.module.epts.etl.exceptions.DatabaseResourceDoesNotExists;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.exceptions.InvalidDataSourceOnFieldDefifitionException;
import org.openmrs.module.epts.etl.exceptions.MissingParameterOnEtlTransformationException;
import org.openmrs.module.epts.etl.exceptions.PojoNotFoundException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.pojo.generic.DatabaseObjectLoaderHelper;
import org.openmrs.module.epts.etl.model.pojo.generic.EtlObjectConfiguration;
import org.openmrs.module.epts.etl.model.pojo.generic.GenericDatabaseObject;
import org.openmrs.module.epts.etl.utilities.DatabaseEntityPOJOGenerator;
import org.openmrs.module.epts.etl.utilities.db.SQLUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * Represents a query configuration. A qu ery is used on data mapping between
 * source and destination table
 */
public class QueryDataSourceConfig extends AbstractEtlDataConfiguration
		implements EtlObjectConfiguration, EtlAdditionalDataSource, EtlSrcConf, ConditionalEtlElement {

	private ConnectorResourceConfiguration resource;

	private transient ConnectorResource resolvedResource;

	@Override
	public ConnectorResourceConfiguration getResource() {
		return resource;
	}

	@Override
	public void setResource(ConnectorResourceConfiguration resource) {
		this.resource = resource;
	}

	@Override
	@JsonIgnore
	public ConnectorResource getResolvedResource() {
		return resolvedResource;
	}

	@Override
	@JsonIgnore
	public void setResolvedResource(ConnectorResource resolvedResource) {
		this.resolvedResource = resolvedResource;
	}

	private final String stringLock = new String("LOCK_STRING");

	private String name;

	private String query;

	private String script;

	private List<Field> fields;

	private Boolean fullLoaded;

	private PrimaryDataSourceConfiguration relatedPrimaryDataSource;

	private Class<? extends EtlDatabaseObject> etlRecordClass;

	private Boolean required;

	private DatabaseObjectLoaderHelper loadHealper;

	private PreparedQuery defaultPreparedQuery;

	private EtlTemplateInfo template;

	private Boolean doNotLoadFields;

	private RelationshipResolutionStrategy relationshipResolutionStrategy;
	private ActionOnEtlIssue onMultipleSrcObjectsFound;

	private String applyCondition;

	private EtlConfiguration relatedEtlConfiguration;

	private List<String> excludedFieldsFromObjectDesc;

	public QueryDataSourceConfig() {
		this.loadHealper = new DatabaseObjectLoaderHelper(this);

		this.relationshipResolutionStrategy = RelationshipResolutionStrategy.RESOLVE;
	}

	public QueryDataSourceConfig(String query, PrimaryDataSourceConfiguration relatedPrimaryDataSource) {
		this();

		setRelatedPrimaryDataSource(relatedPrimaryDataSource);

		setQuery(query);
	}

	@Override
	public List<String> getExcludedFieldsFromObjectDesc() {
		return this.excludedFieldsFromObjectDesc;
	}

	public void setExcludedFieldsFromObjectDesc(List<String> excludedFieldsFromObjectDesc) {
		this.excludedFieldsFromObjectDesc = excludedFieldsFromObjectDesc;
	}

	public ActionOnEtlIssue getOnMultipleSrcObjectsFound() {
		return onMultipleSrcObjectsFound;
	}

	public void setOnMultipleSrcObjectsFound(ActionOnEtlIssue onMultipleSrcObjectsFound) {
		this.onMultipleSrcObjectsFound = onMultipleSrcObjectsFound;
	}

	@Override
	public ActionOnEtlIssue onMultipleSrcObjectsFound() {
		return this.onMultipleSrcObjectsFound != null ? this.onMultipleSrcObjectsFound
				: EtlAdditionalDataSource.super.onMultipleSrcObjectsFound();
	}

	public RelationshipResolutionStrategy getRelationshipResolutionStrategy() {
		return relationshipResolutionStrategy;
	}

	public void setRelationshipResolutionStrategy(RelationshipResolutionStrategy relationshipResolutionStrategy) {
		this.relationshipResolutionStrategy = relationshipResolutionStrategy;
	}

	public RelationshipResolutionStrategy relationshipResolutionStrategy() {
		return this.relationshipResolutionStrategy;
	}

	public Boolean isDoNotLoadFields() {
		return isTrue(doNotLoadFields) || (this.hasFields() && isFullLoaded());
	}

	public void setDoNotLoadFields(Boolean doNotLoadFields) {
		this.doNotLoadFields = doNotLoadFields;
	}

	@Override
	public EtlTemplateInfo getTemplate() {
		return template;
	}

	@Override
	public void setTemplate(EtlTemplateInfo template) {
		this.template = template;
	}

	@Override
	public DatabaseObjectLoaderHelper getLoadHealper() {
		return this.loadHealper;
	}

	public void setLoadHealper(DatabaseObjectLoaderHelper loadHealper) {
		this.loadHealper = loadHealper;
	}

	@Override
	public Boolean isRequired() {
		return isTrue(this.required);
	}

	public void setRequired(Boolean required) {
		this.required = required;
	}

	@Override
	public PrimaryDataSourceConfiguration getRelatedPrimaryDataSource() {
		return relatedPrimaryDataSource;
	}

	@Override
	public void setRelatedPrimaryDataSource(PrimaryDataSourceConfiguration primaryDataSource) {
		this.relatedPrimaryDataSource = primaryDataSource;

		if (primaryDataSource != null && primaryDataSource.getEtlSide() != null) {
			setEtlSide(primaryDataSource.getEtlSide());
		}
	}

	public String getScript() {
		return script;
	}

	public void setScript(String script) {
		this.script = script;
	}

	public List<Field> getFields() {
		return fields;
	}

	public void setFields(List<Field> fields) {
		this.fields = fields;
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getQuery() {

		if (!utilities.stringHasValue(this.query) && utilities.stringHasValue(this.getScript())) {
			loadQueryFromFile();
		}

		if (!utilities.stringHasValue(this.query)) {
			throw new ForbiddenOperationException("No query was defined!");
		}

		return utilities.removeNewline(this.query);
	}

	private void loadQueryFromFile() {
		String pathToScript = getRelatedEtlConf().getSqlScriptsDirectory().getAbsolutePath() + File.separator
				+ this.script;

		try {

			String query = new String(Files.readAllBytes(Paths.get(pathToScript)));

			query = EtlDataConfiguration.resolvePlaceholders(query, null, retrieveAllAvailableTemplateParameters(),
					false);

			this.setQuery(query);

		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}

	public void setQuery(String query) {
		this.query = query;
	}

	public Boolean isFullLoaded() {
		return isTrue(fullLoaded);
	}

	@Override
	public void fullLoad() throws DBException {
		OpenConnection conn = this.openConnection(this);

		try {
			this.fullLoad(conn);

			conn.markAsSuccessifullyTerminated();
		} finally {
			conn.finalizeConnection(this);
		}
	}

	public PreparedQuery getDefaultPreparedQuery() {
		return defaultPreparedQuery;
	}

	public void setDefaultPreparedQuery(PreparedQuery defaultPreparedQuery) {
		this.defaultPreparedQuery = defaultPreparedQuery;
	}

	@Override
	public synchronized void fullLoad(Connection conn) throws DBException {
		PreparedQuery query;

		try {

			this.debug("Initializing full loading of QueryDataSourceConfig [" + this.getDesc() + "]");

			query = PreparedQuery.prepare(this, getRelatedEtlConf(), null, true,
					DbmsType.determineFromConnection(conn));

			this.trace("Determining fields for query...");

			PreparedQueryInfo pq = query.generatePreparedQuery(this.getRelatedEtlConf(), this.getQuery(), conn);

			setFields(SQLUtilities.determineFieldsFromQuery(pq.getPreparedQuery(), pq.extractParametersValueToArray(),
					conn));

			this.debug("QueryDataSourceConfig [" + this.getDesc() + "] full loaded!");

			try {
				this.setEtlRecordClass(this.generateEtlRecordClass(requireEtlSide()));
			} catch (PojoNotFoundException e) {
			}

			this.fullLoaded = true;
		} catch (ForbiddenOperationException | InvalidDataSourceOnFieldDefifitionException
				| MissingParameterOnEtlTransformationException | DBException e) {
			// Mean that there are missing parameters. Lets try to load the minimal
			// information of fields
			// Note that we are not marking the record as fullLoaded as there will be
			// missing information on fields

			setFields(SQLUtilities.determineFieldsFromQuery(this.getQuery()));
		}

	}

	@Override
	public void prepare(List<EtlDatabaseObject> avaliableSrcObjects, Connection conn) throws DBException {

		if (isPrepared()) {
			return;
		}

		this.trace("Starting Preparation of QueryDataSourceConfig: " + this.getDesc());

		synchronized (stringLock) {

			if (isPrepared()) {
				return;
			}

			this.trace("Preparing QueryDataSourceConfig: " + this.getDesc());

			PreparedQuery query = PreparedQuery.prepare(this,
					EtlDataSource.extractDataSourceFromObjects(avaliableSrcObjects), getRelatedEtlConf(),
					DbmsType.determineFromConnection(conn));

			if (!isDoNotLoadFields()) {

				PreparedQueryInfo pq = query.generatePreparedQuery(this.getRelatedEtlConf(), null, null, null,
						avaliableSrcObjects, conn);

				Object[] params = pq.extractParametersValueToArray();

				try {
					setFields(SQLUtilities.determineFieldsFromQuery(pq.getPreparedQuery(), params, conn));
				} catch (DBException e) {
					err("Error computing QueryDataSourceConfig\n\t{}", this.getDesc());

					throw new DBException("Error computing QueryDataSourceConfig " + this.getDesc(), e);
				}
			}

			this.fullLoaded = true;

			this.defaultPreparedQuery = query;

			this.trace("QueryDataSourceConfig Prepared: " + this.getDesc());
		}
	}

	@JsonIgnore
	@Override
	public Class<? extends EtlDatabaseObject> getEtlRecordClass() throws ForbiddenOperationException {
		return this.etlRecordClass;
	}

	public EtlConfiguration getRelatedEtlConf() {
		return this.relatedEtlConfiguration != null ? this.relatedEtlConfiguration
				: this.relatedPrimaryDataSource != null ? this.relatedPrimaryDataSource.getRelatedEtlConf() : null;
	}

	@JsonIgnore
	public Boolean existsSyncRecordClass(EtlSide side) {

		try {
			return generateEtlRecordClass(side) != null;
		} catch (ForbiddenOperationException e) {

			return false_();
		}
	}

	public void setEtlRecordClass(Class<? extends EtlDatabaseObject> syncRecordClass) {
		this.etlRecordClass = syncRecordClass;
	}

	@JsonIgnore
	@Override
	public String getClassPackage(EtlSide side) {
		return EtlAdditionalDataSource.super.getClassPackage(side) + "._query_result";
	}

	@JsonIgnore
	@Override
	public String getClassPackage(DatabaseModelGenerationContext context) {
		return EtlAdditionalDataSource.super.getClassPackage(context) + "._query_result";
	}

	@JsonIgnore
	@Override
	public String generateFullClassName(EtlSide side) {
		String rootPackageName = "org.openmrs.module.epts.etl.model.pojo";

		String packageName = getClassPackage(side);

		String fullPackageName = utilities.concatStringsWithSeparator(rootPackageName, packageName, ".");

		return utilities.concatStringsWithSeparator(fullPackageName, generateClassName(), ".");
	}

	@Override
	public Class<? extends EtlDatabaseObject> generateEtlRecordClass(EtlSide side) throws ForbiddenOperationException {

		try {
			return EtlAdditionalDataSource.super.generateEtlRecordClass(side);
		} catch (PojoNotFoundException e) {

			if (this.name != null) {
				throw e;
			}

			this.setEtlRecordClass(GenericDatabaseObject.class);

			return this.getEtlRecordClass();
		}
	}

	@JsonIgnore
	public String generateFullPackageName(EtlSide side) {
		String rootPackageName = "org.openmrs.module.epts.etl.model.pojo";

		String packageName = getClassPackage(side);

		String fullPackageName = utilities.concatStringsWithSeparator(rootPackageName, packageName, ".");

		return fullPackageName;
	}

	public void generateRelatedPojoClass(EtlSide connInfo, Boolean fullClass) {

		try {

			if (fullClass) {
				this.etlRecordClass = DatabaseEntityPOJOGenerator.generate(this, connInfo);
			} else {
				this.etlRecordClass = DatabaseEntityPOJOGenerator.generateSkeleton(this, connInfo);
			}
		} catch (ClassNotFoundException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		} catch (IOException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		} catch (SQLException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		}
	}

	public void generateSkeletonRecordClass(EtlSide side) {

		try {
			this.etlRecordClass = DatabaseEntityPOJOGenerator.generateSkeleton(this, side);
		} catch (ClassNotFoundException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		} catch (IOException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		} catch (SQLException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		}
	}

	@JsonIgnore
	@Override
	public String generateClassName() {
		return generateClassName(this.name + "_query_result");
	}

	private String generateClassName(String tableName) {
		String[] nameParts = tableName.split("_");

		String className = utilities.capitalize(nameParts[0]);

		for (int i = 1; i < nameParts.length; i++) {
			className += utilities.capitalize(nameParts[i]);
		}

		return className + "VO";
	}

	@Override
	public EtlDataConfiguration getParentConf() {
		return this.relatedPrimaryDataSource;
	}

	@Override
	public File getPOJOSourceFilesDirectory() {
		return getRelatedEtlConf().getPOJOSourceFilesDirectory();
	}

	@Override
	public String getObjectName() {
		return this.name;
	}

	@Override
	public PrimaryKey getPrimaryKey() {
		return null;
	}

	@Override
	public String getSharePkWith() {
		return null;
	}

	@Override
	public Boolean hasPK() {
		return Boolean.FALSE;
	}

	@Override
	public Boolean isMetadata() {
		return Boolean.FALSE;
	}

	@Override
	public File getPOJOCopiledFilesDirectory() {
		return getRelatedEtlConf().getPOJOCompiledFilesDirectory();
	}

	@Override
	public List<File> getClassPath() {
		return getRelatedEtlConf().getClassPathAsFiles();
	}

	@Override
	public Boolean isDestinationInstallationType() {
		return Boolean.FALSE;
	}

	@Override
	public EtlDatabaseObject loadRelatedSrcObject(EtlProcessor processor, EtlDatabaseObject srcObject,
			EtlDatabaseObject dstObject, List<EtlDatabaseObject> avaliableSrcObjects, ConnectorRecordReader<?> reader)
			throws DBException {
		Connection srcConn = reader.unwrap(Connection.class);

		this.trace("Loading related Src Objects for Query DataSource: " + this.getDesc());

		if (avaliableSrcObjects != null) {

			if (!this.shouldBeProcessed(srcObject, new LinkedHashSet<>(avaliableSrcObjects), reader, null)) {
				return null;
			}
		}

		if (!isPrepared()) {
			this.prepare(avaliableSrcObjects, srcConn);
		}

		List<EtlDatabaseObject> list = this.getDefaultPreparedQuery().query(this.getRelatedEtlConf(), processor,
				srcObject, dstObject, avaliableSrcObjects, srcConn);

		if (utilities.listHasNoElement(list)) {
			return null;
		} else if (utilities.arrayHasMoreThanOneElements(list) && onMultipleSrcObjectsFound().abort()) {
			List<EtlDatabaseObject> objs = new ArrayList<>();

			objs.add(srcObject);

			if (utilities.listHasElement(avaliableSrcObjects)) {
				objs.addAll(avaliableSrcObjects);
			}

			PreparedQueryInfo pq = this.getDefaultPreparedQuery().generatePreparedQuery(this.getRelatedEtlConf(),
					processor, srcObject, dstObject, avaliableSrcObjects, this.getQuery(), srcConn);

			this.err("The query datasource {} returned more than one src objects. ", pq);

			throw new ForbiddenOperationException(
					"The query datasource" + pq + " returned more than one src objects for src objects: " + objs);
		}

		EtlDatabaseObject result = this.onMultipleSrcObjectsFound().useLast() ? list.get(list.size() - 1) : list.get(0);

		if (relationshipResolutionStrategy.skip()) {

			for (Field f : result.getFields()) {
				FieldsMapping tf = FieldsMapping.fastCreate((EtlTransformTarget) dstObject.getRelatedConfiguration(),
						f.getName(), f.getName(), true, srcConn);
				tf.setRelationshipResolutionStrategy(RelationshipResolutionStrategy.SKIP);

				f.setTransformingInfo(new FieldTransformingInfo(tf, result.getFieldValue(f.getName()), this));
			}
		}

		return result;
	}

	public boolean hasName() {
		return utilities.stringHasValue(this.getName());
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
	public Boolean hasDateFields() {

		for (Field t : this.fields) {

			if (t.hasDataType() && t.isDateField()) {
				return true;
			}
		}

		return false;
	}

	@Override
	public List<Field> cloneFields(EtlDatabaseObject originalObject) {
		List<Field> clonedFields = new ArrayList<>();

		if (utilities.listHasElement(this.fields)) {

			for (Field field : this.fields) {
				clonedFields.add(field.createACopy());
			}
		}

		return clonedFields;
	}

	@Override
	public String getAlias() {
		return getName();
	}

	@Override
	public Boolean hasPK(Connection conn) {
		return Boolean.FALSE;
	}

	@Override
	public DBConnectionInfo getRelatedConnInfo() {
		return EtlAdditionalDataSource.super.getRelatedConnInfo();
	}

	@Override
	public String generateSelectFromQuery() {
		return null;
	}

	@Override
	public Boolean isMustLoadChildrenInfo() {
		return false_();
	}

	public static QueryDataSourceConfig fastCreate(String query,
			PrimaryDataSourceConfiguration relatedPrimaryDataSource) {
		QueryDataSourceConfig q = new QueryDataSourceConfig(query, relatedPrimaryDataSource);

		q.setDynamicElements(relatedPrimaryDataSource.getDynamicElements());

		return q;
	}

	@Override
	public String toString() {
		return "Query " + getName() + "\nQuery\n--------------------\n" + getQuery() + "\n--------------------";
	}

	public String getDesc() {
		return this.hasName() ? this.getName() : this.getQuery();
	}

	@Override
	public TableConfiguration findFullConfiguredConfInAllRelatedTable(String fullTableName, List<Integer> a) {
		return null;
	}

	public static List<QueryDataSourceConfig> cloneAll(List<QueryDataSourceConfig> allToCloneFrom,
			PrimaryDataSourceConfiguration relatedPrimaryDataSource, Connection conn) throws DBException {

		List<QueryDataSourceConfig> allCloned = null;

		if (utilities.listHasElement(allToCloneFrom)) {
			allCloned = new ArrayList<>(allToCloneFrom.size());

			for (QueryDataSourceConfig aux : allToCloneFrom) {
				QueryDataSourceConfig cloned = new QueryDataSourceConfig();
				cloned.clone(aux, relatedPrimaryDataSource, conn);

				allCloned.add(cloned);
			}
		}

		return allCloned;
	}

	public void clone(QueryDataSourceConfig toCloneFrom, PrimaryDataSourceConfiguration relatedPrimaryDataSource,
			Connection conn) throws DBException {
		this.setName(toCloneFrom.getName());
		this.setQuery(toCloneFrom.getQuery());
		this.setScript(toCloneFrom.getScript());
		this.setRelatedPrimaryDataSource(relatedPrimaryDataSource);
		this.setRequired(toCloneFrom.isRequired());
		this.setResource(toCloneFrom.getResource() == null ? null : toCloneFrom.getResource().copy());
	}

	public void tryToFillParams(EtlDatabaseObject schemaInfoSrc) {
		this.setQuery(SQLUtilities.tryToReplaceParamsInQuery(this.getQuery(), schemaInfoSrc));
	}

	public static void tryToReplacePlaceholders(List<QueryDataSourceConfig> extraQueryDataSource,
			EtlDatabaseObject schemaInfoSrc) {

		if (utilities.listHasElement(extraQueryDataSource)) {

			for (QueryDataSourceConfig a : extraQueryDataSource) {
				a.tryToReplacePlaceholders(schemaInfoSrc);
			}
		}

	}

	@Override
	public void tryToReplacePlaceholders(EtlDatabaseObject schemaInfoSrc) {
		setName(utilities.tryToReplacePlaceholders(this.getName(), schemaInfoSrc));
		setQuery(utilities.tryToReplacePlaceholders(getQuery(), schemaInfoSrc));
		setScript(utilities.tryToReplacePlaceholders(this.getScript(), schemaInfoSrc));
	}

	@Override
	public ActionOnEtlIssue getGeneralBehaviourOnEtlException() {
		return relatedPrimaryDataSource != null ? relatedPrimaryDataSource.getGeneralBehaviourOnEtlException()
				: getRelatedEtlConf().getGeneralBehaviourOnEtlException();
	}

	@Override
	public void tryToLoadSchemaInfo(EtlDatabaseObject schemaInfoSrc, Connection conn)
			throws DBException, ForbiddenOperationException, DatabaseResourceDoesNotExists {
	}

	@Override
	public void setParentConf(EtlDataConfiguration relatedParent) {

		if (!(relatedParent instanceof PrimaryDataSourceConfiguration)) {
			throw new ForbiddenOperationException("QueryDataSourceConfig parent must be a primary data source");
		}
		this.relatedPrimaryDataSource = (PrimaryDataSourceConfiguration) relatedParent;
	}

	@Override
	public Map<String, Object> retrieveAllAvailableTemplateParameters() {
		return EtlAdditionalDataSource.super.retrieveAllAvailableTemplateParameters();
	}

	@Override
	public String getCondition() {
		return this.applyCondition;
	}

	public String getApplyCondition() {
		return applyCondition;
	}

	public void setApplyCondition(String applyCondition) {
		this.applyCondition = applyCondition;
	}

	public void setRelatedEtlConf(EtlConfiguration relatedEtlConfiguration) {
		this.relatedEtlConfiguration = relatedEtlConfiguration;
	}

	@Override
	public TableConfiguration retrieveRelatedTableConf() {
		return null;
	}

	@Override
	public List<String> getIgnorableFields() {
		return null;
	}
}
