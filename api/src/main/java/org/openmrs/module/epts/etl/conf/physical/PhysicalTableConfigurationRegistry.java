package org.openmrs.module.epts.etl.conf.physical;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Registry scoped to one ETL configuration. */
public final class PhysicalTableConfigurationRegistry {

	private final ConcurrentMap<PhysicalTableIdentity, PhysicalTableConfiguration> tables = new ConcurrentHashMap<>();

	public PhysicalTableConfiguration getOrCreate(PhysicalTableIdentity identity) {
		PhysicalTableConfiguration existing = this.tables.get(identity);
		PhysicalTableConfiguration created;
		PhysicalTableConfiguration raced;

		if (existing != null) {
			return existing;
		}

		created = new PhysicalTableConfiguration(identity);
		raced = this.tables.putIfAbsent(identity, created);
		return raced != null ? raced : created;
	}

	public int size() {
		return this.tables.size();
	}

	public void clear() {
		this.tables.clear();
	}
}
