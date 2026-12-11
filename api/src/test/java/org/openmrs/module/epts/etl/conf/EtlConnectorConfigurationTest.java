package org.openmrs.module.epts.etl.conf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;

import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.conf.datasource.EtlSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.JdbcTablePrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.JsonDataSource;
import org.openmrs.module.epts.etl.conf.datasource.JsonMainOutputDataSource;
import org.openmrs.module.epts.etl.conf.datasource.JsonPrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.JsonSimpleOutputDataSource;
import org.openmrs.module.epts.etl.conf.datasource.QueryDataSourceConfig;
import org.openmrs.module.epts.etl.conf.datasource.SourceResourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.TableDataSourceConfig;
import org.openmrs.module.epts.etl.conf.datasource.TransformableDataSource;
import org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.conf.ConnectorEndpointConfiguration;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.utilities.ObjectMapperProvider;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;

class EtlConnectorConfigurationTest {

	@Test
	void shouldDeserializeResourceOnAdditionalDataSource() throws Exception {
		String json = "{\"resource\":{\"connector\":\"source-db\",\"name\":\"patient\"},"
				+ "\"tableDataSource\":{\"tableName\":\"patient\"},"
				+ "\"extraTableDataSource\":[{\"tableName\":\"person\",\"resource\":{"
				+ "\"connector\":\"demographics-db\",\"name\":\"person\"}}]}";

		EtlSourceConfiguration source = new ObjectMapperProvider().getContext(EtlSourceConfiguration.class)
				.readValue(json, EtlSourceConfiguration.class);

		assertEquals("demographics-db", source.getExtraTableDataSource().get(0).getResource().getConnector());
		assertEquals("person", source.getExtraTableDataSource().get(0).getResource().getName());
	}

	@Test
	void shouldDeserializeResourcesOnNonTableAdditionalDataSources() throws Exception {
		String json = "{\"resource\":{\"connector\":\"source-file\",\"name\":\"patients.json\"},"
				+ "\"jsonDataSource\":{\"name\":\"patient\",\"fields\":[{\"name\":\"uuid\"}]},"
				+ "\"extraQueryDataSource\":[{\"name\":\"visits\",\"query\":\"select 1\","
				+ "\"resource\":{\"connector\":\"clinical-db\",\"name\":\"visits\"}}],"
				+ "\"extraObjectDataSource\":[{\"name\":\"calculated\",\"resource\":{"
				+ "\"connector\":\"rules\",\"name\":\"calculate\"}}],"
				+ "\"extraJsonRecordDataSource\":[{\"name\":\"address\",\"path\":\"/address\","
				+ "\"fields\":[{\"name\":\"uuid\"}],\"resource\":{"
				+ "\"connector\":\"address-file\",\"name\":\"addresses.json\"}}]}";

		EtlSourceConfiguration source = new ObjectMapperProvider().getContext(EtlSourceConfiguration.class)
				.readValue(json, EtlSourceConfiguration.class);

		assertEquals("clinical-db", source.getExtraQueryDataSource().get(0).getResource().getConnector());
		assertEquals("rules", source.getExtraObjectDataSource().get(0).getResource().getConnector());
		assertEquals("address-file", source.getExtraJsonRecordDataSource().get(0).getResource().getConnector());
	}

	@Test
	void shouldResolveOwnAndInheritedResourcesForAdditionalDataSources() throws Exception {
		EtlConfiguration configuration = new EtlConfiguration();
		JdbcTablePrimaryDataSourceConfiguration primary;
		TableDataSourceConfig table;
		TransformableDataSource calculated;
		QueryDataSourceConfig visits;
		JsonDataSource json;
		JsonMainOutputDataSource jsonOutput;
		JsonSimpleOutputDataSource jsonParent;
		EtlSourceConfiguration source;
		SourceResourceConfiguration primaryResource;
		EtlItemConfiguration item;

		configuration.setSrcConnInfo(new DBConnectionInfo());
		configuration
				.setConnectors(java.util.Arrays.asList(this.jdbcConnector("source-db", "jdbc:mysql://source/openmrs"),
						this.jdbcConnector("demographics-db", "jdbc:mysql://demographics/openmrs"),
						this.jdbcConnector("json-db", "jdbc:mysql://json/openmrs"),
						this.jdbcConnector("json-parent-db", "jdbc:mysql://json-parent/openmrs")));

		primary = new JdbcTablePrimaryDataSourceConfiguration();
		primary.setTableName("patient");
		table = new TableDataSourceConfig();
		table.setTableName("person");
		table.setResource(this.resource("demographics-db", "person"));
		calculated = new TransformableDataSource();
		calculated.setName("calculated");
		visits = new QueryDataSourceConfig();
		visits.setName("visits");
		visits.setQuery("select 1");
		json = new JsonDataSource();
		json.setName("jsonDetails");
		json.setResource(this.resource("json-db", "json-details"));
		jsonOutput = new JsonMainOutputDataSource();
		jsonOutput.setName("jsonOutput");
		jsonParent = new JsonSimpleOutputDataSource();
		jsonParent.setName("jsonParent");
		jsonParent.setResource(this.resource("json-parent-db", "json-parent"));
		jsonOutput.setParentOutputDataSource(java.util.Collections.singletonList(jsonParent));
		json.setOutputDataSource(jsonOutput);

		source = new EtlSourceConfiguration();
		primaryResource = new SourceResourceConfiguration();
		primaryResource.setConnector("source-db");
		primaryResource.setName("patient");
		source.setResource(primaryResource);
		source.setTableDataSource(primary);
		source.setExtraTableDataSource(java.util.Collections.singletonList(table));
		source.setExtraObjectDataSource(java.util.Collections.singletonList(calculated));
		source.setExtraQueryDataSource(java.util.Collections.singletonList(visits));
		source.setExtraJsonDataSource(java.util.Collections.singletonList(json));

		item = new EtlItemConfiguration();
		item.setRelatedEtlConf(configuration);
		item.setSource(source);
		this.initializeConnectors(configuration);
		this.initializeResources(item);

		assertEquals("jdbc:mysql://demographics/openmrs", table.getResolvedResource().getEndpoint().getUri());
		assertSame(item.getResolvedSrcResource(), calculated.getResolvedResource());
		assertEquals("visits", visits.getResolvedResource().getName());
		assertEquals("jdbc:mysql://source/openmrs", visits.getResolvedResource().getEndpoint().getUri());
		assertEquals("jdbc:mysql://json/openmrs", json.getResolvedResource().getEndpoint().getUri());
		assertSame(json.getResolvedResource(), jsonOutput.getResolvedResource());
		assertEquals("jdbc:mysql://json-parent/openmrs", jsonParent.getResolvedResource().getEndpoint().getUri());
	}

