package org.openmrs.module.epts.etl.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.openmrs.module.epts.etl.connector.capability.reader.ConnectorRecordReadersAggregator;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorRecordWritersAggregator;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.pojo.generic.EtlOperationResultHeader;
import org.openmrs.module.epts.etl.processor.TaskProcessor;
import org.openmrs.module.epts.etl.utilities.concurrent.EtlThreadFactory;

/** Executes complete ETL pipelines over independent identifier ranges. */
public class RangePartitioningProcessingStrategy implements EngineProcessingStrategy {

	@Override
	public <T extends EtlDatabaseObject> void process(Engine<T> engine, List<IntervalExtremeRecord> intervals)
			throws Exception {

		EtlThreadFactory<T> threadFactory;
		ExecutorService executor;
		List<CompletableFuture<Void>> tasks;

		engine.logDebug("Initializing " + intervals.size() + " processors to performe task on a interval "
				+ engine.getThreadRecordIntervalsManager().getCurrentLimits() + "!".toUpperCase());

		boolean sharedConnections = engine.getRelatedEtlOperationConfig().isUseSharedConnectionPerThread();

		engine.resetCurrentTaskProcessor(intervals.size());
		engine.resetRecordsWithDefaultParents();

		threadFactory = new EtlThreadFactory<>(engine);
		executor = Executors.newFixedThreadPool(intervals.size(), threadFactory);

		tasks = new ArrayList<>(intervals.size());

		ConnectorRecordWritersAggregator sharedWriters = engine.getEtlItemConfiguration()
				.createDestinationWriters(engine);
		ConnectorRecordReadersAggregator sharedReaders = engine.getEtlItemConfiguration()
				.createSourceReaders(engine.getSearchParams(), engine, sharedWriters);

		try {

			List<EtlOperationResultHeader<T>> results;
			boolean hasRecordsWithDefaultParents;

			for (int i = 0; i < intervals.size(); i++) {
				TaskProcessor<T> processor = engine.initConcurrentTaskProcessor(intervals.get(i), i);

				engine.getCurrentTaskProcessor().add(processor);
				tasks.add(CompletableFuture.runAsync(
						() -> engine.processRangePartition(processor, sharedConnections, sharedReaders, sharedWriters),
						executor));
			}

			CompletableFuture.allOf(tasks.toArray(new CompletableFuture[0])).get();

			results = this.collectResults(engine.getCurrentTaskProcessor());

			if (EtlOperationResultHeader.hasAtLeastOneFatalError(results)) {
				engine.stopOperationDueError(
						EtlOperationResultHeader.getDefaultResultWithFatalError(results).getFatalException());
				return;
			}

			// They must be reloaded before the engine moves to the next interval
			hasRecordsWithDefaultParents = engine.mustReloadRecordsWithDefaultParents();

			this.persistPendingData(engine, sharedConnections, sharedReaders, sharedWriters);

			// The pending data was written with these connections even when each worker
			// uses
			// its own
			if (!engine.getRelatedEtlConf().hasTestingItem()) {
				engine.markConnectionsAsSuccessfullyTerminated(sharedReaders, sharedWriters);
			}

			engine.finalizeConnections(sharedReaders, sharedWriters);

			// Workers and auxiliary persistence have all committed before publishing
			// completion.
			for (IntervalExtremeRecord interval : intervals) {
				interval.markAsProcessed();
			}

			if (!hasRecordsWithDefaultParents) {
				engine.getThreadRecordIntervalsManager().getCurrentLimits().markSkippedRecordsAsProcessed();
			}

			if (!engine.getRelatedEtlConf().hasTestingItem()) {
				engine.getThreadRecordIntervalsManager().save();
			}
		} finally {

			try {
				engine.finalizeConnections(sharedReaders, sharedWriters);
			} finally {
				engine.shutdownExecutor(executor);
			}
		}
	}

	private <T extends EtlDatabaseObject> List<EtlOperationResultHeader<T>> collectResults(
			List<TaskProcessor<T>> processors) {
		List<EtlOperationResultHeader<T>> results = new ArrayList<>(processors.size());

		for (TaskProcessor<T> processor : processors) {
			results.add(processor.getTaskResultInfo());
		}
		return results;
	}

	private void persistPendingData(Engine<?> engine, boolean sharedConnections,
			ConnectorRecordReadersAggregator readers, ConnectorRecordWritersAggregator writers) throws Exception {

		if (engine.getRelatedEtlConf().hasTestingItem()) {
			engine.discardPendingPersistence();
		} else if (sharedConnections) {
			engine.flushPendingPersistence(readers, writers);
		} else {
			engine.flushPendingPersistenceUsingDedicatedConnection(readers, writers);
		}
	}

}
