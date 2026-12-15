package org.openmrs.module.epts.etl.conf.datasource;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.openmrs.module.epts.etl.conf.EtlField;
import org.openmrs.module.epts.etl.conf.EtlItemConfiguration;
import org.openmrs.module.epts.etl.conf.UniqueKeyInfo;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataSource;
import org.openmrs.module.epts.etl.conf.interfaces.EtlSrcConf;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader;
import org.openmrs.module.epts.etl.engine.Engine;
import org.openmrs.module.epts.etl.exceptions.RequireJdbcException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

/**
 * A mutually exclusive primary source variant configured under {@code source}.
 */
public interface PrimaryDataSourceConfiguration extends EtlDataSource, EtlSrcConf {

	/** Configures the logical identity used by mappings and data-source lookup. */
	void setAlias(String alias);

	EtlSourceConfiguration getParentSource();

	void setParentSource(EtlSourceConfiguration parentSource);

	default List<EtlField> getEtlFields() {
		return EtlField.converteFromDataSourceFields(this, true);
	}

	default List<UniqueKeyInfo> getUniqueKeys() {
		return Collections.emptyList();
	}

	default String getResourceName() {
		return this.getName();
	}

	default Map<String, Object> getResourceProperties() {
		return Collections.emptyMap();
	}

	default String getName() {
		return this.getObjectName();
	}

	default EtlItemConfiguration getParentItemConfiguration() {
		return this.getParentSource() == null ? null : (EtlItemConfiguration) this.getParentSource().getParentConf();
	}

	default boolean isJdbc() {
		return this instanceof JdbcTablePrimaryDataSourceConfiguration;
	}

	/**
	 * Searches records through the reader bound to this primary data source.
	 * Connector-specific implementations adapt the reader to their native search
	 * mechanism.
	 */
	default List<EtlDatabaseObject> searchRecords(Engine<? extends EtlDatabaseObject> engine,
			EtlDatabaseObject parentSrcObject, List<EtlDatabaseObject> auxiliarySourceObjects,
			ConnectorRecordReader<?> reader) throws DBException {
		throw new UnsupportedOperationException(
				"Record search is not implemented for primary data source '" + this.getObjectName() + "'");
	}

	default Boolean doNotUseAsDatasource() {
		return Boolean.FALSE;
	}

	default EtlField getEtlField(String fieldName, List<EtlDataSource> preferredDataSources, Boolean deepCheck) {

		for (EtlField field : this.getEtlFields()) {

			if ((field.getName().equals(fieldName)
					|| field.hasSrcField() && field.getSrcField().getName().equals(fieldName))
					&& this.matchesPreferredDataSource(field, preferredDataSources)) {
				return field;
			}
		}

		if (Boolean.TRUE.equals(deepCheck) && this.getParentSource() != null) {

			for (EtlDataSource dataSource : this.getParentSource().getAvailableAdditionalDataSources()) {

				if (dataSource.containsField(fieldName) && (preferredDataSources == null
						|| preferredDataSources.isEmpty() || preferredDataSources.contains(dataSource))) {
					return EtlField.fastCreate(fieldName, dataSource, false);
				}
			}
		}

		return null;
	}

	default boolean matchesPreferredDataSource(EtlField field, List<EtlDataSource> preferredDataSources) {

		if (preferredDataSources == null || preferredDataSources.isEmpty()) {
			return true;
		}

		for (EtlDataSource preferred : preferredDataSources) {

			if (field.checkIfUsesSameDataSouce(preferred)) {
				return true;
			}
		}
		return false;
	}

	default JdbcTablePrimaryDataSourceConfiguration requireJdbc() throws RequireJdbcException {

		if (!(this instanceof JdbcTablePrimaryDataSourceConfiguration)) {
			throw new RequireJdbcException("Primary data source '" + this.getObjectName() + "' is not JDBC-backed");
		}

		return (JdbcTablePrimaryDataSourceConfiguration) this;
	}
}
