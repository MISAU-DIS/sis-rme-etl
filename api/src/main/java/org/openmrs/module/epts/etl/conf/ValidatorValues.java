package org.openmrs.module.epts.etl.conf;

import java.math.BigDecimal;

/**
 * Compares the value obtained by a validator with an expected value, converting
 * the expected value to the type of the obtained one (numbers, booleans;
 * otherwise text). So the expected value can come from a placeholder (always
 * text) without declaring a data type.
 */
public final class ValidatorValues {

	private ValidatorValues() {
	}

	private static BigDecimal toNumber(Object o) {

		if (o == null) {
			return null;
		}

		if (o instanceof Boolean) {
			return ((Boolean) o) ? BigDecimal.ONE : BigDecimal.ZERO;
		}

		try {
			return new BigDecimal(o.toString().trim());
		} catch (NumberFormatException e) {
			return null;
		}
	}

	private static Boolean toBoolean(Object o) {
		String s;

		if (o instanceof Boolean) {
			return (Boolean) o;
		}

		s = o.toString().trim();

		if (s.equalsIgnoreCase("true") || s.equals("1")) {
			return true;
		}

		if (s.equalsIgnoreCase("false") || s.equals("0")) {
			return false;
		}

		return null;
	}

	/**
	 * @return true if both values are equal after the conversion
	 */
	public static boolean areEqual(Object obtained, Object expected) {
		Integer cmp;

		if (obtained == null || expected == null) {
			return obtained == null && expected == null;
		}

		if (obtained.equals(expected)) {
			return true;
		}

		cmp = compare(obtained, expected);

		return cmp != null && cmp == 0;
	}

	/**
	 * @return the comparison of both values after the conversion, or null if they
	 *         cannot be compared
	 */
	@SuppressWarnings({ "unchecked", "rawtypes" })
	public static Integer compare(Object obtained, Object expected) {

		if (obtained == null || expected == null) {
			return null;
		}

		if (obtained instanceof Number || expected instanceof Number) {
			BigDecimal a = toNumber(obtained);
			BigDecimal b = toNumber(expected);

			if (a != null && b != null) {
				return a.compareTo(b);
			}
		}

		if (obtained instanceof Boolean || expected instanceof Boolean) {
			Boolean a = toBoolean(obtained);
			Boolean b = toBoolean(expected);

			if (a != null && b != null) {
				return a.compareTo(b);
			}
		}

		if (obtained.getClass().equals(expected.getClass()) && obtained instanceof Comparable) {
			return ((Comparable) obtained).compareTo(expected);
		}

		return obtained.toString().compareTo(expected.toString());
	}
}
