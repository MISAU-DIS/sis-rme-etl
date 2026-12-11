package org.openmrs.module.epts.etl.model;

import java.io.File;
import java.io.IOException;
import java.util.Properties;

import org.openmrs.module.epts.etl.conf.AbstractTableConfiguration;
import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.EtlOperationConfig;
import org.openmrs.module.epts.etl.conf.types.EtlOperationType;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.conf.ConnectorEndpointConfiguration;
import org.openmrs.module.epts.etl.controller.ProcessController;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.utilities.ClassPathUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.io.FileUtilities;
import org.openmrs.util.OpenmrsUtil;

public class ConfVM {

	private static final String INSTALATION_TAB = "1";

	private static final String OPERATIONS_TAB = "2";

	private static final String OPENMRS_CONNECTOR_ID = "openmrs";

	private static ConfVM sourceConfVM;

	private static ConfVM destConfVM;

	private static String TABLES_TAB = "3";

	private EtlConfiguration etlConfiguration;

	private EtlConfiguration otherSyncConfiguration;

	private String activeTab;

	private EtlOperationConfig selectedOperation;

	private AbstractTableConfiguration selectedTable;

	private File configFile;

	private String statusMessage;

	private final String installationType;

	private ConfVM(String installationType) throws IOException, DBException {
		this.installationType = installationType;
		this.etlConfiguration = new EtlConfiguration();

		this.reset();
	}

	public String getActiveTab() {
		return this.activeTab;
	}

	public EtlOperationConfig getSelectedOperation() {
		return this.selectedOperation;
	}

	public void setSelectedOperation(EtlOperationConfig selectedOperation) {
		this.selectedOperation = selectedOperation;
	}

	public AbstractTableConfiguration getSelectedTable() {
		return this.selectedTable;
	}

	public void setSelectedTable(AbstractTableConfiguration selectedTable) {
		this.selectedTable = selectedTable;
	}

	public String getStatusMessage() {
		return this.statusMessage;
	}

	public void setStatusMessage(String statusMessage) {
		this.statusMessage = statusMessage;
	}

	public EtlConfiguration getSyncConfiguration() {
		return this.etlConfiguration;
	}

	public void setSyncConfiguration(EtlConfiguration etlConfiguration) {
		this.etlConfiguration = etlConfiguration;
	}

	private boolean isSourceInstallation() {
		return "source".equalsIgnoreCase(this.installationType);
	}

	public boolean isInstallationTabActive() {
		return this.activeTab.equals(ConfVM.INSTALATION_TAB);
	}

	public boolean isOperationsTabActive() {
		return this.activeTab.equals(ConfVM.OPERATIONS_TAB);
	}

	public boolean isTablesTabActive() {
		return this.activeTab.equals(ConfVM.TABLES_TAB);
	}

	private void determineOtherSyncConfiguration() throws DBException {
		String rootDirectory = OpenmrsUtil.getApplicationDataDirectory();

		String otherConfFile = this.isSourceInstallation() ? "dest_sync_config.json" : "source_sync_config.json";

		File otherConfigFile = new File(rootDirectory + FileUtilities.getPathSeparator() + "resources"
				+ FileUtilities.getPathSeparator() + otherConfFile);

		if (otherConfigFile.exists()) {

			try {
				this.otherSyncConfiguration = ConfVM.getInstance(this.isSourceInstallation() ? "destination" : "source")
						.getSyncConfiguration();
			} catch (IOException e) {
				throw new ForbiddenOperationException(e);
			}
		}
	}

