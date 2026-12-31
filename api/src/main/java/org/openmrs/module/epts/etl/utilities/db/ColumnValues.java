package org.openmrs.module.epts.etl.utilities.db;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.sql.Blob;
import java.sql.Clob;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLXML;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Date;

/**
 * Converts the values read from the database to the types used by the ETL,
 * which are the same for all the engines. A conversion never loses part of a
 * value: if the usual type cannot hold it, the next larger type is used.
 */
public final class ColumnValues {

	private static final BigInteger MIN_LONG = BigInteger.valueOf(Long.MIN_VALUE);

	private static final BigInteger MAX_LONG = BigInteger.valueOf(Long.MAX_VALUE);

	private static final int NANOS_PER_MILLI = 1_000_000;

	private ColumnValues() {
	}

	/**
	 * @return an Integer, or a Long or a BigInteger if the number does not fit
	 */
	public static Number toInteger(Number value) {
		BigInteger integer;

		if (value instanceof Integer) {
			return value;
		}

		if (value instanceof BigInteger) {
			integer = (BigInteger) value;
		} else if (value instanceof BigDecimal) {
			integer = ((BigDecimal) value).toBigInteger();
		} else if (value instanceof Double || value instanceof Float) {
			integer = new BigDecimal(value.toString()).toBigInteger();
		} else {
			integer = BigInteger.valueOf(value.longValue());
		}

		if (integer.compareTo(MIN_LONG) < 0 || integer.compareTo(MAX_LONG) > 0) {
			return integer;
		}

		return ColumnValues.toInteger(integer.longValue());
	}

	/**
	 * @return an Integer, or a Long if the number does not fit
	 */
	public static Number toInteger(long value) {

		if (value >= Integer.MIN_VALUE && value <= Integer.MAX_VALUE) {
			return Integer.valueOf((int) value);
		}

		return Long.valueOf(value);
	}

	/**
	 * @return a Double, or a BigDecimal if a Double would change the number
	 */
	public static Number toDecimal(Number value) {
		BigDecimal decimal;
		double converted;

		if (value instanceof BigDecimal) {
			decimal = (BigDecimal) value;
		} else if (value instanceof BigInteger) {
			decimal = new BigDecimal((BigInteger) value);
		} else if (value instanceof Long) {
			decimal = BigDecimal.valueOf(value.longValue());
		} else {
			return value.doubleValue();
		}

		converted = decimal.doubleValue();

		if (!Double.isInfinite(converted) && BigDecimal.valueOf(converted).compareTo(decimal) == 0) {
			return converted;
		}

		return decimal;
	}

	/**
	 * Converts a number of a column which accepts any number
	 *
	 * @return an integer if the number has no decimal part, otherwise a decimal
	 */
	public static Number toNumber(Number value) {

		if (value instanceof BigDecimal && ((BigDecimal) value).stripTrailingZeros().scale() > 0
				|| value instanceof Double || value instanceof Float) {
			return ColumnValues.toDecimal(value);
		}

		return ColumnValues.toInteger(value);
	}

	/**
	 * @return a Timestamp only if the date has more precision than milliseconds
	 */
	public static Date toDate(Date value) {

		if (value instanceof Timestamp && ((Timestamp) value).getNanos() % NANOS_PER_MILLI != 0) {
			return value;
		}

		return new Date(value.getTime());
	}

