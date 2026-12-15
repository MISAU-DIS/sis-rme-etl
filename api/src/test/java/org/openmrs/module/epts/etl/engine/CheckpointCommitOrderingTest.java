package org.openmrs.module.epts.etl.engine;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;
import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.EtlItemConfiguration;
import org.openmrs.module.epts.etl.conf.EtlOperationConfig;
import org.openmrs.module.epts.etl.conf.interfaces.BaseConfiguration;
import org.openmrs.module.epts.etl.conf.types.ParallelProcessingStrategyType;
import org.openmrs.module.epts.etl.connector.ConnectorReadRequest;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordWriter;
import org.openmrs.module.epts.etl.connector.capability.reader.AbstractConnectorRecordReader;
import org.openmrs.module.epts.etl.connector.capability.reader.ConnectorRecordReadersAggregator;
import org.openmrs.module.epts.etl.connector.capability.writer.AbstractConnectorRecordWriter;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorRecordWritersAggregator;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorWriteRequest;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.ThreadCurrentIntervals;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.ThreadRecordIntervalsManager;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.TableOperationProgressInfo;
import org.openmrs.module.epts.etl.processor.TaskProcessor;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.conn.OpenConnection;
import org.openmrs.module.epts.etl.utilities.db.conn.RecordingConnection;
import org.openmrs.module.epts.etl.utilities.db.conn.RecordingConnection.State;

@RunWith(Parameterized.class)
public class CheckpointCommitOrderingTest {
	private final TestEngine engine;
	private final EngineProcessingStrategy strategy;

	public CheckpointCommitOrderingTest(ParallelProcessingStrategyType mode, boolean shared) {
		this.engine = new TestEngine(mode, shared);
		this.strategy = EngineProcessingStrategies.resolve(mode);
	}

	@Test
	public void checkpointMustFollowAllCommits() throws Exception {
		this.runStrategy();
		assertNull(this.engine.failure);
		assertTrue(this.engine.interval().isProcessed());
		assertEquals(1, Collections.frequency(this.engine.events, "checkpoint"));
		assertEquals("checkpoint", this.engine.events.get(this.engine.events.size() - 1));
		assertTrue(this.engine.connections.stream().anyMatch(c -> c.state.committed));
	}

	@Test
	public void destinationCommitFailureMustLeaveIntervalPending() {
		this.engine.failCommit = "dst";
		this.runExpectingFailure();
		assertFalse(this.engine.connections.stream().anyMatch(c -> c.state.committed));
	}

	@Test
	public void sourceCommitFailureMustLeaveIntervalPending() {
		this.engine.failCommit = "src";
		this.runExpectingFailure();
	}

	@Test
	public void auxiliaryPersistenceFailureMustLeaveIntervalPending() {
		this.engine.failAuxiliary = true;
		this.runExpectingFailure();
	}

	@Test
	public void emptyExtractionMustStillWaitForCommit() throws Exception {
		this.engine.emptyExtraction = true;
		this.runStrategy();
		assertTrue(this.engine.interval().isProcessed());
		assertEquals("checkpoint", this.engine.events.get(this.engine.events.size() - 1));
	}

	@Test
	public void emptyExtractionCommitFailureMustLeaveIntervalPending() {
		this.engine.emptyExtraction = true;
		this.engine.failCommit = "dst";
		this.runExpectingFailure();
	}

	@Test
	public void sourceOnlyTransactionMustCommitBeforeCheckpoint() throws Exception {
		this.engine.noDestinationConnection = true;
		this.runStrategy();
		assertTrue(this.engine.interval().isProcessed());
		assertEquals("checkpoint", this.engine.events.get(this.engine.events.size() - 1));
		assertTrue(this.engine.connections.stream().anyMatch(c -> c.state.committed));
	}

	private void runStrategy() throws Exception {
		this.strategy.process(this.engine, Collections.singletonList(this.engine.interval()));
	}

	private void runExpectingFailure() {
		Exception thrown = null;

		try {
			this.runStrategy();
		} catch (Exception e) {
			thrown = e;
		}
		assertTrue("Failure must be reported", thrown != null || this.engine.failure != null);
		assertFalse("Uncommitted interval must remain pending", this.engine.interval().isProcessed());
		assertFalse(this.engine.events.contains("checkpoint"));
		assertTrue(this.engine.connections.stream().allMatch(OpenConnection::isFinalized));
	}