	@Test
	void shouldDeserializeResourcesEmbeddedInSourceAndDestinationConfigurations() throws Exception {
		String json = "{\"etlItemConfiguration\":[{"
				+ "\"source\":{\"resource\":{\"connector\":\"source-db\",\"name\":\"patient\"},"
				+ "\"tableDataSource\":{\"tableName\":\"patient\"}},"
				+ "\"destinations\":[{\"resource\":{\"connector\":\"jsonl-output\","
				+ "\"name\":\"patients.jsonl\",\"properties\":{\"partition\":\"daily\"}}}]}]}";

		EtlConfiguration configuration = new ObjectMapperProvider().getContext(EtlConfiguration.class).readValue(json,
				EtlConfiguration.class);
		EtlItemConfiguration item = configuration.getEtlItemConfiguration().get(0);
		JdbcTablePrimaryDataSourceConfiguration source = item.getSource().getTableDataSource();
		EtlDestinationConfiguration destination = configuration.getEtlItemConfiguration().get(0).getDestinations()
				.get(0);
		ConnectorResourceConfiguration copy;

		assertEquals("source-db", item.getSource().getResource().getConnector());
		assertEquals("patient", item.getSource().getResource().getName());
		assertEquals("jsonl-output", destination.getResource().getConnector());
		assertEquals("patients.jsonl", destination.getResource().getName());
		assertEquals("daily", destination.getResource().getProperties().get("partition"));
		assertNull(source.getResolvedResource());
		assertNull(destination.getResolvedResource());

		copy = destination.getResource().copy();
		assertNotSame(destination.getResource(), copy);
		assertEquals(destination.getResource().getProperties(), copy.getProperties());
	}

	@Test
	void shouldRejectResourcesDeclaredAtEtlItemRoot() {
		String json = "{\"etlItemConfiguration\":[{\"srcResource\":{"
				+ "\"connector\":\"source-db\",\"name\":\"patient\"}}]}";

		Exception error = org.junit.jupiter.api.Assertions.assertThrows(Exception.class,
				() -> new ObjectMapperProvider().getContext(EtlConfiguration.class).readValue(json,
						EtlConfiguration.class));

		assertTrue(error.getMessage().contains("srcResource"));
	}

	@Test
	void shouldDeserializeConnectorCatalogWithoutRemovingLegacyJdbcConfiguration() throws Exception {
		String json = "{" + "\"srcConnInfo\":{\"connectionURI\":\"jdbc:mysql://legacy/source\"},"
				+ "\"dstConnInfo\":{\"connectionURI\":\"jdbc:mysql://legacy/destination\"}," + "\"connectors\":["
				+ "{\"id\":\"source-db\",\"uri\":\"jdbc:mysql://neutral/source\",\"userName\":\"reader\"},"
				+ "{\"id\":\"destination-db\",\"type\":\"JDBC\",\"uri\":\"jdbc:mysql://neutral/destination\",\"userName\":\"writer\"}],"
				+ "\"defaultSourceConnector\":\"source-db\"," + "\"defaultDestinationConnector\":\"destination-db\""
				+ "}";
		EtlConfiguration configuration = new ObjectMapperProvider().getContext(EtlConfiguration.class).readValue(json,
				EtlConfiguration.class);

		assertEquals("jdbc:mysql://legacy/source", configuration.getSrcConnInfo().getConnectionURI());
		this.initializeConnectors(configuration);
		assertEquals("jdbc:mysql://legacy/source", configuration.getSrcConnInfo().getConnectionURI());
		assertEquals("jdbc:mysql://neutral/source",
				configuration.getInitializedConnectorRegistry().select(null, "source-db", EtlSide.SRC, false).getUri());
		assertEquals("reader", configuration.getInitializedConnectorRegistry()
				.select(null, "source-db", EtlSide.SRC, false).getUserName());
		assertEquals(ConnectorType.JDBC, configuration.getInitializedConnectorRegistry()
				.select(null, "destination-db", EtlSide.DST, false).getType());
		assertEquals("writer", configuration.getInitializedConnectorRegistry()
				.select(null, "destination-db", EtlSide.DST, false).getUserName());
	}

