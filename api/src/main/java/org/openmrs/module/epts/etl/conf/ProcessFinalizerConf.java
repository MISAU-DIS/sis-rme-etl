package org.openmrs.module.epts.etl.conf;

import org.openmrs.module.epts.etl.controller.ProcessFinalizer;
import org.openmrs.module.epts.etl.controller.SqlProcessFInalizer;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;

public class ProcessFinalizerConf {

	/**
	 * The finalizer class
	 */
	private String finalizerFullClassName;

	private String sqlFinalizerQuery;

	private Class<? extends ProcessFinalizer> finalizerClazz;

	/**
	 * The JDBC connector, from the connector catalog, where the finalizer runs.
	 * When omitted the defaultSourceConnector is used.
	 */
	private String connector;

	public String getFinalizerFullClassName() {
		return this.finalizerFullClassName;
	}

	public void setFinalizerFullClassName(String finalizerFullClassName) {
		this.finalizerFullClassName = finalizerFullClassName;
	}

	public String getSqlFinalizerQuery() {
		return this.sqlFinalizerQuery;
	}

	public void setSqlFinalizerQuery(String sqlFinalizerQuery) {
		this.sqlFinalizerQuery = sqlFinalizerQuery;
	}

	public Class<? extends ProcessFinalizer> getFinalizerClazz() {
		return this.finalizerClazz;
	}

	public void setFinalizerClazz(Class<? extends ProcessFinalizer> finalizerClazz) {
		this.finalizerClazz = finalizerClazz;
	}

	public String getConnector() {
		return this.connector;
	}

	public void setConnector(String connector) {
		this.connector = connector;
	}

	public boolean hasSqlFinalizerQuery() {
		return CommonUtilities.getInstance().stringHasValue(this.getSqlFinalizerQuery());
	}

	public boolean hasConnector() {
		return CommonUtilities.getInstance().stringHasValue(this.getConnector());
	}

	public boolean hasFinalizerFullClassName() {
		return CommonUtilities.getInstance().stringHasValue(this.getFinalizerFullClassName());
	}

	@SuppressWarnings("unchecked")
	public <S extends ProcessFinalizer> void loadFinalizer() {

		try {

			ClassLoader loader;
			Class<S> c;

			if (this.hasSqlFinalizerQuery() && !this.hasFinalizerFullClassName()) {
				this.setFinalizerFullClassName(SqlProcessFInalizer.class.getCanonicalName());
			}

			loader = ProcessFinalizer.class.getClassLoader();

			c = (Class<S>) loader.loadClass(this.getFinalizerFullClassName());

			this.finalizerClazz = (Class<S>) c;

			if (SqlProcessFInalizer.class.isAssignableFrom(this.finalizerClazz)) {

				if (!this.hasSqlFinalizerQuery()) {
					throw new ForbiddenOperationException("You must specifiy the 'sqlFinalizerQuery'");
				} else {

				}
			}
		} catch (ClassNotFoundException e) {
		}
	}

}
