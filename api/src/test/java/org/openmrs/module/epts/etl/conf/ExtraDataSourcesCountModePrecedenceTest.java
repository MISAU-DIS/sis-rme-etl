package org.openmrs.module.epts.etl.conf;

import static org.junit.Assert.assertEquals;

import org.junit.Test;
import org.openmrs.module.epts.etl.conf.types.ExtraDataSourcesCountMode;
import org.openmrs.module.epts.etl.utilities.ObjectMapperProvider;

public class ExtraDataSourcesCountModePrecedenceTest {

	@Test
	public void itemOverridesOperationAndConfiguration() {
		assertEquals(ExtraDataSourcesCountMode.SQL, ExtraDataSourcesCountMode.resolve(ExtraDataSourcesCountMode.SQL,
				ExtraDataSourcesCountMode.EVALUATE, ExtraDataSourcesCountMode.IGNORE));
	}

	@Test
	public void operationOverridesConfiguration() {
		assertEquals(ExtraDataSourcesCountMode.EVALUATE,
				ExtraDataSourcesCountMode.resolve(null, ExtraDataSourcesCountMode.EVALUATE, ExtraDataSourcesCountMode.SQL));
	}

	@Test
	public void configurationAppliesWhenItemAndOperationOmitIt() {
		assertEquals(ExtraDataSourcesCountMode.SQL,
				ExtraDataSourcesCountMode.resolve(null, null, ExtraDataSourcesCountMode.SQL));
	}

	@Test
	public void defaultIsIgnore() {
		assertEquals(ExtraDataSourcesCountMode.IGNORE, ExtraDataSourcesCountMode.resolve(null, null, null));
		assertEquals(ExtraDataSourcesCountMode.IGNORE, ExtraDataSourcesCountMode.resolve(null, null));
	}

	@Test
	public void itemResolutionUsesTheRelatedConfiguration() {
		EtlConfiguration conf = new EtlConfiguration();
		conf.setExtraDataSourcesCountMode(ExtraDataSourcesCountMode.EVALUATE);

		EtlItemConfiguration item = new EtlItemConfiguration();
		item.setRelatedEtlConfig(conf);

		assertEquals(ExtraDataSourcesCountMode.EVALUATE, item.resolveExtraDataSourcesCountMode(new EtlOperationConfig()));

		EtlOperationConfig operation = new EtlOperationConfig();
		operation.setExtraDataSourcesCountMode(ExtraDataSourcesCountMode.SQL);

		assertEquals(ExtraDataSourcesCountMode.SQL, item.resolveExtraDataSourcesCountMode(operation));
	}

	@Test
	public void configurationValueIsReadFromJson() throws Exception {
		EtlConfiguration conf = new ObjectMapperProvider().getContext(EtlConfiguration.class).readValue(
				"{\"extraDataSourcesCountMode\": \"SQL\"}",
				EtlConfiguration.class);

		assertEquals(ExtraDataSourcesCountMode.SQL, conf.getExtraDataSourcesCountMode());
	}
}
