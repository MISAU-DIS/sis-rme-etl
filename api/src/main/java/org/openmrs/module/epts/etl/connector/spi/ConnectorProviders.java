package org.openmrs.module.epts.etl.connector.spi;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;
import java.util.Set;

import org.openmrs.module.epts.etl.connector.ConnectorType;
import org.openmrs.module.epts.etl.connector.capability.ConnectorCapability;
import org.openmrs.module.epts.etl.connector.console.ConsoleConnectorProvider;
import org.openmrs.module.epts.etl.connector.file.FileConnectorProvider;
import org.openmrs.module.epts.etl.connector.jdbc.JdbcConnectorProvider;
import org.openmrs.module.epts.etl.utilities.EtlLogger;

/**
 * Registry of the installed connector providers. The JDBC, FILE and CONSOLE
 * providers are built into the API; the others are discovered with
 * {@link ServiceLoader}, so a connector module becomes available by adding its
 * jar to the classpath.
 */
public final class ConnectorProviders {

	private static final EtlLogger LOG = EtlLogger.getLogger(ConnectorProviders.class);

	private static Map<ConnectorType, ConnectorProvider> providers;

	private static Map<ConnectorType, String> loadFailures;

	private static boolean shutdownHookInstalled;

	private ConnectorProviders() {
	}

	/**
	 * @return the provider of the type, or null when it is not installed
	 */
	public static synchronized ConnectorProvider find(ConnectorType type) {
		ensureLoaded();

		return providers.get(type);
	}

	/**
	 * @throws ConnectorProviderNotFoundException when the type is not installed
	 */
	public static ConnectorProvider require(ConnectorType type) {
		ConnectorProvider provider = find(type);

		if (provider == null) {
			throw new ConnectorProviderNotFoundException(type, loadFailureOf(type));
		}

		return provider;
	}

	public static boolean isInstalled(ConnectorType type) {
		return find(type) != null;
	}

	/**
	 * @return the capabilities of the type; empty when it is not installed
	 */
	public static Set<ConnectorCapability> capabilitiesOf(ConnectorType type) {
		ConnectorProvider provider = find(type);

		return provider == null ? Collections.<ConnectorCapability>emptySet() : provider.getCapabilities();
	}

	/**
	 * Installs a provider programmatically, replacing the one of the same type.
	 * Meant for embedding and tests.
	 */
	public static synchronized void register(ConnectorProvider provider) {
		ensureLoaded();

		providers.put(provider.getType(), provider);
		loadFailures.remove(provider.getType());
	}

	/**
	 * Discards the registered providers; the next lookup discovers them again. The
	 * discarded providers are closed.
	 */
	public static synchronized void reload() {
		closeAll();

		providers = null;
		loadFailures = null;
	}

	/**
	 * Closes every provider, releasing the clients they keep. A provider stays
	 * usable and reopens its clients on demand.
	 */
	public static synchronized void closeAll() {

		if (providers == null) {
			return;
		}

		for (ConnectorProvider provider : providers.values()) {

			try {
				provider.close();
			} catch (RuntimeException e) {
				LOG.warn("Failed to close the connector provider of " + provider.getType() + ": " + e.getMessage());
			}
		}
	}

	private static synchronized String loadFailureOf(ConnectorType type) {
		ensureLoaded();

		return loadFailures.get(type);
	}

	private static void ensureLoaded() {
		Map<ConnectorType, ConnectorProvider> loaded;
		Map<ConnectorType, String> failures;

		if (providers != null) {
			return;
		}

		loaded = new EnumMap<>(ConnectorType.class);
		failures = new EnumMap<>(ConnectorType.class);

		addBuiltIn(loaded, new JdbcConnectorProvider());
		addBuiltIn(loaded, new FileConnectorProvider());
		addBuiltIn(loaded, new ConsoleConnectorProvider());

		for (ClassLoader classLoader : discoveryClassLoaders()) {
			discover(classLoader, loaded, failures);
		}

		providers = loaded;
		loadFailures = failures;

		installShutdownHook();
	}

	private static void addBuiltIn(Map<ConnectorType, ConnectorProvider> loaded, ConnectorProvider provider) {
		loaded.put(provider.getType(), provider);
	}

	private static List<ClassLoader> discoveryClassLoaders() {
		Set<ClassLoader> classLoaders = new LinkedHashSet<>();
		ClassLoader context;

		classLoaders.add(ConnectorProvider.class.getClassLoader());

		context = Thread.currentThread().getContextClassLoader();

		if (context != null) {
			classLoaders.add(context);
		}

		return new ArrayList<>(classLoaders);
	}

	private static void discover(ClassLoader classLoader, Map<ConnectorType, ConnectorProvider> loaded,
			Map<ConnectorType, String> failures) {
		Iterator<ConnectorProvider> iterator;

		iterator = ServiceLoader.load(ConnectorProvider.class, classLoader).iterator();

		while (true) {
			ConnectorProvider provider;
			ConnectorProvider current;

			try {

				if (!iterator.hasNext()) {
					return;
				}

				provider = iterator.next();
			} catch (ServiceConfigurationError | LinkageError e) {
				registerLoadFailure(e, failures);

				continue;
			}

			current = loaded.get(provider.getType());

			if (current == null) {
				loaded.put(provider.getType(), provider);

				LOG.debug(
						"Connector provider " + provider.getClass().getName() + " installed for " + provider.getType());
			} else if (!current.getClass().getName().equals(provider.getClass().getName())) {
				LOG.warn("Ignoring the connector provider " + provider.getClass().getName() + ": "
						+ current.getClass().getName() + " is already installed for " + provider.getType());
			}
		}
	}

	/**
	 * A provider whose dependencies are missing fails while loading. The failure is
	 * kept for the error raised when its type is used, since the type is not known
	 * at this point it is matched by the module names in the message.
	 */
	private static void registerLoadFailure(Throwable failure, Map<ConnectorType, String> failures) {
		String description = failure.getClass().getSimpleName() + ": " + failure.getMessage();
		Throwable cause = failure.getCause();

		if (cause != null) {
			description += " (" + cause.getClass().getSimpleName() + ": " + cause.getMessage() + ")";
		}

		LOG.warn("A connector provider could not be loaded. " + description);

		for (ConnectorType type : ConnectorType.values()) {

			if (description.toLowerCase().contains("." + type.name().toLowerCase() + ".")) {
				failures.put(type, description);
			}
		}
	}

	private static void installShutdownHook() {

		if (shutdownHookInstalled) {
			return;
		}

		try {
			Runtime.getRuntime().addShutdownHook(new Thread(ConnectorProviders::closeAll, "etl-connector-shutdown"));

			shutdownHookInstalled = true;
		} catch (IllegalStateException | SecurityException e) {
			LOG.debug("Connector providers will not be closed on shutdown: " + e.getMessage());
		}
	}
}
