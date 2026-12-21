package org.openmrs.module.epts.etl.etl.processor.transformer;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.openmrs.module.epts.etl.conf.interfaces.EtlTransformTarget;
import org.openmrs.module.epts.etl.conf.interfaces.TransformableField;
import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.controller.conf.tablemapping.FieldsMapping;
import org.openmrs.module.epts.etl.etl.processor.EtlProcessor;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.EtlTransformationException;
import org.openmrs.module.epts.etl.exceptions.FieldAvaliableInMultipleDataSources;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.DateAndTimeUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

public class DateFieldTransformer extends AbstractEtlFieldTransformer {

	private static final Map<String, DateFieldTransformer> INSTANCES = new ConcurrentHashMap<>();

	private DateTransformOperation operation;

	private DateAndTimeFormat inputFormat;

	private DateAndTimeFormat outputFormat;

	private int amount;

	private DateTimeUnit unit;

	private ActionOnEtlIssue onInvalid;

	private List<String> rawParameterDefinitions;

	public DateFieldTransformer(List<Object> parameters, EtlTransformTarget relatedEtlTargedConf,
			TransformableField field) throws FieldAvaliableInMultipleDataSources, DBException {

		super(parameters, relatedEtlTargedConf, field);

		this.onInvalid = ActionOnEtlIssue.ABORT_PROCESS;

		this.rawParameterDefinitions = parameters != null
				? parameters.stream().map(Object::toString).collect(java.util.stream.Collectors.toList())
				: Collections.emptyList();

		if (utilities.listHasElement(this.rawParameterDefinitions)) {

			for (String fieldData : this.rawParameterDefinitions) {
				String[] mapping = fieldData.split(":", 2);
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

				if (paramName.equals("input")) {

					if (isTransformerExpression(paramValue)) {
						this.input = FieldsMapping.fastCreateWithTransformer(relatedEtlTargedConf, field.getDstField(),
								paramValue);
					} else {
						this.input = FieldsMapping.fastCreate(relatedEtlTargedConf, paramValue, paramValue);
					}
				} else if (paramName.equals("operation")) {
					this.operation = DateTransformOperation.valueOf(paramValue.toUpperCase());
				} else if (paramName.equals("on_invalid")) {

					try {
						this.onInvalid = ActionOnEtlIssue.valueOf(paramValue);
					} catch (Exception e) {
						throw new EtlExceptionImpl("Unsupported value paramValue for parameter " + paramName
								+ " on transformer:  " + super.getTransformerDsc());
					}

				} else if (paramName.equals("output_format")) {

					try {
						this.outputFormat = DateAndTimeFormat.resolve(paramValue);
					} catch (Exception e) {
						throw new EtlExceptionImpl("Unsupported value paramValue for parameter " + paramName
								+ " on transformer:  " + super.getTransformerDsc());
					}

				} else if (paramName.equals("input_format")) {

					try {
						this.inputFormat = DateAndTimeFormat.resolve(paramValue);
					} catch (Exception e) {
						throw new EtlExceptionImpl("Unsupported value paramValue for parameter " + paramName
								+ " on transformer:  " + super.getTransformerDsc());
					}

				} else if (paramName.equals("amount")) {

					try {
						this.amount = Integer.parseInt(paramValue);
					} catch (Exception e) {
						throw new EtlExceptionImpl("Unsupported value paramValue for parameter " + paramName
								+ " on transformer:  " + super.getTransformerDsc());
					}
				} else if (paramName.equals("unit")) {

					try {
						this.unit = DateTimeUnit.valueOf(paramValue);
					} catch (Exception e) {
						throw new EtlExceptionImpl("Unsupported value paramValue for parameter " + paramName
								+ " on transformer:  " + super.getTransformerDsc());
					}
				} else {
					throw new ForbiddenOperationException(
							"Unsupported parameter " + paramName + " on transformer:  " + super.getTransformerDsc());
				}
			}
		}

		if (this.operation == null) {
			throw new EtlExceptionImpl("Missing operation parameter");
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
			Object readyValueToTranform;
			Object transformedValue;

			if (this.hasInput()) {
				transformingInfo = this.input.getTransformerInstance().transform(processor, srcObject,
						transformedRecord, additionalSrcObjects, this.input, reader, writer);

				try {
					valueToTransform = transformingInfo.getTransformedValue();
				} catch (Exception e) {
					throw e;
				}

			} else {
				valueToTransform = field.getValueToTransform();
			}

			if (valueToTransform == null && !this.operation.allowEmptyInput()) {
				return null;
			}

			readyValueToTranform = EtlFieldTransformer.tryToReplaceParametersOnSrcValue(
					field.getTransformationTargetObject().getRelatedEtlConf(), additionalSrcObjects, valueToTransform);
			transformedValue = this.evaluate(srcObject, readyValueToTranform);
			return new FieldTransformingInfo(field, transformedValue, null);
		} finally {
			super.traceTransformationFinalization(field);
		}
	}

