package org.openmrs.module.epts.etl.conf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataConfiguration;
import org.openmrs.module.epts.etl.utilities.ObjectMapperProvider;

/**
 * Opt-in contract check against the deployment configuration, without DB
 * access.
 */
class DataMigrationConnectorContractTest {

	@Test
	void shouldExpandDeploymentTemplatesAndBindAllItemsAndChildrenToConnectors() throws Exception {
		String input = System.getProperty("dataMigrationRoot");
		Path root;
		Properties original;

		Assumptions.assumeTrue(input != null, "Supply -DdataMigrationRoot to check deployment configurations");
		root = Paths.get(input).toAbsolutePath().normalize();
		assertTrue(Files.isDirectory(root.resolve("etl/conf")));
		original = (Properties) System.getProperties().clone();

		try {
			Properties fixture = EtlDataConfiguration
					.loadProperties(root.resolve("etl/conf/env/env.template.properties").toString());
			List<Path> configurations;
			List<String> errors;
			int items = 0;

			for (String key : fixture.stringPropertyNames()) {
				System.setProperty(key, fixture.getProperty(key));
			}
			System.setProperty("etlRootDir", root.resolve("etl").toString().replace('\\', '/'));
			System.setProperty("etlConfDir", root.resolve("etl/conf").toString().replace('\\', '/'));

			for (String entity : new String[] { "Person", "PersonAddress", "PersonName", "PersonAttribute",
					"PersonComplexAttribute", "PersonComplexAttributeDetail", "PatientIdentifier", "PatientProgram",
					"PatientState", "Encounter", "EncounterProvider", "Obs", "Order", "OrderGroup", "Visit",
					"PharmacyBatch", "PharmacyPackage", "PharmacyPackagedDrug", "PharmacyTransaction" }) {
				System.setProperty("starting" + entity + "Id", "1");
			}

			try (Stream<Path> files = Files.walk(root.resolve("etl/conf"))) {
				configurations = files.filter(p -> p.toString().endsWith(".json"))
						.filter(p -> !p.toString().contains("templates") && !p.toString().contains("fragments"))
						.sorted().collect(Collectors.toList());
			}
			errors = new ArrayList<>();

			for (Path file : configurations) {

				try {
					String json = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
					EtlConfiguration conf;
					Method registry;

					json = EtlDataConfiguration.resolvePlaceholders(json, null, null, true);
					conf = new ObjectMapperProvider(ParentTableImpl.class).getContext(EtlConfiguration.class)
							.readValue(json, EtlConfiguration.class);
					conf.setRelatedConfFile(file.toFile());
					conf.setEtlConfDir(root.resolve("etl/conf").toString());
					conf.applyIncludes();
					registry = EtlConfiguration.class.getDeclaredMethod("initializeConnectorRegistry");
					registry.setAccessible(true);
					registry.invoke(conf);

					if (conf.getDataModel() != null) {
						conf.getDataModel().setRelatedConf(conf);
						conf.getDataModel().tryToLoadFromTemplate();
					}

					if (conf.getOperations() != null) {

						for (EtlOperationConfig operation : conf.getOperations()) {
							this.expandOperation(conf, operation);
						}
					}

					if (conf.getEtlItemConfiguration() != null) {

						for (EtlItemConfiguration item : conf.getEtlItemConfiguration()) {
							items += this.bindItem(conf, item, null);
						}
					}
				} catch (Exception | AssertionError error) {
					Throwable cause = error;

					while (cause.getCause() != null) {
						cause = cause.getCause();
					}
					errors.add(root.relativize(file) + ": " + cause.getClass().getSimpleName() + ": "
							+ cause.getMessage());
				}
			}
			assertTrue(errors.isEmpty(), String.join("\n", errors));
			assertEquals(27, configurations.size(), "All entry configurations must be checked");
			assertTrue(items > 100, "The expanded graph must include templates and included children");
			System.out.println(
					"Deployment contract: " + configurations.size() + " configurations, " + items + " items/children");
		} finally {
			System.setProperties(original);
		}
	}