	@Test
	void shouldResolveItemResourcesFromLegacyConfigurationWhenNeutralResourcesAreAbsent() throws Exception {
		DBConnectionInfo srcConnection = new DBConnectionInfo();
		DBConnectionInfo dstConnection = new DBConnectionInfo();
		EtlConfiguration configuration = new EtlConfiguration();
		EtlItemConfiguration item;
		JdbcTablePrimaryDataSourceConfiguration source;
		JdbcTableDestinationConfiguration destination;
		ConnectorResource resolvedSource;
		ConnectorResource resolvedDestination;

		configuration.setSrcConnInfo(srcConnection);
		configuration.setDstConnInfo(dstConnection);

		item = new EtlItemConfiguration();
		item.setRelatedEtlConf(configuration);
		source = new JdbcTablePrimaryDataSourceConfiguration();
		source.setTableName("patient");
		this.setJdbcSource(item, source);
		destination = new JdbcTableDestinationConfiguration("patient_copy");
		destination.setResource(this.resource(null, "patient_copy"));
		item.setDestinations(java.util.Collections.singletonList(this.destination(destination)));

		this.initializeConnectors(configuration);
		this.initializeResources(item);
		resolvedSource = item.getResolvedSrcResource();
		resolvedDestination = item.getResolvedDstResources().get(0);

		assertEquals("patient", resolvedSource.getName());
		assertEquals(EtlSide.SRC, resolvedSource.getDirection());
		assertEquals("patient_copy", resolvedDestination.getName());
		assertEquals(EtlSide.DST, resolvedDestination.getDirection());
		assertSame(source, resolvedSource.unwrap(JdbcTablePrimaryDataSourceConfiguration.class));
		assertSame(resolvedSource, source.getResolvedResource());
		assertSame(resolvedDestination,
				item.getDestinations().get(0).requireJdbcTableDestination().getResolvedResource());
		assertFalse(item.usesLegacyDestinationResource(item.getDestinations().get(0)));
	}

	@Test
	void shouldResolveResourcesEmbeddedInSourceAndDestinations() throws Exception {
		EtlConfiguration configuration = new EtlConfiguration();
		ConnectorEndpointConfiguration sourceConnector;
		ConnectorEndpointConfiguration databaseConnector;
		ConnectorEndpointConfiguration fileConnector;
		EtlItemConfiguration item;
		JdbcTablePrimaryDataSourceConfiguration source;
		JdbcTableDestinationConfiguration databaseDestination;
		JdbcTableDestinationConfiguration fileDestination;
		EtlDestinationConfiguration database;
		EtlDestinationConfiguration file;

		configuration.setSrcConnInfo(new DBConnectionInfo());
		sourceConnector = this.jdbcConnector("source-db", "jdbc:mysql://source/openmrs");
		databaseConnector = this.jdbcConnector("destination-db", "jdbc:mysql://destination/openmrs");
		fileConnector = new ConnectorEndpointConfiguration();
		fileConnector.setId("jsonl-output");
		fileConnector.setType(ConnectorType.FILE);
		fileConnector.setUri("data/output");
		configuration.setConnectors(java.util.Arrays.asList(sourceConnector, databaseConnector, fileConnector));

		item = new EtlItemConfiguration();
		item.setRelatedEtlConf(configuration);
		source = new JdbcTablePrimaryDataSourceConfiguration();
		source.setTableName("patient");
		source.setResource(this.resource("source-db", "patient"));
		this.setJdbcSource(item, source);
		databaseDestination = new JdbcTableDestinationConfiguration("patient_copy");
		databaseDestination.setResource(this.resource("destination-db", "patient_copy"));
		fileDestination = new JdbcTableDestinationConfiguration("patient_export");
		fileDestination.setResource(this.resource("jsonl-output", "patients.jsonl"));
		database = this.destination(databaseDestination);
		file = this.destination(fileDestination);
		item.setDestinations(java.util.Arrays.asList(database, file));

		this.initializeConnectors(configuration);
		this.initializeResources(item);

		assertEquals("jdbc:mysql://source/openmrs", item.getResolvedSrcResource().getEndpoint().getUri());
		assertEquals(ConnectorType.JDBC, item.getResolvedDstResource(database).getEndpoint().getType());
		assertEquals(ConnectorType.FILE, item.getResolvedDstResource(file).getEndpoint().getType());
		assertEquals("patients.jsonl", item.getResolvedDstResource(file).getName());
		assertFalse(item.usesLegacyDestinationResource(database));
		assertFalse(item.usesLegacyDestinationResource(file));
		assertSame(item.getResolvedSrcResource(), source.getResolvedResource());
		assertSame(item.getResolvedDstResource(database), database.getResolvedResource());
		assertSame(item.getResolvedDstResource(file), file.getResolvedResource());
	}

	@Test
	void shouldReportUnavailableConnectorCapabilitiesDuringConfigurationValidation() {
		EtlConfiguration configuration = new EtlConfiguration();
		ConnectorEndpointConfiguration source;

		configuration.setSrcConnInfo(new DBConnectionInfo());
		source = new ConnectorEndpointConfiguration();
		source.setId("events");
		source.setType(ConnectorType.MESSAGE_QUEUE);
		configuration.setConnectors(java.util.Collections.singletonList(source));
		configuration.setDefaultSourceConnector("events");

		assertTrue(configuration.validateConnectorConfigurations().get(0).contains("READ"));
	}

	@Test
	void shouldSelectDifferentConnectorsForResourcesInTheSameItem() throws Exception {
		EtlConfiguration configuration = new EtlConfiguration();
		ConnectorEndpointConfiguration sourceConnector;
		ConnectorEndpointConfiguration archiveConnector;
		EtlItemConfiguration item;
		JdbcTablePrimaryDataSourceConfiguration sourceConfiguration;
		JdbcTableDestinationConfiguration destinationConfiguration;
		EtlDestinationConfiguration destination;

		configuration.setSrcConnInfo(new DBConnectionInfo());
		sourceConnector = this.jdbcConnector("source-db", "jdbc:mysql://source/openmrs");
		archiveConnector = this.jdbcConnector("archive-db", "jdbc:mysql://archive/history");
		configuration.setConnectors(java.util.Arrays.asList(sourceConnector, archiveConnector));

		item = new EtlItemConfiguration();
		item.setRelatedEtlConf(configuration);
		sourceConfiguration = new JdbcTablePrimaryDataSourceConfiguration();
		sourceConfiguration.setTableName("patient");
		sourceConfiguration.setResource(this.resource("source-db", "patient"));
		destinationConfiguration = new JdbcTableDestinationConfiguration();
		destinationConfiguration.setTableName("patient_archive");
		destinationConfiguration.setResource(this.resource("archive-db", "patient_archive"));
		this.setJdbcSource(item, sourceConfiguration);
		destination = this.destination(destinationConfiguration);
		item.setDestinations(java.util.Collections.singletonList(destination));
		this.initializeConnectors(configuration);
		this.initializeResources(item);

		assertEquals("jdbc:mysql://source/openmrs", item.getResolvedSrcResource().getEndpoint().getUri());
		assertEquals("jdbc:mysql://archive/history", item.getResolvedDstResources().get(0).getEndpoint().getUri());
		assertSame(item.getResolvedSrcResource().getEndpoint(), item.getResolvedSrcResource().getEndpoint());
		assertSame(item.getResolvedSrcResource(), sourceConfiguration.getResolvedResource());
		assertSame(item.getResolvedDstResource(destination), destination.getResolvedResource());
	}