	private Object evaluate(EtlDatabaseObject srcObject, Object readyValueToTransform) {

		try {

			switch (this.operation) {

			case NOW:
				return utilities.getCurrentDate();

			case PARSE:
				return this.parseDate(readyValueToTransform.toString());

			case FORMAT:
				return this.formatDate(readyValueToTransform);

			case ADD:
				return this.adjustDate(readyValueToTransform, this.amount);

			case SUBTRACT:
				return this.adjustDate(readyValueToTransform, -this.amount);

			case START_OF_DAY:
				return this.getStartOfDay(readyValueToTransform);

			case END_OF_DAY:
				return this.getEndOfDay(readyValueToTransform);

			case START_OF_MONTH:
				return this.getStartOfMonth(readyValueToTransform);

			case END_OF_MONTH:
				return this.getEndOfMonth(readyValueToTransform);

			default:
				throw new ForbiddenOperationException("Unsupported operation: " + this.operation);

			}

		} catch (Exception e) {

			if (this.onInvalid != null && this.onInvalid.setToNull()) {
				return null;
			}

			throw new EtlTransformationException("Error Happened evaluating Date Operation", e, srcObject,
					super.getGeneralBehaviourOnEtlException());
		}
	}

	private Date parseDate(String value) throws ParseException {

		SimpleDateFormat sdf;

		if (this.inputFormat == null) {

			try {
				this.inputFormat = DateAndTimeFormat.resolve(DateAndTimeUtilities.determineDateFormat(value));
			} catch (Exception e) {
			}
		}

		if (this.inputFormat == null) {
			throw new EtlExceptionImpl("Unable to determine the date input_format for value '" + value
					+ "'. Please define the input_format manualy.");
		}

		sdf = new SimpleDateFormat(this.inputFormat.getFormat());

		return sdf.parse(value);
	}

	private String formatDate(Object value) throws ParseException {

		Date date;

		if (this.outputFormat == null) {
			throw new EtlExceptionImpl("output_format required");
		}

		if (value instanceof Date) {
			date = (Date) value;
		} else {

			if (this.inputFormat == null) {
				throw new EtlExceptionImpl("input_format required");
			}

			date = this.parseDate(value.toString());
		}

		return new SimpleDateFormat(this.outputFormat.getFormat()).format(date);
	}

	private Date adjustDate(Object value, int amount) throws ParseException {

		Date date;
		Calendar cal;
		int a;

		if (value instanceof Date) {
			date = (Date) value;
		} else {
			date = this.parseDate(value.toString());
		}

		cal = Calendar.getInstance();

		cal.setTime(date);

		a = (int) Math.round(amount);

		switch (this.unit) {

		case DAYS:
			cal.add(Calendar.DAY_OF_MONTH, a);
			break;

		case MONTHS:
			cal.add(Calendar.MONTH, a);
			break;

		case YEARS:
			cal.add(Calendar.YEAR, a);
			break;

		case HOURS:
			cal.add(Calendar.HOUR, a);
			break;

		case MINUTES:
			cal.add(Calendar.MINUTE, a);
			break;

		case SECONDS:
			cal.add(Calendar.SECOND, a);
			break;

		default:
			throw new ForbiddenOperationException("Unsupported unit");
		}

		return cal.getTime();
	}

	private Date getStartOfDay(Object value) throws ParseException {

		Calendar cal = Calendar.getInstance();

		cal.setTime(value instanceof Date ? (Date) value : this.parseDate(value.toString()));

		cal.set(Calendar.HOUR_OF_DAY, 0);

		cal.set(Calendar.MINUTE, 0);

		cal.set(Calendar.SECOND, 0);

		cal.set(Calendar.MILLISECOND, 0);

		return cal.getTime();
	}

	private Date getEndOfDay(Object value) throws ParseException {

		Calendar cal = Calendar.getInstance();

		cal.setTime(value instanceof Date ? (Date) value : this.parseDate(value.toString()));

		cal.set(Calendar.HOUR_OF_DAY, 23);

		cal.set(Calendar.MINUTE, 59);

		cal.set(Calendar.SECOND, 59);

		cal.set(Calendar.MILLISECOND, 999);

		return cal.getTime();
	}

	private Date getStartOfMonth(Object value) throws ParseException {

		Calendar cal = Calendar.getInstance();

		cal.setTime(this.getStartOfDay(value));

		cal.set(Calendar.DAY_OF_MONTH, 1);

		return cal.getTime();
	}

	private Date getEndOfMonth(Object value) throws ParseException {

		Calendar cal = Calendar.getInstance();

		cal.setTime(this.getEndOfDay(value));

		cal.set(Calendar.DAY_OF_MONTH, cal.getActualMaximum(Calendar.DAY_OF_MONTH));

		return cal.getTime();
	}

	public static DateFieldTransformer getInstance(List<Object> parameters, EtlTransformTarget relatedEtlTargedConf,
			TransformableField field) {

		String key = buildCacheKey(relatedEtlTargedConf, field, parameters);

		DateFieldTransformer existing = INSTANCES.get(key);
		DateFieldTransformer transformer;

		if (existing != null) {
			return existing;
		}

		try {
			transformer = new DateFieldTransformer(parameters, relatedEtlTargedConf, field);
		} catch (FieldAvaliableInMultipleDataSources | DBException e) {
			throw new EtlConfException(e);
		}

		INSTANCES.putIfAbsent(key, transformer);

		return INSTANCES.get(key);
	}
}
