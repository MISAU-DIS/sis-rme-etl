package org.openmrs.module.epts.etl.conf.physical;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class FilePhysicalTableMetadataRepositoryTest {

	@Rule
	public TemporaryFolder temporaryFolder = new TemporaryFolder();

	@Test
	public void shouldAtomicallyPersistAndReadCompleteMetadata() throws Exception {
		Path root = this.temporaryFolder.newFolder("schema-metadata").toPath();
		FilePhysicalTableMetadataRepository repository = new FilePhysicalTableMetadataRepository(root.toFile());
		PhysicalTableMetadata expected = this.metadata(this.key("person"));
		Path expectedFile;

		repository.save(expected);

		assertEquals(expected, repository.find(expected.getKey()).get());
		expectedFile = root.resolve("source-openmrs/mysql/openmrs/openmrs/person.json");
		assertTrue(Files.isRegularFile(expectedFile));
		assertFalse(Files.list(expectedFile.getParent()).anyMatch(path -> path.toString().endsWith(".tmp")));
	}

	@Test
	public void shouldReturnEmptyWhenMetadataDoesNotExist() throws Exception {
		FilePhysicalTableMetadataRepository repository = new FilePhysicalTableMetadataRepository(
				this.temporaryFolder.newFolder("empty").toPath().toFile());

		assertFalse(repository.find(this.key("missing_table")).isPresent());
	}

	@Test
	public void shouldPreserveOrOverrideExistingMetadataAccordingToPolicy() throws Exception {
		FilePhysicalTableMetadataRepository repository = new FilePhysicalTableMetadataRepository(
				this.temporaryFolder.newFolder("overwrite-policy").toPath().toFile());
		PhysicalTableMetadata original = this.metadata(this.key("person"));
		PhysicalTableMetadata replacement = new PhysicalTableMetadata(original.getKey(),
				Arrays.asList(new PhysicalColumnMetadata("replacement_id", "int", 11, 0, false, true, false)), null,
				null, null, null);

		assertTrue(repository.save(original, false));
		assertFalse(repository.save(replacement, false));
		assertEquals(original, repository.find(original.getKey()).get());
		assertTrue(repository.save(replacement, true));
		assertEquals(replacement, repository.find(original.getKey()).get());
	}

	@Test
	public void shouldFindMetadataWithoutKnowingDialectOrCatalog() throws Exception {
		Path root = this.temporaryFolder.newFolder("schema-lookup").toPath();
		FilePhysicalTableMetadataRepository repository = new FilePhysicalTableMetadataRepository(root.toFile());
		PhysicalTableMetadata expected = this.metadata(this.key("person"));

		repository.save(expected);

		assertEquals(expected, repository.find("source-openmrs", "openmrs", "person").get());
	}

	@Test
	public void shouldPersistAndFindMetadataByStableDataModelIdentity() throws Exception {
		Path root = this.temporaryFolder.newFolder("stable-model").toPath();
		FilePhysicalTableMetadataRepository repository = new FilePhysicalTableMetadataRepository(root.toFile());
		PhysicalTableKey stableKey = new PhysicalTableKey("openmrs-2.6", "", "", "", "person");
		PhysicalTableMetadata expected = this.metadata(stableKey);

		repository.save(expected);

		assertTrue(Files.isRegularFile(root.resolve("openmrs-2.6/person.json")));
		assertEquals(expected, repository.find("openmrs-2.6", "person").get());
	}

	@Test
	public void shouldDescribeTheCompletePhysicalMetadataGraph() {
		String description = this.metadata(this.key("person")).toString();

		assertTrue(description.contains("PhysicalTableMetadata{formatVersion=2"));
		assertTrue(description.contains("PhysicalColumnMetadata{name='person_id'"));
		assertTrue(description.contains("PhysicalKeyMetadata{name='PRIMARY'"));
		assertTrue(description.contains("PhysicalForeignKeyMetadata{name='fk_person_location'"));
		assertTrue(description.contains("PhysicalExportedForeignKeyMetadata{name='fk_obs_person'"));
		assertTrue(
				description.contains("PhysicalForeignKeyMapping{childColumn='person_id', parentColumn='person_id'}"));
	}

	@Test(expected = java.io.IOException.class)
	public void shouldRejectUnsafePathElements() throws Exception {
		FilePhysicalTableMetadataRepository repository = new FilePhysicalTableMetadataRepository(
				this.temporaryFolder.newFolder("safe-root").toPath().toFile());
		PhysicalTableKey unsafe = new PhysicalTableKey("../outside", "mysql", "openmrs", "openmrs", "person");

		repository.save(this.metadata(unsafe));
	}

	private PhysicalTableKey key(String table) {
		return new PhysicalTableKey("source-openmrs", "mysql", "openmrs", "openmrs", table);
	}

	private PhysicalTableMetadata metadata(PhysicalTableKey key) {
		PhysicalColumnMetadata id = new PhysicalColumnMetadata("person_id", "int", 11, 0, false, true, false);
		PhysicalColumnMetadata location = new PhysicalColumnMetadata("location_id", "int", 11, 0, false, false, false);
		PhysicalKeyMetadata primaryKey = new PhysicalKeyMetadata("PRIMARY",
				Arrays.asList(new PhysicalKeyMetadata.PhysicalKeyColumnMetadata("person_id", "int")), false);
		PhysicalKeyMetadata uniqueKey = new PhysicalKeyMetadata("uk_person_location",
				Arrays.asList(new PhysicalKeyMetadata.PhysicalKeyColumnMetadata("person_id", "int"),
						new PhysicalKeyMetadata.PhysicalKeyColumnMetadata("location_id", "int")),
				false);
		PhysicalForeignKeyMetadata foreignKey = new PhysicalForeignKeyMetadata("fk_person_location", "openmrs",
				"openmrs", "location",
				Arrays.asList(new PhysicalForeignKeyMetadata.PhysicalForeignKeyMapping("location_id", "location_id")));
		PhysicalExportedForeignKeyMetadata exportedForeignKey = new PhysicalExportedForeignKeyMetadata("fk_obs_person",
				"openmrs", "openmrs", "obs",
				Arrays.asList(new PhysicalForeignKeyMetadata.PhysicalForeignKeyMapping("person_id", "person_id")));

		return new PhysicalTableMetadata(key, Arrays.asList(id, location), primaryKey, Arrays.asList(uniqueKey),
				Arrays.asList(foreignKey), Arrays.asList(exportedForeignKey));
	}
}
