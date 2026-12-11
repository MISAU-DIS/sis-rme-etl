package org.openmrs.module.epts.etl.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.openmrs.module.epts.etl.connector.capability.reader.ConnectorRecordReadersAggregator;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorRecordWritersAggregator;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.processor.TaskProcessor;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.concurrent.EtlThreadFactory;

/** Transforms in parallel and loads the transformed result with one worker. */
public class ParallelTransformSerialPersistProcessingStrategy extends AbstractResultPartitioningProcessingStrategy {
	private static final CommonUtilities UTILITIES = CommonUtilities.getInstance();

	@SuppressWarnings("unchecked")
	@Override
	protected <T extends EtlDatabaseObject> void processQueue(Engine<T> engine, IntervalExtremeRecord interval,
			List<T> records, Queue<T> queue, int processorCount, EtlThreadFactory<T> threadFactory,
			ConnectorRecordReadersAggregator readers, ConnectorRecordWritersAggregator writers) throws Exception {

		boolean sharedConnections = engine.getRelatedEtlOperationConfig().isUseSharedConnectionPerThread();

		ExecutorService executor = Executors.newFixedThreadPool(processorCount, threadFactory);
		List<CompletableFuture<Void>> tasks;
		TaskProcessor<T> loader;

		engine.resetCurrentTaskProcessor(processorCount + 1);

		tasks = new ArrayList<>(processorCount);

		try {

			for (int i = 0; i < processorCount; i++) {
				TaskProcessor<T> transformer = engine.initConcurrentTaskProcessor(interval, i);

				engine.getCurrentTaskProcessor().add(transformer);

				tasks.add(CompletableFuture.runAsync(() -> engine.consumeTransformationQueue(transformer, queue,
						sharedConnections, readers, writers), executor));
			}

			CompletableFuture.allOf(tasks.toArray(new CompletableFuture[0])).get();
			engine.assertNoProcessorFailed(engine.getCurrentTaskProcessor());
		} finally {
			engine.shutdownExecutor(executor);
		}

		loader = engine.initConcurrentTaskProcessor(interval, processorCount);

		engine.getCurrentTaskProcessor().add(loader);

		loader.changeStatusToRunning();

		loader.loadTransformedRecords(records, readers, writers);

		engine.completeExtractedTask(loader, readers, writers, true);
		engine.assertNoProcessorFailed(UTILITIES.parseToList(loader));
	}
}
