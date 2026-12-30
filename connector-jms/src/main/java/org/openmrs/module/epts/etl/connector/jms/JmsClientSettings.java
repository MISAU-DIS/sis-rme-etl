package org.openmrs.module.epts.etl.connector.jms;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Hashtable;
import java.util.Map;
import java.util.Set;

import javax.jms.ConnectionFactory;
import javax.naming.Context;
import javax.naming.InitialContext;
import javax.naming.NamingException;

import org.openmrs.module.epts.etl.connector.conf.ConnectorEndpointConfiguration;
import org.openmrs.module.epts.etl.connector.messaging.AbstractMessageConnectorRecordWriter;

/**
 * JMS settings of one JMS connector. The connection factory is created from
 * {@code connectionFactoryClass} (the factory class of the broker client, built
 * with the connector {@code uri} when it has a constructor taking it, and
 * configured with {@code connectionFactoryProperties}) or looked up in JNDI
 * with the name {@code connectionFactory}, using {@code jndiProperties} and the
 * {@code uri} as provider URL. The broker client library must be on the ETL
 * classpath.
 */
public final class JmsClientSettings {

	public static final String PROPERTY_FACTORY_CLASS = "connectionFactoryClass";

	public static final String PROPERTY_FACTORY_PROPERTIES = "connectionFactoryProperties";

	public static final String PROPERTY_JNDI_NAME = "connectionFactory";

	public static final String PROPERTY_JNDI_PROPERTIES = "jndiProperties";

	public static final String PROPERTY_CLIENT_ID = "clientId";

	public static final String PROPERTY_RECEIVE_TIMEOUT = "receiveTimeoutMillis";

	public static final Set<String> ENDPOINT_PROPERTIES = Collections
			.unmodifiableSet(new HashSet<>(Arrays.asList(PROPERTY_FACTORY_CLASS, PROPERTY_FACTORY_PROPERTIES,
					PROPERTY_JNDI_NAME, PROPERTY_JNDI_PROPERTIES, PROPERTY_CLIENT_ID, PROPERTY_RECEIVE_TIMEOUT)));

	public static final long DEFAULT_RECEIVE_TIMEOUT = 1000;

	private final ConnectorEndpointConfiguration endpoint;

	private final long receiveTimeoutMillis;

	public JmsClientSettings(ConnectorEndpointConfiguration endpoint) {

		if (endpoint == null) {
			throw new IllegalArgumentException("endpoint cannot be null");
		}

		AbstractMessageConnectorRecordWriter.validateEndpointProperties(endpoint, ENDPOINT_PROPERTIES);

		if (endpoint.hasProperty(PROPERTY_FACTORY_CLASS)
				&& (endpoint.hasProperty(PROPERTY_JNDI_NAME) || endpoint.hasProperty(PROPERTY_JNDI_PROPERTIES))) {
			throw new IllegalArgumentException("The JMS connector '" + endpoint.getId()
					+ "' must use either connectionFactoryClass or JNDI (connectionFactory, jndiProperties)");
		}

		// Fails early on invalid maps
		AbstractMessageConnectorRecordWriter.mapProperty(endpoint, PROPERTY_FACTORY_PROPERTIES);
		AbstractMessageConnectorRecordWriter.mapProperty(endpoint, PROPERTY_JNDI_PROPERTIES);

		this.endpoint = endpoint;
		this.receiveTimeoutMillis = AbstractMessageConnectorRecordWriter.longProperty(endpoint,
				PROPERTY_RECEIVE_TIMEOUT, DEFAULT_RECEIVE_TIMEOUT);
	}

	public ConnectorEndpointConfiguration getEndpoint() {
		return this.endpoint;
	}

	public long getReceiveTimeoutMillis() {
		return this.receiveTimeoutMillis;
	}

	/**
	 * @return the client id of the connection, required by durable topic
	 *         subscriptions; null when not configured
	 */
	public String getClientId() {
		Object clientId = this.endpoint.getProperty(PROPERTY_CLIENT_ID);

		return clientId == null || String.valueOf(clientId).trim().isEmpty() ? null : String.valueOf(clientId).trim();
	}

	/**
	 * @return a key identifying the connection settings: connectors with the same
	 *         key share a connection
	 */
	public String connectionKey() {
		return this.endpoint.getId() + "|" + this.endpoint.getUri() + "|" + this.endpoint.getUserName() + "|"
				+ this.endpoint.getProperties();
	}

