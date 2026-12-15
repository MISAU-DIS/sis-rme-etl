package org.openmrs.module.epts.etl.external;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Handles the "@column" parameters of the query of an external data source
 * restricted by localKeys: each parameter is replaced by a list of "?" (one per
 * value of the batch).
 */
public final class ExternalDataSourceQueryParams {

	/**
	 * "@name" not preceded by another "@" (MySQL system variables) or by a word
	 * character (emails)
	 */
	private static final Pattern PARAM = Pattern.compile("(?<![@\\w])@([A-Za-z_][A-Za-z0-9_]*)");

	private ExternalDataSourceQueryParams() {
	}

	/**
	 * @return the names of the parameters of the query, in order of occurrence
	 *         (lower case, with repetitions)
	 */
	public static List<String> extractParams(String query) {
		List<String> params = new ArrayList<>();
		Matcher m;

		if (query == null) {
			return params;
		}

		m = PARAM.matcher(query);

		while (m.find()) {
			params.add(m.group(1).toLowerCase());
		}

		return params;
	}

	/**
	 * Replaces each parameter by a list of "?", with as many elements as the values
	 * of the parameter on the batch.
	 *
	 * @param query         the query
	 * @param valuesByParam the values of each parameter (lower case name) on the
	 *                      batch
	 * @return the expanded query
	 */
	public static String expand(String query, Map<String, List<Object>> valuesByParam) {
		Matcher m = PARAM.matcher(query);

		StringBuffer sb = new StringBuffer();

		while (m.find()) {
			List<Object> values = valuesByParam.get(m.group(1).toLowerCase());

			int count = values == null || values.isEmpty() ? 1 : values.size();

			m.appendReplacement(sb, String.join(", ", Collections.nCopies(count, "?")));
		}

		m.appendTail(sb);

		return sb.toString();
	}

	/**
	 * @return the values to bind on the expanded query, in the order of the "?". A
	 *         parameter without values is bound to a single null (so "in (@x)"
	 *         matches nothing)
	 */
	public static List<Object> generateBindings(String query, Map<String, List<Object>> valuesByParam) {
		List<Object> bindings = new ArrayList<>();

		for (String param : extractParams(query)) {
			List<Object> values = valuesByParam.get(param);

			if (values == null || values.isEmpty()) {
				bindings.add(null);
			} else {
				bindings.addAll(values);
			}
		}

		return bindings;
	}
}
