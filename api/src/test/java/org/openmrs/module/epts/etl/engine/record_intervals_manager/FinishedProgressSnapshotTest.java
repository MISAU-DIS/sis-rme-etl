package org.openmrs.module.epts.etl.engine.record_intervals_manager;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.util.Date;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.openmrs.module.epts.etl.conf.types.EtlOperationStatus;
import org.openmrs.module.epts.etl.engine.EtlProgressMeter;

public class FinishedProgressSnapshotTest {

	@Rule
	public TemporaryFolder tmp = new TemporaryFolder();

	@Test
	public void finishedProgressIsWrittenAndReadBackFromTheThreadsFile() throws Exception {
		String fileName = new File(this.tmp.getRoot(), "threads/etl_for_person_using_x").getAbsolutePath();
		FinishedProgressSnapshot loaded;
		EtlProgressMeter pm;

		ThreadRecordIntervalsManager.writeFinishedProgress(fileName, "etl_for_person_using_x",
				snapshot(EtlOperationStatus.FINISHED));

		loaded = ThreadRecordIntervalsManager.tryToLoadFinishedProgress(fileName);

		assertEquals(10, loaded.getMinRecordId());
		assertEquals(500, loaded.getMaxRecordId());
		assertEquals(300, loaded.getTotal());
		assertEquals(290, loaded.getProcessed());

		pm = loaded.toProgressMeter();

		assertTrue(pm.isFinished());
		assertEquals(500, pm.getMaxRecordId());
		assertEquals(120, pm.getProcessingTimer().getElapsedSeconds(), 0.001);
		assertEquals("A finished item must not accumulate pause time", 30, pm.getPauseTimer().getElapsedSeconds(),
				0.001);
	}

	@Test
	public void savedIntervalsAreKeptWhenTheFinishedProgressIsWritten() throws Exception {
		File file = new File(this.tmp.getRoot(), "threads/item");
		ThreadRecordIntervalsManager<?> limits;
		String json;

		file.getParentFile().mkdirs();

		limits = new ThreadRecordIntervalsManager<>();
		limits.setThreadCode("item");
		limits.setMinRecordId(1);
		limits.setMaxRecordId(999);
		Files.write(file.toPath(), limits.parseToJSON().getBytes());

		ThreadRecordIntervalsManager.writeFinishedProgress(file.getAbsolutePath(), "item",
				snapshot(EtlOperationStatus.FINISHED));

		json = new String(Files.readAllBytes(file.toPath()));

		assertTrue(json, json.contains("999"));
		assertEquals(500,
				ThreadRecordIntervalsManager.tryToLoadFinishedProgress(file.getAbsolutePath()).getMaxRecordId());
	}

	@Test
	public void notFinishedMissingOrUnreadableFileFallsBackToTheDatabase() throws Exception {
		File notFinished = new File(this.tmp.getRoot(), "threads/not_finished");
		File broken;
		File legacy;
		ThreadRecordIntervalsManager<?> limits;

		ThreadRecordIntervalsManager.writeFinishedProgress(notFinished.getAbsolutePath(), "not_finished",
				snapshot(EtlOperationStatus.RUNNING));
		assertNull(ThreadRecordIntervalsManager.tryToLoadFinishedProgress(notFinished.getAbsolutePath()));

		assertNull(ThreadRecordIntervalsManager
				.tryToLoadFinishedProgress(new File(this.tmp.getRoot(), "threads/missing").getAbsolutePath()));

		broken = this.tmp.newFile("broken");
		Files.write(broken.toPath(), "{not json".getBytes());
		assertNull(ThreadRecordIntervalsManager.tryToLoadFinishedProgress(broken.getAbsolutePath()));

		legacy = new File(this.tmp.getRoot(), "legacy");
		limits = new ThreadRecordIntervalsManager<>();
		limits.setThreadCode("legacy");
		Files.write(legacy.toPath(), limits.parseToJSON().getBytes());
		assertNull(ThreadRecordIntervalsManager.tryToLoadFinishedProgress(legacy.getAbsolutePath()));
	}

	private static FinishedProgressSnapshot snapshot(EtlOperationStatus status) {
		FinishedProgressSnapshot s = new FinishedProgressSnapshot();

		s.setStatus(status.name());
		s.setMinRecordId(10);
		s.setMaxRecordId(500);
		s.setTotal(300);
		s.setProcessed(290);
		s.setProcessingTime(120);
		s.setPauseTime(30);
		s.setStartTime(new Date(1000000L).getTime());
		s.setFinishTime(new Date(2000000L).getTime());
		return s;
	}
}
