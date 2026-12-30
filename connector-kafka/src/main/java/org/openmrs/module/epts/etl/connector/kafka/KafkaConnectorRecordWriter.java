package org.openmrs.module.epts.etl.connector.kafka;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.openmrs.module.epts.etl.conf.interfaces.BaseConfiguration;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorWriteRequest;
import org.openmrs.module.epts.etl.connector.messaging.AbstractMessageConnectorRecordWriter;
import org.openmrs.module.epts.etl.connector.messaging.MessageConnectorWriteException;
import org.openmrs.module.epts.etl.connector.messaging.MessageOperation;
import org.openmrs.module.epts.etl.connector.messaging.OutgoingMessage;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.pojo.generic.EtlOperationResultHeader;

/**
 * Publishes records to the topic named by the resource. Each message carries
 * its operation in the header {@value #OPERATION_HEADER}; without envelope a
 * DELETE is published as a tombstone (a null value) and requires the resource
 * {@code keyField}. A write returns only after the broker confirmed every
 * message.
 */
public final class KafkaConnectorRecordWriter<T extends EtlDatabaseObject>
		extends AbstractMessageConnectorRecordWriter<T> {

	public static final String OPERATION_HEADER = "etl-operation";

	private final KafkaClientSettings settings;

	private final KafkaProducers producers;

	/** Taken from the shared producers on the first write. */
	private Producer<String, String> producer;

	KafkaConnectorRecordWriter(ConnectorResource resource, KafkaClientSettings settings, KafkaProducers producers) {
		super(resource, Collections.<String>emptySet());

		this.settings = settings;
		this.producers = producers;
	}

	@Override
	public EtlOperationResultHeader<EtlDatabaseObject> write(ConnectorWriteRequest<T> request) {
		List<OutgoingMessage> messages = this.encode(request);
		List<Future<RecordMetadata>> confirmations;
		long deadline;

		if (messages.isEmpty()) {
			return this.success(request);
		}

		confirmations = new ArrayList<>();

		try {

			if (this.producer == null) {
				this.producer = this.producers.get(this.settings);
			}

			for (OutgoingMessage message : messages) {
				confirmations.add(this.producer.send(this.toRecord(message)));
			}

			deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(this.settings.getConfirmationTimeoutMillis());

			for (Future<RecordMetadata> confirmation : confirmations) {
				confirmation.get(Math.max(1, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
			}

			return this.success(request);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();

			throw new MessageConnectorWriteException(
					"Kafka publication to " + this.getResource().getName() + " interrupted; delivery may be partial",
					e);
		} catch (TimeoutException e) {
			throw new MessageConnectorWriteException(
					"Kafka did not confirm the publication to " + this.getResource().getName() + " in "
							+ this.settings.getConfirmationTimeoutMillis() + " ms; delivery may be partial",
					e);
		} catch (ExecutionException | RuntimeException e) {
			throw new MessageConnectorWriteException(
					"Kafka publication to " + this.getResource().getName() + " failed; delivery may be partial",
					e instanceof ExecutionException ? e.getCause() : e);
		}
	}

	private ProducerRecord<String, String> toRecord(OutgoingMessage message) {
		ProducerRecord<String, String> record;
		String payload = message.getPayload();

		if (message.getOperation() == MessageOperation.DELETE && !this.getCodec().isEnvelope()) {

			if (message.getKey() == null) {
				throw new IllegalArgumentException(
						"A Kafka DELETE is published as a tombstone and requires the keyField " + "of the resource "
								+ this.getResource().getName());
			}

			payload = null;
		}

		record = new ProducerRecord<>(this.getResource().getName(), message.getKey(), payload);
		record.headers().add(OPERATION_HEADER, message.getOperation().name().getBytes(StandardCharsets.UTF_8));

		return record;
	}

	@Override
	public void finalizeCapability(BaseConfiguration openedFrom) {
		// The producer is shared by the writers of the connector and closed with the
		// provider
		this.markAsClosed();
	}

	@Override
	public <N> N unwrap(Class<N> type) {

		if (type != null && this.producer != null && type.isInstance(this.producer)) {
			return type.cast(this.producer);
		}

		throw new IllegalArgumentException(
				"Kafka writer cannot be unwrapped as " + (type == null ? "null" : type.getName()));
	}

}
