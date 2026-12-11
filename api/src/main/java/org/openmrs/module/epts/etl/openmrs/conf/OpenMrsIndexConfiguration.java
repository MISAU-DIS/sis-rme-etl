package org.openmrs.module.epts.etl.openmrs.conf;

import java.util.Properties;

import org.openmrs.module.epts.etl.conf.AbstractEtlDataConfiguration;
import org.openmrs.module.epts.etl.conf.EtlConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.EtlDataConfiguration;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;

/** Runtime configuration for the OpenMRS index-update integration. */
public final class OpenMrsIndexConfiguration extends AbstractEtlDataConfiguration {

	protected static final String PATH = "/ws/rest/v1/";

	private final String baseUrl;

	private final String endpoint;

	private final String username;

	private final String password;

	private final String bearerToken;

	private final String resourceTypeField;

	private final String uuidField;

	private final String operationField;

	private final int connectTimeoutSeconds;

	private final int requestTimeoutSeconds;

	private OpenMrsIndexConfiguration(Properties properties, boolean requireAutentication) {
		String bU = required(properties, "openmrsBaseUrl");

		this.baseUrl = bU + PATH;

		this.endpoint = required(properties, "openmrsEndpoint");
		this.username = optional(properties, "openmrsUsername", null);
		this.password = optional(properties, "openmrsPassword", null);
		this.bearerToken = optional(properties, "openmrsBearerToken", null);
		this.resourceTypeField = optional(properties, "resourceTypeField", "resource_type");
		this.uuidField = optional(properties, "uuidField", "record_uuid");
		this.operationField = optional(properties, "operationField", "operation_type");
		this.connectTimeoutSeconds = positiveInteger(properties, "connectTimeoutSeconds", 1800);
		this.requestTimeoutSeconds = positiveInteger(properties, "requestTimeoutSeconds", 1800);

		if (requireAutentication) {

			if (isDefined(this.username) != isDefined(this.password)) {
				throw new IllegalStateException(
						"Both eptsetl.openmrsUsername and eptsetl.openmrsPassword must be configured");
			}
		}
	}

	public String getBaseUrl() {
		return this.baseUrl;
	}

	public String getEndpoint() {
		return this.endpoint;
	}

	public String getUsername() {
		return this.username;
	}

	public String getPassword() {
		return this.password;
	}

	public String getBearerToken() {
		return this.bearerToken;
	}

	public String getResourceTypeField() {
		return this.resourceTypeField;
	}

	public String getUuidField() {
		return this.uuidField;
	}

	public String getOperationField() {
		return this.operationField;
	}

	public int getConnectTimeoutSeconds() {
		return this.connectTimeoutSeconds;
	}

	public int getRequestTimeoutSeconds() {
		return this.requestTimeoutSeconds;
	}

