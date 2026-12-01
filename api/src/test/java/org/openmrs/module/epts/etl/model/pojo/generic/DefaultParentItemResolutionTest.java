package org.openmrs.module.epts.etl.model.pojo.generic;

import static org.junit.jupiter.api.Assertions.*;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.conf.*;
import org.openmrs.module.epts.etl.conf.datasource.*;
import org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;

class DefaultParentItemResolutionTest {
	@Test void loadsLazyChildWithCurrentOperationOnce() throws Exception {
		EtlItemConfiguration root = new EtlItemConfiguration();
		configure(root, "encounter", "encounter");
		EtlOperationConfig operation = new EtlOperationConfig();
		java.util.concurrent.atomic.AtomicInteger loads = new java.util.concurrent.atomic.AtomicInteger();
		EtlChildItemConfiguration child = new EtlChildItemConfiguration() {
			@Override public synchronized void fullLoad(EtlOperationConfig actual) {
				assertSame(operation, actual);
				loads.incrementAndGet();
				setFullLoaded(true);
			}
		};
		configure(child, "obs", "orders");
		root.setChildItemConf(Collections.singletonList(child));
		RecordWithDefaultParentInfo record = record("obs", "orders");
		assertSame(child, record.prepareRelatedItem(root, operation));
		assertSame(child, record.prepareRelatedItem(root, operation));
		assertEquals(1, loads.get());
	}

	@Test void resolvesNestedDestinationUsingBothPersistedTableNames() {
		EtlItemConfiguration root = new EtlItemConfiguration();
		configure(root, "encounter", "encounter");
		EtlChildItemConfiguration child = new EtlChildItemConfiguration();
		configure(child, "obs", "orders");
		EtlChildItemConfiguration nested = new EtlChildItemConfiguration();
		configure(nested, "obs", "test_order");
		root.setChildItemConf(Collections.singletonList(child));
		child.setChildItemConf(Collections.singletonList(nested));
		RecordWithDefaultParentInfo record = record("obs", "test_order");
		assertSame(nested, record.resolveRelatedItem(root));
		assertSame(root, record("encounter", "encounter").resolveRelatedItem(root));
		assertThrows(ForbiddenOperationException.class, () -> record("encounter", "orders").resolveRelatedItem(root));
		nested.setDisabled(true);
		assertThrows(ForbiddenOperationException.class, () -> record.resolveRelatedItem(root));
	}

	@Test void reportsAmbiguousMatchesInsteadOfSelectingAnUnrelatedItem() {
		EtlItemConfiguration root = new EtlItemConfiguration();
		configure(root, "obs", "orders");
		EtlChildItemConfiguration child = new EtlChildItemConfiguration();
		configure(child, "obs", "orders");
		root.setChildItemConf(Collections.singletonList(child));
		assertThrows(ForbiddenOperationException.class, () -> record("obs", "orders").resolveRelatedItem(root));
	}

	private RecordWithDefaultParentInfo record(String src, String dst) {
		return new RecordWithDefaultParentInfo() {
			@Override public String getSrcTableName() { return src; }
			@Override public String getDstTableName() { return dst; }
		};
	}

	private void configure(EtlItemConfiguration item, String src, String dst) {
		EtlSourceConfiguration source = new EtlSourceConfiguration();
		JdbcTablePrimaryDataSourceConfiguration primary = new JdbcTablePrimaryDataSourceConfiguration();
		primary.setTableName(src);
		source.setTableDataSource(primary);
		item.setSource(source);
		source.initialize(item);
		EtlDestinationConfiguration destination = new EtlDestinationConfiguration();
		destination.setName(dst);
		item.setDestinations(Collections.singletonList(destination));
	}
}
