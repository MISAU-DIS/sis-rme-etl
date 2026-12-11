package org.openmrs.module.epts.etl.etl.processor.transformer;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.openmrs.module.epts.etl.conf.interfaces.EtlTransformTarget;
import org.openmrs.module.epts.etl.conf.interfaces.TransformableField;
import org.openmrs.module.epts.etl.etl.processor.EtlProcessor;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.EtlTransformationException;
import org.openmrs.module.epts.etl.exceptions.FieldAvaliableInMultipleDataSources;
import org.openmrs.module.epts.etl.exceptions.InvalidDataSourceOnFieldDefifitionException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

public class FunctionTransformer extends AbstractEtlFieldTransformer {

	protected static final Map<String, FunctionTransformer> INSTANCES = new ConcurrentHashMap<>();

	private FunctionTransformerType type;

	private FunctionTransformer(List<Object> parameters, EtlTransformTarget relatedEtlTransformTarget,
			TransformableField field)
			throws InvalidDataSourceOnFieldDefifitionException, FieldAvaliableInMultipleDataSources, DBException {

		super(parameters, relatedEtlTransformTarget, field);
		this.loadParameters();
	}

	@Override
	protected void loadParameters()
			throws InvalidDataSourceOnFieldDefifitionException, FieldAvaliableInMultipleDataSources, DBException {

		super.loadParameters();

		if (utilities.listHasElement(this.parameters)) {

			for (Object fieldData : this.parameters) {
				String[] mapping = fieldData.toString().split(":", 2);
				String paramName;
				String paramValue;

				if (mapping.length != 2) {
					throw new EtlExceptionImpl(
							"Wrong format for conditional parameters within the tranformer " + super.getTransformerDsc()
									+ "\n" + "Each object param must be specified as paramName:paramValue");
				}

				paramName = mapping[0];
				paramValue = mapping[1];

				if (!utilities.stringHasValue(paramValue)) {
					throw new EtlExceptionImpl("The paramValue for parameter " + paramName
							+ " has no value on transformer:  " + super.getTransformerDsc());
				}

				if (paramName.equals("type")) {

					try {
						this.type = FunctionTransformerType.valueOf(paramValue);
					} catch (Exception e) {
						throw new EtlExceptionImpl("Unsupported value paramValue for parameter " + paramName
								+ " on transformer:  " + super.getTransformerDsc());
					}
				}
			}
		}
	}

	@Override
	public FieldTransformingInfo transform(EtlProcessor processor, EtlDatabaseObject srcObject,
			EtlDatabaseObject transformedRecord, List<EtlDatabaseObject> additionalSrcObjects, TransformableField field,
			org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader<?> reader,
			org.openmrs.module.epts.etl.connector.capability.ConnectorRecordWriter<?> writer)
			throws DBException, EtlTransformationException {

		super.traceTransformationInitialization(field);

		try {
			Object valueToTransform = null;
			FieldTransformingInfo transformingInfo = null;
			Object result;

			if (super.hasInput()) {
				transformingInfo = this.input.getTransformerInstance().transform(processor, srcObject,
						transformedRecord, additionalSrcObjects, this.input, reader, writer);

				valueToTransform = transformingInfo.getTransformedValue();
			}

			result = this.evaluate(srcObject, valueToTransform);

			transformingInfo = new FieldTransformingInfo(field, result, null);

			transformingInfo
					.setLoadedWithDefaultValue(result != null && result.toString().equals(field.getValueToTransform()));

			return transformingInfo;
		} finally {
			super.traceTransformationFinalization(field);
		}
	}

	private Object evaluate(EtlDatabaseObject srcObject, Object readyValueToTransform) {
		return this.type.apply(readyValueToTransform);
	}

	public static FunctionTransformer getInstance(List<Object> parameters, EtlTransformTarget relatedEtlTransformTarget,
			TransformableField field) {

		String key = buildCacheKey(relatedEtlTransformTarget, field, parameters);

		return INSTANCES.computeIfAbsent(key, k -> {

			try {
				return new FunctionTransformer(parameters, relatedEtlTransformTarget, field);
			} catch (DBException e) {
				throw new EtlExceptionImpl(e);
			}
		});

	}
}
