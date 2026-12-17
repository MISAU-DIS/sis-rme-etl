package org.openmrs.module.epts.etl.connector.file;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.Charset;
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
import java.util.concurrent.ConcurrentHashMap;

import org.openmrs.module.epts.etl.conf.destination.CsvDestinationConfiguration;
import org.openmrs.module.epts.etl.conf.interfaces.BaseConfiguration;
import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.capability.writer.AbstractConnectorRecordWriter;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorWriteMode;
import org.openmrs.module.epts.etl.connector.capability.writer.ConnectorWriteRequest;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.pojo.generic.EtlOperationResultHeader;
import org.openmrs.module.epts.etl.utilities.ObjectMapperProvider;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

/**
 * Writes the records of a FILE destination. A resource named {@code *.sql}, or
 * with the property {@code format: "sql"}, receives SQL INSERT statements (a
 * dump). A resource named {@code *.csv}, with the property {@code format: "csv"}
 * or written through a {@code csvDataDestination}, receives CSV rows, with a
 * header line when the file is new or empty. Any other resource receives one
 * JSON document per line.
 */
public final class FileConnectorRecordWriter<T extends EtlDatabaseObject> extends AbstractConnectorRecordWriter<T> {

	public static final String SQL_FORMAT = "sql";

	public static final String CSV_FORMAT = "csv";

	private static final Map<Path, Object> CSV_FILE_LOCKS = new ConcurrentHashMap<>();

	private static final String TABLE_NAME_PROPERTY = "tableName";

	private final ConnectorResource resource;
	private final Path path;
	private final boolean sqlDump;
	private final CsvDestinationConfiguration csvConfiguration;
	private final ObjectMapper mapper = new ObjectMapperProvider().getContext(EtlDatabaseObject.class).copy()
			.disable(SerializationFeature.INDENT_OUTPUT);

	public FileConnectorRecordWriter(ConnectorResource resource) {
		this(resource, null);
	}