	@Test
	void shouldBindEachJdbcDestinationToItsOwnConnectorConnectionInfo() throws Exception {
		EtlConfiguration configuration = new EtlConfiguration();
		ConnectorEndpointConfiguration firstConnector;
		ConnectorEndpointConfiguration secondConnector;
		EtlItemConfiguration item;
		JdbcTablePrimaryDataSourceConfiguration source;
		JdbcTableDestinationConfiguration first;
		JdbcTableDestinationConfiguration second;
		JdbcTableDestinationConfiguration resolvedFirst;
		JdbcTableDestinationConfiguration resolvedSecond;

		configuration.setSrcConnInfo(new DBConnectionInfo());
		firstConnector = this.jdbcConnector("first-db", "jdbc:mysql://first/etl");
		secondConnector = this.jdbcConnector("second-db", "jdbc:mysql://second/etl");
		configuration.setConnectors(java.util.Arrays.asList(firstConnector, secondConnector));

		item = new EtlItemConfiguration();
		item.setRelatedEtlConf(configuration);
		source = new JdbcTablePrimaryDataSourceConfiguration();
		source.setTableName("patient");
		this.setJdbcSource(item, source);
		first = new JdbcTableDestinationConfiguration("patient_first");
		first.setResource(this.resource("first-db", "patient_first"));
		second = new JdbcTableDestinationConfiguration("patient_second");
		second.setResource(this.resource("second-db", "patient_second"));
		item.setDestinations(java.util.Arrays.asList(this.destination(first), this.destination(second)));

		this.initializeConnectors(configuration);
		this.initializeResources(item);

		resolvedFirst = item.getDestinations().get(0).requireJdbcTableDestination();
		resolvedSecond = item.getDestinations().get(1).requireJdbcTableDestination();
		assertEquals("jdbc:mysql://first/etl", resolvedFirst.getRelatedConnInfo().getConnectionURI());
		assertEquals("jdbc:mysql://second/etl", resolvedSecond.getRelatedConnInfo().getConnectionURI());
		assertNotSame(resolvedFirst.getRelatedConnInfo(), resolvedSecond.getRelatedConnInfo());
	}

	@Test
	void shouldBindJdbcPrimarySourceToItsOwnConnectorConnectionInfo() throws Exception {
		DBConnectionInfo globalSource = new DBConnectionInfo();
		EtlConfiguration configuration;
		EtlItemConfiguration item;
		JdbcTablePrimaryDataSourceConfiguration source;

		globalSource.setConnectionURI("jdbc:mysql://global/openmrs");

		configuration = new EtlConfiguration();
		configuration.setSrcConnInfo(globalSource);
		configuration.setConnectors(java.util.Collections
				.singletonList(this.jdbcConnector("clinical-db", "jdbc:mysql://clinical/openmrs")));

		item = new EtlItemConfiguration();
		item.setRelatedEtlConf(configuration);
		source = new JdbcTablePrimaryDataSourceConfiguration();
		source.setTableName("patient");
		source.setResource(this.resource("clinical-db", "patient"));
		this.setJdbcSource(item, source);

		this.initializeConnectors(configuration);
		this.initializeResources(item);

		assertEquals("jdbc:mysql://clinical/openmrs", source.getRelatedConnInfo().getConnectionURI());
		assertNotSame(globalSource, source.getRelatedConnInfo());
		assertSame(item.getResolvedSrcResource().getEndpoint().unwrap(DBConnectionInfo.class),
				source.getRelatedConnInfo());
	}

	@Test
	void shouldPreserveOneConnectorEndpointAcrossJdbcTableResources() throws Exception {
		EtlConfiguration configuration = new EtlConfiguration();
		EtlItemConfiguration parent;
		JdbcTablePrimaryDataSourceConfiguration parentSource;
		EtlChildItemConfiguration child;
		JdbcTablePrimaryDataSourceConfiguration childSource;

		configuration.setConnectors(java.util.Collections
				.singletonList(this.jdbcConnector("shared-source", "jdbc:mysql://source/openmrs")));
		configuration.setDefaultSourceConnector("shared-source");

		parent = new EtlItemConfiguration();
		parent.setRelatedEtlConf(configuration);
		parentSource = new JdbcTablePrimaryDataSourceConfiguration();
		parentSource.setTableName("person");
		parentSource.setResource(this.resource("shared-source", "person"));
		this.setJdbcSource(parent, parentSource);

		child = new EtlChildItemConfiguration();
		child.setRelatedEtlConf(configuration);
		childSource = new JdbcTablePrimaryDataSourceConfiguration();
		childSource.setTableName("address");
		childSource.setResource(this.resource("shared-source", "address"));
		this.setJdbcSource(child, childSource);

		this.initializeConnectors(configuration);
		this.initializeResources(parent);
		this.initializeResources(child);

		assertSame(parent.getResolvedSrcResource().getEndpoint(), child.getResolvedSrcResource().getEndpoint());
	}

