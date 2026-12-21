package org.openmrs.module.epts.etl.etl.processor.transformer;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.openmrs.module.epts.etl.conf.datasource.PrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlAdditionalDataSource;
import org.openmrs.module.epts.etl.conf.datasource.ParentAsSrcDataSource;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataSource;
import org.openmrs.module.epts.etl.conf.interfaces.ParentTable;
import org.openmrs.module.epts.etl.conf.types.ActionOnEtlIssue;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordReader;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordWriter;
import org.openmrs.module.epts.etl.controller.conf.tablemapping.FieldsMapping;
import org.openmrs.module.epts.etl.etl.processor.EtlProcessor;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.EtlTransformationException;
import org.openmrs.module.epts.etl.exceptions.FieldsMappingException;
import org.openmrs.module.epts.etl.exceptions.MissingRequiredTransformationObject;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.EtlInfo;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

public class DefaultRecordTransformer implements EtlRecordTransformer {

	private static final DefaultRecordTransformer INSTANCE = new DefaultRecordTransformer();

	private static CommonUtilities utilities = CommonUtilities.getInstance();

	private DefaultRecordTransformer() {
	}

	@Override
	public EtlDatabaseObject transform(EtlProcessor processor, EtlDatabaseObject srcObject,
			EtlDestinationConfiguration dstConf, EtlDatabaseObject migratedDstParent,
			TransformationType transformationType, ConnectorRecordReader<?> reader, ConnectorRecordWriter<?> writer)
			throws DBException, EtlTransformationException {

		EtlDatabaseObject transitionalTransformedObject = dstConf.createRecordInstance();
		Set<EtlDatabaseObject> srcObjects;

		transitionalTransformedObject.markAsNotCollactable();

		transitionalTransformedObject
				.setEtlInfo(EtlInfo.initEtlRecord(processor, srcObject, transitionalTransformedObject));

		srcObjects = this.collectSourceObjects(processor, srcObject, null, transitionalTransformedObject,
				migratedDstParent, dstConf, transformationType, reader, writer);

		try {

			if (srcObjects == null || srcObjects.isEmpty()) {
				return null;
			}
		} catch (Exception e) {
			throw e;
		}

		return this.transform(processor, srcObject, srcObjects, dstConf, migratedDstParent, transformationType, reader,
				writer);
	}

	@Override
	public EtlDatabaseObject transform(EtlProcessor processor, EtlDatabaseObject srcObject,
			Set<EtlDatabaseObject> collectedSrcObjects, EtlDestinationConfiguration dstConf,
			EtlDatabaseObject migratedDstParent, TransformationType transformationType, ConnectorRecordReader<?> reader,
			ConnectorRecordWriter<?> writer) throws DBException, EtlTransformationException {
		Connection dstConn = this.unwrapConnection(writer);
		EtlDatabaseObject transformedRec;
		Set<EtlDatabaseObject> transformationRecords;

		if (dstConf.isDisabled()) {
			throw new EtlExceptionImpl("Attempt to tranform to disabled dstConf");
		}

		if (srcObject == null) {
			throw new EtlTransformationException("SrcObject cannot be null", null, ActionOnEtlIssue.ABORT_PROCESS);
		}

		processor.logTrace("Transforming dstRecord " + srcObject);

		transformedRec = dstConf.createRecordInstance();

		transformedRec.setEtlInfo(EtlInfo.initEtlRecord(processor, srcObject, transformedRec));

		transformationRecords = new LinkedHashSet<>();

		if (utilities.setHasElement(collectedSrcObjects)) {
			transformationRecords.addAll(collectedSrcObjects);
		}

		this.collectToSrcObjects(transformedRec, transformationRecords);

		transformedRec.getEtlInfo().setTransformationSrcObject(transformationRecords);

		this.applyFieldTransformations(processor, srcObject, transformedRec, transformationRecords, reader, writer,
				dstConn);

		// A destination without primary key (for instance a CSV file) only receives the mapped fields
		if (DefaultRecordTransformer.primaryKeyName(dstConf) != null) {
			this.resolvePrimaryKeyAndParent(processor, srcObject, transformedRec, migratedDstParent,
					transformationRecords, reader, writer, dstConn);
		}

		if (transformationType.onDemand()) {
			transformedRec.setUuid(UUID.randomUUID().toString());
		}

		processor.logTrace("Record " + srcObject + " transformed to " + transformedRec);

		return transformedRec;
	}

