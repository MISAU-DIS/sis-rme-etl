package org.openmrs.module.epts.etl.etl.processor;

import static org.junit.jupiter.api.Assertions.*;
import java.sql.Connection;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.conf.*;
import org.openmrs.module.epts.etl.conf.destination.EtlDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.ConnectorEndpoint;
import org.openmrs.module.epts.etl.connector.capability.ConnectorRecordWriter;
import org.openmrs.module.epts.etl.connector.capability.writer.*;
import org.openmrs.module.epts.etl.connector.jdbc.*;
import org.openmrs.module.epts.etl.utilities.db.conn.*;

class OnDemandChildWritersTest {
	@Test
	void registersEveryNestedDestinationOnTheBorrowedConnection() {
		ConnectorEndpoint endpoint = new JdbcConnectorEndpoint(new DBConnectionInfo());
		EtlDestinationConfiguration encounter = this.destination("encounter", endpoint);
		EtlDestinationConfiguration provider = this.destination("encounter_provider", endpoint);
		EtlDestinationConfiguration obs = this.destination("obs", endpoint);
		EtlItemConfiguration root = new EtlItemConfiguration();
		EtlChildItemConfiguration child;
		EtlChildItemConfiguration nested;
		List<EtlDestinationConfiguration> destinations;
		OpenConnection connection;
		ConnectorRecordWriter<?> current;
		ConnectorRecordWritersAggregator writers;

		root.setDestinations(Collections.singletonList(encounter));
		child = new EtlChildItemConfiguration();
		child.setDestinations(Collections.singletonList(provider));
		nested = new EtlChildItemConfiguration();
		nested.setDestinations(Collections.singletonList(obs));
		root.setChildItemConf(Collections.singletonList(child));
		child.setChildItemConf(Collections.singletonList(nested));
		destinations = new ArrayList<>();
		EtlLoadHelper.collectOnDemandDestinations(root, destinations,
				Collections.newSetFromMap(new IdentityHashMap<>()));
		assertEquals(3, destinations.size());
		connection = OpenConnectionTestFactory.create(new GenericTableConfiguration("owner"));
		current = ConnectorRecordWriterFactory.create(encounter.getResolvedResource(),
				encounter.requireJdbcTableDestination(), connection);
		writers = EtlLoadHelper.createOnDemandWriters(destinations, current);

		for (EtlDestinationConfiguration destination : destinations) {
			assertSame(connection, writers.get(destination).unwrap(Connection.class));
			assertSame(destination.getResolvedResource(), writers.get(destination).getResource());
		}
		assertEquals(3, writers.getAll().size());
	}

	@Test
	void doesNotBorrowConnectionForChildOnAnotherEndpoint() {
		EtlDestinationConfiguration root = this.destination("encounter",
				new JdbcConnectorEndpoint(new DBConnectionInfo()));
		EtlDestinationConfiguration child = this.destination("encounter_provider",
				new JdbcConnectorEndpoint(new DBConnectionInfo()));
		OpenConnection connection = OpenConnectionTestFactory.create(new GenericTableConfiguration("owner"));
		ConnectorRecordWriter<?> current = ConnectorRecordWriterFactory.create(root.getResolvedResource(),
				root.requireJdbcTableDestination(), connection);
		List<EtlDestinationConfiguration> destinations = Arrays.asList(root, child);

		assertFalse(EtlLoadHelper.canReuseOnDemandWriter(destinations, current));
		assertThrows(IllegalArgumentException.class, () -> EtlLoadHelper.createOnDemandWriters(destinations, current));
	}

	private EtlDestinationConfiguration destination(String name, ConnectorEndpoint endpoint) {
		EtlDestinationConfiguration destination = new EtlDestinationConfiguration();
		JdbcTableDestinationConfiguration table = new JdbcTableDestinationConfiguration(name);

		destination.setTableDataDestination(table);
		destination.setResolvedResource(new JdbcTableResource(table, EtlSide.DST, endpoint));
		return destination;
	}
}
