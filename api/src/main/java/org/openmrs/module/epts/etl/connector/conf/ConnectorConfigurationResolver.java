package org.openmrs.module.epts.etl.connector.conf;

import java.util.Collections;

import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.ConnectorEndpoint;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.capability.ConnectorCapability;
import org.openmrs.module.epts.etl.connector.jdbc.JdbcConnectorEndpoint;
import org.openmrs.module.epts.etl.connector.jdbc.JdbcTableResource;
import org.openmrs.module.epts.etl.connector.spi.ConnectorProviders;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionInfo;
import org.openmrs.module.epts.etl.utilities.db.conn.DBConnectionIsolationLevel;

/**
 * Resolves the connector catalog configuration into endpoints and resources.
 */
public final class ConnectorConfigurationResolver {

	private static final CommonUtilities UTILITIES = CommonUtilities.getInstance();

	private ConnectorConfigurationResolver() {
	}

	public static ConnectorEndpoint requireDirectionCapability(ConnectorEndpoint endpoint, EtlSide direction) {

		ConnectorCapability required;

		if (endpoint == null) {
			return null;
		}

		// A type without provider fails with the module to install, not with its
		// missing capabilities
		ConnectorProviders.require(endpoint.getType());

		required = direction == EtlSide.SRC ? ConnectorCapability.READ : ConnectorCapability.WRITE;

		endpoint.requireCapabilities(Collections.singleton(required));

		return endpoint;
	}

	public static ConnectorEndpoint resolveEndpoint(ConnectorEndpointConfiguration configured) {

		DBConnectionInfo jdbc;

		if (configured == null) {
			return null;
		}

		if (configured.getType() != ConnectorType.JDBC) {
			return new ConfiguredConnectorEndpoint(configured);
		}

		jdbc = new DBConnectionInfo();

		if (UTILITIES.stringHasValue(configured.getUri())) {
			jdbc.setConnectionURI(configured.getUri());
		}

		if (UTILITIES.stringHasValue(configured.getUserName())) {
			jdbc.setDataBaseUserName(configured.getUserName());
		}

		if (configured.getPassword() != null) {
			jdbc.setDataBaseUserPassword(configured.getPassword());
		}

		applyJdbcProperties(jdbc, configured);

		return new JdbcConnectorEndpoint(jdbc);
	}

	private static void applyJdbcProperties(DBConnectionInfo jdbc, ConnectorEndpointConfiguration configured) {

		Object driver = configured.hasProperty("driverClassName") ? configured.getProperty("driverClassName")
				: configured.getProperty("driveClassName");
		Object schema;
		Object autoCommit;
		Object isolation;
		Object maxActive;
		Object maxIdle;
		Object minIdle;
		Object schemaPath;

		if (driver != null) {
			jdbc.setDriveClassName(String.valueOf(driver));
		}

		schema = configured.getProperty("schema");

		if (schema != null) {
			jdbc.setSchema(String.valueOf(schema));
		}

		autoCommit = configured.getProperty("defaultAutoCommit");

		if (autoCommit != null) {
			jdbc.setDefaultAutoCommit(Boolean.valueOf(String.valueOf(autoCommit)));
		}

		isolation = configured.getProperty("isolationLevel");

		if (isolation != null) {
			jdbc.setIsolationLevel(DBConnectionIsolationLevel.valueOf(String.valueOf(isolation)));
		}
		maxActive = configured.getProperty("maxActiveConnections");

		if (maxActive != null) {
			jdbc.setMaxActiveConnections(Integer.parseInt(String.valueOf(maxActive)));
		}
		maxIdle = configured.getProperty("maxIdleConnections");

		if (maxIdle != null) {
			jdbc.setMaxIdleConnections(Integer.parseInt(String.valueOf(maxIdle)));
		}
		minIdle = configured.getProperty("minIdleConnections");

		if (minIdle != null) {
			jdbc.setMinIdleConnections(Integer.parseInt(String.valueOf(minIdle)));
		}
		schemaPath = configured.getProperty("databaseSchemaPath");

		if (schemaPath != null) {
			jdbc.setDatabaseSchemaPath(String.valueOf(schemaPath));
		}

		if (configured.hasProperty("binaryLogWriting")) {
			jdbc.setBinaryLogWriting(parseBinaryLogWriting(configured.getProperty("binaryLogWriting")));
		}
	}

	/**
	 * Accepts {@code true}/{@code false}; an empty value or {@code DEFAULT} keeps
	 * the server default.
	 */
	static Boolean parseBinaryLogWriting(Object value) {
		String text;

		if (value == null) {
			return null;
		}

		if (value instanceof Boolean) {
			return (Boolean) value;
		}

		text = String.valueOf(value).trim();

		if (text.isEmpty() || "DEFAULT".equalsIgnoreCase(text) || "SERVER_DEFAULT".equalsIgnoreCase(text)) {
			return null;
		}

		if ("true".equalsIgnoreCase(text)) {
			return Boolean.TRUE;
		}

		if ("false".equalsIgnoreCase(text)) {
			return Boolean.FALSE;
		}

		throw new IllegalArgumentException("Invalid binaryLogWriting value '" + text + "'. Use true, false or DEFAULT");
	}

	public static ConnectorResource resolveResource(ConnectorResourceConfiguration configured, TableConfiguration table,
			EtlSide direction, ConnectorEndpoint endpoint) {

		if (configured == null && table == null) {
			return null;
		}

		if (configured == null) {
			DBConnectionInfo jdbc = endpoint.unwrap(DBConnectionInfo.class);

			return new JdbcTableResource(table, direction, jdbc);
		}

		if (endpoint == null) {
			throw new IllegalArgumentException("endpoint cannot be null");
		}

		if (!UTILITIES.stringHasValue(configured.getName())) {
			throw new IllegalArgumentException("Connector resource name cannot be empty");
		}

		if (table != null && endpoint.getType() == ConnectorType.JDBC) {

			if (!configured.getName().equals(table.getTableName())) {
				throw new IllegalArgumentException("Configured JDBC resource name '" + configured.getName()
						+ "' differs from tableName '" + table.getTableName() + "'");
			}

			if (UTILITIES.stringHasValue(configured.getAlias())) {
				table.setTableAlias(configured.getAlias());
			}
			return new JdbcTableResource(table, direction, endpoint);
		}

		return new ConfiguredConnectorResource(configured, direction, endpoint);
	}
}