	private void resolvePrimaryKeyAndParent(EtlProcessor processor, EtlDatabaseObject srcRecord,
			EtlDatabaseObject transformedRec, EtlDatabaseObject migratedDstParent,
			Set<EtlDatabaseObject> availableSrcObjs, ConnectorRecordReader<?> reader, ConnectorRecordWriter<?> writer,
			Connection dstConn) throws EtlTransformationException, DBException {

		EtlDestinationConfiguration dstConf = (EtlDestinationConfiguration) transformedRec.getRelatedConfiguration();
		Field pkField;
		FieldsMapping pkMapping = null;
		List<EtlDatabaseObject> availableSrcList;

		transformedRec.loadObjectIdData(dstConf);
		transformedRec.loadUniqueKeyValues();

		pkField = this.resolvePrimaryKeyField(transformedRec);

		try {
			pkMapping = dstConf.getMappingUsingDstField(pkField.getName());

		} catch (FieldsMappingException e) {
			pkMapping = FieldsMapping.fastCreate(dstConf, pkField.getName(), dstConn);

			pkMapping.tryToLoadTransformer(dstConf);
		}

		availableSrcList = availableSrcObjs != null ? new ArrayList<>(availableSrcObjs) : new ArrayList<>();

		this.resolvePrimaryKey(processor, srcRecord, transformedRec, dstConf, pkField, pkMapping, migratedDstParent,
				availableSrcList, reader, writer, dstConn);

		if (migratedDstParent != null) {
			this.resolveParentForeignKey(transformedRec, dstConf, migratedDstParent, dstConn);
		}
	}

	private Field resolvePrimaryKeyField(EtlDatabaseObject transformedRec) throws EtlTransformationException {

		String pkName;
		Field pkField;

		if (transformedRec.getObjectId() == null || transformedRec.getObjectId().asSimpleKey() == null) {
			throw new EtlTransformationException(
					"Unable to resolve primary key. ObjectId is not loaded for " + transformedRec, null,
					ActionOnEtlIssue.ABORT_PROCESS);
		}

		pkName = transformedRec.getObjectId().asSimpleKey().getName();

		pkField = transformedRec.getField(pkName);

		if (pkField == null) {
			throw new EtlTransformationException(
					"Primary key field '" + pkName + "' not found on transformed record " + transformedRec, null,
					ActionOnEtlIssue.ABORT_PROCESS);
		}

		return pkField;
	}

	private boolean resolvePrimaryKey(EtlProcessor processor, EtlDatabaseObject srcRecord,
			EtlDatabaseObject transformedRec, EtlDestinationConfiguration dstConf, Field pkField,
			FieldsMapping pkMapping, EtlDatabaseObject migratedDstParent, List<EtlDatabaseObject> availableSrcObjs,
			ConnectorRecordReader<?> reader, ConnectorRecordWriter<?> writer, Connection dstConn)
			throws EtlTransformationException, DBException {

		if (!dstConf.useSharedPKKey()) {
			return this.resolveNonSharedPrimaryKey(processor, srcRecord, transformedRec, dstConf, pkField, pkMapping,
					availableSrcObjs, reader, writer, dstConn);
		}

		return this.resolveSharedPrimaryKey(processor, srcRecord, transformedRec, dstConf, pkField, pkMapping,
				migratedDstParent, availableSrcObjs, reader, writer, dstConn);
	}

	private boolean resolveNonSharedPrimaryKey(EtlProcessor processor, EtlDatabaseObject srcRecord,
			EtlDatabaseObject transformedRec, EtlDestinationConfiguration dstConf, Field pkField,
			FieldsMapping pkMapping, List<EtlDatabaseObject> availableSrcObjs, ConnectorRecordReader<?> reader,
			ConnectorRecordWriter<?> writer, Connection dstConn) throws EtlTransformationException, DBException {

		// A primary key computed by an object data source is kept as computed
		boolean pkFromObjectDataSource = pkMapping.getDataSource() instanceof org.openmrs.module.epts.etl.conf.datasource.TransformableDataSource;

		if (!pkMapping.useDefaultTransformer() || pkFromObjectDataSource) {
			FieldTransformingInfo info = pkMapping.transform(processor, srcRecord, transformedRec, availableSrcObjs,
					reader, writer);

			if (info.getTransformedValue() != null) {
				transformedRec.setFieldValue(pkField.getName(), info.getTransformedValue());
				pkField.setTransformingInfo(info);

				transformedRec.loadObjectIdData();

				return true;
			}
		}

		if (dstConf.useManualGeneratedObjectId() && !dstConf.getRelatedEtlConf().isDoNotTransformsPrimaryKeys()) {
			Object nextId = dstConf.retrieveNextRecordId(dstConn);

			transformedRec.getObjectId().asSimpleKey().setValue(nextId);
			transformedRec.setFieldValue(pkField.getName(), nextId);

			transformedRec.loadObjectIdData();

			return true;
		}

		return true;
	}

