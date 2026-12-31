package org.openmrs.module.epts.etl.model;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Date;

import org.openmrs.module.epts.etl.conf.EtlItemConfiguration;
import org.openmrs.module.epts.etl.conf.types.EtlOperationStatus;
import org.openmrs.module.epts.etl.controller.OperationController;
import org.openmrs.module.epts.etl.engine.EtlProgressMeter;
import org.openmrs.module.epts.etl.model.base.BaseVO;
import org.openmrs.module.epts.etl.utilities.ObjectMapperProvider;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.core.JsonParseException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonMappingException;

public class TableOperationProgressInfo extends BaseVO {

	private EtlItemConfiguration etlItemConfiguration;

	private EtlProgressMeter progressMeter;

	private OperationController<? extends EtlDatabaseObject> controller;

	/*
	 * Since in destination site the etlItemConfiguration is aplayed to all sites,
	 * then it is needed to fix it to allow manual specification
	 */
	private String originAppLocationCode;

	public TableOperationProgressInfo() {
		this.originAppLocationCode = "";
	}

	public TableOperationProgressInfo(OperationController<? extends EtlDatabaseObject> controller,
			EtlItemConfiguration etlItemConfiguration) {

		this();

		this.controller = controller;
		this.etlItemConfiguration = etlItemConfiguration;
		this.originAppLocationCode = this.determineAppLocationCode(controller);
		this.progressMeter = EtlProgressMeter.defaultProgressMeter(this.getOperationId());
	}

	public EtlProgressMeter getProgressMeter() {
		return this.progressMeter;
	}

	public void setProgressMeter(EtlProgressMeter progressMeter) {
		this.progressMeter = progressMeter;
	}

	public void setController(OperationController<? extends EtlDatabaseObject> controller) {
		this.controller = controller;
	}

	public String getOriginAppLocationCode() {
		return this.originAppLocationCode;
	}

	public void setOriginAppLocationCode(String originAppLocationCode) {
		this.originAppLocationCode = originAppLocationCode;
	}

	@JsonIgnore
	public EtlItemConfiguration getEtlConfiguration() {
		return this.etlItemConfiguration;
	}

	public void setEtlConfiguration(EtlItemConfiguration etlItemConfiguration) {
		this.etlItemConfiguration = etlItemConfiguration;
	}

	public String getOperationId() {
		return generateOperationId(this.controller, this.etlItemConfiguration);
	}

	public String getOperationName() {
		return this.controller.getControllerId();
	}

	public String getOperationConfigCode() {
		return this.etlItemConfiguration.getConfigCode();
	}

	@Override
	public void load(ResultSet resultSet) throws SQLException {
		long minRecordId;
		long maxRecordId;
		int total;
		double processing_time;
		double pause_time;
		EtlOperationStatus status;
		int processed;
		Date startTime;
		Date stopTime = null;

		super.load(resultSet);

		minRecordId = resultSet.getLong("min_record_id");
		maxRecordId = resultSet.getLong("max_record_id");
		total = resultSet.getInt("total_records");
		processing_time = resultSet.getDouble("processing_time");
		pause_time = resultSet.getDouble("pause_time");
		status = EtlOperationStatus.valueOf(resultSet.getString("status"));

		processed = resultSet.getInt("total_processed_records");

		startTime = resultSet.getTimestamp("started_at");
		stopTime = resultSet.getTimestamp("last_refresh_at");

		this.progressMeter = EtlProgressMeter.fullInit(status, startTime, stopTime, processing_time, pause_time,
				minRecordId, maxRecordId, total, processed);
	}

	private String determineAppLocationCode(OperationController<? extends EtlDatabaseObject> controller) {

		return controller.getEtlConfiguration().getOriginAppLocationCode();
	}

	public synchronized void save(Connection conn) throws DBException {
		TableOperationProgressInfo recordOnDB = TableOperationProgressInfoDAO.find(this.controller,
				this.getEtlConfiguration(), conn);

		if (recordOnDB != null) {
			TableOperationProgressInfoDAO.update(this, this.getEtlConfiguration(), conn);
		} else {
			TableOperationProgressInfoDAO.insert(this, this.getEtlConfiguration(), conn);
		}
	}

	@JsonIgnore
	public String parseToJSON() {

		try {
			return new ObjectMapperProvider().getContext(TableOperationProgressInfo.class).writeValueAsString(this);
		} catch (JsonProcessingException e) {
			throw new RuntimeException(e);
		}
	}

	public void refreshProgressMeter() {

	}

	public void clear(Connection conn) throws DBException {
		TableOperationProgressInfoDAO.delete(this, this.etlItemConfiguration, conn);
	}

	@Override
	public void setFieldValue(String fieldName, Object value) {
		// TODO Auto-generated method stub

	}

	public static String generateOperationId(OperationController<? extends EtlDatabaseObject> operationController,
			EtlItemConfiguration config) {
		return (operationController.getOperationType().name().toLowerCase() + "_for_" + config.getConfigCode()
				+ "_using_" + operationController.getProcessController().getControllerId()).toLowerCase();
	}

	public static TableOperationProgressInfo loadFromFile(File file) {

		try {
			TableOperationProgressInfo top = TableOperationProgressInfo
					.loadFromJSON(new String(Files.readAllBytes(file.toPath())));

			return top;
		} catch (IOException e) {
			e.printStackTrace();
			throw new RuntimeException();
		}
	}

	public static TableOperationProgressInfo loadFromJSON(String json) {

		try {
			TableOperationProgressInfo config = new ObjectMapperProvider().getContext(TableOperationProgressInfo.class)
					.readValue(json, TableOperationProgressInfo.class);

			return config;
		} catch (JsonParseException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		} catch (JsonMappingException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		} catch (IOException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		}
	}

}
