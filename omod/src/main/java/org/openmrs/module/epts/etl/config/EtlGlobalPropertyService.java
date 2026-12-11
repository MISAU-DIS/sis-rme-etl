package org.openmrs.module.epts.etl.config;

import org.openmrs.api.AdministrationService;
import org.openmrs.api.context.Context;
import org.springframework.stereotype.Service;

/**
 * Centralizes access to ETL Global Properties configured in OpenMRS.
 *
 * <p>
 * This service is responsible only for reading configuration. It does not
 * start, stop or restart the ETL.
 * </p>
 *
 * <p>
 * The OpenMRS AdministrationService is intentionally obtained lazily. This is
 * important because this bean may be created before the OpenMRS ServiceContext
 * is fully initialized.
 * </p>
 */
@Service
public class EtlGlobalPropertyService {

	// =========================================================
	// GENERIC
	// =========================================================

	// =========================================================
	// ETL PROCESSING
	// =========================================================

	// =========================================================
	// LOGGING
	// =========================================================

	// =========================================================
	// LOCATIONS / PROGRAMS
	// =========================================================

	// =========================================================
	// SOURCE DATABASE
	// =========================================================

	// =========================================================
	// DESTINATION DATABASE
	// =========================================================

	// =========================================================
	// EXTRACTION CONDITIONS
	// =========================================================

	// =========================================================
	// INDEX REBUILD
	// =========================================================

	// =========================================================
	// ERROR HANDLING
	// =========================================================

	private static final String PREFIX = "eptsetl.";

	/**
	 * Gets the OpenMRS AdministrationService lazily.
	 *
	 * <p>
	 * Do not call OpenMRS services from the constructor of this class.
	 * </p>
	 *
	 * @return OpenMRS AdministrationService
	 */
	private AdministrationService getAdministrationService() {
		return Context.getAdministrationService();
	}

	/**
	 * Indicates whether ETL startup is enabled.
	 */
	public boolean isEnabled() {
		return this.getBoolean("enabled", false);
	}

	/**
	 * Gets the ETL root directory.
	 */
	public String getRootDir() {
		return this.get("etlRootDir", "/opt/openmrs/etl");
	}

	/**
	 * Gets the ETL configuration directory.
	 */
	public String getConfDir() {
		return this.get("etlConfDir", "/opt/openmrs/etl/conf");
	}

	/**
	 * Gets the ETL startup configuration file.
	 *
	 * <p>
	 * When this property is not configured, the process service may fall back to
	 * {@code etlConfDir/etl.json}.
	 * </p>
	 */
	public String getStartupFile() {
		return this.get("startupFile");
	}

	public boolean isDebugMode() {
		return this.getBoolean("runInDebugMode", false);
	}

	public boolean isAutoCommit() {
		return this.getBoolean("autoCommit", false);
	}

	public String getParallelProcessingStrategy() {
		return this.get("parallelProcessingStrategy", "SINGLE_THREAD");
	}

	public int getProcessingBatch() {
		return this.getInt("processingBatch", 2000);
	}

	public boolean isDemographicsDisabled() {
		return this.getBoolean("disableDemographics", false);
	}

	public int getMaxSupportedProcessors() {
		return this.getInt("maxSupportedProcessors", 1);
	}

	public String getLogLevel() {
		return this.get("logLevel", "WARN");
	}

	public String getConfigurationLogLevel() {
		return this.get("logLevelConfiguration", "WARN");
	}

	public String getControllerLogLevel() {
		return this.get("logLevelController", "WARN");
	}

	public String getEngineLogLevel() {
		return this.get("logLevelEngine", "WARN");
	}

	public String getProcessorLogLevel() {
		return this.get("logLevelProcessor", "WARN");
	}

	public String getDaoLogLevel() {
		return this.get("logLevelDao", "WARN");
	}

	public String getConnectionLogLevel() {
		return this.get("logLevelConnection", "WARN");
	}

	public String getLocationName() {
		return this.get("locationName");
	}

	public String getHivDestinationLocationId() {
		return this.get("hivDestinationLocationId");
	}

	public String getSmiDestinationLocationId() {
		return this.get("smiDestinationLocationId");
	}

	public String getSyncDestinationLocationId() {
		return this.get("syncDestinationLocationId");
	}

	public String getDstTarvServiceId() {
		return this.get("dstTarvServiceId");
	}

	public String getDstCcrServiceId() {
		return this.get("dstCcrServiceId");
	}

	public int getTarvProgramId() {
		return this.getInt("tarvProgramId", 2);
	}

	public int getCcrProgramId() {
		return this.getInt("ccrProgramId", 6);
	}

	public int getPrepProgramId() {
		return this.getInt("prepProgramId", 25);
	}

	public String getSourceLocationList() {
		return this.get("srcLocationList");
	}

	public String getDatabaseDriver() {
		return this.get("driveClassName", "com.mysql.cj.jdbc.Driver");
	}

