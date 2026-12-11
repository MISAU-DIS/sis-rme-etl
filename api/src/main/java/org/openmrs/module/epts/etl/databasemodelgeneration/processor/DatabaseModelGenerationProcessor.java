package org.openmrs.module.epts.etl.databasemodelgeneration.processor;

import java.io.IOException;
import java.sql.Connection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

import org.openmrs.module.epts.etl.conf.AbstractTableConfiguration;
import org.openmrs.module.epts.etl.conf.DestinationConnectorConnections;
import org.openmrs.module.epts.etl.conf.JdbcTableDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.EtlItemConfiguration;
import org.openmrs.module.epts.etl.conf.EtlOperationConfig;
import org.openmrs.module.epts.etl.conf.datasource.JdbcTablePrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.PrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlAdditionalDataSource;
import org.openmrs.module.epts.etl.conf.interfaces.ParentTable;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.physical.FilePhysicalTableMetadataRepository;
import org.openmrs.module.epts.etl.conf.physical.PhysicalTableKey;
import org.openmrs.module.epts.etl.conf.physical.PhysicalTableKeyFactory;
import org.openmrs.module.epts.etl.conf.physical.PhysicalTableMetadata;
import org.openmrs.module.epts.etl.conf.physical.PhysicalTableMetadataFingerprint;
import org.openmrs.module.epts.etl.connector.capability.reader.ConnectorRecordReadersAggregator;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorRecordWritersAggregator;
import org.openmrs.module.epts.etl.controller.conf.tablemapping.FieldsMapping;
import org.openmrs.module.epts.etl.databasemodelgeneration.controller.DatabaseModelGenerationController;
import org.openmrs.module.epts.etl.databasemodelgeneration.model.DatabaseModelGenerationContext;
import org.openmrs.module.epts.etl.databasemodelgeneration.model.DatabaseModelGenerationRecord;
import org.openmrs.module.epts.etl.databasemodelgeneration.model.DatabaseModelGenerationSearchParams;
import org.openmrs.module.epts.etl.databasemodelgeneration.model.DatabaseModelManifest;
import org.openmrs.module.epts.etl.databasemodelgeneration.model.FileDatabaseModelManifestRepository;
import org.openmrs.module.epts.etl.engine.Engine;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord;
import org.openmrs.module.epts.etl.etl.model.LoadingType;
import org.openmrs.module.epts.etl.etl.processor.transformer.ParentOnDemandLoadTransformer;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.pojo.generic.EtlObjectConfiguration;
import org.openmrs.module.epts.etl.processor.TaskProcessor;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

/**
 * The processor responsible for transport synchronization files from origin to
 * destination site
 * <p>
 * This is temporariy transportation method which suppose that the origin and
 * destination are in the same matchine, so the transport process consist on
 * moving files from export directory to import directory
 * <p>
 * In the future a propery transportation method should be implemented.
 *
 * @author jpboane
 */