	private void expandOperation(EtlConfiguration conf, EtlOperationConfig operation) {
		operation.setRelatedEtlConf(conf);
		operation.tryToLoadFromTemplate();

		if (operation.getChild() != null) {
			this.expandOperation(conf, operation.getChild());
		}
	}

	private int bindItem(EtlConfiguration conf, EtlItemConfiguration item, EtlItemConfiguration parent)
			throws Exception {
		Method resources;
		int count = 1;

		item.setRelatedEtlConf(conf);

		if (item instanceof EtlChildItemConfiguration) {
			((EtlChildItemConfiguration) item).setParentItemConf(parent);
		}
		item.tryToLoadFromTemplate();
		item.applyIncludes();
		assertNotNull(item.getSource(), "Every expanded item must have a source");
		resources = EtlItemConfiguration.class.getDeclaredMethod("initializeConnectorResources");
		resources.setAccessible(true);
		resources.invoke(item);

		if (item.getTemplate() != null && "on_demand_encounter".equals(item.getTemplate().getName())) {
			String expected = item.getTemplate().getParameters().get("aliases_prefix") + "_on_demand";

			assertEquals(expected, item.retrieveAllAvailableTemplateParameters().get("aliases_prefix"));
			assertEquals(item.getTemplate().getParameters().get("creator"),
					item.retrieveAllAvailableTemplateParameters().get("creator"));
			assertEquals(expected + "_encounter_src_ds", item.getResolvedSrcResource().getAlias());

			for (EtlChildItemConfiguration inherited : item.getChildItemConf()) {
				inherited.setParentItemConf(item);
				assertEquals(expected, inherited.retrieveAllAvailableTemplateParameters().get("aliases_prefix"));
			}
		}
		assertNotNull(item.getResolvedSrcResource());
		assertNotNull(item.getSource().getResource(), "Use an explicit source resource");

		// initializeDataSources binds the JDBC context before expanding JSON
		// outputs in production. Reproduce that binding without opening JDBC.
		if (item.getSource().getTableDataSource() != null) {
			item.getSource().getTableDataSource().setParentConf(item);
		}

		for (org.openmrs.module.epts.etl.conf.interfaces.EtlAdditionalDataSource additional : item.getSource()
				.getConfiguredAdditionalDataSources()) {
			additional.setRelatedPrimaryDataSource(item.getPrimaryDataSource());
			additional.tryToLoadFromTemplate();

			if (additional instanceof org.openmrs.module.epts.etl.conf.datasource.JsonDataSource) {
				org.openmrs.module.epts.etl.conf.datasource.JsonMainOutputDataSource output = ((org.openmrs.module.epts.etl.conf.datasource.JsonDataSource) additional)
						.getOutputDataSource();

				this.expandJsonOutput(item, output);

				if (output.getParentOutputDataSource() != null) {

					for (org.openmrs.module.epts.etl.conf.datasource.JsonSimpleOutputDataSource jsonParent : output
							.getParentOutputDataSource()) {
						this.expandJsonOutput(item, jsonParent);
					}
				}
			}
		}

		if (item.getDestinations() != null) {

			for (org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration dst : item
					.getDestinations()) {
				assertNotNull(dst.getResource());
				assertNotNull(dst.getResolvedResource());
			}
		}

		if (item.getChildItemConf() != null) {

			for (EtlChildItemConfiguration child : item.getChildItemConf()) {
				count += this.bindItem(conf, child, item);
			}
		}
		return count;
	}

	private void expandJsonOutput(EtlItemConfiguration item,
			org.openmrs.module.epts.etl.conf.datasource.JsonSimpleOutputDataSource output) {
		assertNotNull(output);
		output.setRelatedPrimaryDataSource(item.getPrimaryDataSource());
		output.tryToLoadFromTemplate();
		assertNotNull(output.getRecordSchema(), "JSON outputs must declare recordSchema");
		assertTrue(!output.getRecordSchema().resolveFields(output.getName()).isEmpty());
	}
}