	public String getConnectionIsolationLevel() {
		return this.get("connectionIsolationLevel", "TRANSACTION_REPEATABLE_READ");
	}

	public boolean isExtraConditionEnabled() {
		return this.getBoolean("extraCondition", true);
	}

	public String getSyncFragments() {
		return this.get("syncFragments", "sync/sesp-sync-fragments/*.json");
	}

	public boolean isIncludedPatientExtraConditionEnabled() {
		return this.getBoolean("includedPatientExtraCondition", true);
	}

	public boolean isIncludedPersonExtraConditionEnabled() {
		return this.getBoolean("includedPersonExtraCondition", true);
	}

	public boolean isIncludedPersonBExtraConditionEnabled() {
		return this.getBoolean("includedPersonBExtraCondition", true);
	}

	/**
	 * Gets the interval used to determine when the application should perform an
	 * index rebuild.
	 *
	 * <p>
	 * The value is expressed in milliseconds.
	 * </p>
	 *
	 * <p>
	 * Default: 1,800,000 ms = 30 minutes.
	 * </p>
	 *
	 * @return rebuild interval in milliseconds
	 */
	public long getRebuildIndexRepeatInterval() {
		return this.getLong("rebuildIndexRepeatInterval", 1800000L);
	}

	public String getDefaultExceptionBehavior() {
		return this.get("defaultExceptionBehavior", "LOG");
	}

	public String getDefaultInconsistencyBehavior() {
		return this.get("defaultInconsistencyBehavior", "MARK_RECORD_AS_FAILED");
	}

	public String getStageRecordIssueBehavior() {
		return this.get("stageRecordIssueBehavior", "IGNORE");
	}

	/**
	 * Gets an ETL global property.
	 *
	 * @param property property name without the "eptsetl." prefix
	 * @return configured value or null when not configured
	 */
	public String get(String property) {
		return this.getAdministrationService().getGlobalProperty(PREFIX + property);
	}

	/**
	 * Gets an ETL global property with a default value.
	 *
	 * @param property     property name without the "eptsetl." prefix
	 * @param defaultValue value returned when the property is not configured
	 * @return configured value or default value
	 */
	public String get(String property, String defaultValue) {
		String value = this.get(property);

		if (value == null || value.trim().isEmpty()) {
			return defaultValue;
		}

		return value.trim();
	}

	/**
	 * Gets a boolean ETL global property.
	 *
	 * @param property     property name without the "eptsetl." prefix
	 * @param defaultValue default value
	 * @return configured value or default value
	 */
	public boolean getBoolean(String property, boolean defaultValue) {
		String value = this.get(property);

		if (value == null || value.trim().isEmpty()) {
			return defaultValue;
		}

		return Boolean.parseBoolean(value.trim());
	}

	/**
	 * Gets an integer ETL global property.
	 *
	 * @param property     property name without the "eptsetl." prefix
	 * @param defaultValue default value
	 * @return configured value or default value when parsing fails
	 */
	public int getInt(String property, int defaultValue) {
		String value = this.get(property);

		if (value == null || value.trim().isEmpty()) {
			return defaultValue;
		}

		try {
			return Integer.parseInt(value.trim());
		} catch (NumberFormatException e) {
			return defaultValue;
		}
	}

	/**
	 * Gets a long ETL global property.
	 *
	 * @param property     property name without the "eptsetl." prefix
	 * @param defaultValue default value
	 * @return configured value or default value when parsing fails
	 */
	public long getLong(String property, long defaultValue) {
		String value = this.get(property);

		if (value == null || value.trim().isEmpty()) {
			return defaultValue;
		}

		try {
			return Long.parseLong(value.trim());
		} catch (NumberFormatException e) {
			return defaultValue;
		}
	}

	private String connectionProperty(String flow, String suffix) {

		if (!"sync".equals(flow) && !"migr".equals(flow)) {
			throw new IllegalArgumentException("Expected sync or migr flow");
		}
		return flow + suffix;
	}

	public String getSourceDatabase(String flow) {
		return this.get(this.connectionProperty(flow, "SrcDb"));
	}

	public String getSourceUsername(String flow) {
		return this.get(this.connectionProperty(flow, "SrcUserName"));
	}

	public String getSourcePassword(String flow) {
		return this.get(this.connectionProperty(flow, "SrcUserPassword"));
	}

	public String getSourceConnectionUri(String flow) {
		return this.get(this.connectionProperty(flow, "SrcConnectionURI"));
	}

	public String getDestinationDatabase(String flow) {
		return this.get(this.connectionProperty(flow, "DstDb"));
	}

	public String getDestinationUsername(String flow) {
		return this.get(this.connectionProperty(flow, "DstUserName"));
	}

	public String getDestinationPassword(String flow) {
		return this.get(this.connectionProperty(flow, "DstUserPassword"));
	}

	public String getDestinationConnectionUri(String flow) {
		return this.get(this.connectionProperty(flow, "DstConnectionURI"));
	}
}