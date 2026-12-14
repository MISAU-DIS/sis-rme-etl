package org.openmrs.module.epts.etl.conf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openmrs.module.epts.etl.conf.datasource.EtlSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.JsonRecordDataSourceConfiguration;
import org.openmrs.module.epts.etl.utilities.ObjectMapperProvider;

class JsonPayloadTemplateSourceTest {

	@TempDir
	Path directory;

	@Test
	void shouldLoadTheRecordSchemaOfAPayloadDataSourceFromATemplate() throws Exception {
		EtlConfiguration etl;
		EtlItemConfiguration item;
		EtlSourceConfiguration source;
		JsonRecordDataSourceConfiguration creator;

		Files.createDirectories(this.directory.resolve("templates"));
		Files.write(this.directory.resolve("templates/users_ds_from_json.json"),
				("{\"name\":\"users_ds_from_json\",\"template\":{\"recordSchema\":{\"format\":\"JSON\","
						+ "\"fields\":[{\"name\":\"user_id\"},{\"name\":\"uuid\"}]}}}").getBytes(StandardCharsets.UTF_8));

		etl = new EtlConfiguration();
		etl.setEtlRootDirectory(this.directory.toString());
		etl.setEtlConfDir(this.directory.toString());
		etl.setTemplatesDir("templates");
		etl.getDataModel().init(etl);

		item = new EtlItemConfiguration();
		item.setRelatedEtlConf(etl);

		source = new ObjectMapperProvider().getContext(EtlSourceConfiguration.class).readValue("{"
				+ "\"connector\":\"input-files\",\"resource\":{\"name\":\"messages.json\"},"
				+ "\"jsonDataSource\":{\"name\":\"sync_msg\",\"fields\":[{\"name\":\"id\"},{\"name\":\"entity_payload\"}]},"
				+ "\"extraJsonRecordDataSource\":[{\"name\":\"obs_creator_src_ds\",\"payload\":\"@entity_payload\","
				+ "\"format\":\"COLUMN_LIST\",\"path\":\"/parents\",\"match\":{\"child_field\":\"creator\"},"
				+ "\"template\":{\"name\":\"users_ds_from_json\"}}]}", EtlSourceConfiguration.class);

		source.initialize(item);
		source.fullLoad();

		creator = source.getExtraJsonRecordDataSource().get(0);

		assertTrue(creator.isFullLoaded());
		assertEquals(2, creator.getFields().size());
		assertEquals("uuid", creator.getFields().get(1).getName());
		assertEquals("creator", creator.getMatch().get("child_field"));
	}
}
