package org.openmrs.module.epts.etl.etl.processor.transformer;

import org.openmrs.module.epts.etl.conf.JdbcTableDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataSource;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.TransformableField;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.db.DBUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;

public class FieldTransformingInfo {

	private static CommonUtilities utilities = CommonUtilities.getInstance();

	private EtlDataSource transformationDatasource;

	private TransformableField srcField;

	private Object transformedValue;

	private boolean loadedWithDefaultValue;

	public FieldTransformingInfo(TransformableField srcField, Object transformedValue,
			EtlDataSource transformationDatasource) {

		this.srcField = srcField;
		this.transformationDatasource = transformationDatasource;
		this.transformedValue = transformedValue;

		this.tryToParseValue();
	}

	public EtlDataSource getTransformationDatasource() {
		return this.transformationDatasource;
	}

	public void setTransformationDatasource(EtlDataSource transformationDatasource) {
		this.transformationDatasource = transformationDatasource;
	}

	public TransformableField getSrcField() {
		return this.srcField;
	}

	public void setSrcField(TransformableField srcField) {
		this.srcField = srcField;
	}

	public Object getTransformedValue() {
		return this.transformedValue;
	}

	public void setTransformedValue(Object transformedValue) {
		this.transformedValue = transformedValue;

		this.tryToParseValue();
	}

	public boolean isLoadedWithDefaultValue() {
		return this.loadedWithDefaultValue;
	}

	public void setLoadedWithDefaultValue(boolean loadedWithDefaultValue) {
		this.loadedWithDefaultValue = loadedWithDefaultValue;
	}

	void tryToParseValue() {

		if (!this.srcField.hasDataType()) {
			return;
		}

		if (!this.srcField.hasTypeClass()) {
			this.srcField.determineTypeClass();
		}

		if (this.transformedValue != null) {
			this.transformedValue = utilities.parseValue(this.transformedValue, this.srcField.getTypeClass());
		}
	}

	public boolean loadedWithDefaultValue() {
		return this.loadedWithDefaultValue;
	}

	public boolean isLoadedWithDstValue(DBConnectionInfo dstConnection) {

		boolean isDstDs = false;

		if (this.getTransformationDatasource() != null) {

			if (this.getTransformationDatasource() instanceof JdbcTableDestinationConfiguration) {
				isDstDs = true;
			} else {
				TableConfiguration conf = this.getTransformationDatasource().retrieveRelatedTableConf();

				if (conf != null) {

					if (conf.hasSchema() && utilities.isStringIn(conf.getSchema(), dstConnection.getSchema())
							&& DBUtilities.isSameDatabaseServer(dstConnection, conf.getRelatedConnInfo())) {

						isDstDs = true;
					}
				}
			}
		}

		return this.loadedWithDefaultValue || isDstDs;

	}

	public boolean skipRelationshipResolution(DBConnectionInfo dstConnection) {
		return this.isLoadedWithDefaultValue() || this.isLoadedWithDstValue(dstConnection)
				|| this.srcField.relationshipResolutionStrategy().skip();
	}

	@Override
	public String toString() {
		return this.srcField.getSrcField() + " = " + this.getTransformedValue() + ". Ds: "
				+ this.transformationDatasource;
	}

}
