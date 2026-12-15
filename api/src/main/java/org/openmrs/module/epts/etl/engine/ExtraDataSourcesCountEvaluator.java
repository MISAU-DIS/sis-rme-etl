package org.openmrs.module.epts.etl.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;

import org.openmrs.module.epts.etl.conf.EtlItemConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.JdbcTablePrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.PrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.types.ExtraDataSourcesCountMode;
import org.openmrs.module.epts.etl.connector.ConnectorReadRequest;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordWriter;
import org.openmrs.module.epts.etl.connector.capability.reader.ConnectorRecordReadersAggregator;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorRecordWritersAggregator;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.ThreadCurrentIntervals;
import org.openmrs.module.epts.etl.etl.processor.EtlProcessor;
import org.openmrs.module.epts.etl.etl.processor.transformer.TransformationType;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.EtlTransformationException;
import org.openmrs.module.epts.etl.exceptions.MissingRequiredTransformationObject;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.EtlInfo;
import org.openmrs.module.epts.etl.processor.TaskProcessor;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

/**
 * Counts the records to be processed by an etl item evaluating, for each
 * candidate record, the extra data sources and the destinations applyCondition
 * exactly as on the transformation. Used by
 * {@link ExtraDataSourcesCountMode#EVALUATE}.
 * <p>
 * A record is counted when, for at least one enabled destination, no required
 * extra data source returns empty and the destination applyCondition is
 * satisfied. Records which would fail on the transformation for other reasons
 * are counted, as they will be processed (and logged as failed).
 */
public class ExtraDataSourcesCountEvaluator {

	/**
	 * The max number of threads used on the evaluation. Each thread uses its own
	 * connections.
	 */
	private static final int MAX_THREADS = 4;

	private static final CommonUtilities utilities = CommonUtilities.getInstance();

	private final Engine<EtlDatabaseObject> engine;

	public ExtraDataSourcesCountEvaluator(Engine<EtlDatabaseObject> engine) {
		this.engine = engine;
	}

