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

		this.setRelatedPrimaryDataSource(relatedPrimaryDataSource);

		this.setQuery(query);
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
	@JsonIgnore
	public ConnectorResource getResolvedResource() {
		return this.resolvedResource;
	}

	@Override
	@JsonIgnore
	public void setResolvedResource(ConnectorResource resolvedResource) {
		this.resolvedResource = resolvedResource;
	}

	public String getName() {
		return this.name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public String getQuery() {

		if (!utilities.stringHasValue(this.query) && utilities.stringHasValue(this.getScript())) {
			this.loadQueryFromFile();
		}

		if (!utilities.stringHasValue(this.query)) {
			throw new ForbiddenOperationException("No query was defined!");
		}

		return utilities.removeNewline(this.query);
	}

	public void setQuery(String query) {
		this.query = query;
	}

	public String getScript() {
		return this.script;
	}

	public void setScript(String script) {
		this.script = script;
	}

	public List<Field> getFields() {
		return this.fields;
	}

	public void setFields(List<Field> fields) {
		this.fields = fields;
	}

	public Boolean isFullLoaded() {
		return isTrue(this.fullLoaded);
	}

	@Override
	public PrimaryDataSourceConfiguration getRelatedPrimaryDataSource() {
		return this.relatedPrimaryDataSource;
	}

	@Override
	public void setRelatedPrimaryDataSource(PrimaryDataSourceConfiguration primaryDataSource) {
		this.relatedPrimaryDataSource = primaryDataSource;

		if (primaryDataSource != null && primaryDataSource.getEtlSide() != null) {
			super.setEtlSide(primaryDataSource.getEtlSide());
		}
	}

	@JsonIgnore
	@Override
	public Class<? extends EtlDatabaseObject> getEtlRecordClass() throws ForbiddenOperationException {
		return this.etlRecordClass;
	}

	public void setEtlRecordClass(Class<? extends EtlDatabaseObject> syncRecordClass) {
		this.etlRecordClass = syncRecordClass;
	}

	@Override
	public Boolean isRequired() {
		return isTrue(this.required);
	}

	public void setRequired(Boolean required) {
		this.required = required;
	}

	@Override
	public DatabaseObjectLoaderHelper getLoadHealper() {
		return this.loadHealper;
	}

	public void setLoadHealper(DatabaseObjectLoaderHelper loadHealper) {
		this.loadHealper = loadHealper;
	}

	public PreparedQuery getDefaultPreparedQuery() {
		return this.defaultPreparedQuery;
	}

	public void setDefaultPreparedQuery(PreparedQuery defaultPreparedQuery) {
		this.defaultPreparedQuery = defaultPreparedQuery;
	}

	@Override
	public EtlTemplateInfo getTemplate() {
		return this.template;
	}

	@Override
	public void setTemplate(EtlTemplateInfo template) {
		this.template = template;
	}

	public Boolean isDoNotLoadFields() {
		return isTrue(this.doNotLoadFields) || (this.hasFields() && this.isFullLoaded());
	}

	public void setDoNotLoadFields(Boolean doNotLoadFields) {
		this.doNotLoadFields = doNotLoadFields;
	}

	public RelationshipResolutionStrategy getRelationshipResolutionStrategy() {
		return this.relationshipResolutionStrategy;
	}

	public void setRelationshipResolutionStrategy(RelationshipResolutionStrategy relationshipResolutionStrategy) {
		this.relationshipResolutionStrategy = relationshipResolutionStrategy;
	}

	public ActionOnEtlIssue getOnMultipleSrcObjectsFound() {
		return this.onMultipleSrcObjectsFound;
	}

	public void setOnMultipleSrcObjectsFound(ActionOnEtlIssue onMultipleSrcObjectsFound) {
		this.onMultipleSrcObjectsFound = onMultipleSrcObjectsFound;
	}

	public String getApplyCondition() {
		return this.applyCondition;
	}

	public void setApplyCondition(String applyCondition) {
		this.applyCondition = applyCondition;
	}

	@Override
	public List<String> getExcludedFieldsFromObjectDesc() {
		return this.excludedFieldsFromObjectDesc;
	}

	public void setExcludedFieldsFromObjectDesc(List<String> excludedFieldsFromObjectDesc) {
		this.excludedFieldsFromObjectDesc = excludedFieldsFromObjectDesc;
	}

	public EtlConfiguration getRelatedEtlConf() {
		return this.relatedEtlConfiguration != null ? this.relatedEtlConfiguration
				: this.relatedPrimaryDataSource != null ? this.relatedPrimaryDataSource.getRelatedEtlConf() : null;
	}

	public void setRelatedEtlConf(EtlConfiguration relatedEtlConfiguration) {
		this.relatedEtlConfiguration = relatedEtlConfiguration;
	}

	@Override
	public EtlDataConfiguration getParentConf() {
		return this.relatedPrimaryDataSource;
	}

	@Override
	public File getPOJOSourceFilesDirectory() {
		return this.getRelatedEtlConf().getPOJOSourceFilesDirectory();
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
	public Boolean isMetadata() {
		return Boolean.FALSE;
	}

	@Override
	public File getPOJOCopiledFilesDirectory() {
		return this.getRelatedEtlConf().getPOJOCompiledFilesDirectory();
	}

	@Override
	public List<File> getClassPath() {
		return this.getRelatedEtlConf().getClassPathAsFiles();
	}

	@Override
	public Boolean isDestinationInstallationType() {
		return Boolean.FALSE;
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
	public String getAlias() {
		return this.getName();
	}

	@Override
	public DBConnectionInfo getRelatedConnInfo() {
		return EtlAdditionalDataSource.super.getRelatedConnInfo();
	}

	@Override
	public Boolean isMustLoadChildrenInfo() {
		return false_();
	}

	public String getDesc() {
		return this.hasName() ? this.getName() : this.getQuery();
	}

	@Override
	public ActionOnEtlIssue getGeneralBehaviourOnEtlException() {
		return this.relatedPrimaryDataSource != null ? this.relatedPrimaryDataSource.getGeneralBehaviourOnEtlException()
				: this.getRelatedEtlConf().getGeneralBehaviourOnEtlException();
	}

	@Override
	public String getCondition() {
		return this.applyCondition;
	}

	@Override
	public List<String> getIgnorableFields() {
		return null;
	}

	@Override
	public ActionOnEtlIssue onMultipleSrcObjectsFound() {
		return this.onMultipleSrcObjectsFound != null ? this.onMultipleSrcObjectsFound
				: EtlAdditionalDataSource.super.onMultipleSrcObjectsFound();
	}

	public RelationshipResolutionStrategy relationshipResolutionStrategy() {
		return this.relationshipResolutionStrategy;
	}

	private void loadQueryFromFile() {
		String pathToScript = this.getRelatedEtlConf().getSqlScriptsDirectory().getAbsolutePath() + File.separator
				+ this.script;

		try {

			String query = new String(Files.readAllBytes(Paths.get(pathToScript)));

			query = EtlDataConfiguration.resolvePlaceholders(query, null, this.retrieveAllAvailableTemplateParameters(),
					false);

			this.setQuery(query);

		} catch (IOException e) {
			throw new RuntimeException(e);
		}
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

	@Override
	public synchronized void fullLoad(Connection conn) throws DBException {
		PreparedQuery query;

		try {

			PreparedQueryInfo pq;

			this.debug("Initializing full loading of QueryDataSourceConfig [" + this.getDesc() + "]");

			query = PreparedQuery.prepare(this, this.getRelatedEtlConf(), null, true,
					DbmsType.determineFromConnection(conn));

			this.trace("Determining fields for query...");

			pq = query.generatePreparedQuery(this.getRelatedEtlConf(), this.getQuery(), conn);

			this.setFields(SQLUtilities.determineFieldsFromQuery(pq.getPreparedQuery(),
					pq.extractParametersValueToArray(), conn));

			this.debug("QueryDataSourceConfig [" + this.getDesc() + "] full loaded!");

			try {
				this.setEtlRecordClass(this.generateEtlRecordClass(this.requireEtlSide()));
			} catch (PojoNotFoundException e) {
			}

			this.fullLoaded = true;
		} catch (ForbiddenOperationException | InvalidDataSourceOnFieldDefifitionException
				| MissingParameterOnEtlTransformationException | DBException e) {
			// Mean that there are missing parameters. Lets try to load the minimal
			// information of fields
			// Note that we are not marking the record as fullLoaded as there will be
			// missing information on fields

			this.setFields(SQLUtilities.determineFieldsFromQuery(this.getQuery()));
		}

	}

	@Override
	public void prepare(List<EtlDatabaseObject> avaliableSrcObjects, Connection conn) throws DBException {

		if (this.isPrepared()) {
			return;
		}

		this.trace("Starting Preparation of QueryDataSourceConfig: " + this.getDesc());

		synchronized (this.stringLock) {

			PreparedQuery query;

			if (this.isPrepared()) {
				return;
			}

			this.trace("Preparing QueryDataSourceConfig: " + this.getDesc());

			query = PreparedQuery.prepare(this, EtlDataSource.extractDataSourceFromObjects(avaliableSrcObjects),
					this.getRelatedEtlConf(), DbmsType.determineFromConnection(conn));

			if (!this.isDoNotLoadFields()) {

				PreparedQueryInfo pq = query.generatePreparedQuery(this.getRelatedEtlConf(), null, null, null,
						avaliableSrcObjects, conn);

				Object[] params = pq.extractParametersValueToArray();

				try {
					this.setFields(SQLUtilities.determineFieldsFromQuery(pq.getPreparedQuery(), params, conn));
				} catch (DBException e) {
					super.err("Error computing QueryDataSourceConfig\n\t{}", this.getDesc());

					throw new DBException("Error computing QueryDataSourceConfig " + this.getDesc(), e);
				}
			}

			this.fullLoaded = true;

			this.defaultPreparedQuery = query;

			this.trace("QueryDataSourceConfig Prepared: " + this.getDesc());
		}
	}

	@JsonIgnore
	public Boolean existsSyncRecordClass(EtlSide side) {

		try {
			return this.generateEtlRecordClass(side) != null;
		} catch (ForbiddenOperationException e) {

			return false_();
		}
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

		String packageName = this.getClassPackage(side);

		String fullPackageName = utilities.concatStringsWithSeparator(rootPackageName, packageName, ".");

		return utilities.concatStringsWithSeparator(fullPackageName, this.generateClassName(), ".");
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

		String packageName = this.getClassPackage(side);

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
		return this.generateClassName(this.name + "_query_result");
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
	public Boolean hasPK() {
		return Boolean.FALSE;
	}

	@Override
	public EtlDatabaseObject loadRelatedSrcObject(EtlProcessor processor, EtlDatabaseObject srcObject,
			EtlDatabaseObject dstObject, List<EtlDatabaseObject> avaliableSrcObjects, ConnectorRecordReader<?> reader)
			throws DBException {
		Connection srcConn = reader.unwrap(Connection.class);
		List<EtlDatabaseObject> list;
		EtlDatabaseObject result;

		this.trace("Loading related Src Objects for Query DataSource: " + this.getDesc());

		if (avaliableSrcObjects != null) {

			if (!this.shouldBeProcessed(srcObject, new LinkedHashSet<>(avaliableSrcObjects), reader, null)) {
				return null;
			}
		}

		if (!this.isPrepared()) {
			this.prepare(avaliableSrcObjects, srcConn);
		}

		list = this.getDefaultPreparedQuery().query(this.getRelatedEtlConf(), processor, srcObject, dstObject,
				avaliableSrcObjects, srcConn);

		if (utilities.listHasNoElement(list)) {
			return null;
		} else if (utilities.arrayHasMoreThanOneElements(list) && this.onMultipleSrcObjectsFound().abort()) {
			List<EtlDatabaseObject> objs = new ArrayList<>();
			PreparedQueryInfo pq;

			objs.add(srcObject);

			if (utilities.listHasElement(avaliableSrcObjects)) {
				objs.addAll(avaliableSrcObjects);
			}

			pq = this.getDefaultPreparedQuery().generatePreparedQuery(this.getRelatedEtlConf(), processor, srcObject,
					dstObject, avaliableSrcObjects, this.getQuery(), srcConn);

			this.err("The query datasource {} returned more than one src objects. ", pq);

			throw new ForbiddenOperationException(
					"The query datasource" + pq + " returned more than one src objects for src objects: " + objs);
		}

		result = this.onMultipleSrcObjectsFound().useLast() ? list.get(list.size() - 1) : list.get(0);

		if (this.relationshipResolutionStrategy.skip()) {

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
	public Boolean hasPK(Connection conn) {
		return Boolean.FALSE;
	}

	@Override
	public String generateSelectFromQuery() {
		return null;
	}

	@Override
	public String toString() {
		return "Query " + this.getName() + "\nQuery\n--------------------\n" + this.getQuery()
				+ "\n--------------------";
	}

	@Override
	public TableConfiguration findFullConfiguredConfInAllRelatedTable(String fullTableName, List<Integer> a) {
		return null;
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

	@Override
	public void tryToReplacePlaceholders(EtlDatabaseObject schemaInfoSrc) {
		this.setName(utilities.tryToReplacePlaceholders(this.getName(), schemaInfoSrc));
		this.setQuery(utilities.tryToReplacePlaceholders(this.getQuery(), schemaInfoSrc));
		this.setScript(utilities.tryToReplacePlaceholders(this.getScript(), schemaInfoSrc));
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
	public TableConfiguration retrieveRelatedTableConf() {
		return null;
	}

	public static QueryDataSourceConfig fastCreate(String query,
			PrimaryDataSourceConfiguration relatedPrimaryDataSource) {
		QueryDataSourceConfig q = new QueryDataSourceConfig(query, relatedPrimaryDataSource);

		q.setDynamicElements(relatedPrimaryDataSource.getDynamicElements());

		return q;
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

	public static void tryToReplacePlaceholders(List<QueryDataSourceConfig> extraQueryDataSource,
			EtlDatabaseObject schemaInfoSrc) {

		if (utilities.listHasElement(extraQueryDataSource)) {

			for (QueryDataSourceConfig a : extraQueryDataSource) {
				a.tryToReplacePlaceholders(schemaInfoSrc);
			}
		}

	}
}
