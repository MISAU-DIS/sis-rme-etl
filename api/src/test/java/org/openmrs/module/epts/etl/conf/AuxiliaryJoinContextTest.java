package org.openmrs.module.epts.etl.conf;

import static org.junit.jupiter.api.Assertions.*;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.conf.datasource.*;
import org.openmrs.module.epts.etl.conf.interfaces.*;
import org.openmrs.module.epts.etl.conf.types.EtlSide;
import org.openmrs.module.epts.etl.connector.jdbc.JdbcTableResource;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.db.conn.*;

class AuxiliaryJoinContextTest {
	@Test
	void shouldBindAuxiliaryAndNestedJoinBeforeSchemaAndMetadataLoading() throws Exception {
		this.verifyContext(EtlSide.SRC);
	}

	@Test
	void shouldInheritTheOwningSideInsteadOfHardCodingSource() throws Exception {
		this.verifyContext(EtlSide.DST);
	}

	private void verifyContext(EtlSide side) throws Exception {
		EtlConfiguration conf = new EtlConfiguration();
		JdbcTablePrimaryDataSourceConfiguration source = new JdbcTablePrimaryDataSourceConfiguration() {
			@Override
			public EtlConfiguration getRelatedEtlConf() {
				return conf;
			}

			@Override
			public OpenConnection openConnection(BaseConfiguration owner) {
				return connection(owner);
			}

			@Override
			public TableConfiguration findFullConfiguredConfInAllRelatedTable(String name, List<Integer> visited) {
				return null;
			}
		};
		InnerAuxExtractTable inner;

		source.setTableName("person");
		source.setEtlSide(side);
		source.setResolvedResource(new JdbcTableResource(source, side, new DBConnectionInfo()));
		boolean[] loaded = new boolean[2];
		AuxExtractTable patient = new AuxExtractTable() {
			@Override
			public void tryToLoadSchemaInfo(EtlDatabaseObject schema, Connection conn) {
				context(this, source);
			}

			@Override
			public void fullLoad(Connection conn) {
				context(this, source);
				loaded[0] = true;
			}

			@Override
			public OpenConnection openConnection(BaseConfiguration owner) {
				return connection(owner);
			}

			@Override
			public TableConfiguration findFullConfiguredConfInAllRelatedTable(String name, List<Integer> visited) {
				return null;
			}

			@Override
			public void loadJoinElements(EtlDatabaseObject schema, DataSourceSide side, Connection conn) {
				context(this, source);
			}
		};
		patient.setTableName("patient");
		patient.setTableAlias("missing_patient_src_ds");
		inner = new InnerAuxExtractTable() {
			@Override
			public void tryToLoadSchemaInfo(EtlDatabaseObject schema, Connection conn) {
				context(this, patient);
			}

			@Override
			public void fullLoad(Connection conn) {
				context(this, patient);
				loaded[1] = true;
			}

			@Override
			public void loadJoinElements(EtlDatabaseObject schema, DataSourceSide side, Connection conn) {
				context(this, patient);
			}
		};
		inner.setTableName("patient_identifier");
		inner.setTableAlias("identifier_aux");
		patient.setAuxExtractTable(Collections.singletonList(inner));
		source.setAuxExtractTable(Collections.singletonList(patient));
		source.tryToLoadAuxExtraJoinTable(null, null);
		assertTrue(loaded[0]);
		assertTrue(loaded[1]);
	}

	private static void context(JoinableEntity auxiliary, MainJoiningEntity parent) {
		assertEquals(parent.requireEtlSide(), auxiliary.requireEtlSide());
		assertSame(parent, auxiliary.getMainExtractTable());
		assertSame(parent.getResolvedResource(), auxiliary.getResolvedResource());
		assertSame(parent.getRelatedEtlConf(), auxiliary.getRelatedEtlConf());
	}

	private static OpenConnection connection(BaseConfiguration owner) {
		return new RecordingConnection(owner, "auxiliary", new ArrayList<>(), new RecordingConnection.State());
	}
}