	/**
	 * @param resource         the destination resource
	 * @param csvConfiguration the CSV options of the destination; when null, a
	 *                         resource named {@code *.csv} or with the property
	 *                         {@code format: "csv"} is written with the default
	 *                         options
	 */
	public FileConnectorRecordWriter(ConnectorResource resource, CsvDestinationConfiguration csvConfiguration) {
		ConnectorResourceConfiguration configuration;

		configuration = resource.unwrap(ConnectorResourceConfiguration.class);

		this.resource = resource;
		this.path = FileConnectorPathResolver.resolve(resource);
		this.sqlDump = FileConnectorRecordWriter.isSqlDump(configuration);

		if (csvConfiguration != null) {
			this.csvConfiguration = csvConfiguration;
		} else if (!this.sqlDump && FileConnectorRecordWriter.isCsv(configuration)) {
			this.csvConfiguration = new CsvDestinationConfiguration();
		} else {
			this.csvConfiguration = null;
		}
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

			if (this.csvConfiguration != null) {
				this.writeCsv(request.getRecords());

				return this.result(request.getRecords());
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

	private void writeCsv(List<T> records) throws IOException {
		Charset charset;
		String delimiter;
		Character quote;
		Character escape;
		boolean header;

		if (records.isEmpty()) {
			return;
		}

		charset = FileConnectorRecordWriter.csvCharset(this.csvConfiguration);
		delimiter = FileConnectorRecordWriter.csvCharacter(this.csvConfiguration.getDelimiter(), ",", "delimiter")
				.toString();
		quote = FileConnectorRecordWriter.csvCharacter(this.csvConfiguration.getQuote(), "\"", "quote");
		escape = FileConnectorRecordWriter.csvCharacter(this.csvConfiguration.getEscape(), null, "escape");

		synchronized (FileConnectorRecordWriter.CSV_FILE_LOCKS.computeIfAbsent(this.path, p -> new Object())) {
			header = this.csvConfiguration.getHasHeader() == null || this.csvConfiguration.getHasHeader();
			header = header && (!Files.exists(this.path) || Files.size(this.path) == 0);

			try (BufferedWriter output = Files.newBufferedWriter(this.path, charset, StandardOpenOption.CREATE,
					StandardOpenOption.WRITE, StandardOpenOption.APPEND)) {

				if (header) {
					List<String> names;

					names = new ArrayList<>();

					for (Field field : FileConnectorRecordWriter.recordFields(records.get(0))) {
						names.add(FileConnectorRecordWriter.csvValue(field.getName(), delimiter, quote, escape));
					}

					output.write(String.join(delimiter, names));
					output.newLine();
				}

				for (T record : records) {
					List<String> values;

					values = new ArrayList<>();

					for (Field field : FileConnectorRecordWriter.recordFields(record)) {
						values.add(FileConnectorRecordWriter.csvValue(FileConnectorRecordWriter.csvFieldValue(field),
								delimiter, quote, escape));
					}

					output.write(String.join(delimiter, values));
					output.newLine();
				}
			}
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
	 * Tells if a FILE resource receives CSV rows: its {@code format} property is
	 * {@code csv} or, without a format, its name ends with {@code .csv}.
	 *
	 * @param configuration the resource configuration
	 * @return true if the resource receives CSV rows
	 */
	public static boolean isCsv(ConnectorResourceConfiguration configuration) {
		Object format;
		String name;

		if (configuration == null) {
			return false;
		}

		format = configuration.getProperties().get("format");

		if (format != null) {
			return FileConnectorRecordWriter.CSV_FORMAT.equalsIgnoreCase(String.valueOf(format).trim());
		}

		name = configuration.getName();

		return name != null && name.toLowerCase(Locale.ROOT).endsWith("." + FileConnectorRecordWriter.CSV_FORMAT);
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
	private static List<Field> recordFields(EtlDatabaseObject record) {
		List<Field> fields;

		fields = new ArrayList<>();

		if (record != null && record.getFields() != null) {

			for (Field field : record.getFields()) {

				if (field != null && field.getName() != null) {
					fields.add(field);
				}
			}
		}

		return fields;
	}

	/**
	 * The value of a field as written in a CSV row: a date of a field declared
	 * with {@code dataType: "date"} loses its time.
	 */
	private static Object csvFieldValue(Field field) {

		if (field.getValue() instanceof java.util.Date && "date".equalsIgnoreCase(field.getDataType())) {
			return new java.sql.Date(((java.util.Date) field.getValue()).getTime());
		}

		return field.getValue();
	}

	private static Charset csvCharset(CsvDestinationConfiguration configuration) {

		if (configuration.getCharset() == null || configuration.getCharset().trim().isEmpty()) {
			return StandardCharsets.UTF_8;
		}

		try {
			return Charset.forName(configuration.getCharset().trim());
		} catch (RuntimeException e) {
			throw new EtlConfException("Unsupported CSV charset '" + configuration.getCharset() + "'", e);
		}
	}

	private static Character csvCharacter(String value, String defaultValue, String property) {
		String effective;

		effective = value == null || value.isEmpty() ? defaultValue : value;

		if (effective == null) {
			return null;
		}

		if (effective.length() != 1) {
			throw new EtlConfException("CSV " + property + " must contain exactly one character");
		}

		return effective.charAt(0);
	}

	/**
	 * Formats one CSV value. Dates use {@code yyyy-MM-dd} or
	 * {@code yyyy-MM-dd HH:mm:ss}; a value holding the delimiter, the quote, the
	 * escape character or a line break is quoted, with the quote doubled and the
	 * escape character escaped.
	 */
	static String csvValue(Object value, String delimiter, Character quote, Character escape) {
		String text;
		boolean mustQuote;
		StringBuilder quoted;

		if (value == null) {
			return "";
		}

		if (value instanceof java.sql.Date) {
			text = new SimpleDateFormat("yyyy-MM-dd").format((java.util.Date) value);
		} else if (value instanceof java.util.Date) {
			text = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format((java.util.Date) value);
		} else if (value instanceof byte[]) {
			text = new String((byte[]) value, StandardCharsets.UTF_8);
		} else {
			text = String.valueOf(value);
		}

		mustQuote = text.contains(delimiter) || text.indexOf('\n') >= 0 || text.indexOf('\r') >= 0
				|| (quote != null && text.indexOf(quote) >= 0) || (escape != null && text.indexOf(escape) >= 0);

		if (!mustQuote || quote == null) {
			return text;
		}

		quoted = new StringBuilder();
		quoted.append(quote);

		for (char character : text.toCharArray()) {

			if (character == quote) {
				quoted.append(quote);
			} else if (escape != null && character == escape) {
				quoted.append(escape);
			}

			quoted.append(character);
		}

		return quoted.append(quote).toString();
	}
}
