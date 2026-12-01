package org.openmrs.module.epts.etl.conf;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.conf.datasource.EtlSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.JsonRecordLayout;
import org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration;
import org.openmrs.module.epts.etl.utilities.ObjectMapperProvider;
import com.fasterxml.jackson.databind.ObjectMapper;

class FlatResourceConfigurationTest {
	private final ObjectMapper mapper = new ObjectMapperProvider().getContext(EtlSourceConfiguration.class);

	@Test void shouldPopulateSourceResourceRegardlessOfConnectorOrder() throws Exception {
		for (String json : new String[] {
				"{\"connector\":\"input\",\"name\":\"patients.json\",\"alias\":\"patients\",\"connectorProperties\":{\"format\":\"JSON\"},\"layout\":\"JSON_LINES\",\"recordPath\":\"/records\"}",
				"{\"name\":\"patients.json\",\"alias\":\"patients\",\"connectorProperties\":{\"format\":\"JSON\"},\"layout\":\"JSON_LINES\",\"recordPath\":\"/records\",\"connector\":\"input\"}" }) {
			EtlSourceConfiguration source = mapper.readValue(json, EtlSourceConfiguration.class);
			assertEquals("input", source.getResource().getConnector());
			assertEquals("patients.json", source.getResource().getName());
			assertEquals("patients", source.getResource().getAlias());
			assertEquals("JSON", source.getResource().getProperties().get("format"));
			assertEquals(JsonRecordLayout.JSON_LINES, source.getResource().getLayout());
			assertEquals("/records", source.getResource().getRecordPath());
			EtlSourceConfiguration copy = mapper.readValue("{\"resource\":" + mapper.writeValueAsString(source.getResource()) + "}", EtlSourceConfiguration.class);
			assertEquals("patients.json", copy.getResource().getName());
		}
	}

	@Test void shouldPopulateDestinationResourceAndRetainRoundTripCompatibility() throws Exception {
		EtlDestinationConfiguration dst = mapper.readValue("{\"connector\":\"output\",\"name\":\"person\",\"alias\":\"person_dst\",\"connectorProperties\":{\"format\":\"JSON\"}}", EtlDestinationConfiguration.class);
		assertEquals("output", dst.getResource().getConnector());
		assertEquals("person", dst.getResource().getName());
		assertEquals("person_dst", dst.getResource().getAlias());
		assertEquals("JSON", dst.getResource().getProperties().get("format"));
		EtlDestinationConfiguration copy = mapper.readValue("{\"resource\":" + mapper.writeValueAsString(dst.getResource()) + "}", EtlDestinationConfiguration.class);
		assertEquals("person", copy.getResource().getName());
	}

	@Test void shouldAcceptLegacyNestedResourcesAndRejectMixedDeclarations() throws Exception {
		assertEquals("person", mapper.readValue("{\"resource\":{\"name\":\"person\"}}", EtlDestinationConfiguration.class).getName());
		for (Class<?> type : new Class<?>[] { EtlSourceConfiguration.class, EtlDestinationConfiguration.class }) {
			assertThrows(Exception.class, () -> mapper.readValue("{\"name\":\"person\",\"resource\":{\"name\":\"person\"}}", type));
			assertThrows(Exception.class, () -> mapper.readValue("{\"resource\":{\"name\":\"person\"},\"name\":\"person\"}", type));
		}
	}

	@Test void shouldKeepInternalResourceOverridesAuthoritativeForFlattenedSources() throws Exception {
		EtlSourceConfiguration source = mapper.readValue("{\"connector\":\"input\",\"name\":\"person\",\"tableDataSource\":{\"tableName\":\"person\"}}", EtlSourceConfiguration.class);
		source.getResource().setConnector("overridden-input");
		source.initialize(new EtlItemConfiguration());
		assertEquals("overridden-input", source.getConnector());
	}
}
