package org.openmrs.module.epts.etl.conf.datasource;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Collections;

import org.junit.jupiter.api.Test;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;
import org.openmrs.module.epts.etl.controller.conf.tablemapping.FieldsMapping;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;

class CsvRecordDataSourceConfigurationTest {

	@Test
	void shouldAcceptAFileAndJoinFieldsWithBothSides() {
		CsvRecordDataSourceConfiguration dataSource = this.dataSource("salary_parameter.csv");

		dataSource.setJoinFields(Collections.singletonList(this.joinField("id", "salary_scale_id")));

		assertDoesNotThrow(dataSource::validateDefinition);
	}

	@Test
	void shouldRejectMissingFileOrJoinFields() {
		CsvRecordDataSourceConfiguration withoutFile = this.dataSource(null);
		CsvRecordDataSourceConfiguration withoutJoin = this.dataSource("salary_parameter.csv");
		CsvRecordDataSourceConfiguration halfJoin = this.dataSource("salary_parameter.csv");

		withoutFile.setJoinFields(Collections.singletonList(this.joinField("id", "salary_scale_id")));
		halfJoin.setJoinFields(Collections.singletonList(this.joinField("id", null)));

		assertThrows(EtlConfException.class, withoutFile::validateDefinition);
		assertThrows(EtlConfException.class, withoutJoin::validateDefinition);
		assertThrows(EtlConfException.class, halfJoin::validateDefinition);
	}

	private CsvRecordDataSourceConfiguration dataSource(String fileName) {
		CsvRecordDataSourceConfiguration dataSource = new CsvRecordDataSourceConfiguration();
		ConnectorResourceConfiguration resource = new ConnectorResourceConfiguration();

		resource.setName(fileName);
		dataSource.setName("salary_parameter");
		dataSource.setResource(resource);

		return dataSource;
	}

	private FieldsMapping joinField(String srcField, String dstField) {
		FieldsMapping joinField = new FieldsMapping();

		joinField.setSrcField(srcField);
		joinField.setDstField(dstField);

		return joinField;
	}
}