	@Override
	public EtlConfiguration getRelatedEtlConf() {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public EtlDataConfiguration getParentConf() {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public String toString() {
		return "OpenMrsIndexConfiguration{" + "baseUrl='" + this.baseUrl + '\'' + ", endpoint='" + this.endpoint + '\''
				+ ", username='" + this.username + '\'' + ", passwordConfigured=" + isDefined(this.password)
				+ ", bearerTokenConfigured=" + isDefined(this.bearerToken) + ", resourceTypeField='"
				+ this.resourceTypeField + '\'' + ", uuidField='" + this.uuidField + '\'' + ", operationField='"
				+ this.operationField + '\'' + ", connectTimeoutSeconds=" + this.connectTimeoutSeconds
				+ ", requestTimeoutSeconds=" + this.requestTimeoutSeconds + '}';
	}

	@Override
	public void tryToReplacePlaceholders(EtlDatabaseObject schemaInfoSrc) {
		// TODO Auto-generated method stub

	}

	public static OpenMrsIndexConfiguration load(boolean requireAutentication) {
		Properties properties = new Properties();

		Properties fileProperties = EtlDataConfiguration.loadProperties(System.getProperty("etl.env.file"));

		Properties openMrsProperties = EtlDataConfiguration.loadOpenMrsGlobalProperties();

		for (String name : new String[] { "openmrsBaseUrl", "openmrsEndpoint", "openmrsUsername", "openmrsPassword",
				"openmrsBearerToken", "resourceTypeField", "uuidField", "operationField", "connectTimeoutSeconds",
				"requestTimeoutSeconds" }) {

			String value = resolve(name, openMrsProperties, fileProperties);

			if (value == null) {

				switch (name) {
				case "openmrsBaseUrl":
					value = "http://127.0.0.1:8080/openmrs";

					break;

				case "openmrsEndpoint":
					value = "searchindexupdate";

					break;

				default:
					break;
				}
			}

			if (value != null) {
				properties.setProperty(name, EtlDataConfiguration.stripWrappingQuotes(value));
			}

		}

		return new OpenMrsIndexConfiguration(properties, requireAutentication);
	}

	private static String resolve(String name, Properties openMrsProperties, Properties fileProperties) {
		String shortName = name;

		String fullName = EtlDataConfiguration.ETL_GLOBAL_PROPERTY_PREFIX + shortName;
		String indexName = toIndexPropertyName(name);
		String fullIndexName = EtlDataConfiguration.ETL_GLOBAL_PROPERTY_PREFIX + indexName;

		String value = fileProperties.getProperty(fullIndexName);

		if (value == null) {
			value = fileProperties.getProperty(indexName);
		}

		if (value == null) {
			value = openMrsProperties.getProperty(fullIndexName);
		}

		if (value == null) {
			value = openMrsProperties.getProperty(indexName);
		}

		if (value == null) {
			value = fileProperties.getProperty(utilities.parsetoSnakeCase(shortName));
		}

		if (value == null) {
			value = openMrsProperties.getProperty(shortName);
		}

		if (value == null) {
			value = fileProperties.getProperty(utilities.parsetoSnakeCase(fullName));
		}

		if (value == null) {
			value = fileProperties.getProperty(fullName, fileProperties.getProperty(shortName));
		}

		if (value == null) {
			value = System.getProperty(fullIndexName,
					System.getProperty(indexName, System.getProperty(fullName, System.getProperty(shortName))));
		}

		if (value == null) {
			value = System.getenv(fullIndexName);
		}

		if (value == null) {
			value = System.getenv(fullIndexName.toUpperCase().replace('.', '_'));
		}

		if (value == null) {
			value = System.getenv(fullName);
		}

		if (value == null) {
			value = System.getenv(fullName.toUpperCase().replace('.', '_'));
		}

		return value;
	}

	private static String toIndexPropertyName(String name) {
		String property = name.startsWith("openmrs") ? name.substring("openmrs".length()) : name;

		return "openmrsIndex" + Character.toUpperCase(property.charAt(0)) + property.substring(1);
	}

	private static String required(Properties properties, String name) {
		String value = optional(properties, name, null);

		if (!isDefined(value)) {
			throw new IllegalStateException("Missing required ETL property: eptsetl." + name);
		}

		return value.trim();
	}

	private static String optional(Properties properties, String name, String defaultValue) {
		String value = properties.getProperty(name);

		return isDefined(value) ? value.trim() : defaultValue;
	}

	private static int positiveInteger(Properties properties, String name, int defaultValue) {
		String value = optional(properties, name, null);

		if (value == null) {
			return defaultValue;
		}

		try {
			int parsed = Integer.parseInt(value);

			if (parsed <= 0) {
				throw new NumberFormatException();
			}
			return parsed;
		} catch (NumberFormatException exception) {
			throw new IllegalStateException(
					"ETL property eptsetl." + name + " must be a positive integer, but was: " + value, exception);
		}
	}

	private static boolean isDefined(String value) {
		return value != null && !value.isBlank();
	}
}
