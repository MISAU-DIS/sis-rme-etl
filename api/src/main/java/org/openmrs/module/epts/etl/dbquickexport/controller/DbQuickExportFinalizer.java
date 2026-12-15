package org.openmrs.module.epts.etl.dbquickexport.controller;

import java.io.File;
import java.io.IOException;

import org.openmrs.module.epts.etl.controller.AbstractProcessFinalizer;
import org.openmrs.module.epts.etl.controller.ProcessController;
import org.openmrs.module.epts.etl.model.SyncJSONInfo;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.io.FileUtilities;

public class DbQuickExportFinalizer extends AbstractProcessFinalizer {

	public DbQuickExportFinalizer(ProcessController relatedProcessController) {
		super(relatedProcessController);
	}

	@Override
	public void performeFinalizationTasks() {

		try {
			SyncJSONInfo jsonInfo = SyncJSONInfo.generate(super.getConfiguration().getOriginAppLocationCode());

			File jsonFIle = this.generateJSONTempFile(jsonInfo);

			FileUtilities.write(jsonFIle.getAbsolutePath(), jsonInfo.parseToJSON());

			FileUtilities.renameTo(jsonFIle.getAbsolutePath(), jsonFIle.getAbsolutePath() + ".json");
		} catch (DBException e) {
			throw new RuntimeException(e);
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}

	public CommonUtilities utilities() {
		return CommonUtilities.getInstance();
	}

	public File generateJSONTempFile(SyncJSONInfo jsonInfo) throws IOException {

		String fileName = "";
		File file;

		fileName += super.getConfiguration().getEtlRootDirectory();
		fileName += FileUtilities.getPathSeparator();

		// Use "_" at begining of folder name to avoid situation were the starting
		// character cause escape (ex: 't' on '\t')

		fileName += "_" + super.getConfiguration().getOriginAppLocationCode().toLowerCase();
		fileName += FileUtilities.getPathSeparator();
		fileName += "export";
		fileName += FileUtilities.getPathSeparator();
		fileName += "finalization";
		fileName += FileUtilities.getPathSeparator();
		fileName += "_" + super.getConfiguration().getOriginAppLocationCode().toLowerCase() + "_";

		fileName += "finalization";

		fileName += "_" + this.utilities().garantirXCaracterOnNumber(0, 10);
		fileName += "_" + this.utilities().garantirXCaracterOnNumber(0, 10);

		if (new File(fileName).exists()) {
			new File(fileName).delete();
		}

		if (new File(fileName + ".json").exists()) {
			new File(fileName + ".json").delete();
		}

		FileUtilities.tryToCreateDirectoryStructureForFile(fileName);

		file = new File(fileName);
		file.createNewFile();

		return file;
	}
}
