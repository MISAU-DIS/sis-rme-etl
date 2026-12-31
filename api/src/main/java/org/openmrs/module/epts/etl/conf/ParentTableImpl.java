package org.openmrs.module.epts.etl.conf;

import java.sql.Connection;
import java.util.List;

import org.openmrs.module.epts.etl.conf.interfaces.ParentTable;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.pojo.generic.Oid;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.dialect.SqlIdentifiers;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * Represents a parent table.
 */
public class ParentTableImpl extends AbstractRelatedTable implements ParentTable {

	private TableConfiguration childTableConf;

	private List<Field> conditionalFields;

	/*
	 * Generic defaultValueDueInconsistency value which will be applied to all auto
	 * mapped field if the ref is not specified
	 */
	private Object defaultValueDueInconsistency;

	/*
	 * Generic setNullDueInconsistency value which will be applied to all auto
	 * mapped field if the ref is not specified
	 */
	private Boolean setNullDueInconsistency;

	public ParentTableImpl() {
	}

	public ParentTableImpl(String tableName, String refCode) {
		super(tableName, refCode);
	}

	public TableConfiguration getChildTableConf() {
		return this.childTableConf;
	}

	public void setChildTableConf(TableConfiguration childTableConf) {
		this.childTableConf = childTableConf;
	}

	public List<Field> getConditionalFields() {
		return this.conditionalFields;
	}

	public void setConditionalFields(List<Field> conditionalFields) {
		this.conditionalFields = conditionalFields;
	}

	public Object getDefaultValueDueInconsistency() {
		return this.defaultValueDueInconsistency;
	}

	public void setDefaultValueDueInconsistency(Object defaultValueDueInconsistency) {
		this.defaultValueDueInconsistency = defaultValueDueInconsistency;
	}

	public Boolean isSetNullDueInconsistency() {
		return isTrue(this.setNullDueInconsistency);
	}

	public void setSetNullDueInconsistency(Boolean setNullDueInconsistency) {
		this.setNullDueInconsistency = setNullDueInconsistency;
	}

	@Override
	public Boolean isGeneric() {
		return false_();
	}

	@Override
	public DBConnectionInfo getRelatedConnInfo() {
		return this.childTableConf.getRelatedConnInfo();
	}

	@Override
	public EtlConfiguration getRelatedEtlConf() {
		return this.getParentConf() != null ? this.getParentConf().getRelatedEtlConf() : null;
	}

	@Override
	public TableConfiguration getRelatedTabConf() {
		return this.childTableConf;
	}

	@Override
	public void setRelatedTabConf(TableConfiguration relatedTabConf) {
		this.childTableConf = relatedTabConf;
	}

	@Override
	public UniqueKeyInfo parseRelationshipToSelfKey() {
		UniqueKeyInfo uk = new UniqueKeyInfo(this);

		for (RefMapping map : this.getRefMapping()) {
			uk.addKey(new Key(map.getParentFieldName()));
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

			conditionFields += this.getRelatedTabConf().getTableAlias() + "."
					+ SqlIdentifiers.quoteIfNeeded(field.getChildFieldName()) + " = " + this.getTableAlias() + "."
					+ SqlIdentifiers.quoteIfNeeded(field.getParentFieldName());
		}

		return conditionFields;
	}

	public Boolean hasConditionalFields() {
		return utilities.listHasElement(this.conditionalFields);
	}

	@Override
	@JsonIgnore
	public String toString() {
		String str = super.toString();
		String mappingStr = "";

		if (this.hasRelated()) {
			str += " Parent of " + this.getRelatedTabConf().getFullTableDescription();
		}

		if (this.hasMapping()) {

			for (RefMapping map : this.getRefMapping()) {

				if (utilities.stringHasValue(mappingStr)) {
					mappingStr += ",";
				}

				mappingStr += map.toString();
			}

			str += ": " + mappingStr;
		}

		return str;

	}

	@Override
	public Oid generateParentOidFromChild(EtlDatabaseObject obj) {
		Oid oid = super.generateParentOidFromChild(obj);

		oid.setTabConf(this);

		return oid;
	}

	@Override
	public void loadOwnElements(EtlDatabaseObject schemaInfo, Connection conn) throws DBException {
		// TODO Auto-generated method stub

	}

	@Override
	public void tryToReplacePlaceholdersOnOwnElements(EtlDatabaseObject schemaInfoSrc) {
		Field.tryToReplacePlaceholders(this.getConditionalFields(), schemaInfoSrc);
	}

	public static ParentTableImpl init(String tableName, String refCode, TableConfiguration child) {
		ParentTableImpl p = new ParentTableImpl(tableName, refCode);

		p.setChildTableConf(child);

		// A parent discovered from JDBC metadata lives on the same ETL side and
		// connector resource as the child that references it.
		if (child != null) {

			if (child.getEtlSide() != null) {
				p.setEtlSide(child.getEtlSide());
			}

			if (child.getResolvedResource() != null) {
				p.setResolvedResource(child.getResolvedResource());
			}
		}

		return p;
	}
}
