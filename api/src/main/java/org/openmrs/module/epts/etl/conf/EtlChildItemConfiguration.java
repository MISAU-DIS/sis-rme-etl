package org.openmrs.module.epts.etl.conf;

import java.sql.Connection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.openmrs.module.epts.etl.conf.datasource.EtlSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.JdbcTablePrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataSource;
import org.openmrs.module.epts.etl.conf.interfaces.EtlTransformTarget;
import org.openmrs.module.epts.etl.conf.interfaces.ParentTable;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.conf.types.FieldMappingResolutionStrategy;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;
import org.openmrs.module.epts.etl.controller.conf.tablemapping.FieldsMapping;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.pojo.generic.DatabaseObjectLoaderHelper;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

import com.fasterxml.jackson.annotation.JsonIgnore;

public class EtlChildItemConfiguration extends EtlItemConfiguration implements EtlTransformTarget {

	private final Object LOCK = new Object();

	private EtlItemConfiguration parentItemConf;

	private String applyCondition;

	private EtlDestinationConfiguration relatedParentDstConf;

	private String relatedParentDstConfName;

	private List<String> prefferredDataSource;

	private List<EtlDataSource> allAvaliableDataSource;

	private List<EtlDataSource> allNotPrefferredDataSource;

	private List<EtlDataSource> allPrefferredDataSource;

	private Boolean loadedDataSourceInfo;

	private transient Boolean sourceInheritedFromParent;

	private transient Boolean reusesParentRecord;

	public EtlItemConfiguration getParentItemConf() {
		return this.parentItemConf;
	}

	public void setParentItemConf(EtlItemConfiguration parentItemConf) {
		this.parentItemConf = parentItemConf;
	}

	public String getApplyCondition() {
		return this.applyCondition;
	}

	public void setApplyCondition(String applyCondition) {
		this.applyCondition = applyCondition;
	}

	public EtlDestinationConfiguration getRelatedParentDstConf() {
		return this.relatedParentDstConf;
	}

	public void setRelatedParentDstConf(EtlDestinationConfiguration relatedParentDstConf) {
		this.relatedParentDstConf = relatedParentDstConf;
	}

	public String getRelatedParentDstConfName() {
		return this.relatedParentDstConfName;
	}

	public void setRelatedParentDstConfName(String relatedParentDstConfName) {
		this.relatedParentDstConfName = relatedParentDstConfName;
	}

	public List<String> getPrefferredDataSource() {
		return this.prefferredDataSource;
	}

	public void setPrefferredDataSource(List<String> prefferredDataSource) {
		this.prefferredDataSource = prefferredDataSource;
	}

	@Override
	public List<EtlDataSource> getAllAvaliableDataSource() {
		return this.allAvaliableDataSource;
	}

	@Override
	public void setAllAvaliableDataSource(List<EtlDataSource> allAvaliableDataSource) {
		this.allAvaliableDataSource = allAvaliableDataSource;
	}

	@Override
	public List<EtlDataSource> getAllNotPrefferredDataSource() {
		return this.allNotPrefferredDataSource;
	}

	@Override
	public void setAllNotPrefferredDataSource(List<EtlDataSource> allNotPrefferredDataSource) {
		this.allNotPrefferredDataSource = allNotPrefferredDataSource;
	}

	@Override
	public List<EtlDataSource> getAllPrefferredDataSource() {
		return this.allPrefferredDataSource;
	}

	@Override
	public void setAllPrefferredDataSource(List<EtlDataSource> allPrefferredDataSource) {
		this.allPrefferredDataSource = allPrefferredDataSource;
	}

	@Override
	public Boolean isLoadedDataSourceInfo() {
		return isTrue(this.loadedDataSourceInfo);
	}

	@Override
	public String getCondition() {
		return this.applyCondition();
	}

	@Override
	public String getObjectName() {
		throw new ForbiddenOperationException("Forbiden Method!");
	}

