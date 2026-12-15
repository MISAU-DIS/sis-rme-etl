package org.openmrs.module.epts.etl.conf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.conf.datasource.EtlSourceConfiguration;
import org.openmrs.module.epts.etl.conf.datasource.JdbcTablePrimaryDataSourceConfiguration;
import org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.ConnectorEndpoint;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.capability.ConnectorCapability;
import org.openmrs.module.epts.etl.controller.conf.tablemapping.FieldsMapping;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.pojo.generic.GenericDatabaseObject;
import org.openmrs.module.epts.etl.utilities.ObjectMapperProvider;

class ParentRecordReuseTest {

	private static final ConnectorEndpoint SOURCE_DB = endpoint("jdbc:mysql://localhost/source");

	private static final ConnectorEndpoint OTHER_DB = endpoint("jdbc:mysql://localhost/other");

	@Test
	void shouldReuseWhenTheChildSelectsTheSameRowByPrimaryKey() throws Exception {
		assertTrue(ParentRecordReuse.canReuseParentRecord(this.child("{\"tableName\":\"obs\",\"tableAlias\":\"inner_obs\","
				+ "\"joinFields\":[{\"srcField\":\"obs_id\",\"dstField\":\"obs_id\"}]}", SOURCE_DB)));
	}

	@Test
	void shouldReuseWithTheJoinFieldsGeneratedFromThePrimaryKey() throws Exception {
		assertTrue(ParentRecordReuse.canReuseParentRecord(
				this.child("{\"tableName\":\"obs\",\"joinFields\":[{\"srcField\":\"parent_obs.obs_id\"}]}", SOURCE_DB)));
	}

	@Test
	void shouldNotReuseWhenTheChildFiltersOrJoinsMoreData() throws Exception {
		assertFalse(ParentRecordReuse.canReuseParentRecord(this.child("{\"tableName\":\"obs\",\"joinExtraCondition\":"
				+ "\"voided = 0\",\"joinFields\":[{\"srcField\":\"obs_id\",\"dstField\":\"obs_id\"}]}", SOURCE_DB)));
		assertFalse(ParentRecordReuse.canReuseParentRecord(this.child("{\"tableName\":\"obs\",\"extraConditionForExtract\":"
				+ "\"voided = 0\",\"joinFields\":[{\"srcField\":\"obs_id\",\"dstField\":\"obs_id\"}]}", SOURCE_DB)));
	}

	@Test
	void shouldNotReuseWhenTheChildDoesNotSelectTheSameRow() throws Exception {
		assertFalse(ParentRecordReuse.canReuseParentRecord(this.child(
				"{\"tableName\":\"obs\",\"joinFields\":[{\"srcField\":\"obs_group_id\",\"dstField\":\"obs_id\"}]}",
				SOURCE_DB)));
		assertFalse(ParentRecordReuse.canReuseParentRecord(this.child(
				"{\"tableName\":\"encounter\",\"joinFields\":[{\"srcField\":\"obs_id\",\"dstField\":\"obs_id\"}]}",
				SOURCE_DB)));
		assertFalse(ParentRecordReuse.canReuseParentRecord(this.child(
				"{\"tableName\":\"obs\",\"joinFields\":[{\"srcField\":\"obs_id\",\"dstField\":\"other_ds.obs_id\"}]}",
				SOURCE_DB)));
		assertFalse(ParentRecordReuse.canReuseParentRecord(this.child(
				"{\"tableName\":\"obs\",\"joinFields\":[{\"srcField\":\"obs_id\",\"dstValue\":\"10\"}]}", SOURCE_DB)));
	}

	@Test
	void shouldNotReuseAcrossEndpoints() throws Exception {
		assertFalse(ParentRecordReuse.canReuseParentRecord(this.child(
				"{\"tableName\":\"obs\",\"joinFields\":[{\"srcField\":\"obs_id\",\"dstField\":\"obs_id\"}]}", OTHER_DB)));
	}

	@Test
	void shouldNotReuseWhenTheParentWritesToTheSameTable() throws Exception {
		EtlChildItemConfiguration child;
		EtlDestinationConfiguration destination;
		JdbcTableDestinationConfiguration table;

		child = this.child("{\"tableName\":\"obs\",\"joinFields\":[{\"srcField\":\"obs_id\",\"dstField\":\"obs_id\"}]}",
				SOURCE_DB);

		table = new JdbcTableDestinationConfiguration();
		table.setTableName("obs");
		destination = new EtlDestinationConfiguration();
		destination.setTableDataDestination(table);
		destination.setResolvedResource(resource("obs", SOURCE_DB));
		child.getParentItemConf().setDestinations(Collections.singletonList(destination));

		assertFalse(ParentRecordReuse.canReuseParentRecord(child));

		destination.setResolvedResource(resource("obs", OTHER_DB));

		assertTrue(ParentRecordReuse.canReuseParentRecord(child));
	}

	@Test
	void shouldCreateTheChildRecordFromTheParentRecord() throws Exception {
		EtlChildItemConfiguration child;
		JdbcTablePrimaryDataSourceConfiguration parentTable;
		JdbcTablePrimaryDataSourceConfiguration childTable;
		GenericDatabaseObject parentRecord;
		EtlDatabaseObject childRecord;

		child = this.child("{\"tableName\":\"obs\",\"joinFields\":[{\"srcField\":\"obs_id\",\"dstField\":\"obs_id\"}]}",
				SOURCE_DB);
		parentTable = (JdbcTablePrimaryDataSourceConfiguration) child.getParentItemConf().getPrimaryDataSource();
		childTable = (JdbcTablePrimaryDataSourceConfiguration) child.getPrimaryDataSource();
		parentTable.setEtlRecordClass(GenericDatabaseObject.class);
		childTable.setEtlRecordClass(GenericDatabaseObject.class);

		parentRecord = new GenericDatabaseObject(parentTable);
		parentRecord.setFieldValue("obs_id", 501);
		parentRecord.setFieldValue("obs_group_id", 500);
		parentRecord.setLoadedFromDb(true);

		childRecord = ParentRecordReuse.createChildRecord(childTable, parentRecord);

		assertSame(childTable, childRecord.getRelatedConfiguration());
		assertEquals(501, childRecord.getFieldValue("obs_id"));
		assertEquals(500, childRecord.getFieldValue("obs_group_id"));
		assertTrue(childRecord.isLoadedFromDb());
		assertEquals(501, childRecord.getObjectId().getSimpleValue());
	}