	@Test
	void shouldCreateLazyDestinationConnectionAggregator() throws Exception {
		EtlConfiguration configuration = new EtlConfiguration();
		ConnectorEndpointConfiguration database;
		ConnectorEndpointConfiguration file;
		JdbcTablePrimaryDataSourceConfiguration source;
		JdbcTableDestinationConfiguration jdbcDestination;
		JdbcTableDestinationConfiguration fileDestination;

		configuration.setSrcConnInfo(new DBConnectionInfo());
		database = this.jdbcConnector("destination-db", "jdbc:invalid:must-not-open");
		file = new ConnectorEndpointConfiguration();
		file.setId("jsonl-output");
		file.setType(ConnectorType.FILE);
		file.setUri("data/output");
		configuration.setConnectors(java.util.Arrays.asList(database, file));

		EtlItemConfiguration item = new EtlItemConfiguration();
		item.setRelatedEtlConf(configuration);
		source = new JdbcTablePrimaryDataSourceConfiguration();
		source.setTableName("patient");
		this.setJdbcSource(item, source);
		jdbcDestination = new JdbcTableDestinationConfiguration("patient_copy");
		jdbcDestination.setResource(this.resource("destination-db", "patient_copy"));
		fileDestination = new JdbcTableDestinationConfiguration("patient_export");
		fileDestination.setResource(this.resource("jsonl-output", "patients.jsonl"));
		item.setDestinations(
				java.util.Arrays.asList(this.destination(jdbcDestination), this.destination(fileDestination)));

		this.initializeConnectors(configuration);
		this.initializeResources(item);

		DestinationConnectorConnections connections = item.createDestinationConnections(item);

		assertTrue(connections.isJdbc(item.getDestinations().get(0)));
		assertFalse(connections.isJdbc(item.getDestinations().get(1)));
		assertSame(item.getDestinations().get(0).getResolvedResource(),
				connections.getResource(item.getDestinations().get(0)));
		assertTrue(connections.getOpenedConnections().isEmpty());
		assertNull(connections.getIfJdbc(item.getDestinations().get(1)));
		assertThrows(ForbiddenOperationException.class, () -> connections.get(item.getDestinations().get(1)));

		connections.close();
		assertThrows(IllegalStateException.class, () -> connections.get(item.getDestinations().get(0)));
	}

	@Test
	void shouldGenerateDefaultDestinationFromConnectorWithoutOpeningLegacyConnection() throws Exception {
		EtlConfiguration configuration = new EtlConfiguration();
		ConnectorEndpointConfiguration destination;
		EtlItemConfiguration item;
		JdbcTablePrimaryDataSourceConfiguration source;
		Method prepare;
		JdbcTableDestinationConfiguration generated;

		configuration.setSrcConnInfo(new DBConnectionInfo());
		destination = this.jdbcConnector("destination-db", "jdbc:invalid:must-not-open");
		destination.setProperties(java.util.Collections.singletonMap("schema", "target_schema"));
		configuration.setConnectors(java.util.Collections.singletonList(destination));
		configuration.setDefaultDestinationConnector("destination-db");

		item = new EtlItemConfiguration();
		item.setRelatedEtlConf(configuration);
		source = new JdbcTablePrimaryDataSourceConfiguration();
		source.setTableName("patient");
		source.setOnConflict(org.openmrs.module.epts.etl.conf.types.ConflictResolutionType.UPDATE_EXISTING);
		source.setRemoveForbidden(true);
		this.setJdbcSource(item, source);

		this.initializeConnectors(configuration);
		prepare = EtlItemConfiguration.class.getDeclaredMethod("prepareDestinationConfigurationsForConnectorFullLoad");
		prepare.setAccessible(true);
		prepare.invoke(item);

		assertEquals(1, item.getDestinations().size());
		generated = item.getDestinations().get(0).requireJdbcTableDestination();
		assertEquals("patient", generated.getTableName());
		assertEquals(org.openmrs.module.epts.etl.conf.types.ConflictResolutionType.UPDATE_EXISTING,
				generated.onConflict());
		assertTrue(generated.isRemoveForbidden());
		assertEquals("target_schema", generated.getSchema());
		assertEquals("jdbc:invalid:must-not-open", generated.getRelatedConnInfo().getConnectionURI());
		assertSame(generated.getResolvedResource(), item.getResolvedDstResource(item.getDestinations().get(0)));
	}

	@Test
	void shouldPreferLegacyStateConnectorWhenSourceConnectorIsOmitted() throws Exception {
		EtlConfiguration configuration = new EtlConfiguration();
		EtlItemConfiguration item;
		JdbcTablePrimaryDataSourceConfiguration sourceConfiguration;

		configuration.setSrcConnInfo(new DBConnectionInfo());
		configuration.setConnectors(java.util.Arrays.asList(this.jdbcConnector("first", "jdbc:first"),
				this.jdbcConnector("second", "jdbc:second")));
		item = new EtlItemConfiguration();
		item.setRelatedEtlConf(configuration);
		sourceConfiguration = new JdbcTablePrimaryDataSourceConfiguration();
		sourceConfiguration.setTableName("patient");
		sourceConfiguration.setResource(this.resource(null, "patient"));
		this.setJdbcSource(item, sourceConfiguration);
		this.initializeConnectors(configuration);

		this.initializeResources(item);
		assertSame(configuration.getSrcConnInfo(),
				item.getResolvedSrcResource().getEndpoint().unwrap(DBConnectionInfo.class));
	}

