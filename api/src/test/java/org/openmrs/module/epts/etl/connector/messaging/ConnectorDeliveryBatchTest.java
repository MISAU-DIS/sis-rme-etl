package org.openmrs.module.epts.etl.connector.messaging;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.model.pojo.generic.GenericDatabaseObject;

class ConnectorDeliveryBatchTest {

	@Test
	void completionIsExclusiveAndIdempotent() throws Exception {
		int[] calls = { 0, 0 };
		ConnectorAcknowledgement ack = new ConnectorAcknowledgement() {

			@Override
			public void acknowledge() {
				calls[0]++;
			}

			@Override
			public void reject() {
				calls[1]++;
			}
		};
		List<GenericDatabaseObject> records = new ArrayList<>();
		ConnectorDeliveryBatch<GenericDatabaseObject> batch = new ConnectorDeliveryBatch<>(records, ack);
		ConnectorDeliveryBatch<GenericDatabaseObject> rejected;

		records.add(MessageTestSupport.record("patient-1"));

		assertTrue(batch.getRecords().isEmpty());
		batch.acknowledge();
		batch.acknowledge();
		assertEquals(1, calls[0]);
		assertThrows(IllegalStateException.class, batch::reject);

		rejected = new ConnectorDeliveryBatch<>(records, ack);
		rejected.reject();
		rejected.reject();
		assertEquals(1, calls[1]);
		assertThrows(IllegalStateException.class, rejected::acknowledge);
	}

	@Test
	void failedConfirmationStaysUnknown() {
		ConnectorDeliveryBatch<GenericDatabaseObject> batch = new ConnectorDeliveryBatch<>(new ArrayList<>(),
				new ConnectorAcknowledgement() {

					@Override
					public void acknowledge() {
						throw new IllegalStateException("connection lost");
					}

					@Override
					public void reject() {
						fail("must not reject an uncertain confirmation");
					}
				});

		assertThrows(IllegalStateException.class, batch::acknowledge);
		assertEquals(ConnectorDeliveryBatch.State.UNKNOWN, batch.getState());
		assertThrows(IllegalStateException.class, batch::reject);
	}
}
