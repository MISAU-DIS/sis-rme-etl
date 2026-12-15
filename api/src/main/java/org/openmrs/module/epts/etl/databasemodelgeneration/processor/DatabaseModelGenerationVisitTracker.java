package org.openmrs.module.epts.etl.databasemodelgeneration.processor;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks database model elements while their dependency graph is traversed.
 * Both completed and currently active elements must be rejected because table
 * relationships may contain self-references or multi-table cycles.
 */
class DatabaseModelGenerationVisitTracker<T> {

	private final Set<T> inProgress = ConcurrentHashMap.newKeySet();

	private final Set<T> generated = ConcurrentHashMap.newKeySet();

	boolean begin(T elementId) {

		if (this.generated.contains(elementId) || this.inProgress.contains(elementId)) {
			return false;
		}

		this.inProgress.add(elementId);
		return true;
	}

	void complete(T elementId) {
		this.inProgress.remove(elementId);
		this.generated.add(elementId);
	}

	void fail(T elementId) {
		this.inProgress.remove(elementId);
	}

	@Override
	public String toString() {
		List<String> inProgressSnapshot = this.snapshot(this.inProgress);
		List<String> generatedSnapshot = this.snapshot(this.generated);

		return "DatabaseModelGenerationVisitTracker [inProgressCount=" + inProgressSnapshot.size() + ", inProgress="
				+ inProgressSnapshot + ", generatedCount=" + generatedSnapshot.size() + ", generated="
				+ generatedSnapshot + "]";
	}

	private List<String> snapshot(Set<T> elements) {
		List<String> snapshot = new ArrayList<>();

		for (T element : elements) {
			snapshot.add(String.valueOf(element));
		}
		snapshot.sort(String::compareTo);
		return snapshot;
	}
}