	private boolean resolveSharedPrimaryKey(EtlProcessor processor, EtlDatabaseObject srcRecord,
			EtlDatabaseObject transformedRec, EtlDestinationConfiguration dstConf, Field pkField,
			FieldsMapping pkMapping, EtlDatabaseObject migratedDstParent, List<EtlDatabaseObject> availableSrcObjs,
			ConnectorRecordReader<?> reader, ConnectorRecordWriter<?> writer, Connection dstConn)
			throws EtlTransformationException, DBException {

		FieldTransformingInfo info;

		if (migratedDstParent != null && pkMapping.useDefaultTransformer()) {
			return false;
		}

		if (this.sourceAndDestinationHaveSameObjectName(srcRecord, transformedRec)) {

			Object srcPkValue;

			srcRecord.loadObjectIdData();

			srcPkValue = srcRecord.getObjectId().asSimpleKey().getValue();

			pkField.setValue(srcPkValue);
			transformedRec.setFieldValue(pkField.getName(), srcPkValue);

			info = new FieldTransformingInfo(pkMapping, srcPkValue,
					(EtlDataSource) srcRecord.getRelatedConfiguration());

		} else {
			info = pkMapping.transform(processor, srcRecord, transformedRec, availableSrcObjs, reader, writer);

			transformedRec.setFieldValue(pkField.getName(), info.getTransformedValue());
		}

		pkField.setTransformingInfo(info);

		return true;
	}

	private boolean sourceAndDestinationHaveSameObjectName(EtlDatabaseObject srcRecord,
			EtlDatabaseObject transformedRec) {

		if (srcRecord == null || transformedRec == null || srcRecord.getRelatedConfiguration() == null
				|| transformedRec.getRelatedConfiguration() == null) {
			return false;
		}

		return srcRecord.getRelatedConfiguration().getObjectName()
				.equals(transformedRec.getRelatedConfiguration().getObjectName());
	}

	private void resolveParentForeignKey(EtlDatabaseObject transformedRec, EtlDestinationConfiguration dstConf,
			EtlDatabaseObject migratedDstParent, Connection conn) throws EtlTransformationException {

		if (dstConf.hasParentRefInfo()) {

			for (ParentTable refInfo : dstConf.getParentRefInfo()) {

				Field fkField;
				FieldsMapping fkMapping = null;
				Object currentValue;
				Object parentPkValue;
				FieldTransformingInfo info;

				if (!refInfo.getTableName().equals(migratedDstParent.getRelatedConfiguration().getObjectName())) {
					continue;
				}

				fkField = transformedRec.getField(refInfo);

				if (fkField == null) {
					throw new EtlTransformationException("Foreign key field for parent '" + refInfo.getTableName()
							+ "' not found on transformed record.", null, ActionOnEtlIssue.ABORT_PROCESS);
				}

				try {
					fkMapping = dstConf.getMappingUsingDstField(fkField.getName());

					if (fkMapping == null) {
						throw new EtlTransformationException(
								"No mapping found for foreign key field '" + fkField.getName() + "'.", null,
								ActionOnEtlIssue.ABORT_PROCESS);
					}

				} catch (FieldsMappingException e) {

					try {
						fkMapping = FieldsMapping.fastCreate(dstConf, fkField.getName(),
								migratedDstParent.getRelatedConfiguration().getAlias(),
								refInfo.getParentColumnOnSimpleMapping(), conn);
					} catch (DBException e1) {
						throw new EtlExceptionImpl(e);
					}
				}

				currentValue = transformedRec.getFieldValue(fkField.getName());

				if (currentValue != null && !fkMapping.overridable()) {
					return;
				}

				parentPkValue = migratedDstParent.getObjectId().asSimpleNumericValue();

				info = new FieldTransformingInfo(fkMapping, parentPkValue,
						(EtlDataSource) migratedDstParent.getRelatedConfiguration());

				fkField.setTransformingInfo(info);

				transformedRec.setFieldValue(fkField.getName(), info.getTransformedValue());

				return;
			}
		}
	}

	public Set<EtlDatabaseObject> collectSourceObjects(EtlProcessor processor, EtlDatabaseObject srcObject,
			EtlDatabaseObject srcObjectExpansion, EtlDatabaseObject dstObject, EtlDatabaseObject migratedDstParent,
			EtlDestinationConfiguration dstConf, TransformationType transformationType, ConnectorRecordReader<?> reader,
			ConnectorRecordWriter<?> writer) throws DBException {

		Set<EtlDatabaseObject> result = new LinkedHashSet<>();

		this.collectToSrcObjects(srcObject, result);
		this.collectToSrcObjects(srcObjectExpansion, result);
		this.collectToSrcObjects(dstObject, result);
		this.collectToSrcObjects(migratedDstParent, result);
		this.collectToSrcObjectsFromExtraDataSources(processor, result, srcObject, dstObject, transformationType,
				reader, writer);

		return result;

	}