	public ConnectionFactory createConnectionFactory() {
		Object factoryClass = this.endpoint.getProperty(PROPERTY_FACTORY_CLASS);

		if (factoryClass != null) {
			return this.instantiate(String.valueOf(factoryClass).trim());
		}

		return this.lookup();
	}

	private ConnectionFactory instantiate(String className) {
		Class<?> type;
		Object factory;
		String uri = this.endpoint.getUri();

		try {
			type = Class.forName(className, true, this.classLoader());
		} catch (ClassNotFoundException e) {
			throw new IllegalArgumentException("The JMS connection factory class '" + className
					+ "' is not on the classpath; add the client library of the broker", e);
		}

		if (!ConnectionFactory.class.isAssignableFrom(type)) {
			throw new IllegalArgumentException(className + " is not a javax.jms.ConnectionFactory");
		}

		try {
			Constructor<?> constructor = uri == null || uri.trim().isEmpty() ? null : this.uriConstructor(type);

			factory = constructor == null ? type.getConstructor().newInstance() : constructor.newInstance(uri.trim());
		} catch (ReflectiveOperationException e) {
			throw new IllegalArgumentException("Unable to create the JMS connection factory " + className, e);
		}

		for (Map.Entry<String, Object> property : AbstractMessageConnectorRecordWriter
				.mapProperty(this.endpoint, PROPERTY_FACTORY_PROPERTIES).entrySet()) {
			this.set(factory, property.getKey(), property.getValue());
		}

		return (ConnectionFactory) factory;
	}

	private Constructor<?> uriConstructor(Class<?> type) {

		try {
			return type.getConstructor(String.class);
		} catch (NoSuchMethodException e) {
			return null;
		}
	}

	private void set(Object target, String property, Object value) {
		String setter = "set" + Character.toUpperCase(property.charAt(0)) + property.substring(1);

		for (Method method : target.getClass().getMethods()) {

			if (method.getName().equals(setter) && method.getParameterCount() == 1) {

				try {
					method.invoke(target, convert(value, method.getParameterTypes()[0]));

					return;
				} catch (IllegalArgumentException | ReflectiveOperationException e) {
					// Tries the next overload
				}
			}
		}

		throw new IllegalArgumentException("The JMS connection factory " + target.getClass().getName()
				+ " has no property '" + property + "' accepting " + value);
	}

	private ConnectionFactory lookup() {
		Hashtable<String, Object> environment = new Hashtable<>();
		Object name = this.endpoint.getProperty(PROPERTY_JNDI_NAME);
		String jndiName = name == null ? "ConnectionFactory" : String.valueOf(name).trim();
		Context context = null;
		Object value;

		environment.putAll(AbstractMessageConnectorRecordWriter.mapProperty(this.endpoint, PROPERTY_JNDI_PROPERTIES));

		if (this.endpoint.getUri() != null && !this.endpoint.getUri().trim().isEmpty()) {
			environment.put(Context.PROVIDER_URL, this.endpoint.getUri().trim());
		}

		try {
			context = new InitialContext(environment);
			value = context.lookup(jndiName);
		} catch (NamingException e) {
			throw new IllegalArgumentException("Unable to look up the JMS connection factory '" + jndiName
					+ "' of the connector '" + this.endpoint.getId() + "'", e);
		} finally {
			closeQuietly(context);
		}

		if (!(value instanceof ConnectionFactory)) {
			throw new IllegalArgumentException(
					"The JNDI object '" + jndiName + "' is not a javax.jms.ConnectionFactory");
		}

		return (ConnectionFactory) value;
	}

	private ClassLoader classLoader() {
		ClassLoader context = Thread.currentThread().getContextClassLoader();

		return context != null ? context : JmsClientSettings.class.getClassLoader();
	}

	private static Object convert(Object value, Class<?> type) {
		String text = String.valueOf(value);

		if (type == String.class) {
			return text;
		}

		if (type == int.class || type == Integer.class) {
			return Integer.valueOf(text);
		}

		if (type == long.class || type == Long.class) {
			return Long.valueOf(text);
		}

		if (type == boolean.class || type == Boolean.class) {
			return Boolean.valueOf(text);
		}

		if (type == double.class || type == Double.class) {
			return Double.valueOf(text);
		}

		if (type.isInstance(value)) {
			return value;
		}

		throw new IllegalArgumentException("Unsupported property type " + type.getName());
	}

	private static void closeQuietly(Context context) {

		if (context == null) {
			return;
		}

		try {
			context.close();
		} catch (NamingException e) {
			// Nothing else to release
		}
	}
}
