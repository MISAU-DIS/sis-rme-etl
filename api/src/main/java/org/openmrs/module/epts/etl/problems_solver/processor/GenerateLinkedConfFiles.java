package org.openmrs.module.epts.etl.problems_solver.processor;

import java.io.File;
import java.io.FilenameFilter;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;

import org.openmrs.module.epts.etl.conf.Extension;
import org.openmrs.module.epts.etl.engine.Engine;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.io.FileUtilities;

public class GenerateLinkedConfFiles extends GenericProcessor {

	static final String DBS_FILE_NAME = "dbs.txt";

	private String templateConfFilePath;

	private String fileWithListOfDBs;

	private File workingDir;

	private String partner;

	private String province;

	private boolean done;

	public GenerateLinkedConfFiles(Engine<EtlDatabaseObject> monitor, IntervalExtremeRecord limits,
			Boolean runningInConcurrency) {
		super(monitor, limits, runningInConcurrency);

		Extension exItem = this.getRelatedOperationController().getOperationConfig().findExtension("partner");

		this.partner = exItem.getValueString();

		exItem = this.getRelatedOperationController().getOperationConfig().findExtension("province");

		this.province = exItem.getValueString();

		this.workingDir = new File(super.getRelatedEtlConfiguration().getEtlRootDirectory() + File.separator
				+ this.partner + File.separator + this.province);

		this.fileWithListOfDBs = this.workingDir + File.separator + DBS_FILE_NAME;

		this.templateConfFilePath = super.getRelatedEtlConfiguration().getEtlRootDirectory() + File.separator + "conf"
				+ File.separator + "template.json";
	}

	@Override
	public void transformAndLoad(List<EtlDatabaseObject> etlObjects, Connection srcConn, Connection dstConn)
			throws DBException {

		Path path;
		String linkedConfigAttibuteName = "childConfigFilePath";
		String nextConfigFileNamePathern = "next_config_file_name";
		String dataBaseNamePathern = "db_name";
		String partnerPathern = "partner";
		String provincePathern = "province";

		if (this.templateConfFilePath == null || this.fileWithListOfDBs == null) {
			throw new ForbiddenOperationException(
					"One o all params were not specified! Please specify to params 1. Template conf file path 2. File With List of DB names");
		}

		path = Paths.get(this.templateConfFilePath);

		if (!new File(this.templateConfFilePath).exists()) {
			throw new ForbiddenOperationException("The path [" + this.templateConfFilePath
					+ "] for template conf file path does not correspond existing file!");
		}

		if (!new File(this.fileWithListOfDBs).exists()) {
			throw new ForbiddenOperationException(
					"The path [" + this.fileWithListOfDBs + "] for databases list does not correspond existing file!");
		}

		super.logDebug("Initializing...");
		super.logInfo("Using Template File: " + this.templateConfFilePath);
		super.logInfo("Using DB List file: " + this.fileWithListOfDBs);

		try {
			List<String> dumps = FileUtilities.readAllFileAsListOfString(this.fileWithListOfDBs);

			String[] paramsNames = dumps.get(0).split(",");

			if (!paramsNames[0].equals("db_name")) {
				throw new ForbiddenOperationException("The first line of " + DBS_FILE_NAME
						+ " Should be the header and should start with 'db_name' parameter. Eg. of header: 'db_name,site_id,site_name'");
			}

			for (int i = 1; i < dumps.size(); i++) {
				String[] dbInfo = FileUtilities.generateFileNameFromRealPath(dumps.get(i)).split(",");

				String dataBaseName = dbInfo[0];

				String siteName = dataBaseName;

				Charset charset = StandardCharsets.UTF_8;

				String content = new String(Files.readAllBytes(path), charset);
				String nextDataBaseName;
				Path destPath;

				content = content.replaceAll(dataBaseNamePathern, dataBaseName);
				content = content.replaceAll(partnerPathern, this.partner);
				content = content.replaceAll(provincePathern, this.province);

				for (int j = 1; j < paramsNames.length; j++) {
					content = content.replaceAll(paramsNames[j], dbInfo[j]);
				}

				nextDataBaseName = i < dumps.size() - 1
						? FileUtilities.generateFileNameFromRealPath(dumps.get(i + 1).split(",")[0])
						: null;

				if (nextDataBaseName != null) {
					String nextFileName = nextDataBaseName;

					content = content.replaceAll(nextConfigFileNamePathern, nextFileName + ".json");
				} else {
					content = content.replaceAll(linkedConfigAttibuteName, linkedConfigAttibuteName + "_");
				}

				destPath = Paths.get(
						this.workingDir.toString() + File.separator + "conf" + File.separator + siteName + ".json");

				FileUtilities.tryToCreateDirectoryStructure(this.workingDir.toString() + File.separator + "conf");

				Files.write(destPath, content.getBytes(charset));

				super.logInfo("DONE CREATION OF [" + siteName + "] CONF FILE");
			}
		} catch (IOException e) {
			throw new RuntimeException(e);
		}

		this.done = true;

		super.getTaskResultInfo().addSuccessfulRecords(etlObjects);

	}

	public boolean done() {
		return this.done;
	}

	public static List<File> getDumps(File rootDirectory) {
		// Assume-se que, os dumps encontram-se armazenados em directorios representado
		// os distritos correspondentes

		List<File> dumps = new ArrayList<File>();

		// Loop over the districts folders
		for (File file : rootDirectory.listFiles()) {

			File[] files;

			if (!file.isDirectory()) {
				continue;
			}

			files = file.listFiles(new FilenameFilter() {

				@Override
				public boolean accept(File dir, String name) {
					return name.toLowerCase().endsWith("dump");
				}
			});

			if (files.length > 0) {
				dumps.addAll(CommonUtilities.getInstance().parseArrayToList(files));
			}
		}

		return dumps;
	}

}
