package org.openmrs.module.epts.etl.connector.file;

import java.net.URI;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.openmrs.module.epts.etl.connector.ConnectorResource;
import org.openmrs.module.epts.etl.connector.conf.ConnectorResourceConfiguration;

final class FileConnectorPathResolver {

	private FileConnectorPathResolver() {
	}

	static Path resolve(ConnectorResource resource) {
		String uri = resource.getEndpoint().getUri();
		Path root;
		ConnectorResourceConfiguration configuration;
		Path resolved;
		Path normalizedRoot;

		if (uri == null || uri.trim().isEmpty()) {
			throw new IllegalArgumentException("FILE connector uri cannot be empty");
		}
		root = uri.startsWith("file:") ? Paths.get(URI.create(uri)) : Paths.get(uri);
		configuration = resource.unwrap(ConnectorResourceConfiguration.class);
		resolved = root.resolve(configuration.getName()).normalize().toAbsolutePath();
		normalizedRoot = root.normalize().toAbsolutePath();

		if (!resolved.startsWith(normalizedRoot)) {
			throw new IllegalArgumentException("FILE resource must remain below connector uri: " + resource.getName());
		}
		return resolved;
	}
}