	@Test
	void shouldResolveGlobalPropertiesAlongsideDeclaredTemplateParameters() throws Exception {
		String previous = System.getProperty("etlTestTracking");

		try {
			EtlTemplateConfiguration template;
			EtlSourceConfiguration source;

			System.setProperty("etlTestTracking", "true");
			template = new EtlTemplateConfiguration();
			template.setName("source-template");
			template.setParameters(java.util.Collections.singleton("table"));
			template.setTemplate(new ObjectMapperProvider().getContext(EtlSourceConfiguration.class)
					.readTree("{\"tableDataSource\":{\"tableName\":\"${table}\"},"
							+ "\"processingPolicy\":{\"trackProcessingState\":\"${etlTestTracking}\"}}"));
			source = template.parseToEtlDataConfiguration(EtlSourceConfiguration.class,
					new EtlTemplateInfo("source-template", java.util.Collections.singletonMap("table", "patient")));
			assertEquals("patient", source.getTableDataSource().getTableName());
			assertEquals(Boolean.TRUE, source.getProcessingPolicy().getTrackProcessingState());
		} finally {

			if (previous == null) {
				System.clearProperty("etlTestTracking");
			} else {
				System.setProperty("etlTestTracking", previous);
			}
		}
	}

	@Test
	void shouldExpandSourceAndDestinationTemplatesBeforeResolvingResources(
			@org.junit.jupiter.api.io.TempDir java.nio.file.Path directory) throws Exception {
		String templates = "[{\"name\":\"source-template\",\"parameters\":[\"alias\"],\"template\":{"
				+ "\"resource\":{\"connector\":\"source-db\",\"name\":\"patient\",\"alias\":\"${alias}\"},"
				+ "\"tableDataSource\":{\"tableName\":\"patient\"}}},"
				+ "{\"name\":\"destination-template\",\"template\":{"
				+ "\"resource\":{\"connector\":\"destination-db\",\"name\":\"person\",\"alias\":\"person_dst\"},"
				+ "\"tableDataDestination\":{\"onConflict\":\"UPDATE_EXISTING\"}}}]";
		EtlConfiguration configuration;
		EtlItemConfiguration item;

		java.nio.file.Files.write(directory.resolve("templates.json"),
				templates.getBytes(java.nio.charset.StandardCharsets.UTF_8));
		configuration = new EtlConfiguration();
		configuration.setEtlConfDir(directory.toString());
		configuration.setTemplatesDir("templates.json");
		configuration
				.setConnectors(java.util.Arrays.asList(this.jdbcConnector("source-db", "jdbc:invalid:must-not-open"),
						this.jdbcConnector("destination-db", "jdbc:invalid:must-not-open")));
		configuration.setDefaultSourceConnector("source-db");
		configuration.setDefaultDestinationConnector("destination-db");
		item = new ObjectMapperProvider().getContext(EtlItemConfiguration.class).readValue(
				"{\"source\":{\"template\":{\"name\":\"source-template\",\"parameters\":{\"alias\":\"patient_src\"}}},"
						+ "\"destinations\":[{\"template\":{\"name\":\"destination-template\"}}]}",
				EtlItemConfiguration.class);
		item.setRelatedEtlConf(configuration);
		this.initializeConnectors(configuration);
		this.initializeResources(item);
		assertEquals("patient_src", item.getResolvedSrcResource().getAlias());
		assertEquals("person", item.getResolvedDstResources().get(0).getName());
		assertEquals("person", item.getDestinations().get(0).requireJdbcTableDestination().getTableName());
		assertEquals("person_dst", item.getDestinations().get(0).requireJdbcTableDestination().getTableAlias());
		// A second binding must not copy template collections or mappings again.
		this.initializeResources(item);
		assertEquals(1, item.getDestinations().size());
	}

	@Test
	void shouldExposeJdbcDestinationForStartupScriptsWhenOnlyConnectorsAreConfigured() throws Exception {
		EtlConfiguration configuration = new EtlConfiguration();

		configuration
				.setConnectors(java.util.Arrays.asList(this.jdbcConnector("source-db", "jdbc:mysql://source/openmrs"),
						this.jdbcConnector("destination-db", "jdbc:mysql://destination/openmrs")));
		configuration.setDefaultSourceConnector("source-db");
		configuration.setDefaultDestinationConnector("destination-db");
		this.initializeConnectors(configuration);
		assertSame(configuration.getInitializedConnectorRegistry().get("destination-db").unwrap(DBConnectionInfo.class),
				configuration.getDstConnInfo());
	}

	@Test
	void shouldKeepExplicitJdbcDestinationAndLeaveFileDestinationWithoutJdbcView() throws Exception {
		EtlConfiguration configuration = new EtlConfiguration();
		ConnectorEndpointConfiguration file;
		EtlConfiguration explicit;
		DBConnectionInfo legacy;

		configuration.setSrcConnInfo(new DBConnectionInfo());
		file = new ConnectorEndpointConfiguration();
		file.setId("output");
		file.setType(ConnectorType.FILE);
		file.setUri("data/output.jsonl");
		configuration.setConnectors(java.util.Collections.singletonList(file));
		configuration.setDefaultDestinationConnector("output");
		this.initializeConnectors(configuration);
		assertNull(configuration.getDstConnInfo());

		explicit = new EtlConfiguration();
		explicit.setSrcConnInfo(new DBConnectionInfo());
		legacy = new DBConnectionInfo();
		explicit.setDstConnInfo(legacy);
		explicit.setConnectors(java.util.Collections
				.singletonList(this.jdbcConnector("destination-db", "jdbc:mysql://destination/openmrs")));
		explicit.setDefaultDestinationConnector("destination-db");
		this.initializeConnectors(explicit);
		assertSame(legacy, explicit.getDstConnInfo());
	}

