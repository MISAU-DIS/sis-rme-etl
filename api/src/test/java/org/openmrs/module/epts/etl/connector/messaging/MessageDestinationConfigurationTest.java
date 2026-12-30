package org.openmrs.module.epts.etl.connector.messaging;

import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.lang.reflect.Method;
import java.util.Collections;

import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.ConnectorType;

class MessageDestinationConfigurationTest {

	@Test
	void infersJsonAdapterForBothTransports() throws Exception {
		Method infer = EtlDestinationConfiguration.class.getDeclaredMethod("inferAndConfigureAdapter",
				ConnectorResource.class);

		infer.setAccessible(true);

		for (ConnectorType type : new ConnectorType[] { ConnectorType.JMS, ConnectorType.KAFKA }) {
			EtlDestinationConfiguration destination = new EtlDestinationConfiguration();

			infer.invoke(destination, MessageTestSupport.resource(type, EtlSide.DST, Collections.emptyMap()));

			assertNotNull(destination.getJsonDataDestination());
		}
	}
}
