package org.openmrs.module.epts.etl.etl.processor.transformer;

import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.conf.*;
import org.openmrs.module.epts.etl.conf.datasource.*;
import org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration;
import org.openmrs.module.epts.etl.controller.conf.tablemapping.FieldsMapping;
import org.openmrs.module.epts.etl.exceptions.EtlTransformationException;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.pojo.generic.GenericDatabaseObject;

class StringTransformerChainTest {
	@Test
	void evaluatesMultipleCallsWithoutAnAuxiliaryMappingOnSubsequentSteps() throws Exception {
		FieldsMapping field = this.field();
		StringTranformer transformer = this.transformer("(730).concat(-).concat(42)", field);

		assertEquals("730-42", this.evaluate(transformer, field));
		assertEquals("730-42", this.evaluate(transformer, field));
	}

	@Test
	void evaluatesSharedTransformerConcurrently() throws Exception {
		FieldsMapping field = this.field();
		StringTranformer transformer = this.transformer("(abcd).substring(1).toUpperCase().concat(-)", field);
		ExecutorService executor = Executors.newFixedThreadPool(4);

		try {
			List<Callable<Object>> calls = new ArrayList<>();

			for (int i = 0; i < 40; i++)
				calls.add(() -> this.evaluate(transformer, field));
			for (Future<Object> result : executor.invokeAll(calls))
				assertEquals("BCD-", result.get());
		} finally {
			executor.shutdownNow();
		}
	}

	@Test
	void includesConfiguredExpressionAndPreservesFailureCause() throws Exception {
		FieldsMapping field = this.field();
		String expression = "(abc).substring(999)";
		StringTranformer transformer = this.transformer(expression, field);
		EtlTransformationException failure = assertThrows(EtlTransformationException.class,
				() -> this.evaluate(transformer, field));

		assertTrue(failure.getMessage().contains(expression));
		assertNotNull(failure.getCause());
	}

	private Object evaluate(StringTranformer transformer, FieldsMapping field) throws Exception {
		GenericDatabaseObject record = new GenericDatabaseObject();

		return transformer.transform(null, record, record, Collections.singletonList(record), field, null, null)
				.getTransformedValue();
	}

	private StringTranformer transformer(String expression, FieldsMapping field) throws Exception {
		return new StringTranformer(Collections.<Object>singletonList(expression),
				field.getTransformationTargetObject(), field);
	}

	private FieldsMapping field() throws Exception {
		EtlItemConfiguration item = new EtlItemConfiguration();
		EtlSourceConfiguration source;
		JdbcTablePrimaryDataSourceConfiguration primary;
		EtlDestinationConfiguration destination;
		FieldsMapping field;

		item.setRelatedEtlConf(new EtlConfiguration());
		source = new EtlSourceConfiguration();
		primary = new JdbcTablePrimaryDataSourceConfiguration();
		primary.setTableName("obs");
		primary.setTableAlias("obs_src");
		primary.setFields(Collections.singletonList(Field.fastCreateWithType("value_coded", "INT")));
		source.setTableDataSource(primary);
		item.setSource(source);
		source.initialize(item);
		primary.setParentConf(item);
		destination = new EtlDestinationConfiguration();
		destination.setName("orders");
		destination.setParentConf(item);
		destination.loadDataSourceInfo(null);
		field = new FieldsMapping();
		field.setDstField("order_number");
		field.setTransformationTargetObject(destination);
		return field;
	}
}
