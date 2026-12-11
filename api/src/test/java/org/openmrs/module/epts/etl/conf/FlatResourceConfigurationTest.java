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

	@Test
	void shouldPopulateSourceResourceRegardlessOfConnectorOrder() throws Exception {

		for (String json : new String[] {
				"{\"connector\":\"input\",\"name\":\"patients.json\",\"alias\":\"patients\",\"connectorProperties\":{\"format\":\"JSON\"},\"layout\":\"JSON_LINES\",\"recordPath\":\"/records\"}",
				"{\"name\":\"patients.json\",\"alias\":\"patients\",\"connectorProperties\":{\"format\":\"JSON\"},\"layout\":\"JSON_LINES\",\"recordPath\":\"/records\",\"connector\":\"input\"}" }) {
			EtlSourceConfiguration source = this.mapper.readValue(json, EtlSourceConfiguration.class);
			EtlSourceConfiguration copy;

			assertEquals("input", source.getResource().getConnector());
			assertEquals("patients.json", source.getResource().getName());
			assertEquals("patients", source.getResource().getAlias());
			assertEquals("JSON", source.getResource().getProperties().get("format"));
			assertEquals(JsonRecordLayout.JSON_LINES, source.getResource().getLayout());
			assertEquals("/records", source.getResource().getRecordPath());
			copy = this.mapper.readValue("{\"resource\":" + this.mapper.writeValueAsString(source.getResource()) + "}",
					EtlSourceConfiguration.class);
			assertEquals("patients.json", copy.getResource().getName());
		}
	}

	@Test
	void shouldPopulateDestinationResourceAndRetainRoundTripCompatibility() throws Exception {
		EtlDestinationConfiguration dst = this.mapper.readValue(
				"{\"connector\":\"output\",\"name\":\"person\",\"alias\":\"person_dst\",\"connectorProperties\":{\"format\":\"JSON\"}}",
				EtlDestinationConfiguration.class);
		EtlDestinationConfiguration copy;

		assertEquals("output", dst.getResource().getConnector());
		assertEquals("person", dst.getResource().getName());
		assertEquals("person_dst", dst.getResource().getAlias());
		assertEquals("JSON", dst.getResource().getProperties().get("format"));
		copy = this.mapper.readValue("{\"resource\":" + this.mapper.writeValueAsString(dst.getResource()) + "}",
				EtlDestinationConfiguration.class);
		assertEquals("person", copy.getResource().getName());
	}

	@Test
	void shouldAcceptLegacyNestedResourcesAndRejectMixedDeclarations() throws Exception {
		assertEquals("person", this.mapper
				.readValue("{\"resource\":{\"name\":\"person\"}}", EtlDestinationConfiguration.class).getName());

		for (Class<?> type : new Class<?>[] { EtlSourceConfiguration.class, EtlDestinationConfiguration.class }) {
			assertThrows(Exception.class,
					() -> this.mapper.readValue("{\"name\":\"person\",\"resource\":{\"name\":\"person\"}}", type));
			assertThrows(Exception.class,
					() -> this.mapper.readValue("{\"resource\":{\"name\":\"person\"},\"name\":\"person\"}", type));
		}
	}

	@Test
	void shouldKeepInternalResourceOverridesAuthoritativeForFlattenedSources() throws Exception {
		EtlSourceConfiguration source = this.mapper.readValue(
				"{\"connector\":\"input\",\"name\":\"person\",\"tableDataSource\":{\"tableName\":\"person\"}}",
				EtlSourceConfiguration.class);

		source.getResource().setConnector("overridden-input");
		source.initialize(new EtlItemConfiguration());
		assertEquals("overridden-input", source.getConnector());
	}
}
