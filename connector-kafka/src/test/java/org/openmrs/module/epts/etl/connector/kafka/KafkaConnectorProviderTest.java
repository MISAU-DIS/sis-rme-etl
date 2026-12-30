package org.openmrs.module.epts.etl.connector.kafka;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.capability.ConnectorCapability;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorRecordWriterFactory;
import org.openmrs.module.epts.etl.connector.spi.ConnectorProviders;

class KafkaConnectorProviderTest {

	@Test
	void isDiscoveredFromTheClasspath() {
		ConnectorResource resource = KafkaTestSupport.resource(KafkaTestSupport.endpoint(KafkaTestSupport.properties()),
				EtlSide.DST, java.util.Collections.emptyMap());

		assertTrue(ConnectorProviders.require(ConnectorType.KAFKA) instanceof KafkaConnectorProvider);
		assertTrue(resource.getEndpoint().supports(ConnectorCapability.STREAM));
		assertTrue(ConnectorRecordWriterFactory.create(resource, null) instanceof KafkaConnectorRecordWriter);

		ConnectorProviders.closeAll();
	}
}
