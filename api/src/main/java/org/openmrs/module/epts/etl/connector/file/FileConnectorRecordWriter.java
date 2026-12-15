package org.openmrs.module.epts.etl.connector.file;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.List;
import java.util.Map;

import org.openmrs.module.epts.etl.conf.interfaces.BaseConfiguration;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.capability.writer.AbstractConnectorRecordWriter;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorWriteMode;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorWriteRequest;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.pojo.generic.EtlOperationResultHeader;
import org.openmrs.module.epts.etl.utilities.ObjectMapperProvider;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

/** Appends one JSON object per line to a file destination resource. */
/**
 * Writes the records of a FILE destination. A resource named {@code *.sql}, or
 * with the property {@code format: "sql"}, receives SQL INSERT statements (a
 * dump); any other resource receives one JSON document per line.
 */
public final class FileConnectorRecordWriter<T extends EtlDatabaseObject> extends AbstractConnectorRecordWriter<T> {

	public static final String SQL_FORMAT = "sql";

	private static final String TABLE_NAME_PROPERTY = "tableName";

	private final ConnectorResource resource;
	private final Path path;
	private final boolean sqlDump;
	private final ObjectMapper mapper = new ObjectMapperProvider().getContext(EtlDatabaseObject.class).copy()
			.disable(SerializationFeature.INDENT_OUTPUT);

	public FileConnectorRecordWriter(ConnectorResource resource) {
		this.resource = resource;
		this.path = FileConnectorPathResolver.resolve(resource);
		this.sqlDump = FileConnectorRecordWriter.isSqlDump(resource.unwrap(ConnectorResourceConfiguration.class));
	}

	@Override
	public ConnectorResource getResource() {
		return this.resource;
	}

	@Override
	public EtlOperationResultHeader<EtlDatabaseObject> write(ConnectorWriteRequest<T> request) throws DBException {

		if (request == null) {
			throw new IllegalArgumentException("request cannot be null");
		}

		if (request.getMode() != ConnectorWriteMode.INSERT) {
			throw new UnsupportedOperationException("FILE connector only supports INSERT requests");
		}

		try {
			Path parent = this.path.getParent();

			if (parent != null) {
				Files.createDirectories(parent);
			}

			try (BufferedWriter output = Files.newBufferedWriter(this.path, StandardCharsets.UTF_8,
					StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.APPEND)) {

				if (this.sqlDump) {
					this.writeSqlDump(output, request.getRecords());
				} else {

					for (T record : request.getRecords()) {
						output.write(this.mapper.writeValueAsString(this.toDocument(record)));
						output.newLine();
					}
				}
			}

			return this.result(request.getRecords());
		} catch (IOException e) {
			throw new FileConnectorWriteException("Unable to write destination resource " + this.path, e);
		}
	}

	private void writeSqlDump(BufferedWriter output, List<T> records) throws IOException {
		String tableName;

		if (records.isEmpty()) {
			return;
		}

		tableName = FileConnectorRecordWriter.dumpTableName(this.resource.unwrap(ConnectorResourceConfiguration.class));

		for (T record : records) {
			output.write(FileConnectorRecordWriter.insertStatement(tableName, record));
			output.newLine();
		}
	}

	private Map<String, Object> toDocument(T record) {
		Map<String, Object> document = new LinkedHashMap<>();

		if (record == null || record.getFields() == null) {
			return document;
		}

		for (Field field : record.getFields()) {

			if (field != null && field.getName() != null) {
				document.put(field.getName(), field.getValue());
			}
		}

		return document;
	}

	private EtlOperationResultHeader<EtlDatabaseObject> result(List<T> records) {
		EtlOperationResultHeader<EtlDatabaseObject> result = new EtlOperationResultHeader<>(
				new org.openmrs.module.epts.etl.engine.record_intervals_manager.IntervalExtremeRecord());

		for (T record : records) {
			result.addToRecordsWithNoError(record);
		}

		return result;
	}

	@Override
	public <N> N unwrap(Class<N> nativeType) {

		if (nativeType != null && nativeType.isInstance(this.path)) {
			return nativeType.cast(this.path);
		}

		throw new IllegalArgumentException(
				"FILE writer cannot be unwrapped as " + (nativeType == null ? "null" : nativeType.getName()));
	}

	@Override
	public void finalizeCapability(BaseConfiguration openedFrom) {
	}

	@Override
	public void markAsSuccessifullyTerminected() {
	}

	/**
	 * Tells if a FILE resource receives a SQL dump: its {@code format} property is
	 * {@code sql} or, without a format, its name ends with {@code .sql}.
	 *
	 * @param configuration the resource configuration
	 * @return true if the resource receives SQL INSERT statements
	 */
	public static boolean isSqlDump(ConnectorResourceConfiguration configuration) {
		Object format;
		String name;

		if (configuration == null) {
			return false;
		}

		format = configuration.getProperties().get("format");

		if (format != null) {
			return FileConnectorRecordWriter.SQL_FORMAT.equalsIgnoreCase(String.valueOf(format).trim());
		}

		name = configuration.getName();

		return name != null && name.toLowerCase(Locale.ROOT).endsWith("." + FileConnectorRecordWriter.SQL_FORMAT);
	}

	/**
	 * The table of the INSERT statements of a SQL dump: the {@code tableName}
	 * property of the resource or, without it, the resource name without its
	 * extension.
	 */
	static String dumpTableName(ConnectorResourceConfiguration configuration) {
		Object tableName = configuration.getProperties().get(FileConnectorRecordWriter.TABLE_NAME_PROPERTY);
		String name;
		int dot;

		if (tableName != null && !String.valueOf(tableName).trim().isEmpty()) {
			return String.valueOf(tableName).trim();
		}

		name = Paths.get(configuration.getName()).getFileName().toString();
		dot = name.lastIndexOf('.');

		return dot > 0 ? name.substring(0, dot) : name;
	}

	static String insertStatement(String tableName, EtlDatabaseObject record) {
		List<String> columns;
		List<String> values;

		columns = new ArrayList<>();
		values = new ArrayList<>();

		if (record != null && record.getFields() != null) {

			for (Field field : record.getFields()) {

				if (field != null && field.getName() != null) {
					columns.add(field.getName());
					values.add(FileConnectorRecordWriter.sqlLiteral(field.getValue()));
				}
			}
		}

		return "INSERT INTO " + tableName + " (" + String.join(", ", columns) + ") VALUES (" + String.join(", ", values)
				+ ");";
	}

	static String sqlLiteral(Object value) {
		StringBuilder hex;

		if (value == null) {
			return "NULL";
		}

		if (value instanceof Number) {
			return String.valueOf(value);
		}

		if (value instanceof Boolean) {
			return ((Boolean) value) ? "1" : "0";
		}

		if (value instanceof java.sql.Date) {
			return "'" + new SimpleDateFormat("yyyy-MM-dd").format((java.util.Date) value) + "'";
		}

		if (value instanceof java.util.Date) {
			return "'" + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format((java.util.Date) value) + "'";
		}

		if (value instanceof byte[]) {
			hex = new StringBuilder("X'");

			for (byte b : (byte[]) value) {
				hex.append(String.format("%02X", b));
			}

			return hex.append("'").toString();
		}

		return "'" + String.valueOf(value).replace("\\", "\\\\").replace("'", "''") + "'";
	}
}
