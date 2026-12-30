package org.openmrs.module.epts.etl.connector.kafka;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

import org.apache.kafka.clients.CommonClientConfigs;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.config.SaslConfigs;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.openmrs.module.epts.etl.connector.conf.ConnectorEndpointConfiguration;
import org.openmrs.module.epts.etl.connector.messaging.AbstractMessageConnectorRecordWriter;

/**
 * Kafka client settings of one KAFKA connector.
 * <p>
 * The connector {@code uri} holds the bootstrap servers. {@code userName} and
 * {@code password} authenticate with SASL ({@code securityProtocol} SASL_SSL
 * and {@code saslMechanism} SCRAM-SHA-512 by default). Other client settings go
 * in {@code clientProperties} (producer and consumer),
 * {@code producerProperties} and {@code consumerProperties}, using the Kafka
 * names. The settings that guarantee the delivery cannot be changed: the
 * producer waits for all in-sync replicas ({@code acks=all}) with idempotence,
 * and the consumer commits the offsets only after the batch was loaded.
 */
public final class KafkaClientSettings {

	public static final String PROPERTY_SECURITY_PROTOCOL = "securityProtocol";

	public static final String PROPERTY_SASL_MECHANISM = "saslMechanism";

	public static final String PROPERTY_GROUP_ID = "groupId";

	public static final String PROPERTY_POLL_TIMEOUT = "pollTimeoutMillis";

	public static final String PROPERTY_CONFIRMATION_TIMEOUT = "confirmationTimeoutMillis";

	public static final String PROPERTY_CLIENT_PROPERTIES = "clientProperties";

	public static final String PROPERTY_PRODUCER_PROPERTIES = "producerProperties";

	public static final String PROPERTY_CONSUMER_PROPERTIES = "consumerProperties";

	public static final Set<String> ENDPOINT_PROPERTIES = Collections
			.unmodifiableSet(new HashSet<>(Arrays.asList(PROPERTY_SECURITY_PROTOCOL, PROPERTY_SASL_MECHANISM,
					PROPERTY_GROUP_ID, PROPERTY_POLL_TIMEOUT, PROPERTY_CONFIRMATION_TIMEOUT, PROPERTY_CLIENT_PROPERTIES,
					PROPERTY_PRODUCER_PROPERTIES, PROPERTY_CONSUMER_PROPERTIES)));

	public static final long DEFAULT_POLL_TIMEOUT = 1000;

	public static final long DEFAULT_CONFIRMATION_TIMEOUT = 120000;

	private static final Set<String> MANAGED_PROPERTIES = Collections.unmodifiableSet(
			new HashSet<>(Arrays.asList(CommonClientConfigs.BOOTSTRAP_SERVERS_CONFIG, SaslConfigs.SASL_JAAS_CONFIG,
					ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG,
					ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG,
					ConsumerConfig.GROUP_ID_CONFIG, ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG)));

	private final ConnectorEndpointConfiguration endpoint;

	private final long pollTimeoutMillis;

	private final long confirmationTimeoutMillis;

	public KafkaClientSettings(ConnectorEndpointConfiguration endpoint) {

		if (endpoint == null) {
			throw new IllegalArgumentException("endpoint cannot be null");
		}

		AbstractMessageConnectorRecordWriter.validateEndpointProperties(endpoint, ENDPOINT_PROPERTIES);

		if (endpoint.getUri() == null || endpoint.getUri().trim().isEmpty()) {
			throw new IllegalArgumentException(
					"The KAFKA connector '" + endpoint.getId() + "' requires the bootstrap servers in uri");
		}

		this.endpoint = endpoint;
		this.pollTimeoutMillis = AbstractMessageConnectorRecordWriter.longProperty(endpoint, PROPERTY_POLL_TIMEOUT,
				DEFAULT_POLL_TIMEOUT);
		this.confirmationTimeoutMillis = AbstractMessageConnectorRecordWriter.longProperty(endpoint,
				PROPERTY_CONFIRMATION_TIMEOUT, DEFAULT_CONFIRMATION_TIMEOUT);

		// Fails early on unknown or managed client properties
		this.producerProperties();
		this.commonProperties(PROPERTY_CONSUMER_PROPERTIES, ConsumerConfig.configNames());
	}

	public ConnectorEndpointConfiguration getEndpoint() {
		return this.endpoint;
	}

	public long getPollTimeoutMillis() {
		return this.pollTimeoutMillis;
	}

	public long getConfirmationTimeoutMillis() {
		return this.confirmationTimeoutMillis;
	}

	/**
	 * @return the consumer group configured on the connector; null when it is not
	 *         configured
	 */
	public String getGroupId() {
		Object groupId = this.endpoint.getProperty(PROPERTY_GROUP_ID);

		return groupId == null || String.valueOf(groupId).trim().isEmpty() ? null : String.valueOf(groupId).trim();
	}

	public Properties producerProperties() {
		Properties properties = this.commonProperties(PROPERTY_PRODUCER_PROPERTIES, ProducerConfig.configNames());

		this.require(properties, ProducerConfig.ACKS_CONFIG, "all");
		this.require(properties, ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, "true");

		if (properties.containsKey(ProducerConfig.TRANSACTIONAL_ID_CONFIG)) {
			throw new IllegalArgumentException("Kafka transactions are not supported by the connector '"
					+ this.endpoint.getId() + "'; remove transactional.id");
		}

		properties.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
		properties.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());