public class DatabaseModelGenerationProcessor
		extends org.openmrs.module.epts.etl.processor.JdbcTaskProcessor<DatabaseModelGenerationRecord> {

	private final DatabaseModelGenerationVisitTracker<String> generationVisitTracker;

	private final DatabaseModelGenerationVisitTracker<PhysicalTableKey> physicalMetadataVisitTracker;

	private boolean databaseModelGenerated;

	private Set<EtlItemConfiguration> visitedItemConfigurations;

	public DatabaseModelGenerationProcessor(Engine<DatabaseModelGenerationRecord> monitor, IntervalExtremeRecord limits,
			boolean runningInConcurrency) {
		super(monitor, limits, runningInConcurrency);

		this.generationVisitTracker = new DatabaseModelGenerationVisitTracker<>();
		this.physicalMetadataVisitTracker = new DatabaseModelGenerationVisitTracker<>();
		this.visitedItemConfigurations = Collections.newSetFromMap(new IdentityHashMap<>());
	}

	public boolean isDatabaseModelGenerated() {
		return this.databaseModelGenerated;
	}

	@Override
	public DatabaseModelGenerationSearchParams getSearchParams() {
		return (DatabaseModelGenerationSearchParams) super.getSearchParams();
	}

	/** JDBC datasource representing the current item on the ETL database. */
	public JdbcTablePrimaryDataSourceConfiguration getEtlDatabaseDataSource() {
		return super.getEtlItemConfiguration().getEtlDatabaseDataSource();
	}

	@Override
	public DatabaseModelGenerationController getRelatedOperationController() {
		return (DatabaseModelGenerationController) super.getRelatedOperationController();
	}

	@Override
	public void extractTransformAndLoad(boolean useMultiThreadSearch, ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers) throws DBException {
		this.getSearchParams().setProcessor(this);

		super.extractTransformAndLoad(false, readers, writers);
	}

	@Override
	public void transformAndLoad(List<DatabaseModelGenerationRecord> records, Connection srcConn, Connection dstConn)
			throws DBException {

		this.generateConfigurationTree(super.getEtlItemConfiguration(), super.getRelatedEtlOperationConfig(), srcConn,
				dstConn);

		super.getTaskResultInfo().addSuccessfulRecords(records);

		this.databaseModelGenerated = true;
	}

	private void generateConfigurationTree(EtlItemConfiguration item, EtlOperationConfig operationConfig,
			Connection srcConn, Connection dstConn) throws DBException {

		if (item == null || !this.visitedItemConfigurations.add(item)) {
			return;
		}

		item.init(super.getRelatedEtlConf(), item.isTesting(), srcConn);
		item.fullLoad(operationConfig);
		item.getEtlDatabaseDataSource();

		try (DestinationConnectorConnections destinationConnections = item.createDestinationConnections(this)) {
			DatabaseModelGenerationContext sourceContext = DatabaseModelGenerationContext
					.source(super.getRelatedEtlConfiguration().getDataModel(), srcConn);

			PrimaryDataSourceConfiguration primarySource = item.getPrimaryDataSource();

			if (!(primarySource instanceof JdbcTablePrimaryDataSourceConfiguration)
					|| !((JdbcTablePrimaryDataSourceConfiguration) primarySource).doNotUseAsDatasource()) {
				this.generate(sourceContext, primarySource);

				for (EtlAdditionalDataSource dataSource : item.getSource().getAvailableAdditionalDataSources()) {
					this.generate(sourceContext, dataSource);
				}
			}

			if (item.hasDestinations()) {

				for (org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration configuredDestination : item
						.getDestinations()) {
					JdbcTableDestinationConfiguration destination = configuredDestination.requireJdbcTableDestination();
					Connection destinationConnection;
					DatabaseModelGenerationContext destinationContext;

					if (destination.isDisabled() || !destinationConnections.isJdbc(configuredDestination)) {
						continue;
					}

					destinationConnection = destinationConnections.get(configuredDestination);
					destinationContext = DatabaseModelGenerationContext
							.destination(super.getRelatedEtlConfiguration().getDataModel(), destinationConnection);

					destination.init(item, srcConn, destinationConnection);

					this.generate(destinationContext, destination);

					this.generateOnDemandConfigurationTrees(destination, operationConfig, srcConn,
							destinationConnection);
				}
			}
		}

		if (item.hasChildItemConf()) {

			for (EtlItemConfiguration child : item.getChildItemConf()) {
				this.generateConfigurationTree(child, operationConfig, srcConn, dstConn);
			}
		}
	}

	private void generateOnDemandConfigurationTrees(JdbcTableDestinationConfiguration destination,
			EtlOperationConfig operationConfig, Connection srcConn, Connection dstConn) throws DBException {

		if (!destination.hasMapping()) {
			return;
		}

		destination.fullLoad();

		for (FieldsMapping mapping : destination.getMapping()) {

			ParentOnDemandLoadTransformer onDemand;

			if (!mapping.hasTransformer()) {
				continue;
			}
			mapping.tryToLoadTransformer(destination);
			mapping.getTransformerInstance().init();
			mapping.getTransformerInstance().determineTransformerType();

			if (!mapping.getTransformerType().isParentOnDemand()
					&& !mapping.getTransformerType().isParentOnDemandWithDefaults()) {
				continue;
			}

			onDemand = (ParentOnDemandLoadTransformer) mapping.getTransformerInstance();
			this.generateConfigurationTree(onDemand.getExistingParentItemConf(), operationConfig, srcConn, dstConn);
			this.generateConfigurationTree(onDemand.getOnDemandCreateParentItemConf(), operationConfig, srcConn,
					dstConn);
		}
	}

	private void generate(DatabaseModelGenerationContext context, EtlObjectConfiguration objectConfiguration) {

		String fullClassName;
		TableConfiguration tabConf;

		if (!utilities.stringHasValue(context.getPojoPackageName())) {
			throw new ForbiddenOperationException("No POJO package is configured for " + context.getSide());
		}

		fullClassName = objectConfiguration.generateFullClassName(context);

		if (!this.generationVisitTracker.begin(fullClassName)) {
			return;
		}

		try {

			if (!objectConfiguration.isFullLoaded()) {
				objectConfiguration.fullLoad();
			}

			objectConfiguration.generateRelatedPojoClass(context, true);
			this.persistPhysicalMetadata(context, objectConfiguration);
			this.generationVisitTracker.complete(fullClassName);

		} catch (DBException e) {
			this.generationVisitTracker.fail(fullClassName);
			throw new RuntimeException(e);
		} catch (RuntimeException e) {
			this.generationVisitTracker.fail(fullClassName);
			throw e;
		}

		tabConf = objectConfiguration.retrieveRelatedTableConf();

		if (tabConf != null) {

			if (tabConf.hasParentRefInfo() && tabConf.autoGenerateDataModelForParents()) {

				for (ParentTable p : tabConf.getParentRefInfo()) {
					this.generate(context, p);
				}
			}
		}
	}

	private void persistPhysicalMetadata(DatabaseModelGenerationContext context,
			EtlObjectConfiguration tableConfiguration) {

		AbstractTableConfiguration table;

		if (!(tableConfiguration instanceof AbstractTableConfiguration)) {
			return;
		}

		table = (AbstractTableConfiguration) tableConfiguration;

		if (table.getPhysicalTableConfiguration() == null) {
			return;
		}

		try {
			PhysicalTableKey key = PhysicalTableKeyFactory.create(table, context.getDataModelId(),
					context.getConnection());

			if (!this.physicalMetadataVisitTracker.begin(key)) {
				return;
			}

			try {
				FilePhysicalTableMetadataRepository repository;
				PhysicalTableMetadata metadata;
				boolean saved;
				PhysicalTableMetadata persistedMetadata;

				table.synchronizePhysicalTableConfiguration();
				repository = new FilePhysicalTableMetadataRepository(
						super.getRelatedEtlConfiguration().getSchemaMetadataDirectory());
				metadata = table.getPhysicalTableConfiguration().toMetadata(key);
				saved = repository.save(metadata,
						super.getRelatedEtlConfiguration().shouldOverrideExistingDataModelElement());
				persistedMetadata = saved ? metadata
						: repository.find(key).orElseThrow(() -> new IOException(
								"Existing physical metadata could not be loaded after it was preserved: " + key));
				new FileDatabaseModelManifestRepository(super.getRelatedEtlConfiguration().getSchemaMetadataDirectory())
						.record(new DatabaseModelManifest.Entry(key.toString(),
								tableConfiguration.generateFullClassName(context),
								PhysicalTableMetadataFingerprint.sha256(persistedMetadata)));
				this.physicalMetadataVisitTracker.complete(key);
			} catch (IOException | RuntimeException exception) {
				this.physicalMetadataVisitTracker.fail(key);
				throw exception;
			}
		} catch (IOException | java.sql.SQLException exception) {
			throw new RuntimeException("Could not persist physical metadata for " + table.getTableName(), exception);
		}
	}

	@Override
	public TaskProcessor<DatabaseModelGenerationRecord> initReloadRecordsWithDefaultParentsTaskProcessor(
			IntervalExtremeRecord limits) {
		return null;
	}

	@Override
	public void transform(EtlItemConfiguration etlItemConf, List<EtlDatabaseObject> etlObjects,
			EtlDatabaseObject parentMigratedRec, LoadingType loadingType, Connection srcConn, Connection dstConn)
			throws DBException {

		throw new ForbiddenOperationException("Unsupported method!");
	}

	/**
	 * Activates live-schema regeneration before table configurations can attach
	 * static physical metadata. Existing artifacts are preserved until the
	 * corresponding configuration tree element is actually regenerated.
	 */
	public static void prepareForRegeneration(EtlConfiguration configuration) {

		if (configuration == null || !configuration.shouldOverrideExistingDataModelElement()
				|| !hasDatabaseModelGenerationOperation(configuration)) {
			return;
		}

		configuration.setDatabaseModelRegenerationMode(true);
		configuration.getPhysicalTableConfigurationRegistry().clear();
	}

	private static boolean hasDatabaseModelGenerationOperation(EtlConfiguration configuration) {

		if (configuration.getOperations() == null) {
			return false;
		}

		for (EtlOperationConfig operation : configuration.getOperations()) {

			if (hasEnabledDatabaseModelGenerationOperation(operation)) {
				return true;
			}
		}

		return false;
	}

	private static boolean hasEnabledDatabaseModelGenerationOperation(EtlOperationConfig operation) {

		if (operation == null || operation.isDisabled()) {
			return false;
		}

		if (operation.getOperationType() != null && operation.isDatabaseModelGeneration()) {
			return true;
		}

		return hasEnabledDatabaseModelGenerationOperation(operation.getChild());
	}
}