	public long count(long minRecordId, long maxRecordId) throws DBException {

		int qtyThreads;
		ThreadCurrentIntervals intervals;
		List<CompletableFuture<Long>> tasks;
		long total = 0;

		if (minRecordId > maxRecordId) {
			return 0;
		}

		qtyThreads = this.engine.getRelatedEtlOperationConfig().isDisableMultithreadingSearch() ? 1
				: Math.max(1, Math.min(MAX_THREADS, utilities.getAvailableProcessors()));

		this.engine.logWarn("Counting records of {} evaluating the extra data sources using {} thread(s)...",
				this.engine.getEtlItemConfiguration().getConfigCode(), qtyThreads);

		intervals = new ThreadCurrentIntervals(minRecordId, maxRecordId, qtyThreads);

		tasks = new ArrayList<>();

		for (IntervalExtremeRecord interval : intervals.getInternalIntervals()) {
			tasks.add(CompletableFuture.supplyAsync(() -> {

				try {
					return this.countWithinInterval(interval);
				} catch (DBException e) {
					throw new EtlExceptionImpl(e);
				}
			}));
		}

		try {

			for (CompletableFuture<Long> task : tasks) {
				total += task.get();
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new EtlExceptionImpl(e);
		} catch (ExecutionException e) {
			Throwable cause = e.getCause();

			if (cause instanceof EtlExceptionImpl && cause.getCause() instanceof DBException) {
				throw (DBException) cause.getCause();
			}

			if (cause instanceof RuntimeException) {
				throw (RuntimeException) cause;
			}

			throw new EtlExceptionImpl(e);
		}

		this.engine.logWarn("Evaluated count of {}: {} records", this.engine.getEtlItemConfiguration().getConfigCode(),
				total);

		return total;
	}

	private long countWithinInterval(IntervalExtremeRecord interval) throws DBException {
		EtlItemConfiguration item = this.engine.getEtlItemConfiguration();

		ConnectorRecordWritersAggregator writers = null;
		ConnectorRecordReadersAggregator readers = null;

		long count = 0;

		try {
			EtlProcessor processor;
			ConnectorRecordReader<EtlDatabaseObject> primaryReader;
			long batch;

			writers = item.createDestinationWriters(this.engine);
			readers = item.createSourceReaders(this.engine.getSearchParams(), this.engine, writers);

			processor = (EtlProcessor) this.engine.getController().initRelatedTaskProcessor(this.engine, interval,
					true);

			primaryReader = readers.getPrimary();

			batch = Math.max(1, this.engine.getRelatedEtlOperationConfig().getProcessingBatch());

			for (long min = interval.getMinRecordId(); min <= interval.getMaxRecordId(); min += batch) {
				long max = Math.min(interval.getMaxRecordId(), min + batch - 1);

				List<EtlDatabaseObject> records = primaryReader
						.read(new ConnectorReadRequest<>(new IntervalExtremeRecord(min, max), null, null, false));

				if (records == null) {
					continue;
				}

				for (EtlDatabaseObject record : records) {

					if (this.isToBeProcessed(processor, item, record, primaryReader, writers)) {
						count++;
					}
				}
			}
		} finally {
			// Read only work: the connections are released without commit
			this.engine.finalizeConnections(readers, writers);
		}

		return count;
	}

	boolean isToBeProcessed(EtlProcessor processor, EtlItemConfiguration item, EtlDatabaseObject srcRecord,
			ConnectorRecordReader<?> reader, ConnectorRecordWritersAggregator writers) throws DBException {

		PrimaryDataSourceConfiguration primary = item.getPrimaryDataSource();
		TableConfiguration primaryTable = primary.retrieveRelatedTableConf();
		List<EtlDestinationConfiguration> destinations;

		if (primaryTable != null && (!(primary instanceof JdbcTablePrimaryDataSourceConfiguration)
				|| !((JdbcTablePrimaryDataSourceConfiguration) primary).doNotUseAsDatasource())) {
			srcRecord.loadObjectIdData(primaryTable);
		}

		destinations = new ArrayList<>();

		if (item.getDestinations() != null) {

			for (EtlDestinationConfiguration dst : item.getDestinations()) {

				if (!Boolean.TRUE.equals(dst.isDisabled())) {
					destinations.add(dst);
				}
			}
		}

		if (destinations.isEmpty()) {
			return true;
		}

		for (EtlDestinationConfiguration dstConf : destinations) {
			ConnectorRecordWriter<?> writer = this.writerOf(writers, dstConf);

			EtlDatabaseObject transitional = dstConf.createRecordInstance();

			transitional.markAsNotCollactable();
			transitional.setEtlInfo(EtlInfo.initEtlRecord(processor, srcRecord, transitional));

			try {
				Set<EtlDatabaseObject> avaliableSrcObjects = dstConf.getTransformerInstance().collectSourceObjects(
						processor, srcRecord, srcRecord, transitional, null, dstConf, TransformationType.PRINCIPAL,
						reader, writer);

				if (transitional.getEtlDefaultEtlException() != null) {
					// The record will be processed and logged as failed
					return true;
				}

				if (dstConf.shouldBeProcessed(srcRecord, avaliableSrcObjects, reader, writer)) {
					return true;
				}
			} catch (MissingRequiredTransformationObject e) {
				// A required extra data source returned empty for this destination
				continue;
			} catch (EtlTransformationException e) {
				// The record will be processed and logged as failed
				return true;
			}
		}

		return false;
	}

	private ConnectorRecordWriter<?> writerOf(ConnectorRecordWritersAggregator writers,
			EtlDestinationConfiguration dstConf) {

		if (writers == null) {
			return null;
		}

		try {
			return writers.get(dstConf);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	/**
	 * Verifies if the evaluation can be performed by the given engine: only the etl
	 * processor knows how to collect the extra data sources.
	 */
	public static boolean isSupported(Engine<EtlDatabaseObject> engine) {
		TaskProcessor<EtlDatabaseObject> processor = engine.getController().initRelatedTaskProcessor(engine,
				new IntervalExtremeRecord(0, 0), false);

		return processor instanceof EtlProcessor;
	}
}
