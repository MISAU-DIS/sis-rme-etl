package org.openmrs.module.epts.etl.connector.jms;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.openmrs.module.epts.etl.conf.datasource.JsonPrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.conf.ConnectorConfigurationResolver;
import org.openmrs.module.epts.etl.connector.conf.ConnectorEndpointConfiguration;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.pojo.generic.GenericDatabaseObject;

final class JmsTestSupport {

	private JmsTestSupport() {
	}

	static ConnectorEndpointConfiguration endpoint(Map<String, Object> properties) {
		ConnectorEndpointConfiguration endpoint = new ConnectorEndpointConfiguration();

		endpoint.setId("events");
		endpoint.setType(ConnectorType.JMS);
		endpoint.setUri("vm://0");
		endpoint.setProperties(properties);

		return endpoint;
	}

	static Map<String, Object> properties() {
		Map<String, Object> properties = new HashMap<>();

		properties.put("connectionFactoryClass", "org.apache.activemq.artemis.jms.client.ActiveMQConnectionFactory");
		properties.put("receiveTimeoutMillis", 200);

		return properties;
	}

	static ConnectorResource resource(ConnectorEndpointConfiguration endpoint, EtlSide side,
			Map<String, Object> resourceProperties) {
		ConnectorResourceConfiguration resource = new ConnectorResourceConfiguration();

		resource.setName("patient.events");
		resource.setProperties(resourceProperties);

		return ConnectorConfigurationResolver.resolveResource(resource, null, side,
				ConnectorConfigurationResolver.resolveEndpoint(endpoint));
	}

	static GenericDatabaseObject record(String uuid) {
		GenericDatabaseObject record = new GenericDatabaseObject();
		Field field = new Field();

		field.setName("patientUuid");
		field.setValue(uuid);
		record.setFields(Arrays.asList(field));

		return record;
	}

	static JsonPrimaryDataSourceConfiguration source(String... extraFields) throws Exception {
		JsonPrimaryDataSourceConfiguration source = new JsonPrimaryDataSourceConfiguration();
		Field uuid = Field.fastCreateWithType("patientUuid", "java.lang.String");
		List<Field> fields = new ArrayList<>();

		uuid.setAllowNull(false);
		fields.add(uuid);

		for (String extra : extraFields) {
			String[] parts = extra.split(":");
			Field field = Field.fastCreateWithType(parts[0], parts.length > 1 ? parts[1] : "java.lang.String");

			field.setAllowNull(true);
			fields.add(field);
		}

		source.setName("patientEvent");
		source.setFields(fields);
		source.fullLoad(null);

		return source;
	}
}