	/**
	 * Reads a column with the type used by the ETL
	 *
	 * @param column the name of the column on the result
	 * @param type   the type of the column, as a database type or as a Java class
	 */
	public static Object read(ResultSet resultSet, String column, String type) throws SQLException {
		Object value = resultSet.getObject(column);

		if (value == null) {
			return null;
		}

		switch (type.toUpperCase()) {
		case "INT":
		case "MEDIUMINT":
		case "INT8":
		case "BIGINT":
		case "SERIAL":
		case "SERIAL4":
		case "JAVA.LANG.INTEGER":
			return value instanceof Number ? ColumnValues.toInteger((Number) value) : value;

		case "JAVA.LANG.LONG":
			return value instanceof Number ? ColumnValues.toLong((Number) value) : value;

		case "TINYINT":
		case "JAVA.LANG.BYTE":
			return ColumnValues.toSmallInteger(value, Byte.MIN_VALUE, Byte.MAX_VALUE);

		case "YEAR":
		case "SMALLINT":
		case "JAVA.LANG.SHORT":
			return ColumnValues.toSmallInteger(value, Short.MIN_VALUE, Short.MAX_VALUE);

		case "BIT":
		case "BOOLEAN":
		case "JAVA.LANG.BOOLEAN":
			return ColumnValues.toBoolean(value);

		case "NUMBER":
			return value instanceof Number ? ColumnValues.toNumber((Number) value) : value;

		case "DECIMAL":
		case "NUMERIC":
		case "REAL":
		case "DOUBLE":
		case "JAVA.LANG.DOUBLE":
			return value instanceof Number ? ColumnValues.toDecimal((Number) value) : value;

		case "FLOAT":
		case "JAVA.LANG.FLOAT":
			return value instanceof Number ? ((Number) value).floatValue() : value;

		case "VARCHAR":
		case "CHAR":
		case "TEXT":
		case "MEDIUMTEXT":
		case "JAVA.LANG.STRING":
			return ColumnValues.toText(value).trim();

		case "LONGTEXT":
			return ColumnValues.toText(value);

		case "VARBINARY":
		case "BLOB":
		case "MEDIUMBLOB":
		case "LONGBLOB":
		case "[B":
			return ColumnValues.toBytes(value);

		case "JAVA.IO.INPUTSTREAM":
			return value instanceof Blob ? ((Blob) value).getBinaryStream() : value;

		case "DATE":
		case "DATETIME":
		case "TIME":
		case "TIMESTAMP":
		case "JAVA.UTIL.DATE":
			return ColumnValues.readDate(resultSet, column, value);

		default:
			return value;
		}
	}

	private static Object readDate(ResultSet resultSet, String column, Object value) throws SQLException {

		if (value instanceof LocalDateTime) {
			return Timestamp.valueOf((LocalDateTime) value);
		}

		if (value instanceof Date) {
			return ColumnValues.toDate((Date) value);
		}

		if (value instanceof String) {
			return value;
		}

		// The drivers of Oracle and SQL Server have their own classes for some dates
		return ColumnValues.toDate(resultSet.getTimestamp(column));
	}

	/**
	 * @return a Long, or a BigInteger if the number does not fit
	 */
	public static Number toLong(Number value) {
		Number integer = ColumnValues.toInteger(value);

		return integer instanceof Integer ? Long.valueOf(integer.longValue()) : integer;
	}

	private static Object toSmallInteger(Object value, int min, int max) {
		long number;

		if (!(value instanceof Number)) {
			return value;
		}

		number = ((Number) value).longValue();

		if (number < min || number > max) {
			return ColumnValues.toInteger((Number) value);
		}

		if (max == Byte.MAX_VALUE) {
			return Byte.valueOf((byte) number);
		}

		return Short.valueOf((short) number);
	}

	private static Boolean toBoolean(Object value) {

		if (value instanceof Boolean) {
			return (Boolean) value;
		}

		if (value instanceof Number) {
			return ((Number) value).intValue() > 0;
		}

		return Boolean.valueOf(value.toString());
	}

	private static String toText(Object value) throws SQLException {

		if (value instanceof Clob) {
			return ((Clob) value).getSubString(1, (int) ((Clob) value).length());
		}

		if (value instanceof SQLXML) {
			return ((SQLXML) value).getString();
		}

		return value.toString();
	}

	private static Object toBytes(Object value) throws SQLException {

		if (value instanceof Blob) {
			return ((Blob) value).getBytes(1, (int) ((Blob) value).length());
		}

		return value;
	}
}