		if (!properties.containsKey(ProducerConfig.MAX_BLOCK_MS_CONFIG)) {
			properties.put(ProducerConfig.MAX_BLOCK_MS_CONFIG, String.valueOf(this.confirmationTimeoutMillis));
		}

		return properties;
	}

	/**
	 * @param groupId         the consumer group
	 * @param autoOffsetReset where a group without committed offsets starts:
	 *                        earliest or latest
	 */
	public Properties consumerProperties(String groupId, String autoOffsetReset) {
		Properties properties = this.commonProperties(PROPERTY_CONSUMER_PROPERTIES, ConsumerConfig.configNames());

		properties.put(ConsumerConfig.GROUP_ID_CONFIG, groupId);
		properties.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "false");
		properties.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
		properties.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());

		if (autoOffsetReset != null) {
			this.require(properties, ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, autoOffsetReset);
		}

		if (!properties.containsKey(ConsumerConfig.ISOLATION_LEVEL_CONFIG)) {
			properties.put(ConsumerConfig.ISOLATION_LEVEL_CONFIG, "read_committed");
		}

		return properties;
	}

	private Properties commonProperties(String specificProperty, Set<String> knownNames) {
		Properties properties = new Properties();
		String protocol;

		this.copy(PROPERTY_CLIENT_PROPERTIES, knownNames, properties, true);
		this.copy(specificProperty, knownNames, properties, false);

		properties.put(CommonClientConfigs.BOOTSTRAP_SERVERS_CONFIG, this.endpoint.getUri().trim());

		protocol = this.stringProperty(PROPERTY_SECURITY_PROTOCOL);

		if (this.endpoint.getUserName() != null && !this.endpoint.getUserName().trim().isEmpty()) {
			String mechanism = this.stringProperty(PROPERTY_SASL_MECHANISM);

			mechanism = mechanism == null ? "SCRAM-SHA-512" : mechanism;
			protocol = protocol == null ? "SASL_SSL" : protocol;

			if (!protocol.startsWith("SASL_")) {
				throw new IllegalArgumentException("The KAFKA connector '" + this.endpoint.getId()
						+ "' has userName, so its securityProtocol must be SASL_SSL or SASL_PLAINTEXT");
			}

			properties.put(SaslConfigs.SASL_MECHANISM, mechanism);
			properties.put(SaslConfigs.SASL_JAAS_CONFIG, jaasConfig(mechanism, this.endpoint.getUserName(),
					this.endpoint.getPassword() == null ? "" : this.endpoint.getPassword()));
		} else if (this.stringProperty(PROPERTY_SASL_MECHANISM) != null) {
			throw new IllegalArgumentException("The KAFKA connector '" + this.endpoint.getId()
					+ "' has saslMechanism but no userName and password");
		}

		if (protocol != null) {
			properties.put(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG, protocol);
		}

		return properties;
	}

	private void copy(String property, Set<String> knownNames, Properties target, boolean lenient) {
		Map<String, Object> options = AbstractMessageConnectorRecordWriter.mapProperty(this.endpoint, property);

		for (Map.Entry<String, Object> option : options.entrySet()) {

			if (MANAGED_PROPERTIES.contains(option.getKey())) {
				throw new IllegalArgumentException(
						"The Kafka property '" + option.getKey() + "' is managed by the connector '"
								+ this.endpoint.getId() + "' and cannot be set in " + property);
			}

			if (!knownNames.contains(option.getKey())) {

				// clientProperties apply to both clients: a name known by only one of them is
				// skipped for the other
				if (lenient && (ProducerConfig.configNames().contains(option.getKey())
						|| ConsumerConfig.configNames().contains(option.getKey()))) {
					continue;
				}

				throw new IllegalArgumentException("Unknown Kafka property '" + option.getKey() + "' in " + property
						+ " of the connector '" + this.endpoint.getId() + "'");
			}

			if (option.getValue() != null) {
				target.put(option.getKey(), String.valueOf(option.getValue()));
			}
		}
	}

	private void require(Properties properties, String key, String value) {

		if (properties.containsKey(key) && !value.equalsIgnoreCase(properties.getProperty(key))) {
			throw new IllegalArgumentException("The connector '" + this.endpoint.getId() + "' requires " + key + "="
					+ value + "; found " + properties.getProperty(key));
		}

		properties.put(key, value);
	}

	private String stringProperty(String name) {
		Object value = this.endpoint.getProperty(name);

		return value == null || String.valueOf(value).trim().isEmpty() ? null : String.valueOf(value).trim();
	}

	static String jaasConfig(String mechanism, String userName, String password) {
		String module;

		if ("PLAIN".equalsIgnoreCase(mechanism)) {
			module = "org.apache.kafka.common.security.plain.PlainLoginModule";
		} else if (mechanism.toUpperCase().startsWith("SCRAM-")) {
			module = "org.apache.kafka.common.security.scram.ScramLoginModule";
		} else {
			throw new IllegalArgumentException("Unsupported saslMechanism '" + mechanism
					+ "' for userName/password; use PLAIN, SCRAM-SHA-256 or SCRAM-SHA-512");
		}

		return module + " required username=\"" + escape(userName) + "\" password=\"" + escape(password) + "\";";
	}

	private static String escape(String value) {
		return value.replace("\\", "\\\\").replace("\"", "\\\"");
	}
}
