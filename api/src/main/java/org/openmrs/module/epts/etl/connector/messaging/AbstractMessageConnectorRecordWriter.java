package org.openmrs.module.epts.etl.connector.messaging;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.capability.writer.AbstractConnectorRecordWriter;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorWriteRequest;
import org.openmrs.module.epts.etl.connector.conf.ConnectorEndpointConfiguration;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.pojo.generic.EtlOperationResultHeader;

/**
 * Base of the message writers: validates the resource, encodes the records and
 * builds the result. A write returns only after the broker confirmed every
 * message of the batch.
 */
public abstract class AbstractMessageConnectorRecordWriter<T extends EtlDatabaseObject>
		extends AbstractConnectorRecordWriter<T> {

	private final ConnectorResource resource;

	private final ConnectorEndpointConfiguration endpoint;

	private final ConnectorResourceConfiguration configuration;

	private final MessageRecordCodec codec;

	private boolean closed;

	/**
	 * @param specificResourceProperties the resource properties understood by the
	 *                                   connector, besides
	 *                                   {@link MessageRecordCodec#COMMON_RESOURCE_PROPERTIES}
	 *                                   and
	 *                                   {@link MessageRecordCodec#DESTINATION_RESOURCE_PROPERTIES}
	 */
	protected AbstractMessageConnectorRecordWriter(ConnectorResource resource,
			Collection<String> specificResourceProperties) {

		if (resource == null) {
			throw new IllegalArgumentException("resource cannot be null");
		}

		if (resource.getName() == null || resource.getName().trim().isEmpty()) {
			throw new IllegalArgumentException("A message destination name is required");
		}

		this.resource = resource;
		this.endpoint = resource.getEndpoint().unwrap(ConnectorEndpointConfiguration.class);
		this.configuration = resource.unwrap(ConnectorResourceConfiguration.class);

		validateResourceProperties(this.configuration,
				union(MessageRecordCodec.DESTINATION_RESOURCE_PROPERTIES, specificResourceProperties));

		this.codec = MessageRecordCodec.forWriter(this.configuration);
	}

	@Override
	public ConnectorResource getResource() {
		return this.resource;
	}

	public ConnectorEndpointConfiguration getEndpoint() {
		return this.endpoint;
	}

	public ConnectorResourceConfiguration getConfiguration() {
		return this.configuration;
	}

	public MessageRecordCodec getCodec() {
		return this.codec;
	}

	public synchronized boolean isClosed() {
		return this.closed;
	}

	/**
	 * Marks the writer as closed.
	 *
	 * @return false when it was already closed
	 */
	protected synchronized boolean markAsClosed() {

		if (this.closed) {
			return false;
		}

		this.closed = true;

		return true;
	}

	protected List<OutgoingMessage> encode(ConnectorWriteRequest<T> request) {
		List<OutgoingMessage> messages;
		MessageOperation operation;

		if (this.isClosed()) {
			throw new IllegalStateException("The message writer of " + this.resource.getName() + " is closed");
		}

		if (request == null) {
			throw new IllegalArgumentException("request cannot be null");
		}

		operation = MessageOperation.of(request.getMode());
		messages = new ArrayList<>();

		for (T record : request.getRecords()) {
			messages.add(this.codec.encode(record, operation));
		}

		return messages;
	}

	protected EtlOperationResultHeader<EtlDatabaseObject> success(ConnectorWriteRequest<T> request) {
		EtlOperationResultHeader<EtlDatabaseObject> result = new EtlOperationResultHeader<>(
				new IntervalExtremeRecord());

		for (T record : request.getRecords()) {
			result.addToRecordsWithNoError(record);
		}

		return result;
	}

	@Override
	public void markAsSuccessifullyTerminected() {
		// Each write is confirmed by the broker before it returns
	}

	/**
	 * Fails when the resource has a property that neither the codec nor the
	 * connector understands.
	 */
	public static void validateResourceProperties(ConnectorResourceConfiguration configuration,
			Collection<String> specificProperties) {
		Set<String> allowed = new HashSet<>(MessageRecordCodec.COMMON_RESOURCE_PROPERTIES);

		if (specificProperties != null) {
			allowed.addAll(specificProperties);
		}

		for (String key : configuration.getProperties().keySet()) {

			if (!allowed.contains(key)) {
				throw new IllegalArgumentException("Unknown property '" + key + "' on the message resource '"
						+ configuration.getName() + "'. Allowed: " + new java.util.TreeSet<>(allowed));
			}
		}
	}

	/**
	 * @return the elements of both collections; either may be null
	 */
	public static Set<String> union(Collection<String> first, Collection<String> second) {
		Set<String> union = new HashSet<>();

		if (first != null) {
			union.addAll(first);
		}

		if (second != null) {
			union.addAll(second);
		}

		return union;
	}

	/**
	 * Fails when the endpoint has a property the connector does not understand.
	 */
	public static void validateEndpointProperties(ConnectorEndpointConfiguration endpoint, Collection<String> allowed) {

		for (String key : endpoint.getProperties().keySet()) {

			if (!allowed.contains(key)) {
				throw new IllegalArgumentException("Unknown property '" + key + "' on the " + endpoint.getType()
						+ " connector '" + endpoint.getId() + "'. Allowed: " + new java.util.TreeSet<>(allowed));
			}
		}
	}

	/**
	 * @return the endpoint property as a map; empty when it is missing
	 */
	@SuppressWarnings("unchecked")
	public static Map<String, Object> mapProperty(ConnectorEndpointConfiguration endpoint, String name) {
		Object value = endpoint.getProperty(name);

		if (value == null) {
			return Collections.emptyMap();
		}

		if (!(value instanceof Map)) {
			throw new IllegalArgumentException(
					"The property '" + name + "' of the connector '" + endpoint.getId() + "' must be an object");
		}

		return (Map<String, Object>) value;
	}

	/**
	 * @return the positive numeric endpoint property, or the default value when it
	 *         is missing
	 */
	public static long longProperty(ConnectorEndpointConfiguration endpoint, String name, long defaultValue) {
		Object value = endpoint.getProperty(name);
		long parsed;

		if (value == null || String.valueOf(value).trim().isEmpty()) {
			return defaultValue;
		}

		try {
			parsed = Long.parseLong(String.valueOf(value).trim());
		} catch (NumberFormatException e) {
			throw new IllegalArgumentException(
					"The property '" + name + "' of the connector '" + endpoint.getId() + "' must be a number", e);
		}

		if (parsed <= 0) {
			throw new IllegalArgumentException(
					"The property '" + name + "' of the connector '" + endpoint.getId() + "' must be positive");
		}

		return parsed;
	}
}
