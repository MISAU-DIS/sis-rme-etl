package org.openmrs.module.epts.etl.connector.console;

import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;

import org.openmrs.module.epts.etl.conf.interfaces.BaseConfiguration;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.capability.writer.AbstractConnectorRecordWriter;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorWriteMode;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorWriteRequest;
import org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.pojo.generic.EtlOperationResultHeader;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

/**
 * Writes the records of a CONSOLE destination to the standard output: for each
 * batch, a table with the name of the resource, a header with the field names
 * and one line per record, with the values separated by tabs.
 */
public final class ConsoleConnectorRecordWriter<T extends EtlDatabaseObject> extends AbstractConnectorRecordWriter<T> {

	private static final String SEPARATOR = "\t";

	private static final String NULL_VALUE = "NULL";

	private final ConnectorResource resource;

	private final PrintStream output;

	public ConsoleConnectorRecordWriter(ConnectorResource resource) {
		this(resource, System.out);
	}

	ConsoleConnectorRecordWriter(ConnectorResource resource, PrintStream output) {
		this.resource = resource;
		this.output = output;
	}

	@Override
	public ConnectorResource getResource() {
		return this.resource;
	}

	@Override
	public EtlOperationResultHeader<EtlDatabaseObject> write(ConnectorWriteRequest<T> request) throws DBException {
		EtlOperationResultHeader<EtlDatabaseObject> result;

		if (request == null) {
			throw new IllegalArgumentException("request cannot be null");
		}

		if (request.getMode() != ConnectorWriteMode.INSERT) {
			throw new UnsupportedOperationException("CONSOLE connector only supports INSERT requests");
		}

		result = new EtlOperationResultHeader<>(new IntervalExtremeRecord());

		if (request.getRecords().isEmpty()) {
			return result;
		}

		synchronized (this.output) {
			this.output.println(this.format(request.getRecords()));
			this.output.flush();
		}

		for (T record : request.getRecords()) {
			result.addToRecordsWithNoError(record);
		}

		return result;
	}

	String format(List<T> records) {
		StringBuilder text;
		String header;
		String separator;

		text = new StringBuilder();
		header = String.join(ConsoleConnectorRecordWriter.SEPARATOR,
				ConsoleConnectorRecordWriter.fieldNames(records.get(0)));
		separator = ConsoleConnectorRecordWriter.line(Math.max(header.length(), this.resource.getName().length()));

		text.append(separator).append(System.lineSeparator());
		text.append(this.resource.getName()).append(System.lineSeparator());
		text.append(separator).append(System.lineSeparator());
		text.append(header).append(System.lineSeparator());

		for (T record : records) {
			text.append(
					String.join(ConsoleConnectorRecordWriter.SEPARATOR, ConsoleConnectorRecordWriter.values(record)))
					.append(System.lineSeparator());
		}

		text.append(separator);

		return text.toString();
	}

	@Override
	public <N> N unwrap(Class<N> nativeType) {

		if (nativeType != null && nativeType.isInstance(this.output)) {
			return nativeType.cast(this.output);
		}

		throw new IllegalArgumentException(
				"CONSOLE writer cannot be unwrapped as " + (nativeType == null ? "null" : nativeType.getName()));
	}

	@Override
	public void finalizeCapability(BaseConfiguration openedFrom) {
	}

	@Override
	public void markAsSuccessifullyTerminected() {
	}

	private static List<String> fieldNames(EtlDatabaseObject record) {
		List<String> names = new ArrayList<>();

		if (record.getFields() != null) {

			for (Field field : record.getFields()) {

				if (field != null && field.getName() != null) {
					names.add(field.getName());
				}
			}
		}

		return names;
	}

	private static List<String> values(EtlDatabaseObject record) {
		List<String> values = new ArrayList<>();

		if (record.getFields() != null) {

			for (Field field : record.getFields()) {

				if (field != null && field.getName() != null) {
					values.add(field.getValue() == null ? ConsoleConnectorRecordWriter.NULL_VALUE
							: String.valueOf(field.getValue()));
				}
			}
		}

		return values;
	}

	private static String line(int length) {
		StringBuilder line = new StringBuilder();

		for (int i = 0; i < Math.max(length, 1); i++) {
			line.append('#');
		}

		return line.toString();
	}
}