	@Override
	public <T extends Field> List<T> getFields() {
		throw new ForbiddenOperationException("Forbiden Method!");
	}

	@Override
	public UniqueKeyInfo getPrimaryKey() {
		return null;
	}

	@Override
	public String getSharePkWith() {
		throw new ForbiddenOperationException("Forbiden Method!");
	}

	@Override
	public Boolean isMetadata() {
		throw new ForbiddenOperationException("Forbiden Method!");
	}

	@Override
	public DBConnectionInfo getRelatedConnInfo() {
		throw new ForbiddenOperationException("Forbiden Method!");
	}

	@Override
	public void setEtlRecordClass(Class<? extends EtlDatabaseObject> syncRecordClass) {
		throw new ForbiddenOperationException("Forbiden Method!");
	}

	@Override
	public Boolean isDestinationInstallationType() {
		throw new ForbiddenOperationException("Forbiden Method!");
	}

	@Override
	public List<ParentTable> getParentRefInfo() {
		throw new ForbiddenOperationException("Forbiden Method!");
	}

	@Override
	public List<ChildTable> getChildRefInfo() {
		throw new ForbiddenOperationException("Forbiden Method!");
	}

	@Override
	public DatabaseObjectLoaderHelper getLoadHealper() {
		throw new ForbiddenOperationException("Forbiden Method!");
	}

	@Override
	public Boolean isMustLoadChildrenInfo() {
		throw new ForbiddenOperationException("Forbiden Method!");
	}

	@Override
	public String getAlias() {
		throw new ForbiddenOperationException("Forbiden Method!");
	}

	@Override
	public List<FieldsMapping> getAllMapping() {
		return null;
	}

	@Override
	public void setAllMapping(List<FieldsMapping> allMapping) {
	}

	@Override
	public void setMapping(List<FieldsMapping> mapping) {
	}

	@Override
	public Boolean isAutoIncrementId() {
		return false;
	}

