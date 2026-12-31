package org.openmrs.module.epts.etl.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.conf.Key;
import org.openmrs.module.epts.etl.conf.PrimaryKey;
import org.openmrs.module.epts.etl.conf.RefMapping;
import org.openmrs.module.epts.etl.conf.interfaces.ParentTable;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.pojo.generic.Oid;

/**
 * Simulates the generation of the default objects of person and users on the
 * destination, where person.creator -> users, users.person_id -> person and
 * users.creator -> users.
 */
class DefaultObjectGenerationContextTest {

	@Test
	void shouldResolveRecursiveAndSelfReferencesWithProvisionalValues() throws Exception {
		List<String> statements;
		Connection connection;
		TableConfiguration person;
		TableConfiguration users;
		Map<String, Object> personRecordValues;
		Map<String, Object> usersRecordValues;
		EtlDatabaseObject personRecord;
		EtlDatabaseObject usersRecord;
		DefaultObjectGenerationContext personContext;
		DefaultObjectGenerationContext usersContext;

		statements = new ArrayList<>();
		connection = connection("MySQL Connector/J", statements);
		person = table("person", "person_id");
		users = table("users", "user_id");
		personRecordValues = new HashMap<>();
		usersRecordValues = new HashMap<>();
		personRecord = record(personRecordValues, "person_id");
		usersRecord = record(usersRecordValues, "user_id");

		personContext = DefaultObjectGenerationContext.begin(person, connection);

		try {
			personContext.attachRecord(personRecord);

			assertFalse(DefaultObjectGenerationContext.tryToDeferRecursiveParent(personRecord,
					parent("users", "creator", "user_id")));

			usersContext = DefaultObjectGenerationContext.begin(users, connection);

			try {
				usersContext.attachRecord(usersRecord);

				assertTrue(DefaultObjectGenerationContext.tryToDeferRecursiveParent(usersRecord,
						parent("person", "person_id", "person_id")));
				assertTrue(DefaultObjectGenerationContext.tryToDeferRecursiveParent(usersRecord,
						parent("users", "creator", "user_id")));
				assertEquals(0, usersRecordValues.get("personId"));
				assertEquals(0, usersRecordValues.get("creator"));

				usersRecordValues.put("userId", 7);
				usersContext.complete(usersRecord);
			} finally {
				usersContext.end();
			}

			personRecordValues.put("creator", 7);
			personRecordValues.put("personId", 3);
			personContext.complete(personRecord);
		} finally {
			personContext.end();
		}

		assertEquals(Arrays.asList("SET @etl_saved_foreign_key_checks = @@FOREIGN_KEY_CHECKS",
				"SET FOREIGN_KEY_CHECKS = 0", "UPDATE users SET creator = ? WHERE user_id = ? [7, 7]",
				"UPDATE users SET person_id = ? WHERE user_id = ? [3, 7]",
				"SET FOREIGN_KEY_CHECKS = IFNULL(@etl_saved_foreign_key_checks, 1)"), statements);
		assertEquals(3, usersRecordValues.get("personId"));
		assertEquals(7, usersRecordValues.get("creator"));
	}

	@Test
	void shouldNotDeferWhenParentIsNotBeingGenerated() throws Exception {
		DefaultObjectGenerationContext context;
		EtlDatabaseObject record;

		record = record(new HashMap<>(), "person_id");

		assertFalse(DefaultObjectGenerationContext.tryToDeferRecursiveParent(record,
				parent("users", "creator", "user_id")));

		context = DefaultObjectGenerationContext.begin(table("person", "person_id"),
				connection("MySQL Connector/J", new ArrayList<>()));

		try {
			context.attachRecord(record);

			assertFalse(DefaultObjectGenerationContext.tryToDeferRecursiveParent(record,
					parent("users", "creator", "user_id")));
		} finally {
			context.end();
		}
	}

	@Test
	void shouldRejectRecursiveRelationshipsWhenForeignKeysCannotBeDisabled() throws Exception {
		DefaultObjectGenerationContext context;
		EtlDatabaseObject record;

		record = record(new HashMap<>(), "user_id");
		context = DefaultObjectGenerationContext.begin(table("users", "user_id"),
				connection("Microsoft JDBC Driver for SQL Server", new ArrayList<>()));

		try {
			context.attachRecord(record);

			assertThrows(ForbiddenOperationException.class, () -> DefaultObjectGenerationContext
					.tryToDeferRecursiveParent(record, parent("users", "creator", "user_id")));
		} finally {
			context.end();
		}
	}

	@Test
	void shouldRejectGeneratingTheSameTableTwice() throws Exception {
		DefaultObjectGenerationContext context;
		TableConfiguration users;

		users = table("users", "user_id");
		context = DefaultObjectGenerationContext.begin(users, connection("MySQL Connector/J", new ArrayList<>()));

		try {
			assertThrows(ForbiddenOperationException.class,
					() -> DefaultObjectGenerationContext.begin(users, context.getConnection()));
		} finally {
			context.end();
		}
	}

