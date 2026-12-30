package org.openmrs.module.epts.etl.connector.messaging;

import java.util.Arrays;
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

final class MessageTestSupport {

	private MessageTestSupport() {
	}

	static ConnectorResource resource(ConnectorType type, EtlSide side, Map<String, Object> resourceProperties) {
		ConnectorEndpointConfiguration endpoint = new ConnectorEndpointConfiguration();
		ConnectorResourceConfiguration resource = new ConnectorResourceConfiguration();

		endpoint.setId("messages");
		endpoint.setType(type);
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
		java.util.List<Field> fields = new java.util.ArrayList<>();

		uuid.setAllowNull(false);
		fields.add(uuid);

		for (String extra : extraFields) {
			Field field = Field.fastCreateWithType(extra.split(":")[0],
					extra.contains(":") ? extra.split(":")[1] : "java.lang.String");

			field.setAllowNull(true);
			fields.add(field);
		}

		source.setName("patientEvent");
		source.setFields(fields);
		source.fullLoad(null);

		return source;
	}
}
