package org.openmrs.module.epts.etl.controller;

import java.util.List;

import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.Extension;
import org.openmrs.module.epts.etl.conf.interfaces.BaseConfiguration;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.model.base.BaseDAO;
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

			if (super.getRelatedFinalizerConf().getConnectionToUse().isMain()) {
				conn = super.getRelatedProcessController().tryToOpenMainConnection(this);
			} else if (super.getRelatedFinalizerConf().getConnectionToUse().isDst()) {
				conn = super.getRelatedProcessController().tryToOpenMainConnection(this);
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

}