	private static Connection connection(String driverName, List<String> statements) {
		DatabaseMetaData metaData;

		metaData = (DatabaseMetaData) Proxy.newProxyInstance(DefaultObjectGenerationContextTest.class.getClassLoader(),
				new Class<?>[] { DatabaseMetaData.class }, (proxy, method, args) -> {

					if (method.getName().equals("getURL")) {
						return null;
					}

					if (method.getName().equals("getDriverName")) {
						return driverName;
					}

					throw new AssertionError("Unexpected metadata call: " + method.getName());
				});

		return (Connection) Proxy.newProxyInstance(DefaultObjectGenerationContextTest.class.getClassLoader(),
				new Class<?>[] { Connection.class }, (proxy, method, args) -> {

					switch (method.getName()) {
					case "getMetaData":
						return metaData;

					case "createStatement":
						return statement(statements);

					case "prepareStatement":

						if (driverName.contains("SQL Server")) {
							throw new SQLException("Permission denied");
						}

						return preparedStatement((String) args[0], statements);

					default:
						throw new AssertionError("Unexpected JDBC call: " + method.getName());
					}
				});
	}

	private static Statement statement(List<String> statements) {
		return (Statement) Proxy.newProxyInstance(DefaultObjectGenerationContextTest.class.getClassLoader(),
				new Class<?>[] { Statement.class }, (proxy, method, args) -> {

					switch (method.getName()) {
					case "execute":
						statements.add((String) args[0]);
						return false;

					case "close":
						return null;

					default:
						throw new AssertionError("Unexpected statement call: " + method.getName());
					}
				});
	}

	private static PreparedStatement preparedStatement(String sql, List<String> statements) {
		Map<Integer, Object> params;

		params = new TreeMap<>();

		return (PreparedStatement) Proxy.newProxyInstance(DefaultObjectGenerationContextTest.class.getClassLoader(),
				new Class<?>[] { PreparedStatement.class }, (proxy, method, args) -> {

					if (method.getName().startsWith("set") && args != null && args.length >= 2
							&& args[0] instanceof Integer) {
						params.put((Integer) args[0], args[1]);

						return null;
					}

					switch (method.getName()) {
					case "execute":
						statements.add(sql + " " + params.values());
						return false;

					case "getGeneratedKeys":
					case "close":
						return null;

					default:
						throw new AssertionError("Unexpected prepared statement call: " + method.getName());
					}
				});
	}

	private static TableConfiguration table(String tableName, String primaryKeyColumn) {
		PrimaryKey primaryKey;

		primaryKey = new PrimaryKey();
		primaryKey.addKey(new Key(primaryKeyColumn));

		return (TableConfiguration) Proxy.newProxyInstance(DefaultObjectGenerationContextTest.class.getClassLoader(),
				new Class<?>[] { TableConfiguration.class }, (proxy, method, args) -> {

					switch (method.getName()) {
					case "getTableName":
					case "getFullTableName":
					case "generateSqlTableName":
						return tableName;

					case "getPrimaryKey":
						return primaryKey;

					case "getFields":
					case "getSchema":
						return null;

					default:
						throw new AssertionError("Unexpected table call: " + method.getName());
					}
				});
	}

	private static ParentTable parent(String tableName, String childColumn, String parentColumn) {
		RefMapping map;

		map = new RefMapping();
		map.setChildFieldName(childColumn);
		map.setParentFieldName(parentColumn);

		return (ParentTable) Proxy.newProxyInstance(DefaultObjectGenerationContextTest.class.getClassLoader(),
				new Class<?>[] { ParentTable.class }, (proxy, method, args) -> {

					switch (method.getName()) {
					case "getTableName":
						return tableName;

					case "getRefMapping":
						return Arrays.asList(map);

					default:
						throw new AssertionError("Unexpected parent call: " + method.getName());
					}
				});
	}

	private static EtlDatabaseObject record(Map<String, Object> values, String primaryKeyColumn) {
		String primaryKeyAttribute;

		primaryKeyAttribute = new Key(primaryKeyColumn).getNameAsClassAtt();

		return (EtlDatabaseObject) Proxy.newProxyInstance(DefaultObjectGenerationContextTest.class.getClassLoader(),
				new Class<?>[] { EtlDatabaseObject.class }, (proxy, method, args) -> {

					switch (method.getName()) {
					case "setFieldValue":
						values.put((String) args[0], args[1]);
						return null;

					case "getFieldValue":
						return values.get(args[0]);

					case "getObjectId":
						return Oid.fastCreate(primaryKeyColumn, values.get(primaryKeyAttribute));

					case "hashCode":
						return System.identityHashCode(proxy);

					case "equals":
						return proxy == args[0];

					default:
						throw new AssertionError("Unexpected record call: " + method.getName());
					}
				});
	}
}
