package org.openmrs.module.epts.etl.connector.messaging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.ConnectorReadRequest;
import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;

class MessageStreamRecordReaderTest {

	private final List<String> events = new ArrayList<>();

	@Test
	void acknowledgesASuccessfulBatchWhenFinalized() throws Exception {
		MessageStreamSession<EtlDatabaseObject> session = this.session(1);
		MessageStreamRecordReader<EtlDatabaseObject> reader = new MessageStreamRecordReader<>(session, null);

		assertEquals(1, reader.read(new ConnectorReadRequest<>(null, null, null, false)).size());
		reader.markAsSuccessifullyTerminected();
		reader.finalizeCapability(null);
		reader.finalizeCapability(null);

		assertEquals(Collections.singletonList("ack"), this.events);
	}

	@Test
	void rejectsABatchThatWasNotMarkedAsSuccessful() throws Exception {
		MessageStreamSession<EtlDatabaseObject> session = this.session(2);
		MessageStreamRecordReader<EtlDatabaseObject> reader = new MessageStreamRecordReader<>(session, null);

		reader.read(new ConnectorReadRequest<>(null, null, null, false));
		reader.finalizeCapability(null);

		assertEquals(Collections.singletonList("reject"), this.events);
	}

	@Test
	void pollsOnlyOncePerBatch() throws Exception {
		MessageStreamRecordReader<EtlDatabaseObject> reader = new MessageStreamRecordReader<>(this.session(1), null);

		reader.read(new ConnectorReadRequest<>(null, null, null, false));

		assertThrows(IllegalStateException.class,
				() -> reader.read(new ConnectorReadRequest<>(null, null, null, false)));
	}

	@Test
	void closesTheSessionOnce() throws Exception {
		MessageStreamSession<EtlDatabaseObject> session = this.session(1);

		session.close();
		session.close();

		assertEquals(Collections.singletonList("close"), this.events);
		assertTrue(session.isClosed());
		assertThrows(IllegalStateException.class, session::poll);
	}

	private MessageStreamSession<EtlDatabaseObject> session(int records) {
		ConnectorMessageReader<EtlDatabaseObject> reader = new ConnectorMessageReader<EtlDatabaseObject>() {

			@Override
			public ConnectorDeliveryBatch<EtlDatabaseObject> poll(int maxRecords, long timeoutMillis) {
				List<EtlDatabaseObject> batch = new ArrayList<>();

				for (int i = 0; i < Math.min(records, maxRecords); i++) {
					batch.add(MessageTestSupport.record("patient-" + i));
				}

				return new ConnectorDeliveryBatch<>(batch, new ConnectorAcknowledgement() {

					@Override
					public void acknowledge() {
						MessageStreamRecordReaderTest.this.events.add("ack");
					}

					@Override
					public void reject() {
						MessageStreamRecordReaderTest.this.events.add("reject");
					}
				});
			}

			@Override
			public void close() {
				MessageStreamRecordReaderTest.this.events.add("close");
			}
		};

		return new MessageStreamSession<>(
				MessageTestSupport.resource(ConnectorType.KAFKA, EtlSide.SRC, Collections.emptyMap()), reader, 10);
	}
}
