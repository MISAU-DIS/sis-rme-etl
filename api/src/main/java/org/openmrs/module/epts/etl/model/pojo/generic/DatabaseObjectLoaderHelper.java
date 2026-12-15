package org.openmrs.module.epts.etl.model.pojo.generic;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;

import org.openmrs.module.epts.etl.conf.interfaces.JoinableEntity;
import org.openmrs.module.epts.etl.conf.interfaces.MainJoiningEntity;
import org.openmrs.module.epts.etl.conf.interfaces.ParentTable;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.base.VO;
import org.openmrs.module.epts.etl.model.base.VOLoaderHelper;

public class DatabaseObjectLoaderHelper implements VOLoaderHelper {

	private EtlObjectConfiguration objectConfiguration;

	public DatabaseObjectLoaderHelper(EtlObjectConfiguration objectConfiguration) {
		this.objectConfiguration = objectConfiguration;
	}

	public EtlObjectConfiguration getTableConf() {
		return this.objectConfiguration;
	}

	public void setTableConf(EtlObjectConfiguration objectConfiguration) {
		this.objectConfiguration = objectConfiguration;
	}

	@Override
	public void beforeLoad(ResultSet rs, VO vo) {

		EtlDatabaseObject databaseObject;
		TableConfiguration tableConfiguration;

		if (!(vo instanceof EtlDatabaseObject)) {
			throw new ForbiddenOperationException("This method is only applied to EtlDatabaseObject instances");
		}

		databaseObject = (EtlDatabaseObject) vo;
		databaseObject.setRelatedConfiguration(this.objectConfiguration);

		tableConfiguration = this.physicalTableConfiguration();

		if (tableConfiguration != null) {

			if (tableConfiguration.useSharedPKKey()) {

				if (databaseObject.getSharedPkObj() == null) {
					throw new ForbiddenOperationException(
							"The shared PK object for " + tableConfiguration.getTableName() + " was not initialized");
				}

				databaseObject.getSharedPkObj()
						.setRelatedConfiguration(this.resolveLoadedSharedPkConfiguration(tableConfiguration));
			}
		}
	}

	private ParentTable resolveLoadedSharedPkConfiguration(TableConfiguration tableConfiguration) {

		if (tableConfiguration.hasParentRefInfo()) {

			for (ParentTable parent : tableConfiguration.getParentRefInfo()) {

				if (parent.getTableName().equalsIgnoreCase(tableConfiguration.getSharePkWith())) {
					return parent;
				}
			}
		}

		throw new ForbiddenOperationException("The shared PK table " + tableConfiguration.getSharePkWith() + " of "
				+ tableConfiguration.getTableName() + " is not present in the loaded parent relationships");
	}

	@Override
	public void afterLoad(ResultSet rs, VO vo) throws SQLException {

		EtlDatabaseObject voAsEtlDatabaseObject;
		TableConfiguration tableConfiguration;

		if (!(vo instanceof EtlDatabaseObject)) {
			throw new ForbiddenOperationException("This method is only applied to EtlDatabaseObject instances");
		}

		if (!(vo instanceof EtlDatabaseObject)) {
			throw new ForbiddenOperationException("This method is only applied to EtlDatabaseObject instances");
		}

		voAsEtlDatabaseObject = ((EtlDatabaseObject) vo);

		tableConfiguration = this.physicalTableConfiguration(voAsEtlDatabaseObject.getRelatedConfiguration());

		if (tableConfiguration != null) {

			if (voAsEtlDatabaseObject.getSharedPkObj() != null) {
				this.afterLoad(rs, voAsEtlDatabaseObject.getSharedPkObj());
			}

			voAsEtlDatabaseObject.loadUniqueKeyValues(voAsEtlDatabaseObject.getRelatedConfiguration());

			voAsEtlDatabaseObject.loadObjectIdData(voAsEtlDatabaseObject.getRelatedConfiguration());

			if (voAsEtlDatabaseObject.getSharedPkObj() != null && voAsEtlDatabaseObject.getUuid() == null
					&& voAsEtlDatabaseObject.getSharedPkObj().getUuid() != null) {
				voAsEtlDatabaseObject.setUuid(voAsEtlDatabaseObject.getSharedPkObj().getUuid());
			}
		}

		this.loadAuxiliaryObjects(voAsEtlDatabaseObject, rs);
	}

	private void loadAuxiliaryObjects(EtlDatabaseObject databaseObject, ResultSet rs) throws SQLException {
		EtlObjectConfiguration configuration = databaseObject.getRelatedConfiguration();
		Object joiningConfiguration = configuration instanceof MainJoiningEntity ? configuration
				: this.physicalTableConfiguration(configuration);
		MainJoiningEntity mainJoiningEntity;

		if (!(joiningConfiguration instanceof MainJoiningEntity)) {
			return;
		}

		mainJoiningEntity = (MainJoiningEntity) joiningConfiguration;

		if (!mainJoiningEntity.hasAuxExtractTable()) {
			return;
		}

		databaseObject.setAuxLoadObject(new ArrayList<>());

		for (JoinableEntity auxiliaryConfiguration : mainJoiningEntity.getJoiningTable()) {
			EtlDatabaseObject auxiliaryObject;
			DatabaseObjectLoaderHelper auxiliaryLoader;

			if (auxiliaryConfiguration.doNotUseAsDatasource()) {
				continue;
			}

			auxiliaryObject = auxiliaryConfiguration.createRecordInstance();

			auxiliaryLoader = new DatabaseObjectLoaderHelper(auxiliaryConfiguration);

			auxiliaryLoader.beforeLoad(rs, auxiliaryObject);

			auxiliaryObject.load(rs);

			auxiliaryLoader.afterLoad(rs, auxiliaryObject);

			databaseObject.getAuxLoadObject().add(auxiliaryObject);
		}
	}

	@Override
	public String toString() {
		return this.objectConfiguration.toString();
	}

	private TableConfiguration physicalTableConfiguration() {
		return this.physicalTableConfiguration(this.objectConfiguration);
	}

	private TableConfiguration physicalTableConfiguration(EtlObjectConfiguration configuration) {
		return configuration != null ? configuration.retrieveRelatedTableConf() : null;
	}
}
