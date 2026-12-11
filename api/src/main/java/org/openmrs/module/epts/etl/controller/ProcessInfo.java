package org.openmrs.module.epts.etl.controller;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.util.Date;

import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.io.FileUtilities;

import com.fasterxml.jackson.annotation.JsonIgnore;

public class ProcessInfo {

	static CommonUtilities utilities = CommonUtilities.getInstance();

	private String processId;

	private String startTime;

	private String finishTime;

	private String elapsedTime;

	private Date observationDate;

	private EtlConfiguration configuration;

	private boolean loadeFromFile;

	/**
	 * True when the process was finished in intro mode (see quickStatusCheck)
	 */
	private Boolean introMode;

	public ProcessInfo() {
	}

	public ProcessInfo(EtlConfiguration configuration) {
		this.configuration = configuration;
		this.processId = this.configuration.generateProcessId();
		this.observationDate = this.configuration.getStartDate();
	}

	public String getProcessId() {
		return this.processId;
	}

	public String getStartTime() {
		return this.startTime;
	}

	public void setStartTime(String startTime) {
		this.startTime = startTime;
	}

	public String getFinishTime() {
		return this.finishTime;
	}

	public void setFinishTime(String finishTime) {
		this.finishTime = finishTime;
	}

	public String getElapsedTime() {
		return this.elapsedTime;
	}

	public void setElapsedTime(String elapsedTime) {
		this.elapsedTime = elapsedTime;
	}

	public Date getObservationDate() {
		return this.observationDate;
	}

	public void setObservationDate(Date observationDate) {
		this.observationDate = observationDate;
	}

	@JsonIgnore
	public EtlConfiguration getConfiguration() {
		return this.configuration;
	}

	@JsonIgnore
	public boolean isLoadeFromFile() {
		return this.loadeFromFile;
	}

	public Boolean getIntroMode() {
		return this.introMode;
	}

	public void setIntroMode(Boolean introMode) {
		this.introMode = introMode;
	}

	@JsonIgnore
	public boolean isFinished() {
		return this.finishTime != null;
	}

	@JsonIgnore
	public boolean isFinishedInIntroMode() {
		return Boolean.TRUE.equals(this.introMode);
	}

	@JsonIgnore
	public String parseToJSON() {
		return utilities.parseToJSON(this);
	}

	public ProcessInfo tryToLoadFromFile() {

		try {
			ProcessInfo pi = ProcessInfo
					.loadFromJSON(new String(Files.readAllBytes(this.generateProcessStatusFile().toPath())));

			pi.loadeFromFile = true;

			return pi;
		} catch (NoSuchFileException e) {
			return null;
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}

	public File generateProcessStatusFile() {
		String operationId = this.getProcessId();

		String fileName = this.generateProcessStatusFolder() + FileUtilities.getPathSeparator() + operationId
				+ "_process";

		return new File(fileName);
	}

	public String generateProcessStatusFolder() {
		return this.getConfiguration().generateProcessStatusFolder();
	}

	public void save() {
		FileUtilities.tryToCreateDirectoryStructureForFile(this.generateProcessStatusFile().getAbsolutePath());

		// FileUtilities.write appends: the file must be replaced
		if (this.generateProcessStatusFile().exists()) {
			FileUtilities.removeFile(this.generateProcessStatusFile().getAbsolutePath());
		}

		FileUtilities.write(this.generateProcessStatusFile().getAbsolutePath(), this.parseToJSON());
	}

	@Override
	public boolean equals(Object obj) {
		ProcessInfo pi;

		if (!(obj instanceof ProcessInfo)) {
			return false;
		}

		pi = (ProcessInfo) obj;

		if (this.observationDate != null) {

			if (!this.getObservationDate().equals(pi.getObservationDate())) {
				return false;
			}
		}

		return this.getProcessId().equals(pi.getProcessId());

	}

	public static ProcessInfo loadFromJSON(String json) {
		return utilities.loadObjectFormJSON(ProcessInfo.class, json);
	}
}
