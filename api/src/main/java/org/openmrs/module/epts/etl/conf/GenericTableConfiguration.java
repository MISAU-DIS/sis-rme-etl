package org.openmrs.module.epts.etl.conf;

import java.sql.Connection;

import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.exceptions.PojoNotFoundException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.pojo.generic.GenericDatabaseObject;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

public class GenericTableConfiguration extends AbstractTableConfiguration {

	private AbstractTableConfiguration relatedTableConf;

	public GenericTableConfiguration() {
	}

	public GenericTableConfiguration(String tableName) {
		super.setTableName(tableName);
	}

	public GenericTableConfiguration(String tableName, TableConfiguration relatedTableConf) {
		this(tableName);

		this.relatedTableConf = (AbstractTableConfiguration) relatedTableConf;

		this.setParentConf(relatedTableConf.getParentConf());

		if (this.relatedTableConf.isGeneric()) {
			throw new ForbiddenOperationException(
					"The generic table Conf cannot be related to another generic configuration");
		}

	}

	public AbstractTableConfiguration getRelatedTableConf() {
		return this.relatedTableConf;
	}

	@Override
	public EtlConfiguration getRelatedEtlConf() {

		if (super.getRelatedEtlConf() != null) {
			return super.getRelatedEtlConf();
		} else if (this.getRelatedTableConf() != null) {
			return this.getRelatedTableConf().getRelatedEtlConf();
		} else {
			return null;
		}

	}

	@Override
	public Boolean isGeneric() {
		return true_();
	}

	@Override
	public String getName() {
		return this.getTableAlias() != null ? this.getTableAlias() : this.getTableName();
	}

	@Override
	public DBConnectionInfo getRelatedConnInfo() {

		if (this.relatedTableConf == null) {
			throw new ForbiddenOperationException("The generic table Conf should have a related to use this method");

		}

		return this.relatedTableConf.getRelatedConnInfo();
	}

	@Override
	public Class<? extends EtlDatabaseObject> generateEtlRecordClass(EtlSide side) throws PojoNotFoundException {

		if (this.getEtlRecordClass() == null) {

			try {
				super.generateEtlRecordClass(side);
			} catch (PojoNotFoundException e) {
			}

			if (this.getEtlRecordClass() == null) {
				this.setEtlRecordClass(GenericDatabaseObject.class);
			}
		}

		return this.getEtlRecordClass();
	}

	@Override
	public void loadOwnElements(EtlDatabaseObject schemaInfo, Connection conn) throws DBException {
	}

	@Override
	public void tryToReplacePlaceholdersOnOwnElements(EtlDatabaseObject schemaInfoSrc) {
	}

	@Override
	public String getQuery() {
		String condition = super.generateConditionsFields(null, null, null);

		condition += utilities.stringHasValue(this.getExtraConditionForExtract())
				? " AND (" + this.getExtraConditionForExtract() + ")"
				: "";

		return this.generateSelectFromQuery() + " WHERE " + condition;
	}
}