	private void reset() throws IOException, DBException {
		EtlConfiguration reloadedSyncConfiguration = null;
		String rootDirectory;
		String configFileName;

		this.activeTab = ConfVM.INSTALATION_TAB;

		rootDirectory = OpenmrsUtil.getApplicationDataDirectory();

		configFileName = this.isSourceInstallation() ? "source_sync_config.json" : "dest_sync_config.json";

		this.configFile = new File(rootDirectory + FileUtilities.getPathSeparator() + "sync"
				+ FileUtilities.getPathSeparator() + "conf" + FileUtilities.getPathSeparator() + configFileName);

		if (this.configFile.exists()) {
			reloadedSyncConfiguration = EtlConfiguration.loadFromFile(this.configFile);
		} else {
			String json = this.isSourceInstallation() ? ConfigData.generateDefaultSourcetConfig()
					: ConfigData.generateDefaultDestinationConfig();
			Properties properties;
			File openMrsRuntimePropertyFile;
			ConnectorEndpointConfiguration openMrsConnector;

			reloadedSyncConfiguration = EtlConfiguration.loadFromJSON(json, new File(""));

			reloadedSyncConfiguration.setEtlRootDirectory(rootDirectory + FileUtilities.getPathSeparator() + "sync"
					+ FileUtilities.getPathSeparator() + "data");
			reloadedSyncConfiguration.setRelatedConfFile(this.configFile);

			properties = new Properties();

			openMrsRuntimePropertyFile = new File(
					rootDirectory + FileUtilities.getPathSeparator() + "openmrs-runtime.properties");

			properties.load(FileUtilities.createStreamFromFile(openMrsRuntimePropertyFile));

			openMrsConnector = new ConnectorEndpointConfiguration();
			openMrsConnector.setId(ConfVM.OPENMRS_CONNECTOR_ID);
			openMrsConnector.setType(ConnectorType.JDBC);
			openMrsConnector.setUri(properties.getProperty("connection.url"));
			openMrsConnector.setUserName(properties.getProperty("connection.username"));
			openMrsConnector.setPassword(properties.getProperty("connection.password"));

			reloadedSyncConfiguration.setConnectors(java.util.Collections.singletonList(openMrsConnector));
			reloadedSyncConfiguration.setDefaultSourceConnector(ConfVM.OPENMRS_CONNECTOR_ID);
		}

		reloadedSyncConfiguration.setRelatedController(this.etlConfiguration.getRelatedController() == null
				? new ProcessController(null, reloadedSyncConfiguration)
				: this.etlConfiguration.getRelatedController());

		reloadedSyncConfiguration.setClassPath(java.util.Collections.singletonList(retrieveClassPath()));
		reloadedSyncConfiguration.setModuleRootDirectory(retrieveModuleFolder());

		this.etlConfiguration = reloadedSyncConfiguration;

		if (this.isSourceInstallation()) {

			if (this.etlConfiguration.getOriginAppLocationCode() == null) {
				// this.syncConfiguration.tryToDetermineOriginAppLocationCode();
			}
		}

	}

	public void selectOperation(EtlOperationType operationType) {

		if (operationType != null) {
			this.selectedOperation = this.etlConfiguration.findOperation(operationType);
		} else {
			this.selectedOperation = null;
		}
	}

	public void selectTable(String tableName) {
		this.selectedTable = this.etlConfiguration.findSyncTableConfigurationOnAllTables(tableName);

		if (this.etlConfiguration.find(this.selectedTable) == null || !this.selectedTable.isFullLoaded()) {

			try {
				this.selectedTable.fullLoad();
			} catch (DBException e) {
				throw new RuntimeException(e);
			}
		}
	}

	public void activateTab(String tab) {
		this.activeTab = tab;
	}

	public void save() {
		FileUtilities.removeFile(this.configFile.getAbsolutePath());

		FileUtilities.write(this.configFile.getAbsolutePath(), this.etlConfiguration.parseToJSON());

		// Make others not automcatic start

		if (this.otherSyncConfiguration != null && this.otherSyncConfiguration.getRelatedConfFile().exists()) {

			FileUtilities.removeFile(this.otherSyncConfiguration.getRelatedConfFile().getAbsolutePath());

			FileUtilities.write(this.otherSyncConfiguration.getRelatedConfFile().getAbsolutePath(),
					this.otherSyncConfiguration.parseToJSON());
		}
	}

	protected static String retrieveClassPath() {
		return ClassPathUtilities.retrieveModuleJar().getAbsolutePath();
	}

	protected static File retrieveModuleFolder() {
		return ClassPathUtilities.retrieveModuleFolder();
	}

	public static ConfVM getInstance(String installationType) throws IOException, DBException {

		ConfVM vm = null;

		if (installationType.equals("source")) {

			if (sourceConfVM != null) {
				vm = sourceConfVM;

				vm.reset();
			} else {
				vm = new ConfVM(installationType);
			}

			sourceConfVM = vm;

			if (destConfVM != null) {
				vm.otherSyncConfiguration = destConfVM.getSyncConfiguration();
			}

		} else {

			if (destConfVM != null) {
				vm = destConfVM;

				vm.reset();
			} else {
				vm = new ConfVM(installationType);

			}

			if (sourceConfVM != null) {
				vm.otherSyncConfiguration = sourceConfVM.getSyncConfiguration();
			}

			destConfVM = vm;
		}

		if (vm.otherSyncConfiguration == null) {
			vm.determineOtherSyncConfiguration();
		}

		return vm;
	}
}
