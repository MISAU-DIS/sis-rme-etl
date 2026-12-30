package org.openmrs.module.epts.etl.connector.jms;

import java.util.Map;

import javax.jms.Destination;
import javax.jms.JMSException;
import javax.jms.Session;

/** Resolves the queue or topic named by a resource. */
final class JmsDestinations {

	public static final String PROPERTY_DESTINATION_TYPE = "destinationType";

	public static final String QUEUE = "QUEUE";

	public static final String TOPIC = "TOPIC";

	private JmsDestinations() {
	}

	/**
	 * @return QUEUE (the default) or TOPIC
	 */
	static String typeOf(String resourceName, Map<String, Object> resourceProperties) {
		Object type = resourceProperties.get(PROPERTY_DESTINATION_TYPE);
		String value = type == null ? QUEUE : String.valueOf(type).trim().toUpperCase();

		if (!QUEUE.equals(value) && !TOPIC.equals(value)) {
			throw new IllegalArgumentException(
					"The destinationType of the JMS resource '" + resourceName + "' must be QUEUE or TOPIC");
		}

		return value;
	}

	static Destination create(Session session, String type, String name) throws JMSException {
		return QUEUE.equals(type) ? session.createQueue(name) : session.createTopic(name);
	}
}
