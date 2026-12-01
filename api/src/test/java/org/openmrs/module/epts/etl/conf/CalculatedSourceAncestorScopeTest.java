package org.openmrs.module.epts.etl.conf;

import static org.junit.jupiter.api.Assertions.*;
import java.util.Collections;
import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.conf.datasource.*;
import org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;
import org.openmrs.module.epts.etl.controller.conf.tablemapping.FieldsMapping;
import org.openmrs.module.epts.etl.exceptions.InvalidDataSourceOnFieldDefifitionException;
import org.openmrs.module.epts.etl.model.Field;

class CalculatedSourceAncestorScopeTest {
	@Test void shouldParseOrderNumberAfterLoadingLogicalDestinationScope() throws Exception {
		EtlItemConfiguration item = new EtlItemConfiguration();
		bindSource(item, new EtlConfiguration(), "lab_result_result_obs_src_ds");
		QueryDataSourceConfig query = new QueryDataSourceConfig();
		query.setName("lab_result_order_obs_src_ds");
		query.setFields(Collections.singletonList(Field.fastCreateWithType("value_coded", "INT")));
		item.getSource().setExtraQueryDataSource(Collections.singletonList(query));
		EtlDestinationConfiguration orders = destination("lab_result_orders_dst_ds");
		item.setDestinations(Collections.singletonList(orders));
		orders.setParentConf(item);
		orders.setAllAvaliableDataSource(new java.util.ArrayList<>(Collections.singletonList(item.getPrimaryDataSource())));
		FieldsMapping field = new FieldsMapping();
		field.setDstField("order_number");
		field.setTransformer("STRING_TRANSFORMER((lab_result_order_obs_src_ds.value_coded).concat(-))");
		assertThrows(InvalidDataSourceOnFieldDefifitionException.class,
				() -> new org.openmrs.module.epts.etl.etl.processor.transformer.StringTranformer(
						Collections.<Object>singletonList("(lab_result_order_obs_src_ds.value_coded).concat(-)"), orders, field));
		orders.loadDataSourceInfo(null);
		assertSame(query, orders.findDataSource(query.getName()));
		assertDoesNotThrow(() -> new org.openmrs.module.epts.etl.etl.processor.transformer.StringTranformer(
				Collections.<Object>singletonList("(lab_result_order_obs_src_ds.value_coded).concat(-)"), orders, field));
	}

	@Test void shouldResolveGrandparentDestinationBeforeOnDemandDestinationCachesAreLoaded() throws Exception {
		EtlConfiguration conf = new EtlConfiguration();
		EtlItemConfiguration root = new EtlItemConfiguration();
		bindSource(root, conf, "lab_result_encounter_src_ds");
		EtlDestinationConfiguration encounter = destination("lab_result_encounter_dst_ds");
		root.setDestinations(Collections.singletonList(encounter));
		EtlChildItemConfiguration order = new EtlChildItemConfiguration();
		bindSource(order, conf, "lab_result_result_obs_src_ds");
		order.setParentItemConf(root);
		order.setRelatedParentDstConfName(encounter.getAlias());
		EtlDestinationConfiguration orders = destination("lab_result_orders_dst_ds");
		order.setDestinations(Collections.singletonList(orders));
		EtlChildItemConfiguration onDemand = new EtlChildItemConfiguration();
		bindSource(onDemand, conf, "lab_result_on_demand_encounter_src_ds");
		onDemand.setParentItemConf(order);
		onDemand.setRelatedParentDstConfName(orders.getAlias());
		EtlDestinationConfiguration own = destination("lab_result_on_demand_encounter_dst_ds");
		onDemand.setDestinations(Collections.singletonList(own));
		assertNull(orders.getAllAvaliableDataSource());
		assertNull(encounter.getAllAvaliableDataSource());
		TransformableDataSource calculated = new TransformableDataSource();
		calculated.setName("lab_result_on_demand_location_src_ds");
		calculated.setRelatedPrimaryDataSource(onDemand.getPrimaryDataSource());
		calculated.loadDataSourceInfo(null);
		assertSame(encounter, calculated.findDataSource("lab_result_encounter_dst_ds"));
		assertSame(orders, calculated.findDataSource("lab_result_orders_dst_ds"));
		assertNull(calculated.findDataSource(own.getAlias()));
		TransformableDataSourceField field = new TransformableDataSourceField();
		field.setName("location_id");
		field.setValue("lab_result_encounter_dst_ds.location_id");
		field.setParent(calculated);
		FieldsMapping mapping = FieldsMapping.fastCreate(calculated, field, null);
		assertEquals("lab_result_encounter_dst_ds", mapping.getDataSourceName());
		field.setValue(own.getAlias() + ".location_id");
		assertThrows(InvalidDataSourceOnFieldDefifitionException.class,
				() -> FieldsMapping.fastCreate(calculated, field, null));
		int count = calculated.getAllAvaliableDataSource().size();
		calculated.loadDataSourceInfo(null);
		assertEquals(count, calculated.getAllAvaliableDataSource().size());
		orders.setAllAvaliableDataSource(Collections.emptyList());
		TransformableDataSource withEmptyCache = new TransformableDataSource();
		withEmptyCache.setRelatedPrimaryDataSource(onDemand.getPrimaryDataSource());
		withEmptyCache.loadDataSourceInfo(null);
		assertSame(encounter, withEmptyCache.findDataSource("lab_result_encounter_dst_ds"));
	}

	private void bindSource(EtlItemConfiguration item, EtlConfiguration conf, String alias) {
		item.setRelatedEtlConf(conf);
		EtlSourceConfiguration source = new EtlSourceConfiguration();
		JdbcTablePrimaryDataSourceConfiguration primary = new JdbcTablePrimaryDataSourceConfiguration();
		primary.setTableName("encounter");
		primary.setTableAlias(alias);
		primary.setFields(Collections.singletonList(Field.fastCreateWithType("location_id", "INT")));
		source.setTableDataSource(primary);
		item.setSource(source);
		source.initialize(item);
		primary.setParentConf(item);
	}

	private EtlDestinationConfiguration destination(String alias) {
		EtlDestinationConfiguration dst = new EtlDestinationConfiguration();
		ConnectorResourceConfiguration resource = new ConnectorResourceConfiguration();
		resource.setName("encounter");
		resource.setAlias(alias);
		dst.setResource(resource);
		dst.setFields(Collections.singletonList(Field.fastCreateWithType("location_id", "INT")));
		return dst;
	}
}
