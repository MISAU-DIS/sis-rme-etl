package org.openmrs.module.epts.etl.model.pojo.generic;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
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

	public EtlDatabaseObject getDstRelatedObject() {
		return this.dstRelatedObject;
	}

	public void setDstRelatedObject(EtlDatabaseObject relatedDstObject) {
		this.dstRelatedObject = relatedDstObject;
	}

	public EtlDatabaseObject getSrcRelatedObject() {
		return this.srcRelatedObject;
	}

	public void setSrcRelatedObject(EtlDatabaseObject srcRelatedObject) {
		this.srcRelatedObject = srcRelatedObject;
	}

	public EtlDatabaseObject getParentRecordInOrigin() {
		return this.parentRecordInOrigin;
	}

	public ParentTable getParentRefInfo() {
		return this.parentRefInfo;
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
		this.loadChildRecords(relatedItemConf, relatedItemConf.getRelatedEtlConf().getDefaultOperation(), readers,
				writers);
	}

	public void loadChildRecords(EtlItemConfiguration relatedItemConf, EtlOperationConfig operation,
			ConnectorRecordReadersAggregator readers, ConnectorRecordWritersAggregator writers) throws DBException {
		TableConfiguration relatedSource;
		JdbcTableDestinationConfiguration dstConf;
		Connection dstConn;
		Connection srcConn;

		relatedItemConf = this.prepareRelatedItem(relatedItemConf, operation);
		relatedSource = relatedItemConf.getPrimaryDataSource().requireJdbc();

		dstConf = relatedItemConf.findJdbcDestination(null, this.getDstTableName());

		this.parentRefInfo = relatedSource.getFieldIsRelatedParent(Field.fastCreateField(this.getParentField()));

		dstConn = writers.get(dstConf.getMainDestination()).unwrap(Connection.class);
		srcConn = readers.get(relatedSource).unwrap(Connection.class);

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

	EtlItemConfiguration prepareRelatedItem(EtlItemConfiguration root, EtlOperationConfig operation)
			throws DBException {
		EtlItemConfiguration item = this.resolveRelatedItem(root);

		if (!item.isFullLoaded()) {
			item.fullLoad(operation);
		}
		return item;
	}

	EtlItemConfiguration resolveRelatedItem(EtlItemConfiguration root) {
		java.util.List<EtlItemConfiguration> matches = new java.util.ArrayList<>();

		this.collectRelatedItems(root, matches);

		if (matches.size() != 1) {
			throw new ForbiddenOperationException(
					"Expected one ETL item for default-parent record source '" + this.getSrcTableName()
							+ "' and destination '" + this.getDstTableName() + "', found " + matches.size());
		}
		return matches.get(0);
	}

	private void collectRelatedItems(EtlItemConfiguration item, List<EtlItemConfiguration> matches) {

		if (item.isDisabled()) {
			return;
		}

		if (item.getSource() != null && item.getPrimaryDataSource() instanceof TableConfiguration
				&& this.getSrcTableName().equals(item.getPrimaryDataSource().requireJdbc().getTableName())
				&& item.findDestination(this.getDstTableName()) != null) {
			matches.add(item);
		}

		if (item.hasChildItemConf()) {

			for (EtlItemConfiguration child : item.getChildItemConf()) {
				this.collectRelatedItems(child, matches);
			}
		}
	}

	public EtlDatabaseObject loadParentRecordInOrigin(TableConfiguration parentSource, Connection connection)
			throws DBException {
		this.parentRecordInOrigin = DatabaseObjectDAO.getByOid(parentSource,
				Oid.fastCreate(parentSource.getPrimaryKey().asSimpleKey().getName(), this.getSrcParentId()),
				connection);
		return this.parentRecordInOrigin;
	}

	public void setAsInconsistent(Connection conn) throws DBException {
		this.setFieldValue("inconsistent_parent", 1);
		this.setFieldValue("status", "ERR");
		this.setFieldValue("last_err", "INCONSISTENT");

		this.update(this.getRelatedConfiguration().requireRelatedTableConf(), conn);
	}

	public static RecordWithDefaultParentInfo init(EtlDatabaseObject srcObject, EtlDatabaseObject dstObject,
			EtlDatabaseObject parentInOrigin, ParentTable parentRefInfo, Connection conn) throws DBException {

		EtlConfigurationTableConf recursiveRecordTableInfo = parentRefInfo.getRelatedEtlConf()
				.getRecordWithDefaultParentsInfoTabConf();
		RecordWithDefaultParentInfo rec;

		if (!recursiveRecordTableInfo.isFullLoaded()) {
			recursiveRecordTableInfo.setParentConf(parentRefInfo);
			recursiveRecordTableInfo.fullLoad(conn);
		}

		rec = new RecordWithDefaultParentInfo();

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

	public static List<RecordWithDefaultParentInfo> getAllOfSrcRecord(PrimaryDataSourceConfiguration primarySource,
			Long srcRecId, Connection srcConn) throws DBException {
		TableConfiguration srcTable = primarySource.requireJdbc();
		TableConfiguration tabConf = primarySource.getRelatedEtlConf().getRecordWithDefaultParentsInfoTabConf();
		String sql = "";

		if (!tabConf.isFieldsLoaded()) {
			tabConf.fullLoad(srcConn);
		}

		sql += " select " + tabConf.generateFullAliasedSelectColumns();
		sql += " from   " + tabConf.generateSelectFromClauseContent();
		sql += " where  src_rec_id = ? ";
		sql += "		and src_table_name = ?";
		sql += "		and status = ?";

		Object[] params = { srcRecId, srcTable.getTableName(), "PENDING" };

		return DatabaseObjectDAO.search(tabConf.getLoadHealper(), RecordWithDefaultParentInfo.class, sql, params,
				tabConf.resolveConnection(srcConn));
	}

	/**
	 * @return the ids of the records of a table which are waiting for their parents
	 */
	public static List<Long> getAllPendingIds(TableConfiguration srcTable, Connection conn) throws DBException {
		EtlConfigurationTableConf tabConf = srcTable.getRelatedEtlConf().getRecordWithDefaultParentsInfoTabConf();
		String sql = "select distinct src_rec_id from " + tabConf.getFullTableName()
				+ " where src_table_name = ? and status = ? order by src_rec_id";
		List<Long> ids = new ArrayList<>();

		try (PreparedStatement statement = tabConf.resolveConnection(conn).prepareStatement(sql)) {
			statement.setString(1, srcTable.getTableName());
			statement.setString(2, "PENDING");

			try (ResultSet result = statement.executeQuery()) {

				while (result.next()) {
					ids.add(result.getLong(1));
				}
			}
		} catch (SQLException e) {
			throw new DBException(e);
		}

		return ids;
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
