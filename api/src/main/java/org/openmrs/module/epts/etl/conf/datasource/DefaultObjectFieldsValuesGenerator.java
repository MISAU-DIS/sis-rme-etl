package org.openmrs.module.epts.etl.conf.datasource;

import java.sql.Connection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.openmrs.module.epts.etl.conf.interfaces.JavaObjectFieldsValuesGenerator;
import org.openmrs.module.epts.etl.etl.processor.EtlProcessor;
import org.openmrs.module.epts.etl.etl.processor.transformer.FieldTransformingInfo;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

public class DefaultObjectFieldsValuesGenerator implements JavaObjectFieldsValuesGenerator {

	private static final String LOCK_STRING = "LOCK_STRING";

	private static JavaObjectFieldsValuesGenerator defaultGenerator;

	@Override
	public Map<String, FieldTransformingInfo> generateObjectFields(EtlProcessor processor, EtlDatabaseObject srcObject,
			EtlDatabaseObject dstObject, TransformableDataSource dataSource,
			List<EtlDatabaseObject> avaliableSrcObjects, Connection srcConn, Connection dstConn)
			throws DBException, ForbiddenOperationException {

		Map<String, FieldTransformingInfo> map = new HashMap<>();
		org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader<?> reader = org.openmrs.module.epts.etl.connector.jdbc.JdbcConnectorRuntimeAdapters
				.reader(srcConn);
		org.openmrs.module.epts.etl.connector.capability.ConnectorRecordWriter<?> writer = org.openmrs.module.epts.etl.connector.jdbc.JdbcConnectorRuntimeAdapters
				.writer(dstConn);

		Set<EtlDatabaseObject> set = avaliableSrcObjects != null ? new HashSet<>(avaliableSrcObjects) : null;

		for (TransformableDataSourceField field : dataSource.getObjectFields()) {

			if (field.shouldBeProcessed(srcObject, set, reader, writer)) {
				FieldTransformingInfo fieldInfo;

				if (field.hasAuxFieldMapping()) {

					try {
						field.setValue(field
								.getAuxFieldMapping().getTransformerInstance().transform(processor, srcObject,
										dstObject, avaliableSrcObjects, field.getAuxFieldMapping(), reader, writer)
								.getTransformedValue());

						if (field.getDefaultValue() != null) {

							if (field.getValue() == null || field.getValue().toString().isBlank()) {
								field.setValue(field.getDefaultValue());
							}
						}
					} catch (NullPointerException e) {
						field.setValue(field.getDefaultValue());
					}
				}

				fieldInfo = field.getTransformerInstance().transform(processor, srcObject, dstObject,
						avaliableSrcObjects, field, reader, writer);

				if (dstObject.getEtlDefaultEtlException() != null) {
					throw (EtlExceptionImpl) dstObject.getEtlDefaultEtlException();
				}

				map.put(field.getName(), fieldInfo != null ? fieldInfo : null);
			}
		}

		return map;
	}

	public static JavaObjectFieldsValuesGenerator getInstance() {

		if (defaultGenerator != null) {
			return defaultGenerator;
		}

		synchronized (LOCK_STRING) {

			if (defaultGenerator != null) {
				return defaultGenerator;
			}

			defaultGenerator = new DefaultObjectFieldsValuesGenerator();

			return defaultGenerator;
		}
	}
}
