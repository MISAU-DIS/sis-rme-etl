package org.openmrs.module.epts.etl.etl.model.persistence;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantLock;

import org.openmrs.module.epts.etl.connector.capability.reader.ConnectorRecordReadersAggregator;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorRecordWritersAggregator;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

/**
 * Coordinates all auxiliary persistence produced by concurrent ETL workers.
 * Requests may be flushed globally, by owner, by type, or by owner and type.
 */
public class EnginePersistenceCoordinator {

	private Map<Object, List<EnginePersistenceRequest>> pendingByOwner = new LinkedHashMap<>();

	private final ReentrantLock flushLock = new ReentrantLock();

	public synchronized void register(Object owner, EnginePersistenceRequest request) {

		List<EnginePersistenceRequest> ownerPending;

		if (request == null || request.size() == 0) {
			return;
		}

		ownerPending = this.pendingByOwner.get(owner);

		if (ownerPending == null) {
			ownerPending = new ArrayList<>();
			this.pendingByOwner.put(owner, ownerPending);
		}
		ownerPending.add(request);
	}

	public void flush(ConnectorRecordReadersAggregator readers, ConnectorRecordWritersAggregator writers)
			throws DBException {
		this.flush(null, null, readers, writers);
	}

	public void flush(Object owner, ConnectorRecordReadersAggregator readers, ConnectorRecordWritersAggregator writers)
			throws DBException {
		this.flush(owner, null, readers, writers);
	}

	public void flush(PersistenceType type, ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers) throws DBException {
		this.flush(null, type, readers, writers);
	}

	public void flush(Object owner, PersistenceType type, ConnectorRecordReadersAggregator readers,
			ConnectorRecordWritersAggregator writers) throws DBException {
		this.flushLock.lock();

		try {
			Map<Object, List<EnginePersistenceRequest>> toPersist = this.drain(owner, type);

			this.persist(toPersist, readers, writers);
		} finally {
			this.flushLock.unlock();
		}
	}

	private void persist(Map<Object, List<EnginePersistenceRequest>> toPersist,
			ConnectorRecordReadersAggregator readers, ConnectorRecordWritersAggregator writers) throws DBException {

		try {

			for (List<EnginePersistenceRequest> batch : toPersist.values()) {

				for (EnginePersistenceRequest request : batch) {
					request.persist(readers, writers);
				}
			}
		} catch (DBException e) {
			this.restore(toPersist);
			throw e;
		} catch (RuntimeException e) {
			this.restore(toPersist);
			throw e;
		}
	}

	private synchronized Map<Object, List<EnginePersistenceRequest>> drain(Object owner, PersistenceType type) {

		Iterator<Map.Entry<Object, List<EnginePersistenceRequest>>> owners;

		if (owner == null && type == null) {
			Map<Object, List<EnginePersistenceRequest>> drained = this.pendingByOwner;

			this.pendingByOwner = new LinkedHashMap<>();
			return drained;
		}

		Map<Object, List<EnginePersistenceRequest>> drained = new LinkedHashMap<>();
		owners = this.pendingByOwner.entrySet().iterator();

		while (owners.hasNext()) {
			Map.Entry<Object, List<EnginePersistenceRequest>> entry = owners.next();
			List<EnginePersistenceRequest> selected;
			Iterator<EnginePersistenceRequest> requests;

			if (owner != null && !Objects.equals(owner, entry.getKey())) {
				continue;
			}

			selected = new ArrayList<>();
			requests = entry.getValue().iterator();

			while (requests.hasNext()) {
				EnginePersistenceRequest request = requests.next();

				if (type == null || request.getType() == type) {
					selected.add(request);
					requests.remove();
				}
			}

			if (!selected.isEmpty()) {
				drained.put(entry.getKey(), selected);
			}

			if (entry.getValue().isEmpty()) {
				owners.remove();
			}
		}
		return drained;
	}

	private synchronized void restore(Map<Object, List<EnginePersistenceRequest>> notPersisted) {
		Map<Object, List<EnginePersistenceRequest>> restored = new LinkedHashMap<>();

		this.merge(restored, notPersisted);
		this.merge(restored, this.pendingByOwner);
		this.pendingByOwner = restored;
	}

	private void merge(Map<Object, List<EnginePersistenceRequest>> target,
			Map<Object, List<EnginePersistenceRequest>> source) {

		for (Map.Entry<Object, List<EnginePersistenceRequest>> entry : source.entrySet()) {
			List<EnginePersistenceRequest> targetBatch = target.get(entry.getKey());

			if (targetBatch == null) {
				targetBatch = new ArrayList<>();
				target.put(entry.getKey(), targetBatch);
			}
			targetBatch.addAll(entry.getValue());
		}
	}

	public synchronized void discard(Object owner) {
		this.pendingByOwner.remove(owner);
	}

	public synchronized void discardPending() {
		this.pendingByOwner.clear();
	}

	public synchronized int pendingCount() {
		return this.pendingCount(null, null);
	}

	public synchronized int pendingCount(Object owner) {
		return this.pendingCount(owner, null);
	}

	public synchronized int pendingCount(PersistenceType type) {
		return this.pendingCount(null, type);
	}

	public synchronized int pendingCount(Object owner, PersistenceType type) {
		int count = 0;

		for (Map.Entry<Object, List<EnginePersistenceRequest>> entry : this.pendingByOwner.entrySet()) {

			if (owner != null && !Objects.equals(owner, entry.getKey())) {
				continue;
			}

			for (EnginePersistenceRequest request : entry.getValue()) {

				if (type == null || request.getType() == type) {
					count += request.size();
				}
			}
		}
		return count;
	}
}