	@Parameters(name = "{0}, shared={1}")
	public static Collection<Object[]> modes() {
		return Arrays.asList(new Object[][] { { ParallelProcessingStrategyType.SINGLE_THREAD, false },
				{ ParallelProcessingStrategyType.RANGE_PARTITIONING, false },
				{ ParallelProcessingStrategyType.RANGE_PARTITIONING, true },
				{ ParallelProcessingStrategyType.RESULT_PARTITIONING, false },
				{ ParallelProcessingStrategyType.RESULT_PARTITIONING, true },
				{ ParallelProcessingStrategyType.PARALLEL_TRANSFORM_SERIAL_PERSIST, false },
				{ ParallelProcessingStrategyType.PARALLEL_TRANSFORM_SERIAL_PERSIST, true } });
	}

	private static class TestEngine extends Engine<EtlDatabaseObject> {
		final List<String> events = Collections.synchronizedList(new ArrayList<>());
		final List<RecordingConnection> connections = Collections.synchronizedList(new ArrayList<>());
		final EtlConfiguration configuration = new EtlConfiguration();
		final EtlOperationConfig operation = new EtlOperationConfig();
		final EtlItemConfiguration item = new EtlItemConfiguration() {
			@Override
			public <R extends EtlDatabaseObject> ConnectorRecordReadersAggregator createSourceReaders(
					AbstractEtlSearchParams<R> searchParams, BaseConfiguration openedFrom,
					ConnectorRecordWritersAggregator writers) {
				ConnectorRecordReader<R> primary = this.createSourceReader(searchParams, openedFrom, null, writers);

				return new ConnectorRecordReadersAggregator(primary.unwrap(OpenConnection.class), primary,
						Collections.emptyMap(), Collections.emptyMap());
			}

			@Override
			public <R extends EtlDatabaseObject> ConnectorRecordReader<R> createSourceReader(
					AbstractEtlSearchParams<R> searchParams, BaseConfiguration openedFrom, OpenConnection etlSrcConn,
					ConnectorRecordWritersAggregator writers) {
				Connection src = TestEngine.this.connection("src");

				return new AbstractConnectorRecordReader<R>() {
					@Override
					public ConnectorResource getResource() {
						return null;
					}

					@Override
					public List<R> read(ConnectorReadRequest<R> request) {
						return Collections.emptyList();
					}

					@Override
					public <N> N unwrap(Class<N> nativeType) {
						return nativeType.cast(src);
					}

					@Override
					public void finalizeCapability(BaseConfiguration openedFrom) {
						// TODO Auto-generated method stub

					}

					@Override
					public void markAsSuccessifullyTerminected() {
						// TODO Auto-generated method stub

					}
				};
			}

			@Override
			public ConnectorRecordWritersAggregator createDestinationWriters(BaseConfiguration openedFrom) {
				OpenConnection dst = TestEngine.this.noDestinationConnection ? null : TestEngine.this.connection("dst");
				Map<ConnectorResource, ConnectorRecordWriter<? extends EtlDatabaseObject>> writers = new IdentityHashMap<>();

				if (dst == null) {
					return new ConnectorRecordWritersAggregator(writers, new IdentityHashMap<>());
				}
				writers.put(null, new AbstractConnectorRecordWriter<EtlDatabaseObject>() {
					@Override
					public ConnectorResource getResource() {
						return null;
					}

					@Override
					public org.openmrs.module.epts.etl.model.pojo.generic.EtlOperationResultHeader<EtlDatabaseObject> write(
							ConnectorWriteRequest<EtlDatabaseObject> request) {
						return null;
					}

					@Override
					public <N> N unwrap(Class<N> nativeType) {
						return nativeType.cast(dst);
					}

					@Override
					public void finalizeCapability(BaseConfiguration openedFrom) {
						dst.finalizeConnection(openedFrom);
					}

					@Override
					public void markAsSuccessifullyTerminected() {
						dst.markAsSuccessifullyTerminated();
					}
				});
				return new ConnectorRecordWritersAggregator(writers, new IdentityHashMap<>());
			}
		};
		final ThreadRecordIntervalsManager<EtlDatabaseObject> intervals;
		final ParallelProcessingStrategyType mode;
		String failCommit;
		boolean failAuxiliary;
		boolean emptyExtraction;
		boolean noDestinationConnection;
		Exception failure;

		TestEngine(ParallelProcessingStrategyType mode, boolean shared) {
			super(null, null, new TableOperationProgressInfo() {
				@Override
				public String getOperationId() {
					return "checkpoint-test";
				}
			});
			this.mode = mode;
			this.operation.setUseSharedConnectionPerThread(shared);
			this.operation.setMaxSupportedProcessors(1);
			this.intervals = new ThreadRecordIntervalsManager<EtlDatabaseObject>() {
				@Override
				public synchronized void save() {
					assertTrue("Connections must be finalized before checkpoint",
							TestEngine.this.connections.stream().allMatch(OpenConnection::isFinalized));
					assertTrue(TestEngine.this.interval().isProcessed());
					TestEngine.this.events.add("checkpoint");
				}
			};
			this.intervals.setCurrentLimits(new ThreadCurrentIntervals(1, 10, 1));
		}

