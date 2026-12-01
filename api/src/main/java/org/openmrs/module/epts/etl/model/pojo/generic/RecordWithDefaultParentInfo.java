package org.openmrs.module.epts.etl.model.pojo.generic;

import java.sql.Connection;
import java.util.List;

import org.openmrs.module.epts.etl.conf.EtlConfigurationTableConf;
import org.openmrs.module.epts.etl.conf.EtlItemConfiguration;
import org.openmrs.module.epts.etl.conf.EtlOperationConfig;
import org.openmrs.module.epts.etl.conf.JdbcTableDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.PrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.ParentTable;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.connector.capability.reader.ConnectorRecordReadersAggregator;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorRecordWritersAggregator;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.exceptions.RecordNotFoundException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;

public class RecordWithDefaultParentInfo extends GenericDatabaseObject {

	private EtlDatabaseObject dstRelatedObject;

	private EtlDatabaseObject srcRelatedObject;

	private EtlDatabaseObject parentRecordInOrigin;

	private ParentTable parentRefInfo;

	public RecordWithDefaultParentInfo() {
	}

	public static RecordWithDefaultParentInfo init(EtlDatabaseObject srcObject, EtlDatabaseObject dstObject,
			EtlDatabaseObject parentInOrigin, ParentTable parentRefInfo, Connection conn) throws DBException {

		EtlConfigurationTableConf recursiveRecordTableInfo = parentRefInfo.getRelatedEtlConf()
				.getRecordWithDefaultParentsInfoTabConf();

		if (!recursiveRecordTableInfo.isFullLoaded()) {
			recursiveRecordTableInfo.setParentConf(parentRefInfo);
			recursiveRecordTableInfo.fullLoad(conn);
		}

		RecordWithDefaultParentInfo rec = new RecordWithDefaultParentInfo();

		rec.setRelatedConfiguration(recursiveRecordTableInfo);

		srcObject.loadObjectIdData();

		if (parentInOrigin == null) {
			throw new ForbiddenOperationException("parentInOrigin cannot be null");
		}

		rec.setFieldValue("record_origin_location_code", parentRefInfo.getRelatedEtlConf().getOriginAppLocationCode());
		rec.setFieldValue("src_table_name", srcObject.generateTableName());
		rec.setFieldValue("dst_table_name", dstObject.generateTableName());
		rec.setFieldValue("src_rec_id", srcObject.getObjectId().asSimpleValue());
		rec.setFieldValue("dst_rec_id", dstObject.getObjectId().asSimpleValue());
		rec.setFieldValue("parent_table", parentRefInfo.getTableName());
		rec.setFieldValue("parent_field", parentRefInfo.getChildColumnOnSimpleMapping());
		rec.setFieldValue("src_parent_id", parentInOrigin.getObjectId().asSimpleNumericValue());
		rec.setFieldValue("inconsistent_parent", -1);
		rec.setFieldValue("status", "PENDING");

		return rec;

	}

	public void setSrcRelatedObject(EtlDatabaseObject srcRelatedObject) {
		this.srcRelatedObject = srcRelatedObject;
	}

	public EtlDatabaseObject getSrcRelatedObject() {
		return srcRelatedObject;
	}

	public String getRecordOriginLocationCode() {
		return this.getFieldValue("record_origin_location_code").toString();
	}

	public String getSrcTableName() {
		return this.getFieldValue("src_table_name").toString();
	}

	public String getDstTableName() {
		return this.getFieldValue("dst_table_name").toString();
	}

	public String getParentTable() {
		return this.getFieldValue("parent_table").toString();
	}

	public String getParentField() {
		return this.getFieldValue("parent_field").toString();
	}

	public Long getSrcRecId() {
		return Long.parseLong(this.getFieldValue("src_rec_id").toString());
	}

	public Long getDstRecId() {
		return this.getFieldValue("dst_rec_id") != null ? Long.parseLong(this.getFieldValue("dst_rec_id").toString())
				: null;
	}

	public Long getSrcParentId() {
		return Long.parseLong(this.getFieldValue("src_parent_id").toString());
	}

	public void loadChildRecords(EtlItemConfiguration relatedItemConf, ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers) throws DBException, ForbiddenOperationException {
		loadChildRecords(relatedItemConf, relatedItemConf.getRelatedEtlConf().getDefaultOperation(), readers, writers);
	}

