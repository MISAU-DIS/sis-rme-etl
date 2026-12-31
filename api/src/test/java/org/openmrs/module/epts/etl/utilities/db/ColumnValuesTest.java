package org.openmrs.module.epts.etl.utilities.db;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.sql.Timestamp;
import java.util.Date;

import org.junit.jupiter.api.Test;

class ColumnValuesTest {

	@Test
	void shouldUseALargerTypeWhenTheIntegerDoesNotFit() {
		BigInteger large = new BigInteger("18446744073709551615");

		assertEquals(5, ColumnValues.toInteger(new BigDecimal("5")));
		assertEquals(4294967296L, ColumnValues.toInteger(4294967296L));
		assertEquals(large, ColumnValues.toInteger(large));
		assertEquals(5L, ColumnValues.toLong(5));
	}

	@Test
	void shouldKeepTheDigitsOfTheDecimals() {
		BigDecimal precise = new BigDecimal("12345678901234567.123456");

		assertEquals(1.5, ColumnValues.toDecimal(new BigDecimal("1.50")));
		assertEquals(precise, ColumnValues.toDecimal(precise));
	}

	@Test
	void shouldReadANumberWithoutDecimalsAsInteger() {
		assertEquals(7, ColumnValues.toNumber(new BigDecimal("7.00")));
		assertEquals(7.5, ColumnValues.toNumber(new BigDecimal("7.5")));
	}

	@Test
	void shouldKeepTheMicrosecondsOfTheDates() {
		Timestamp precise = Timestamp.valueOf("2020-01-02 10:20:30.123456");
		Timestamp millis = Timestamp.valueOf("2020-01-02 10:20:30.123");

		assertEquals(precise, ColumnValues.toDate(precise));
		assertEquals(new Date(millis.getTime()), ColumnValues.toDate(millis));
		assertEquals(Date.class, ColumnValues.toDate(millis).getClass());
	}
}
