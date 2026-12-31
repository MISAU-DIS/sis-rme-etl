package org.openmrs.module.epts.etl.conf;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.io.File;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.openmrs.module.epts.etl.conf.interfaces.ParentTable;
import org.openmrs.module.epts.etl.conf.physical.PhysicalTableIdentity;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.jdbc.JdbcTableResource;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;

class ParentTableCloneConnectorContextTest {

	@Test
	void shouldLoadClonedParentWithDestinationContext(@TempDir Path metadata) throws Exception {
		this.assertCloneContext(metadata, EtlSide.SRC, EtlSide.DST);
	}

	@Test
	void shouldUseTargetContextWhenCloningBackToSource(@TempDir Path metadata) throws Exception {
		this.assertCloneContext(metadata, EtlSide.DST, EtlSide.SRC);
	}

	private void assertCloneContext(Path metadata, EtlSide originalSide, EtlSide targetSide) throws Exception {
		AtomicReference<EtlSide> selectedModelSide = new AtomicReference<>();
		EtlConfiguration conf = new EtlConfiguration() {
			@Override
			public SchemaMetadataMode getSchemaMetadataMode() {
				return SchemaMetadataMode.PRECOMPILED_WITH_FALLBACK;
			}

			@Override
			public File getSchemaMetadataDirectory() {
				return metadata.toFile();
			}

			@Override
			public String getDataModelId(EtlSide side) {
				selectedModelSide.set(side);
				return side == EtlSide.DST ? "destination-model" : "source-model";
			}
		};
		DBConnectionInfo targetConnection = new DBConnectionInfo("target-user", "unused",
				"jdbc:mysql://target/target_schema", "com.mysql.cj.jdbc.Driver");
		GenericTableConfiguration target = new GenericTableConfiguration("users") {
			@Override
			public DBConnectionInfo getRelatedConnInfo() {
				return targetConnection;
			}
		};
		ConnectorResource targetResource;
		GenericTableConfiguration original;
		ParentTableImpl parent;
		List<ParentTable> cloned;
		ParentTable actual;

		target.setParentConf(conf);
		target.setSchema("target_schema");
		target.setEtlSide(targetSide);
		targetResource = new JdbcTableResource(target, targetSide, targetConnection);
		target.setResolvedResource(targetResource);
		// Supply physical fields without a live database. The real metadata lookup
		// still runs first, reproducing requireEtlSide in the reported stack trace.
		conf.getPhysicalTableConfigurationRegistry()
				.getOrCreate(new PhysicalTableIdentity(targetConnection.getConnectionURI(),
						targetConnection.getDataBaseUserName(), "", "target_schema", "users"))
				.initializeFields(Collections.singletonList(Field.fastCreateWithType("user_id", "INT")));

		original = new GenericTableConfiguration("users");
		original.setEtlSide(originalSide);
		parent = ParentTableImpl.init("users", "creator_fk", original);
		parent.setEtlSide(originalSide);
		parent.setRefMapping(Collections.singletonList(RefMapping.fastCreate("creator", "user_id")));
		parent.setDefaultValueDueInconsistency(1);
		original.setParents(Collections.singletonList(parent));

		cloned = original.tryToCloneAllParentsForOtherTable(target, this.tableExistsConnection());
		assertEquals(1, cloned.size());
		actual = cloned.get(0);
		assertEquals(targetSide, actual.requireEtlSide());
		assertEquals(targetSide, selectedModelSide.get());
		assertSame(targetResource, actual.getResolvedResource());
		assertSame(targetConnection, actual.getRelatedConnInfo());
		assertSame(target, actual.getChildTableConf());
		assertEquals("target_schema", actual.getSchema());
		assertEquals("user_id", actual.getFields().get(0).getName());
		assertEquals(1, actual.getDefaultValueDueInconsistency());
		assertEquals("creator", actual.getRefMapping().get(0).getChildFieldName());
		assertNotSame(parent.getRefMapping().get(0), actual.getRefMapping().get(0));
		assertEquals(originalSide, parent.requireEtlSide());
	}

	private Connection tableExistsConnection() {
		ResultSet result = this.proxy(ResultSet.class, (p, method, args) -> {

			if (method.getName().equals("next")) {
				return true;
			}

			if (method.getName().equals("close")) {
				return null;
			}
			throw new AssertionError("Unexpected result call: " + method.getName());
		});
		PreparedStatement statement = this.proxy(PreparedStatement.class, (p, method, args) -> {

			if (method.getName().equals("executeQuery")) {
				return result;
			}

			if (method.getName().equals("setObject") || method.getName().equals("close")) {
				return null;
			}
			throw new AssertionError("Unexpected statement call: " + method.getName());
		});
		DatabaseMetaData metadata = this.proxy(DatabaseMetaData.class, (p, method, args) -> {

			if (method.getName().equals("getURL")) {
				return null;
			}

			if (method.getName().equals("getDriverName")) {
				return "MySQL";
			}
			throw new AssertionError("Unexpected metadata call: " + method.getName());
		});

		return this.proxy(Connection.class, (p, method, args) -> {

			if (method.getName().equals("getMetaData")) {
				return metadata;
			}

			if (method.getName().equals("prepareStatement")) {
				return statement;
			}
			throw new AssertionError("Unexpected connection call: " + method.getName());
		});
	}

	private <T> T proxy(Class<T> type, InvocationHandler handler) {
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] { type }, handler));
	}
}
