package org.openmrs.module.epts.etl.etl.processor.transformer;

import java.util.ArrayList;
import java.util.List;

import org.openmrs.module.epts.etl.conf.interfaces.EtlDataSource;
import org.openmrs.module.epts.etl.conf.interfaces.EtlTransformTarget;
import org.openmrs.module.epts.etl.conf.interfaces.TransformableField;
import org.openmrs.module.epts.etl.etl.processor.EtlProcessor;
import org.openmrs.module.epts.etl.exceptions.EtlTransformationException;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

/**
 * Default field transformer responsible for retrieving the value of a field
 * directly from the configured source data objects.
 * <p>
 * This transformer resolves the destination field value by locating the
 * corresponding source object based on the configured data source alias and
 * retrieving the field value from that object.
 * </p>
 * <p>
 * The field name is resolved using two naming strategies:
 * <ul>
 * <li>snake_case</li>
 * <li>camelCase</li>
 * </ul>
 * The transformer first attempts to retrieve the field using the snake_case
 * representation. If that fails, it falls back to camelCase.
 * </p>
 * <p>
 * If no matching data source is found among the provided source objects, an
 * {@link EtlTransformationException} is thrown.
 * </p>
 * <p>
 * This transformer acts as the base mechanism for retrieving field values from
 * source data sets and is commonly used internally by other transformers.
 * </p>
 */
public class DefaultFieldTransformer extends AbstractEtlFieldTransformer {

	private static DefaultFieldTransformer INSTANCE;

	private DefaultFieldTransformer(List<Object> parameters, EtlTransformTarget relatedEtlTransformTarget,
			TransformableField field) {
		super(parameters, relatedEtlTransformTarget, field);
	}

	@Override
	public FieldTransformingInfo transform(EtlProcessor processor, EtlDatabaseObject srcObject,
			EtlDatabaseObject transformedRecord, List<EtlDatabaseObject> additionalSrcObjects,
			final TransformableField field,
			org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader<?> reader,
			org.openmrs.module.epts.etl.connector.capability.ConnectorRecordWriter<?> writer)
			throws DBException, EtlTransformationException {

		List<EtlDatabaseObject> availableObjects = new ArrayList<>();
		FieldTransformingInfo transformingInfo;

		if (srcObject != null) {
			availableObjects.add(srcObject);
		}

		if (additionalSrcObjects != null) {
			availableObjects.addAll(additionalSrcObjects);
		}

		availableObjects
				.addAll(this.retrievePreviousDestinationRecordsUsableAsDataSource(srcObject, transformedRecord));

		transformingInfo = this.tryResolveFromAvailableObjects(field, availableObjects);

		if (transformingInfo != null) {
			return transformingInfo;
		}

		return super.handleValueNotFound(srcObject, transformedRecord, field);
	}

	private List<EtlDatabaseObject> retrievePreviousDestinationRecordsUsableAsDataSource(EtlDatabaseObject srcObject,
			EtlDatabaseObject transformedRecord) {

		List<EtlDatabaseObject> result = new ArrayList<>();

		if (srcObject == null || srcObject.getDestinationObjects() == null
				|| srcObject.getDestinationObjects().isEmpty() || transformedRecord == null
				|| transformedRecord.getRelatedConfiguration() == null) {
			return result;
		}

		if (transformedRecord.getRelatedConfiguration() instanceof EtlTransformTarget
				&& ((EtlTransformTarget) transformedRecord.getRelatedConfiguration()).hasPreviousDataSourceTargets()) {
			EtlTransformTarget targetConf = (EtlTransformTarget) transformedRecord.getRelatedConfiguration();

			List<EtlTransformTarget> previousDataSourceTargets = targetConf.retrievePreviousDataSourceTargets();

			for (EtlDatabaseObject dstObj : srcObject.getDestinationObjects()) {

				if (dstObj == null || dstObj.getRelatedConfiguration() == null) {
					continue;
				}

				for (EtlTransformTarget previousTarget : previousDataSourceTargets) {

					if (dstObj.getRelatedConfiguration() == previousTarget
							|| dstObj.getRelatedConfiguration().getAlias().equals(previousTarget.getAlias()) || dstObj
									.getRelatedConfiguration().getObjectName().equals(previousTarget.getObjectName())) {

						result.add(dstObj);
						break;
					}
				}
			}
		}

		return result;
	}

	private FieldTransformingInfo tryResolveFromAvailableObjects(TransformableField field,
			List<EtlDatabaseObject> availableObjects) {

		if (availableObjects == null || availableObjects.isEmpty()) {
			return null;
		}

		for (EtlDatabaseObject obj : availableObjects) {

			FieldValueResolution resolved;
			Field srcField;
			Object value;

			if (obj == null || obj.getRelatedConfiguration() == null) {
				continue;
			}

			if (field.getDataSourceName() != null
					&& !field.getDataSourceName().equals(obj.getRelatedConfiguration().getAlias())) {
				continue;
			}

			resolved = this.tryResolveFieldValue(obj, field);

			if (resolved == null) {
				continue;
			}

			srcField = resolved.field;
			value = resolved.value;

			if (srcField.getTransformingInfo() != null && srcField.getTransformingInfo().getTransformedValue() != null
					&& srcField.getTransformingInfo().getTransformedValue().equals(value)) {

				return srcField.getTransformingInfo();
			}

			return new FieldTransformingInfo(field, value, (EtlDataSource) obj.getRelatedConfiguration());
		}

		return null;
	}

	private FieldValueResolution tryResolveFieldValue(EtlDatabaseObject obj, TransformableField field) {

		String originalName = field.getName();
		String snakeName = utilities.parsetoSnakeCase(originalName);
		String camelName = utilities.parseToCamelCase(originalName);

		String[] candidateNames = { originalName, snakeName, camelName };

		for (String candidate : candidateNames) {

			try {
				Field srcField = obj.getField(candidate);
				Object value = obj.getFieldValue(candidate);

				return new FieldValueResolution(srcField, value);

			} catch (ForbiddenOperationException e) {
			}
		}

		return null;
	}

	public static DefaultFieldTransformer getInstance(List<Object> parameters,
			EtlTransformTarget relatedEtlTransformTarget, TransformableField field) {

		if (INSTANCE == null) {
			INSTANCE = new DefaultFieldTransformer(parameters, relatedEtlTransformTarget, field);
		}

		return INSTANCE;
	}

	private static class FieldValueResolution {

		private final Field field;

		private final Object value;

		private FieldValueResolution(Field field, Object value) {
			this.field = field;
			this.value = value;
		}
	}
}