	@Test
	void shouldUseTheParentTableWhenTheChildOmitsTheSource() throws Exception {
		EtlChildItemConfiguration child;
		JdbcTablePrimaryDataSourceConfiguration childTable;
		FieldsMapping joinField;

		child = new EtlChildItemConfiguration();
		child.setParentItemConf(this.parent());
		child.prepareSourceConfiguration();

		childTable = (JdbcTablePrimaryDataSourceConfiguration) child.getPrimaryDataSource();
		joinField = childTable.getJoinFields().get(0);

		assertTrue(child.isSourceInheritedFromParent());
		assertEquals("obs", childTable.getTableName());
		assertEquals("source-db", child.getSource().getConnector());
		assertEquals(1, childTable.getJoinFields().size());
		assertEquals("obs_id", joinField.getSrcField());
		assertEquals("obs_id", joinField.getDstField());
	}

	@Test
	void shouldRequireTheSourceWhenTheParentIsNotJdbc() throws Exception {
		EtlChildItemConfiguration child;
		EtlItemConfiguration parent;

		parent = new EtlItemConfiguration();
		parent.setSource(this.read("{\"connector\":\"files\",\"resource\":{\"name\":\"obs.json\"},"
				+ "\"jsonDataSource\":{\"name\":\"obs\",\"fields\":[{\"name\":\"obs_id\"}]}}"));
		parent.prepareSourceConfiguration();

		child = new EtlChildItemConfiguration();
		child.setParentItemConf(parent);

		assertThrows(EtlConfException.class, () -> child.prepareSourceConfiguration());
	}

	private EtlChildItemConfiguration child(String tableDataSource, ConnectorEndpoint endpoint) throws Exception {
		EtlChildItemConfiguration child;
		JdbcTablePrimaryDataSourceConfiguration childTable;

		child = new EtlChildItemConfiguration();
		child.setParentItemConf(this.parent());
		child.setSource(this.read("{\"connector\":\"source-db\",\"tableDataSource\":" + tableDataSource + "}"));
		child.prepareSourceConfiguration();

		childTable = (JdbcTablePrimaryDataSourceConfiguration) child.getPrimaryDataSource();
		childTable.setResolvedResource(resource(childTable.getTableName(), endpoint));
		childTable.setPrimaryKeyInfoLoaded(true);
		childTable.setPrimaryKey(primaryKey(childTable, "obs_id"));

		return child;
	}

	private EtlItemConfiguration parent() throws Exception {
		EtlItemConfiguration parent;
		JdbcTablePrimaryDataSourceConfiguration parentTable;

		parent = new EtlItemConfiguration();
		parent.setSource(this.read(
				"{\"connector\":\"source-db\",\"tableDataSource\":{\"tableName\":\"obs\",\"tableAlias\":\"parent_obs\"}}"));
		parent.prepareSourceConfiguration();

		parentTable = (JdbcTablePrimaryDataSourceConfiguration) parent.getPrimaryDataSource();
		parentTable.setResolvedResource(resource("obs", SOURCE_DB));
		parentTable.setPrimaryKeyInfoLoaded(true);
		parentTable.setPrimaryKey(primaryKey(parentTable, "obs_id"));

		return parent;
	}

	private static PrimaryKey primaryKey(JdbcTablePrimaryDataSourceConfiguration table, String column) {
		PrimaryKey key;

		table.setFields(new ArrayList<>(Arrays.asList(Field.fastCreateField(column),
				Field.fastCreateField("obs_group_id"))));
		table.setFieldsLoaded(true);

		key = new PrimaryKey(table);
		key.addKey(Key.fastCreateKey(column));

		return key;
	}

	private EtlSourceConfiguration read(String json) throws Exception {
		return new ObjectMapperProvider().getContext(EtlSourceConfiguration.class).readValue(json,
				EtlSourceConfiguration.class);
	}

	private static ConnectorResource resource(String name, ConnectorEndpoint endpoint) {
		return new ConnectorResource() {

			@Override
			public String getName() {
				return name;
			}

			@Override
			public EtlSide getDirection() {
				return EtlSide.SRC;
			}

			@Override
			public ConnectorEndpoint getEndpoint() {
				return endpoint;
			}

			@Override
			public <T> T unwrap(Class<T> nativeType) {
				return null;
			}
		};
	}

	private static ConnectorEndpoint endpoint(String uri) {
		return new ConnectorEndpoint() {

			@Override
			public ConnectorType getType() {
				return ConnectorType.JDBC;
			}

			@Override
			public String getUri() {
				return uri;
			}

			@Override
			public String getUserName() {
				return null;
			}

			@Override
			public String getPassword() {
				return null;
			}

			@Override
			public Set<ConnectorCapability> getCapabilities() {
				return EnumSet.noneOf(ConnectorCapability.class);
			}

			@Override
			public <T> T unwrap(Class<T> nativeType) {
				return null;
			}
		};
	}
}