	public void loadChildRecords(EtlItemConfiguration relatedItemConf, EtlOperationConfig operation,
			ConnectorRecordReadersAggregator readers, ConnectorRecordWritersAggregator writers) throws DBException {
		relatedItemConf = prepareRelatedItem(relatedItemConf, operation);
		TableConfiguration relatedSource = relatedItemConf.getPrimaryDataSource().requireJdbc();

		JdbcTableDestinationConfiguration dstConf = relatedItemConf.findJdbcDestination(null, this.getDstTableName());

		this.parentRefInfo = relatedSource.getFieldIsRelatedParent(Field.fastCreateField(this.getParentField()));

		Connection dstConn = writers.get(dstConf.getMainDestination()).unwrap(Connection.class);
		Connection srcConn = readers.get(relatedSource).unwrap(Connection.class);

		// The srcObject and dstRelatedObject should be the same for multiple default
		// parents for same record
		if (this.getSrcRelatedObject() == null) {
			this.setSrcRelatedObject(DatabaseObjectDAO.getByOid(relatedSource,
					Oid.fastCreate(relatedSource.getPrimaryKey().asSimpleKey().getName(), this.getSrcRecId()),
					srcConn));
		}

		if (this.getDstRelatedObject() == null) {
			this.setDstRelatedObject(DatabaseObjectDAO.getByOid(dstConf,
					Oid.fastCreate(dstConf.getPrimaryKey().asSimpleKey().getName(), this.getDstRecId()), dstConn));
		}

		if (this.srcRelatedObject == null) {
			throw new RecordNotFoundException(relatedSource, this.getSrcRecId());
		}

		if (this.dstRelatedObject == null) {
			throw new RecordNotFoundException(dstConf, this.getDstRecId());
		}

	}

	EtlItemConfiguration prepareRelatedItem(EtlItemConfiguration root, EtlOperationConfig operation) throws DBException {
		EtlItemConfiguration item = resolveRelatedItem(root);
		if (!item.isFullLoaded()) {
			item.fullLoad(operation);
		}
		return item;
	}

	EtlItemConfiguration resolveRelatedItem(EtlItemConfiguration root) {
		java.util.List<EtlItemConfiguration> matches = new java.util.ArrayList<>();
		collectRelatedItems(root, matches);
		if (matches.size() != 1) {
			throw new ForbiddenOperationException("Expected one ETL item for default-parent record source '"
					+ getSrcTableName() + "' and destination '" + getDstTableName() + "', found " + matches.size());
		}
		return matches.get(0);
	}

	private void collectRelatedItems(EtlItemConfiguration item, List<EtlItemConfiguration> matches) {
		if (item.isDisabled()) {
			return;
		}
		if (item.getSource() != null && item.getPrimaryDataSource() instanceof TableConfiguration
				&& getSrcTableName().equals(item.getPrimaryDataSource().requireJdbc().getTableName())
				&& item.findDestination(getDstTableName()) != null) {
			matches.add(item);
		}
		if (item.hasChildItemConf()) {
			for (EtlItemConfiguration child : item.getChildItemConf()) {
				collectRelatedItems(child, matches);
			}
		}
	}

	public EtlDatabaseObject loadParentRecordInOrigin(TableConfiguration parentSource, Connection connection)
			throws DBException {
		this.parentRecordInOrigin = DatabaseObjectDAO.getByOid(parentSource,
				Oid.fastCreate(parentSource.getPrimaryKey().asSimpleKey().getName(), getSrcParentId()), connection);
		return this.parentRecordInOrigin;
	}

	public EtlDatabaseObject getParentRecordInOrigin() {
		return parentRecordInOrigin;
	}

	public ParentTable getParentRefInfo() {
		return parentRefInfo;
	}

	public EtlDatabaseObject getDstRelatedObject() {
		return dstRelatedObject;
	}

	public void setDstRelatedObject(EtlDatabaseObject relatedDstObject) {
		this.dstRelatedObject = relatedDstObject;
	}

	public static List<RecordWithDefaultParentInfo> getAllOfSrcRecord(PrimaryDataSourceConfiguration primarySource,
			Long srcRecId, Connection srcConn) throws DBException {
		TableConfiguration srcTable = primarySource.requireJdbc();
		TableConfiguration tabConf = primarySource.getRelatedEtlConf().getRecordWithDefaultParentsInfoTabConf();

		if (!tabConf.isFieldsLoaded()) {
			tabConf.fullLoad(srcConn);
		}

		String sql = "";
		sql += " select " + tabConf.generateFullAliasedSelectColumns();
		sql += " from   " + tabConf.generateSelectFromClauseContent();
		sql += " where  src_rec_id = ? ";
		sql += "		and src_table_name = ?";
		sql += "		and status = ?";

		Object[] params = { srcRecId, srcTable.getTableName(), "PENDING" };

		return DatabaseObjectDAO.search(tabConf.getLoadHealper(), RecordWithDefaultParentInfo.class, sql, params,
				srcConn);
	}

	public void setAsInconsistent(Connection conn) throws DBException {
		this.setFieldValue("inconsistent_parent", 1);
		this.setFieldValue("status", "ERR");
		this.setFieldValue("last_err", "INCONSISTENT");

		this.update(this.getRelatedConfiguration().requireRelatedTableConf(), conn);
	}

	public static void deleteAllSuccessifulyProcessed(PrimaryDataSourceConfiguration primarySource,
			OpenConnection srcConn) throws DBException {
		TableConfiguration srcTable = primarySource.requireJdbc();
		EtlConfigurationTableConf skippedRecordTabConf = primarySource.getRelatedEtlConf()
				.getRecordWithDefaultParentsInfoTabConf();

		DatabaseObjectDAO.removeAll(skippedRecordTabConf,
				"src_table_name = '" + srcTable.getTableName() + "' and inconsistent_parent = -1", srcConn);
	}

}