	private void applyFieldTransformations(EtlProcessor processor, EtlDatabaseObject srcObject,
			EtlDatabaseObject transformedRec, Set<EtlDatabaseObject> srcObjects, ConnectorRecordReader<?> reader,
			ConnectorRecordWriter<?> writer, Connection dstConn) throws DBException {

		EtlDestinationConfiguration dstConf = (EtlDestinationConfiguration) transformedRec.getRelatedConfiguration();
		String pkName = DefaultRecordTransformer.primaryKeyName(dstConf);

		for (FieldsMapping fieldsMapping : dstConf.getAllMapping()) {

			if (!fieldsMapping.getDstField().equals(pkName)) {

				if (fieldsMapping.shouldBeProcessed(srcObject, srcObjects, reader, writer)) {
					dstConf.getRelatedEtlConf().trace("Transforming field " + fieldsMapping);

					fieldsMapping.getTransformerInstance().performFieldTransformation(processor, srcObject,
							transformedRec, new ArrayList<>(srcObjects), fieldsMapping, reader, writer);

					dstConf.getRelatedEtlConf().trace("Field " + fieldsMapping + " Transformed to: "
							+ transformedRec.getFieldValue(fieldsMapping.getDstField()));
				}

			}
		}
	}

	private Connection unwrapConnection(ConnectorRecordWriter<?> writer) {

		if (writer == null) {
			return null;
		}

		try {
			return writer.unwrap(Connection.class);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	private void collectToSrcObjects(EtlDatabaseObject toCollectFrom, Set<EtlDatabaseObject> srcObjects) {

		if (toCollectFrom != null && toCollectFrom.collactable()) {
			Set<EtlDatabaseObject> avaliable = toCollectFrom.collectAllAvaliableSrcObjects();

			if (utilities.setHasElement(avaliable)) {
				srcObjects.addAll(avaliable);
			}
		}
	}

	private void collectToSrcObjectsFromExtraDataSources(EtlProcessor processor, Set<EtlDatabaseObject> srcObjects,
			EtlDatabaseObject srcObject, EtlDatabaseObject dstObject, TransformationType transformationType,
			ConnectorRecordReader<?> mainReader, ConnectorRecordWriter<?> writer) throws DBException {

		if (srcObject.getRelatedConfiguration() instanceof PrimaryDataSourceConfiguration) {
			PrimaryDataSourceConfiguration srcConf = (PrimaryDataSourceConfiguration) srcObject
					.getRelatedConfiguration();

			if (!srcConf.doNotUseAsDatasource()) {

				for (EtlAdditionalDataSource ds : srcConf.getParentSource().getAvailableAdditionalDataSources()) {
					// A shared-PK parent is already hydrated with the primary record.
					ConnectorRecordReader<?> reader = ds instanceof ParentAsSrcDataSource ? mainReader
							: (ConnectorRecordReader<?>) mainReader.getAggregator().get(ds);

					List<EtlDatabaseObject> avaliableObjects = srcObjects.stream()
							.collect(java.util.stream.Collectors.toList());
					EtlDatabaseObject relatedSrcObject;

					if (!ds.shouldBeProcessed(srcObject, srcObjects, reader, writer)) {
						continue;
					}

					relatedSrcObject = ds.loadRelatedSrcObject(processor, srcObject, dstObject, avaliableObjects,
							reader);

					if (relatedSrcObject == null) {

						/*
						 * If the transformation is not principal, then mean the record is being
						 * transformed as parent of other record. So we force the tranformation
						 */
						if (ds.isRequired() && transformationType.isPrincipal()) {
							throw new MissingRequiredTransformationObject(srcObject, ds,
									srcConf.getParentSource().missingRequiredObjectBehavior());
						} else if (!transformationType.isPrincipal()) {
							relatedSrcObject = ds.newInstance();
							relatedSrcObject.setRelatedConfiguration(ds);
						}
					}

					this.collectToSrcObjects(relatedSrcObject, srcObjects);
				}
			}
		}
	}

	private static String primaryKeyName(EtlDestinationConfiguration dstConf) {

		if (dstConf.getPrimaryKey() == null || dstConf.getPrimaryKey().asSimpleKey() == null) {
			return null;
		}

		return dstConf.getPrimaryKey().asSimpleKey().getName();
	}

	public static DefaultRecordTransformer getInstance() {
		return INSTANCE;
	}

}
