package org.openmrs.module.epts.etl.conf;

import java.sql.Connection;

import org.openmrs.module.epts.etl.conf.interfaces.ParentTable;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.dialect.SqlIdentifiers;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * Represents a child table
 */
public class ChildTable extends AbstractRelatedTable {

	private TableConfiguration parentTableConf;

	public ChildTable() {
	}

	public ChildTable(String tableName, String refCode) {
		super(tableName, refCode);
	}

	public TableConfiguration getParentTableConf() {
		return this.parentTableConf;
	}

	public void setParentTableConf(TableConfiguration parentTableConf) {
		this.parentTableConf = parentTableConf;
	}

	@Override
	public EtlConfiguration getRelatedEtlConf() {
		return this.parentTableConf.getRelatedEtlConf();
	}

	@Override
	public Boolean isGeneric() {
		return false_();
	}

	@Override
	public DBConnectionInfo getRelatedConnInfo() {
		return this.parentTableConf.getRelatedConnInfo();
	}

	@Override
	public TableConfiguration getRelatedTabConf() {
		return this.parentTableConf;
	}

	@Override
	public void setRelatedTabConf(TableConfiguration relatedTabConf) {
		this.parentTableConf = relatedTabConf;
	}

	public Boolean isSharedPk() {

		if (this.getSharePkWith() == null) {
			return false_();
		} else if (utilities.listHasElement(this.getParentRefInfo())) {

			for (ParentTable parent : this.getParentRefInfo()) {

				if (parent.equals(this.parentTableConf.getSharedKeyRefInfo(null))) {
					return true_();
				}
			}
		}

		throw new ForbiddenOperationException("The related table of shared pk " + this.parentTableConf.getSharePkWith()
				+ " of table " + this.parentTableConf.getTableName() + " is not listed inparents!");
	}

	@Override
	public UniqueKeyInfo parseRelationshipToSelfKey() {
		UniqueKeyInfo uk = new UniqueKeyInfo(this);

		for (RefMapping map : this.getRefMapping()) {
			uk.addKey(new Key(map.getChildFieldName()));
		}

		return uk;
	}

	@Override
	public String generateJoinCondition() {
		String conditionFields = "";

		for (int i = 0; i < this.getRefMapping().size(); i++) {
			RefMapping field;

			if (i > 0) {
				conditionFields += " AND ";
			}

			field = this.getRefMapping().get(i);

			conditionFields += this.getTableAlias() + "." + SqlIdentifiers.quoteIfNeeded(field.getChildFieldName())
					+ " = " + this.getRelatedTabConf().getTableAlias() + "."
					+ SqlIdentifiers.quoteIfNeeded(field.getParentFieldName());
		}

		return conditionFields;
	}

	@Override
	@JsonIgnore
	public String toString() {
		String str = super.toString();

		str += this.hasRelated() ? " Child of " + this.getRelatedTabConf().getFullTableDescription() : "";

		if (this.hasMapping()) {
			str += ": ";

			for (RefMapping map : this.getRefMapping()) {

				if (utilities.stringHasValue(str)) {
					str += ",";
				}

				str += map.toString();
			}
		}

		return str;
	}

	@Override
	public void loadOwnElements(EtlDatabaseObject schemaInfo, Connection conn) throws DBException {
	}

	@Override
	public void tryToReplacePlaceholdersOnOwnElements(EtlDatabaseObject schemaInfoSrc) {
	}

	public static ChildTable init(String tableName, String refCoString, TableConfiguration parent) {
		ChildTable c = new ChildTable(tableName, refCoString);

		c.setParentTableConf(parent);

		// A child discovered from JDBC metadata lives on the same ETL side and
		// connector resource as the parent it references.
		if (parent != null) {

			if (parent.getEtlSide() != null) {
				c.setEtlSide(parent.getEtlSide());
			}

			if (parent.getResolvedResource() != null) {
				c.setResolvedResource(parent.getResolvedResource());
			}
		}

		return c;
	}
}
