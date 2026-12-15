package org.openmrs.module.epts.etl.controller;

import java.util.List;

import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.Extension;
import org.openmrs.module.epts.etl.conf.interfaces.BaseConfiguration;
import org.openmrs.module.epts.etl.connector.ConnectorEndpoint;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.model.base.BaseDAO;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;
import org.openmrs.module.epts.etl.utilities.db.SQLUtilities;

public class SqlProcessFInalizer extends AbstractProcessFinalizer implements BaseConfiguration {

	public SqlProcessFInalizer(ProcessController relatedProcessController) {
		super(relatedProcessController);
	}

	@Override
	public List<Extension> getExtension() {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public void setExtension(List<Extension> extension) {
		// TODO Auto-generated method stub

	}

	@Override
	public EtlConfiguration getRelatedEtlConf() {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public void performeFinalizationTasks() {
		String sql = super.getRelatedProcessController().getRelatedEtlConf().getFinalizer().getSqlFinalizerQuery();

		OpenConnection conn = null;

		try {

			if (super.getRelatedFinalizerConf().hasConnector()) {
				conn = this.resolveConnector().openConnection(this);
			} else {
				conn = super.getRelatedProcessController().openConnection(this);
			}

			if (super.getRelatedProcessController().getSchemaInfoSrc() != null) {
				sql = SQLUtilities
						.tryToReplaceParamsInQuery(sql, super.getRelatedProcessController().getSchemaInfoSrc())
						.toString();
			}

			BaseDAO.executeQueryWithRetryOnError(sql, null, conn);

			conn.markAsSuccessifullyTerminated();
		} catch (DBException e) {
			throw new EtlExceptionImpl(e);
		} finally {
			this.finalizeConnection(conn, this);
		}
	}

	private DBConnectionInfo resolveConnector() {
		String connectorId;
		ConnectorEndpoint endpoint;

		connectorId = super.getRelatedFinalizerConf().getConnector();

		try {
			endpoint = super.getRelatedProcessController().getRelatedEtlConf().getInitializedConnectorRegistry()
					.get(connectorId);
		} catch (IllegalArgumentException e) {
			throw new EtlExceptionImpl("The finalizer connector is invalid: " + e.getMessage());
		}

		if (endpoint.getType() != ConnectorType.JDBC) {
			throw new EtlExceptionImpl("The finalizer connector '" + connectorId + "' is " + endpoint.getType()
					+ ". Only JDBC connectors can run the finalizer");
		}

		return endpoint.unwrap(DBConnectionInfo.class);
	}

}
