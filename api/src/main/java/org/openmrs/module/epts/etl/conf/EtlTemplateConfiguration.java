package org.openmrs.module.epts.etl.conf;

import java.io.File;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.openmrs.module.epts.etl.conf.interfaces.EtlDataConfiguration;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.ObjectMapperProvider;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

public class EtlTemplateConfiguration {

	public static final CommonUtilities utilities = CommonUtilities.getInstance();

	private static final Map<String, List<EtlTemplateConfiguration>> CACHE = new HashMap<>();

	private String name;

	private Set<String> parameters;

	private JsonNode template;

	@JsonProperty("extends")
	private EtlTemplateInfo extendsTemplate;

	private EtlConfiguration relatedEtlConf;

	public String getName() {
		return this.name;
	}

	public void setName(String name) {
		this.name = name;
	}

	public Set<String> getParameters() {
		return this.parameters;
	}

	public void setParameters(Set<String> parameters) {
		this.parameters = parameters;
	}

	public JsonNode getTemplate() {
		return this.template;
	}

	public void setTemplate(JsonNode template) {
		this.template = template;
	}

	public EtlTemplateInfo getExtendsTemplate() {
		return this.extendsTemplate;
	}

	public void setExtendsTemplate(EtlTemplateInfo extendsTemplate) {
		this.extendsTemplate = extendsTemplate;
	}

	public EtlConfiguration getRelatedEtlConf() {
		return this.relatedEtlConf;
	}

	public void setRelatedEtlConf(EtlConfiguration relatedEtlConf) {
		this.relatedEtlConf = relatedEtlConf;
	}

	public Boolean isExtension() {
		return this.getExtendsTemplate() != null;
	}