	@Override
	public List<String> getExcludedFieldsFromObjectDesc() {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public ActionOnEtlIssue getIncompleteMappingBehavior() {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public ConnectorResourceConfiguration getResource() {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public void setResource(ConnectorResourceConfiguration resource) {
		// TODO Auto-generated method stub

	}

	@Override
	public void setResolvedResource(ConnectorResource resource) {
		// TODO Auto-generated method stub

	}

	@Override
	public List<String> getIgnorableFields() {
		return null;
	}

	@Override
	public String applyCondition() {
		return this.applyCondition;
	}

	@Override
	public Map<String, Object> retrieveAllAvailableTemplateParameters() {
		Map<String, Object> allParameters = new HashMap<>();

		Map<String, Object> superParams = super.retrieveAllAvailableTemplateParameters();
		Map<String, Object> parentParameters;

		if (superParams != null && !superParams.isEmpty()) {
			allParameters.putAll(superParams);
		}

		parentParameters = this.getParentItemConf().retrieveAllAvailableTemplateParameters();

		if (parentParameters != null && !parentParameters.isEmpty()) {

			for (Map.Entry<String, Object> entry : parentParameters.entrySet()) {
				allParameters.putIfAbsent(entry.getKey(), entry.getValue());
			}
		}

		return allParameters;
	}

	@Override
	public List<EtlDataSource> collectAllAvaliableDataSources(Connection conn) {
		List<EtlDataSource> ds = super.collectAllAvaliableDataSources(conn);
		EtlDestinationConfiguration parentDestination;
		List<EtlDataSource> inherited;

		if (!this.hasParentItemConf()) {
			return ds;
		}

		this.resolveRelatedParentDestination();
		parentDestination = this.getRelatedParentDstConf();

		if (parentDestination == null) {
			throw new ForbiddenOperationException(
					"Parent destination '" + this.getRelatedParentDstConfName() + "' was not found");
		}

		if (parentDestination.isDisabled()) {
			inherited = this.getParentItemConf().collectAllAvaliableDataSources(conn);
		} else {
			ds.add(parentDestination);
			inherited = parentDestination.getAllAvaliableDataSource();

			// On-demand destinations may intentionally skip fullLoad during DB
			// preparation. Their ancestor scope must not depend on that cache.
			if (inherited == null || inherited.isEmpty()) {
				inherited = this.getParentItemConf().collectAllAvaliableDataSources(conn);
			}
		}

		if (inherited != null) {

			for (EtlDataSource candidate : inherited) {

				if (ds.stream().noneMatch(existing -> existing == candidate)) {
					ds.add(candidate);
				}
			}
		}
		return ds;
	}

	@Override
	protected String putOperationElementoOnCode(String codeElements) {

		codeElements += "_on_" + super.getRelatedEtlConf().generateProcessId()
				+ (this.hasParentItemConf() ? "_within_" + this.getParentItemConf().getShortCode() : "");

		return codeElements;

	}

	public Boolean hasParentItemConf() {
		return this.parentItemConf != null;
	}

	/**
	 * @return true when the source was omitted and is the source of the parent item
	 */
	@JsonIgnore
	public boolean isSourceInheritedFromParent() {
		return isTrue(this.sourceInheritedFromParent);
	}

	/**
	 * @return true when the source record of the parent is reused instead of being read again
	 */
	@JsonIgnore
	public boolean reusesParentRecord() {
		return isTrue(this.reusesParentRecord);
	}

	@Override
	void prepareSourceConfiguration() {

		if (this.getSource() == null && this.hasParentItemConf()) {
			this.setSource(this.createSourceFromParent());
			this.sourceInheritedFromParent = true;
		}

		super.prepareSourceConfiguration();
	}

	private EtlSourceConfiguration createSourceFromParent() {
		JdbcTablePrimaryDataSourceConfiguration parentTable;
		JdbcTablePrimaryDataSourceConfiguration childTable;
		EtlSourceConfiguration source;

		if (!(this.getParentItemConf().getPrimaryDataSource() instanceof JdbcTablePrimaryDataSourceConfiguration)) {
			throw new EtlConfException("The childItemConf within '" + this.getParentItemConf().getConfigCode()
					+ "' must define 'source': only a child of a JDBC table source can omit it");
		}

		parentTable = (JdbcTablePrimaryDataSourceConfiguration) this.getParentItemConf().getPrimaryDataSource();

		childTable = new JdbcTablePrimaryDataSourceConfiguration();
		childTable.setTableName(parentTable.getTableName());
		childTable.setSchema(parentTable.getSchema());
		childTable.setJoinFields(ParentRecordReuse.primaryKeyJoinFields(parentTable));

		source = new EtlSourceConfiguration();
		source.setConnector(this.getParentItemConf().getSource().getConnector());
		source.setTableDataSource(childTable);

		return source;
	}

	@Override
	public synchronized void fullLoad(EtlOperationConfig operationConfig) throws DBException {
		super.fullLoad(operationConfig);
		this.resolveRelatedParentDestination();

		if (this.reusesParentRecord == null) {
			this.reusesParentRecord = this.isSourceInheritedFromParent()
					|| ParentRecordReuse.canReuseParentRecord(this);

			if (this.reusesParentRecord()) {
				this.getRelatedEtlConf().debug("The child item {} reuses the source record of its parent",
						this.getConfigCode());
			}
		}
	}

	private void resolveRelatedParentDestination() {

		if (this.hasParentItemConf() && this.getRelatedParentDstConf() == null) {

			if (!utilities.stringHasValue(this.getRelatedParentDstConfName())) {

				if (utilities.listHasExactlyOneElement(this.getParentItemConf().getDestinations())) {
					this.setRelatedParentDstConfName(this.getParentItemConf().getDestinations().get(0).getName());
				} else {
					throw new ForbiddenOperationException("The relatedParentDstConfName was not defined for the conf "
							+ this.getParentItemConf().getConfigCode());
				}
			}

			this.setRelatedParentDstConf(this.getParentItemConf().findDestination(this.getRelatedParentDstConfName()));
		}
	}

	@Override
	public void fullLoad() throws DBException {
		throw new ForbiddenOperationException("Forbiden Method!");
	}

	@Override
	public void fullLoad(Connection conn) throws DBException {
		throw new ForbiddenOperationException("Forbiden Method!");
	}

	@Override
	public TableConfiguration findFullConfiguredConfInAllRelatedTable(String fullTableName,
			List<Integer> alreadyCheckedObjects) {

		throw new ForbiddenOperationException("Forbiden Method!");
	}

	@Override
	public String generateClassName() {
		throw new ForbiddenOperationException("Forbiden Method!");
	}

	@Override
	public Boolean hasPK() {
		throw new ForbiddenOperationException("Forbiden Method!");

	}

	@Override
	public Boolean hasPK(Connection conn) throws DBException {
		throw new ForbiddenOperationException("Forbiden Method!");
	}

	@Override
	public void generateRelatedPojoClass(EtlSide side, Boolean fullClass) {
		throw new ForbiddenOperationException("Forbiden Method!");
	}

	@Override
	public String generateSelectFromQuery() {
		throw new ForbiddenOperationException("Forbiden Method!");
	}

	@Override
	public void loadDataSourceInfo(Connection conn) throws DBException {

		if (this.isLoadedDataSourceInfo()) {
			return;
		}

		synchronized (this.LOCK) {

			if (this.isLoadedDataSourceInfo()) {
				return;
			}

			this.addToAvaliableDataSource(this.getParentItemConf().getPrimaryDataSource());

			this.addAllToAvaliableDataSource(this.getParentItemConf().getSource().getAvailableAdditionalDataSources());

			this.addAllToAvaliableDataSource(this.getParentItemConf().collectAllAvaliableDataSources(conn));

			this.setAllNotPrefferredDataSource(this.getAllAvaliableDataSource());

			this.loadedDataSourceInfo = true;
		}
	}

	@Override
	public ActionOnEtlIssue onMultipleDataSourceForSameMapping() {
		return ActionOnEtlIssue.USE_FIRST;
	}

	@Override
	public EtlDatabaseObject getTargetDefaultObject(Connection srcConn, Connection dstConn) throws DBException {
		return null;
	}

	@Override
	public ActionOnEtlIssue unmappedFieldBehavior() {
		return ActionOnEtlIssue.IGNORE;
	}

	@Override
	public FieldMappingResolutionStrategy mappingResolutionStrategy() {
		return null;
	}

	@Override
	public TableConfiguration retrieveRelatedTableConf() {
		// TODO Auto-generated method stub
		return null;
	}

	public static EtlChildItemConfiguration fastCreate(AbstractTableConfiguration tableConfig, Connection conn)
			throws DBException {

		return fastCreate(tableConfig, false, conn);
	}

	public static EtlChildItemConfiguration fastCreate(AbstractTableConfiguration tableConfig,
			boolean useMainEtlTableAsPrimarySourceIfNotExists, Connection conn) throws DBException {

		EtlChildItemConfiguration etl = new EtlChildItemConfiguration();

		JdbcTablePrimaryDataSourceConfiguration src = JdbcTablePrimaryDataSourceConfiguration.fastCreate(tableConfig,
				etl, conn);

		etl.setSource(sourceWithJdbcPrimary(src));

		etl.setRelatedEtlConfig(tableConfig.getRelatedEtlConf());

		return etl;
	}

	public static EtlChildItemConfiguration fastCreate(String configCode) {
		EtlChildItemConfiguration etl = new EtlChildItemConfiguration();

		etl.setConfigCode(configCode);

		return etl;
	}
}
