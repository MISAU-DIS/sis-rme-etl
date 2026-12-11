package org.openmrs.module.epts.etl.conf;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.utilities.ObjectMapperProvider;

public class EtlConfigurationDataModelTest {

	@Test
	public void shouldReadAndResolveSourceAndDestinationDataModelConfiguration() throws Exception {
		String json = "{\"dataModel\":{" + "\"databaseObjectInstantiationMode\":\"PRECOMPILED_POJO\","
				+ "\"schemaMetadataMode\":\"PRECOMPILED_WITH_FALLBACK\"," + "\"srcPojoPackageName\":\"source_openmrs\","
				+ "\"dstPojoPackageName\":\"destination_openmrs\"," + "\"srcDataModelId\":\"openmrs-2.6-source\","
				+ "\"dstDataModelId\":\"openmrs-2.6-destination\"," + "\"srcSchema\":\"openmrs_source\","
				+ "\"dstSchema\":\"openmrs_destination\"," + "\"overrideExistingDataModelElement\":true,"
				+ "\"javaFormatterConfigurationFile\":\"conf/eclipse-formatter.xml\","
				+ "\"srcPojoDirectory\":\"project/src/main/java\","
				+ "\"binPojoDirectory\":\"project/target/classes\"},"
				+ "\"connectors\":[{\"id\":\"source-db\",\"uri\":\"jdbc:mysql://source/openmrs\"},"
				+ "{\"id\":\"destination-db\",\"uri\":\"jdbc:mysql://destination/openmrs\"}],"
				+ "\"defaultSourceConnector\":\"source-db\",\"defaultDestinationConnector\":\"destination-db\"}";
		EtlConfiguration configuration = new ObjectMapperProvider().getContext(EtlConfiguration.class).readValue(json,
				EtlConfiguration.class);

		configuration.initializeAndGetConnectorRegistry();
		configuration.getDataModel().init(configuration);

		assertEquals(DatabaseObjectInstantiationMode.PRECOMPILED_POJO,
				configuration.getDatabaseObjectInstantiationMode());
		assertEquals(SchemaMetadataMode.PRECOMPILED_WITH_FALLBACK, configuration.getSchemaMetadataMode());
		assertEquals("source_openmrs", configuration.getPojoPackage(EtlSide.SRC));
		assertEquals("destination_openmrs", configuration.getPojoPackage(EtlSide.DST));
		assertEquals("openmrs-2.6-source", configuration.getDataModelId(EtlSide.SRC));
		assertEquals("openmrs-2.6-destination", configuration.getDataModelId(EtlSide.DST));
		assertEquals("openmrs_source", configuration.getSchema(configuration.getDefaultSrcConnInfo()));
		assertEquals("openmrs_destination", configuration.getSchema(configuration.getDefaultDstConnInfo()));
		assertTrue(configuration.shouldOverrideExistingDataModelElement());
		assertEquals("conf/eclipse-formatter.xml", configuration.getDataModel().getJavaFormatterConfigurationFile());
		assertEquals("project/src/main/java", configuration.getDataModel().getSrcPojoDirectory());
		assertEquals("project/target/classes", configuration.getDataModel().getBinPojoDirectory());
	}
}