		@Override
		public EtlConfiguration getRelatedEtlConf() {
			return this.configuration;
		}

		@Override
		public EtlItemConfiguration getEtlItemConfiguration() {
			return this.item;
		}

		@Override
		public EtlOperationConfig getRelatedEtlOperationConfig() {
			return this.operation;
		}

		@Override
		public ParallelProcessingStrategyType getParallelProcessingStrategy() {
			return this.mode;
		}

		@Override
		public ThreadRecordIntervalsManager<EtlDatabaseObject> getThreadRecordIntervalsManager() {
			return this.intervals;
		}

		IntervalExtremeRecord interval() {
			return this.intervals.getCurrentLimits().getInternalIntervals().get(0);
		}

		@Override
		void stopOperationDueError(Exception e) {
			this.failure = e;
		}

		@Override
		public OpenConnection tryToOpenDstConn(BaseConfiguration owner) {
			return this.noDestinationConnection ? null : this.connection("dst");
		}

		private OpenConnection connection(String name) {
			State state = new State();
			RecordingConnection connection;

			state.failCommit = name.equals(this.failCommit);
			connection = new RecordingConnection(this, name, this.events, state);
			this.connections.add(connection);
			return connection;
		}

		@Override
		public List<EtlDatabaseObject> extract(IntervalExtremeRecord interval,
				ConnectorRecordReader<EtlDatabaseObject> reader) {
			EtlDatabaseObject record;

			if (this.emptyExtraction) {
				return Collections.emptyList();
			}
			record = (EtlDatabaseObject) Proxy.newProxyInstance(this.getClass().getClassLoader(),
					new Class<?>[] { EtlDatabaseObject.class }, (proxy, method, args) -> {

						if (method.getName().equals("createACopy")) {
							return proxy;
						}
						return null;
					});
			return Collections.singletonList(record);
		}

		@Override
		void completeExtractedTask(TaskProcessor<EtlDatabaseObject> processor, ConnectorRecordReadersAggregator readers,
				ConnectorRecordWritersAggregator writers, boolean refreshProgress) throws DBException {
			processor.changeStatusToFinished();
		}

		@Override
		void flushPendingPersistence(ConnectorRecordReadersAggregator readers, ConnectorRecordWritersAggregator writers)
				throws DBException {

			if (this.failAuxiliary) {
				throw new IllegalStateException("Auxiliary persistence failed");
			}

		}

		@Override
		void flushPendingPersistenceUsingDedicatedConnection(ConnectorRecordReadersAggregator readers,
				ConnectorRecordWritersAggregator writers) throws DBException {
			this.flushPendingPersistence(null, null);

		}

		@Override
		TaskProcessor<EtlDatabaseObject> initConcurrentTaskProcessor(IntervalExtremeRecord interval, int index) {
			return this.initTaskProcessor(interval, true, "worker-" + index);
		}

		@Override
		TaskProcessor<EtlDatabaseObject> initTaskProcessor(IntervalExtremeRecord interval, boolean concurrent,
				String processorId) {
			TaskProcessor<EtlDatabaseObject> processor = new TaskProcessor<EtlDatabaseObject>(this, interval,
					concurrent) {
				@Override
				public void extractTransformAndLoad(boolean multi, ConnectorRecordReadersAggregator readers,
						ConnectorRecordWritersAggregator writers) {
				}

				@Override
				public void transformAndLoadExtractedRecords(List<EtlDatabaseObject> records,
						ConnectorRecordReadersAggregator readers, ConnectorRecordWritersAggregator writers) {
				}

				@Override
				public void transformExtractedRecords(List<EtlDatabaseObject> records,
						ConnectorRecordReadersAggregator readers, ConnectorRecordWritersAggregator writers) {
				}

				@Override
				public void loadTransformedRecords(List<EtlDatabaseObject> records,
						ConnectorRecordReadersAggregator readers, ConnectorRecordWritersAggregator writers) {
				}

				@Override
				public void transformAndLoad(List<EtlDatabaseObject> records, ConnectorRecordReadersAggregator readers,
						ConnectorRecordWritersAggregator writers) throws DBException {
				}

				@Override
				public TaskProcessor<EtlDatabaseObject> initReloadRecordsWithDefaultParentsTaskProcessor(
						IntervalExtremeRecord limits) {
					throw new UnsupportedOperationException();
				}
			};

			processor.setProcessorId(processorId);
			return processor;
		}
	}
}