	public <T extends EtlDataConfiguration> T parseToEtlDataConfiguration(Class<T> clazz,
			EtlTemplateInfo templateInfo) {
		String json = null;

		Map<String, Object> inputParams = templateInfo.getParameters();

		try {
			EtlDataConfiguration parentFromTemplate = null;
			EtlTemplateInfo extendsTemplateInfo = null;
			T etlDataConf;

			this.validateAllowedParanms(templateInfo);
			this.validateMissingParanms(templateInfo);

			if (this.template == null && this.extendsTemplate == null) {
				throw new EtlExceptionImpl("Missing template content on " + this.getTemplate());
			}

			json = EtlDataConfiguration.resolvePlaceholders(this.template != null ? this.template.toString() : "{}",
					null, inputParams, true);

			if (this.isExtension()) {
				EtlTemplateConfiguration baseTemplate = EtlTemplateConfiguration.findTemplate(this.getRelatedEtlConf(),
						this.getExtendsTemplate().getName());

				extendsTemplateInfo = this.getExtendsTemplate()
						.cloneAndEnsureParametersAndOverridePlaceholdersReplacement(inputParams);

				extendsTemplateInfo.setChildTemplate(templateInfo);

				templateInfo.setParentTemplate(extendsTemplateInfo);

				baseTemplate.setRelatedEtlConf(this.getRelatedEtlConf());

				parentFromTemplate = baseTemplate.parseToEtlDataConfiguration(clazz, extendsTemplateInfo);
			}

			etlDataConf = new ObjectMapperProvider().getContext(clazz).readValue(json, clazz);
			this.bindParameterContext(etlDataConf, inputParams,
					java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>()));

			if (parentFromTemplate != null) {
				etlDataConf.copyFromTemplate(parentFromTemplate, this.getName(), extendsTemplateInfo);
			}

			this.ensureOverride(etlDataConf, templateInfo);

			return etlDataConf;
		} catch (IOException | IllegalArgumentException e) {
			throw new EtlExceptionImpl("Error happened loading template " + this.name, e);
		}
	}

	private void bindParameterContext(Object node, Map<String, Object> parameters, Set<Object> visited) {

		if (node == null || !visited.add(node)) {
			return;
		}

		if (node instanceof Iterable<?>) {

			for (Object child : (Iterable<?>) node) {
				this.bindParameterContext(child, parameters, visited);
			}
			return;
		}

		if (!(node instanceof AbstractEtlDataConfiguration) || node instanceof EtlTemplateInfo) {
			return;
		}
		((AbstractEtlDataConfiguration) node).setEffectiveTemplateParameters(parameters);

		for (Class<?> type = node.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {

			for (java.lang.reflect.Field field : type.getDeclaredFields()) {

				if (java.lang.reflect.Modifier.isStatic(field.getModifiers())
						|| java.lang.reflect.Modifier.isTransient(field.getModifiers())
						|| field.getName().equals("template")) {
					continue;
				}

				try {
					field.setAccessible(true);
					this.bindParameterContext(field.get(node), parameters, visited);
				} catch (IllegalAccessException exception) {
					throw new EtlExceptionImpl("Cannot bind template parameter context", exception);
				}
			}
		}
	}

	private void ensureOverride(EtlDataConfiguration toOverride, EtlTemplateInfo templateInfo) {

		if (templateInfo.hasOverride()) {

			for (TemplateOverride override : templateInfo.getOverride()) {
				override.setParent(templateInfo);
				override.apply(toOverride);
			}
		}
	}

	void validateMissingParanms(EtlTemplateInfo templateInfo) {
		Map<String, Object> inputParams = templateInfo.getParameters();

		Set<String> allowedParams = this.getParameters();
		List<String> missingParams;

		if (allowedParams == null) {
			allowedParams = new HashSet<>();
		}

		missingParams = allowedParams.stream().filter(p -> !inputParams.containsKey(p))
				.collect(java.util.stream.Collectors.toList());

		if (!missingParams.isEmpty()) {
			String childMsg = templateInfo.getChildTemplate() != null
					? " Within extends template: " + templateInfo.getChildTemplate().getName()
					: "";

			throw new EtlExceptionImpl("The following parameters are missing in template (" + this.getName() + "): "
					+ missingParams + childMsg);
		}
	}

	void validateAllowedParanms(EtlTemplateInfo templateInfo) {
		Map<String, Object> inputParams = templateInfo.getParameters();
		List<String> unknownParams;

		if (inputParams == null) {
			return;
		}

		Set<String> allowedSet = this.getParameters() != null ? new HashSet<>(this.getParameters())
				: Collections.emptySet();

		unknownParams = inputParams.keySet().stream().filter(key -> !allowedSet.contains(key))
				.collect(java.util.stream.Collectors.toList());

		if (!unknownParams.isEmpty()) {
			String childMsg = templateInfo.getChildTemplate() != null
					? " Within extends template: " + templateInfo.getChildTemplate().getName()
					: "";

			throw new EtlExceptionImpl("The following parameters are not allowed for template (" + this.getName()
					+ "): " + unknownParams + childMsg);
		}
	}

	@Override
	public String toString() {
		return this.name + "("
				+ (this.getParameters() != null && !this.getParameters().isEmpty() ? this.getParameters().toString()
						: "")
				+ ")";
	}

	public static EtlTemplateConfiguration findTemplate(EtlConfiguration relatedEtlConf, String templateName) {

		String templatesFileLocation = relatedEtlConf.getTemplatesDir();
		String cacheKey;
		List<EtlTemplateConfiguration> templates;

		if (templatesFileLocation == null || templatesFileLocation.isBlank()) {
			throw new EtlExceptionImpl("Templates file path is not defined.");
		}

		if (templateName == null || templateName.isBlank()) {
			throw new EtlExceptionImpl("Missing template name in one or more template invocation.");
		}

		cacheKey = relatedEtlConf.getEtlConfDir() + "|" + templatesFileLocation;

		templates = CACHE.computeIfAbsent(cacheKey, path -> {

			try {
				ObjectMapper mapper = new ObjectMapperProvider().getContext(EtlTemplateConfiguration.class);
				List<EtlTemplateConfiguration> result = new ArrayList<>();

				for (File file : resolveFiles(relatedEtlConf.getEtlConfDir(), templatesFileLocation)) {
					JsonNode content = mapper.readTree(file);

					if (content.isArray()) {
						result.addAll(mapper.convertValue(content, mapper.getTypeFactory()
								.constructCollectionType(List.class, EtlTemplateConfiguration.class)));
					} else {
						result.add(mapper.treeToValue(content, EtlTemplateConfiguration.class));
					}
				}

				validateUniqueTemplateNames(result, templatesFileLocation);

				return result;
			} catch (IOException e) {
				throw new EtlExceptionImpl("Error reading templates path: " + templatesFileLocation, e);
			}
		});

		try {
			return templates.stream().filter(t -> templateName.equals(t.getName())).findFirst()
					.orElseThrow(() -> new EtlExceptionImpl(
							"Template not found: " + templateName + " in path: " + templatesFileLocation));
		} catch (EtlExceptionImpl e) {
			relatedEtlConf.err("Error while loading {}: {}", templateName, e.getLocalizedMessage());

			throw e;
		}
	}

	private static void validateUniqueTemplateNames(List<EtlTemplateConfiguration> templates, String path) {
		Set<String> names = new HashSet<>();
		Set<String> duplicatedNames = new LinkedHashSet<>();

		for (EtlTemplateConfiguration template : templates) {

			if (!names.add(template.getName())) {
				duplicatedNames.add(template.getName());
			}
		}

		if (!duplicatedNames.isEmpty()) {
			throw new EtlExceptionImpl("Duplicated template names " + duplicatedNames + " in templates path: " + path);
		}
	}

	private static List<File> resolveFiles(String confRootDir, String path) throws IOException {

		boolean hasWildcard;
		String parentPart;
		String pattern = null;
		Path inputPath;
		Path rootPath = null;
		Path resolvedPath;

		if (path == null || path.isBlank()) {
			throw new EtlExceptionImpl("The templates path was not specified!");
		}

		hasWildcard = path.contains("*") || path.contains("?");

		parentPart = path;

		if (hasWildcard) {

			int lastSeparator = Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\'));

			parentPart = lastSeparator >= 0 ? path.substring(0, lastSeparator) : "";

			pattern = lastSeparator >= 0 ? path.substring(lastSeparator + 1) : path;
		}

		/*
		 * Resolve the directory or file without wildcard characters.
		 */
		inputPath = Paths.get(parentPart.isEmpty() ? "." : parentPart).normalize();

		/*
		 * Use an absolute path or an existing relative path directly. Otherwise,
		 * resolve it relative to confRootDir.
		 */
		if (inputPath.isAbsolute() || Files.exists(inputPath)) {

			resolvedPath = inputPath.toAbsolutePath().normalize();

		} else {

			if (confRootDir == null || confRootDir.isBlank()) {
				throw new EtlExceptionImpl("The confRootDir was not specified!");
			}

			rootPath = Paths.get(confRootDir).toAbsolutePath().normalize();

			resolvedPath = rootPath.resolve(inputPath).normalize();

			validatePathWithinRoot(rootPath, resolvedPath, path);
		}

		/*
		 * Resolve wildcard patterns.
		 */
		if (hasWildcard) {

			List<File> files;

			if (!Files.isDirectory(resolvedPath)) {
				throw new EtlExceptionImpl("Templates directory not found: " + resolvedPath);
			}

			files = new ArrayList<>();

			try (DirectoryStream<Path> stream = Files.newDirectoryStream(resolvedPath, pattern)) {

				for (Path item : stream) {

					if (Files.isRegularFile(item)) {
						files.add(item.toFile());
					}
				}
			}

			files.sort(Comparator.comparing(File::getName));

			return files;
		}

		/*
		 * Resolve a directory and return its JSON files.
		 */
		if (Files.isDirectory(resolvedPath)) {

			File[] files = resolvedPath.toFile()
					.listFiles((dir, name) -> name.toLowerCase(Locale.ROOT).endsWith(".json"));
			List<File> result;

			if (files == null) {
				return new ArrayList<>();
			}

			result = new ArrayList<>(Arrays.asList(files));

			result.sort(Comparator.comparing(File::getName));

			return result;
		}

		/*
		 * Resolve a single file.
		 */
		if (Files.isRegularFile(resolvedPath)) {
			return Collections.singletonList(resolvedPath.toFile());
		}

		throw new EtlExceptionImpl("Templates path not found: " + resolvedPath);
	}

	private static void validatePathWithinRoot(Path rootPath, Path resolvedPath, String path) {

		if (!resolvedPath.startsWith(rootPath)) {
			throw new EtlExceptionImpl("Invalid templates path outside configuration root: " + path);
		}
	}
}