	@Test
	void shouldDeriveSrcConnInfoFromJdbcDefaultSourceConnectorWhenItIsAbsent() throws Exception {
		EtlConfiguration configuration = new EtlConfiguration();
		JdbcTablePrimaryDataSourceConfiguration primary;
		EtlItemConfiguration item;
		JdbcTablePrimaryDataSourceConfiguration etlDatabaseSource;

		configuration.setConnectors(
				java.util.Collections.singletonList(this.jdbcConnector("source-db", "jdbc:mysql://source/openmrs")));
		configuration.setDefaultSourceConnector("source-db");

		this.initializeConnectors(configuration);

		assertEquals("jdbc:mysql://source/openmrs", configuration.getSrcConnInfo().getConnectionURI());

		primary = new JdbcTablePrimaryDataSourceConfiguration();
		primary.setTableName("patient");
		primary.setFields(java.util.Collections.singletonList(Field.fastCreateField("patient_id")));
		item = new EtlItemConfiguration();
		item.setRelatedEtlConf(configuration);
		this.setJdbcSource(item, primary);
		item.prepareSourceConfiguration();

		etlDatabaseSource = item.getEtlDatabaseDataSource();
		assertEquals("jdbc:mysql://source/openmrs", etlDatabaseSource.getResolvedResource().getEndpoint().getUri());
		assertEquals(ConnectorType.JDBC, etlDatabaseSource.getResolvedResource().getEndpoint().getType());
	}

	@Test
	void shouldKeepExplicitSrcConnInfoWhenDefaultSourceConnectorIsNotJdbc() throws Exception {
		EtlConfiguration configuration = new EtlConfiguration();
		DBConnectionInfo stateConnection = new DBConnectionInfo();
		ConnectorEndpointConfiguration source;

		stateConnection.setConnectionURI("jdbc:mysql://state/etl");
		configuration.setSrcConnInfo(stateConnection);
		source = new ConnectorEndpointConfiguration();
		source.setId("events");
		source.setType(ConnectorType.MESSAGE_QUEUE);
		configuration.setConnectors(java.util.Collections.singletonList(source));
		configuration.setDefaultSourceConnector("events");

		this.initializeConnectors(configuration);

		assertSame(stateConnection, configuration.getSrcConnInfo());
	}

	@Test
	void shouldCreateEtlDatabaseDataSourceFromSrcConnInfoWithoutReplacingJsonPrimary() throws Exception {
		EtlConfiguration configuration = new EtlConfiguration();
		DBConnectionInfo stateConnection = new DBConnectionInfo();
		JsonPrimaryDataSourceConfiguration jsonPrimary;
		PrimaryKey primaryKey;
		SourceResourceConfiguration resource;
		EtlSourceConfiguration source;
		EtlItemConfiguration item;
		JdbcTablePrimaryDataSourceConfiguration etlDatabaseSource;

		stateConnection.setConnectionURI("jdbc:mysql://state/etl_state");
		configuration.setSrcConnInfo(stateConnection);
		this.initializeConnectors(configuration);

		jsonPrimary = new JsonPrimaryDataSourceConfiguration();
		jsonPrimary.setName("patient_event");
		jsonPrimary
				.setFields(java.util.Collections.singletonList(Field.fastCreateWithType("uuid", "java.lang.String")));
		primaryKey = new PrimaryKey();
		primaryKey.addKey(Key.fastCreateKey("uuid"));
		jsonPrimary.setPrimaryKey(primaryKey);
		resource = new SourceResourceConfiguration();
		resource.setName("patients.json");
		source = new EtlSourceConfiguration();
		source.setResource(resource);
		source.setJsonDataSource(jsonPrimary);

		item = new EtlItemConfiguration();
		item.setRelatedEtlConf(configuration);
		item.setSource(source);
		item.prepareSourceConfiguration();

		etlDatabaseSource = item.getEtlDatabaseDataSource();

		assertSame(jsonPrimary, item.getPrimaryDataSource());
		assertNotSame(jsonPrimary, etlDatabaseSource);
		assertEquals("patient_event", etlDatabaseSource.getTableName());
		assertEquals("etl_state", etlDatabaseSource.getSchema());
		assertEquals(ConnectorType.JDBC, etlDatabaseSource.getResolvedResource().getEndpoint().getType());
		assertSame(stateConnection,
				etlDatabaseSource.getResolvedResource().getEndpoint().unwrap(DBConnectionInfo.class));
		assertEquals(1, etlDatabaseSource.getFields().size());
		assertTrue(etlDatabaseSource.hasPK());
		assertNotSame(primaryKey, etlDatabaseSource.getPrimaryKey());
		assertEquals("uuid", etlDatabaseSource.getPrimaryKey().asSimpleKey().getName());
	}

	@Test
	void shouldRequireSrcConnInfoWhenDefaultSourceConnectorIsAbsent() {
		EtlConfiguration configuration = new EtlConfiguration();

		assertTrue(configuration.validateConnectorConfigurations().stream()
				.anyMatch(issue -> issue.contains("srcConnInfo is required")));
	}

	@Test
	void shouldRequireSrcConnInfoWhenDefaultSourceConnectorIsNotJdbc() {
		EtlConfiguration configuration = new EtlConfiguration();
		ConnectorEndpointConfiguration source = new ConnectorEndpointConfiguration();

		source.setId("events");
		source.setType(ConnectorType.MESSAGE_QUEUE);
		configuration.setConnectors(java.util.Collections.singletonList(source));
		configuration.setDefaultSourceConnector("events");

		assertTrue(configuration.validateConnectorConfigurations().stream()
				.anyMatch(issue -> issue.contains("srcConnInfo is required")));
	}

	@Test
	void shouldDeserializeLogicalRecordSchemaForNonJdbcResource() throws Exception {
		String json = "{\"srcConnInfo\":{\"connectionURI\":\"jdbc:mysql://state/etl\"},"
				+ "\"connectors\":[{\"id\":\"jsonl-output\",\"type\":\"FILE\",\"uri\":\"data/output\"}],"
				+ "\"etlItemConfiguration\":[{\"source\":{\"tableDataSource\":{\"tableName\":\"patient\"}},\"destinations\":[{"
				+ "\"resource\":{\"connector\":\"jsonl-output\",\"name\":\"patients.jsonl\"},\"fields\":["
				+ "{\"name\":\"uuid\",\"dataType\":\"java.lang.String\",\"allowNull\":false},"
				+ "{\"name\":\"birthdate\",\"dataType\":\"java.util.Date\"}]}]}]}";

		EtlConfiguration configuration = new ObjectMapperProvider().getContext(EtlConfiguration.class).readValue(json,
				EtlConfiguration.class);
		EtlDestinationConfiguration destination = configuration.getEtlItemConfiguration().get(0).getDestinations()
				.get(0);

		assertEquals(2, destination.getFields().size());
		assertEquals(String.class, destination.getFields().get(0).getTypeClass());
	}

