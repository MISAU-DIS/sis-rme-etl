package org.openmrs.module.epts.etl.utilities.db.conn;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;

class DBConnectionServiceBinaryLogTest {

	private static DBConnectionService mysqlService(Boolean binaryLogWriting) {
		DBConnectionInfo info = new DBConnectionInfo();
		info.setDataBaseUserName("u");
		info.setDataBaseUserPassword("p");
		info.setDriveClassName("com.mysql.cj.jdbc.Driver");
		info.setConnectionURI("jdbc:mysql://localhost/binlog_" + UUID.randomUUID().toString().replace("-", ""));
		info.setBinaryLogWriting(binaryLogWriting);

		return DBConnectionService.init(info);
	}

	/** A connection that records the SQL executed through its statements. */
	private static Connection recordingConnection(List<String> executed, boolean failOnSet) {
		return (Connection) Proxy.newProxyInstance(DBConnectionServiceBinaryLogTest.class.getClassLoader(),
				new Class<?>[] { Connection.class }, (proxy, method, args) -> {
					switch (method.getName()) {
						case "isWrapperFor":
							return false;
						case "hashCode":
							return System.identityHashCode(proxy);
						case "equals":
							return proxy == args[0];
						case "createStatement":
							return Proxy.newProxyInstance(DBConnectionServiceBinaryLogTest.class.getClassLoader(),
									new Class<?>[] { Statement.class }, (st, m, a) -> {
										switch (m.getName()) {
											case "execute":
												if (failOnSet) {
													throw new SQLException("Access denied; you need SUPER", "42000", 1227);
												}
												executed.add((String) a[0]);
												return false;
											case "close":
												return null;
											default:
												throw new AssertionError("Unexpected statement call: " + m.getName());
										}
									});
						default:
							throw new AssertionError("Unexpected JDBC call: " + method.getName());
					}
				});
	}

	@Test
	void serverDefaultMustNotTouchTheSession() throws Exception {
		DBConnectionService service = mysqlService(null);
		List<String> executed = new ArrayList<>();

		service.applyBinaryLogWriting(recordingConnection(executed, false));

		assertTrue(executed.isEmpty());
		assertNull(service.getBinaryLogWriting());
		assertTrue(service.isBinaryLogWritingEnabled());
	}

	@Test
	void configuredDisableMustBeAppliedOncePerPhysicalConnection() throws Exception {
		DBConnectionService service = mysqlService(Boolean.FALSE);
		List<String> executed = new ArrayList<>();
		Connection conn = recordingConnection(executed, false);

		service.applyBinaryLogWriting(conn);
		service.applyBinaryLogWriting(conn);

		assertEquals(Collections.singletonList("SET SESSION sql_log_bin = 0"), executed);
		assertFalse(service.isBinaryLogWritingEnabled());
	}

	@Test
	void changingThePolicyMustReapplyAndResetToServerDefault() throws Exception {
		DBConnectionService service = mysqlService(null);
		List<String> executed = new ArrayList<>();
		Connection conn = recordingConnection(executed, false);

		service.disableBinaryLogWriting();
		service.applyBinaryLogWriting(conn);

		service.enableBinaryLogWriting();
		service.applyBinaryLogWriting(conn);

		service.useServerDefaultBinaryLogWriting();
		service.applyBinaryLogWriting(conn);
		service.applyBinaryLogWriting(conn);

		assertEquals(Arrays.asList("SET SESSION sql_log_bin = 0", "SET SESSION sql_log_bin = 1",
				"SET SESSION sql_log_bin = DEFAULT"), executed);
	}

	@Test
	void failureToChangeTheSessionMustBeReportedAndRetriedLater() throws Exception {
		DBConnectionService service = mysqlService(Boolean.FALSE);

		SQLException e = assertThrows(SQLException.class,
				() -> service.applyBinaryLogWriting(recordingConnection(new ArrayList<>(), true)));

		assertEquals(1227, e.getErrorCode());
	}

	@Test
	void nonMysqlConnectionsMustRejectBinaryLogControl() {
		DBConnectionService service = DBConnectionService.init("org.postgresql.Driver",
				"jdbc:postgresql://localhost/binlog_" + UUID.randomUUID(), "u", "p");

		assertFalse(service.supportsBinaryLogWritingControl());
		assertThrows(ForbiddenOperationException.class, service::disableBinaryLogWriting);

		service.useServerDefaultBinaryLogWriting();
		assertNull(service.getBinaryLogWriting());
	}
}