	@Test
	void shouldRejectNonJdbcResourceWithoutRecordSchema() throws Exception {
		EtlConfiguration configuration = new EtlConfiguration();
		ConnectorEndpointConfiguration output;
		EtlItemConfiguration item;
		JdbcTablePrimaryDataSourceConfiguration source;
		JdbcTableDestinationConfiguration destination;
		EtlDestinationConfiguration configuredDestination;

		configuration.setSrcConnInfo(new DBConnectionInfo());
		output = new ConnectorEndpointConfiguration();
		output.setId("jsonl-output");
		output.setType(ConnectorType.FILE);
		configuration.setConnectors(java.util.Collections.singletonList(output));

		item = new EtlItemConfiguration();
		item.setRelatedEtlConf(configuration);
		source = new JdbcTablePrimaryDataSourceConfiguration();
		source.setTableName("patient");
		this.setJdbcSource(item, source);
		destination = new JdbcTableDestinationConfiguration("patient-export");
		destination.setResource(this.resource("jsonl-output", "patients.jsonl"));
		configuredDestination = new EtlDestinationConfiguration();
		configuredDestination.setResource(destination.getResource());
		item.setDestinations(java.util.Collections.singletonList(configuredDestination));
		configuration.setEtlItemConfiguration(java.util.Collections.singletonList(item));

		assertFalse(configuration.validateConnectorConfigurations().isEmpty());
	}

	@Test
	void shouldRejectDuplicatedLogicalFieldNamesIgnoringCase() {
		RecordSchemaConfiguration schema = new RecordSchemaConfiguration();
		Exception error;

		schema.setFields(java.util.Arrays.asList(Field.fastCreateField("uuid"), Field.fastCreateField("UUID")));

		error = org.junit.jupiter.api.Assertions.assertThrows(Exception.class,
				() -> schema.resolveFields("test resource"));

		assertTrue(error.getMessage().contains("Duplicated recordSchema field"));
	}

	@Test
	void shouldLoadConfiguredFieldsWithoutJdbcMetadata() throws Exception {
		ExposedTableConfiguration configuration = new ExposedTableConfiguration();
		RecordSchemaConfiguration schema;
		Field configuredField;

		configuration.setTableName("patient-event");
		configuration.setTableAlias("patient_event");
		schema = new RecordSchemaConfiguration();
		configuredField = Field.fastCreateWithType("uuid", "java.lang.String");
		schema.setFields(java.util.Collections.singletonList(configuredField));
		configuration.setRecordSchema(schema);

		configuration.loadRecordSchema();

		assertEquals(1, configuration.getFields().size());
		assertEquals("uuid", configuration.getFields().get(0).getName());
		assertNotSame(configuredField, configuration.getFields().get(0));
		assertEquals(SchemaMetadataLoadSource.CONFIGURED_RECORD_SCHEMA, configuration.getSchemaMetadataLoadSource());
	}

	private ConnectorEndpointConfiguration jdbcConnector(String id, String uri) {
		ConnectorEndpointConfiguration connector = new ConnectorEndpointConfiguration();

		connector.setId(id);
		connector.setUri(uri);
		return connector;
	}

	private ConnectorResourceConfiguration resource(String connectorId, String name) {
		ConnectorResourceConfiguration resource = new ConnectorResourceConfiguration();

		resource.setConnector(connectorId);
		resource.setName(name);
		return resource;
	}

	private EtlDestinationConfiguration destination(JdbcTableDestinationConfiguration jdbcConfiguration) {
		EtlDestinationConfiguration destination = new EtlDestinationConfiguration();

		destination.setResource(jdbcConfiguration.getResource());

		if (jdbcConfiguration.getResource() == null
				|| !"jsonl-output".equals(jdbcConfiguration.getResource().getConnector())) {
			JdbcTableDestinationConfiguration table = new JdbcTableDestinationConfiguration(
					jdbcConfiguration.getTableName());

			table.setSchema(jdbcConfiguration.getSchema());
			destination.setTableDataDestination(table);
		} else {
			destination.setFields(java.util.Collections.singletonList(Field.fastCreateField("uuid")));
		}
		return destination;
	}

	private void setJdbcSource(EtlItemConfiguration item, JdbcTablePrimaryDataSourceConfiguration primaryDataSource) {
		EtlSourceConfiguration source = new EtlSourceConfiguration();
		ConnectorResourceConfiguration configuredResource = primaryDataSource.getResource();

		if (configuredResource != null) {
			SourceResourceConfiguration sourceResource = new SourceResourceConfiguration();

			sourceResource.setConnector(configuredResource.getConnector());
			sourceResource.setName(configuredResource.getName());
			sourceResource.setProperties(configuredResource.getProperties());
			source.setResource(sourceResource);
			primaryDataSource.setResource(null);
		}

		source.setTableDataSource(primaryDataSource);
		item.setSource(source);
	}

	private void initializeConnectors(EtlConfiguration configuration) throws Exception {
		Method method = EtlConfiguration.class.getDeclaredMethod("initializeConnectorRegistry");

		method.setAccessible(true);
		method.invoke(configuration);
	}

	private void initializeResources(EtlItemConfiguration item) throws Exception {
		Method method = EtlItemConfiguration.class.getDeclaredMethod("initializeConnectorResources");

		method.setAccessible(true);
		method.invoke(item);
	}

	private static class ExposedTableConfiguration extends GenericTableConfiguration {

		void loadRecordSchema() throws Exception {
			super.loadConfiguredRecordSchema();
		}
	}
}
