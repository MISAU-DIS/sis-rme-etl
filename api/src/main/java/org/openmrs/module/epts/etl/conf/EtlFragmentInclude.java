package org.openmrs.module.epts.etl.conf;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;

import org.openmrs.module.epts.etl.conf.interfaces.EtlDataConfiguration;
import org.openmrs.module.epts.etl.exceptions.EtlConfException;
import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.utilities.ObjectMapperProvider;

import com.fasterxml.jackson.databind.ObjectMapper;

public class EtlFragmentInclude extends AbstractEtlDataConfiguration {

	private String target;

	private String srcPath;

	private EtlDataConfiguration parent;

	public String getTarget() {
		return this.target;
	}

	public void setTarget(String target) {
		this.target = target;
	}

	public String getSrcPath() {
		return this.srcPath;
	}

	public void setSrcPath(String srcPath) {
		this.srcPath = srcPath;
	}

	public EtlDataConfiguration getParent() {
		return this.parent;
	}

	public void setParent(EtlDataConfiguration parent) {
		this.parent = parent;
	}

	@Override
	public EtlDataConfiguration getParentConf() {
		return this.parent;
	}

	@Override
	public EtlConfiguration getRelatedEtlConf() {
		return this.parent.getRelatedEtlConf();
	}

	@Override
	public void tryToReplacePlaceholders(EtlDatabaseObject schemaInfoSrc) {

	}

	public void include(EtlDataConfiguration dc) {

		Field targetField;

		if (dc == null) {
			throw new EtlConfException("Target EtlDataConfiguration cannot be null.");
		}

		if (this.parent == null) {
			this.parent = dc;
		}

		if (this.target == null || this.target.isBlank()) {
			throw new EtlConfException("Include target cannot be null or empty.");
		}

		if (this.srcPath == null || this.srcPath.isBlank()) {
			throw new EtlConfException("Include srcPath cannot be null or empty.");
		}

		targetField = this.findField(dc.getClass(), this.target);

		if (targetField == null) {
			throw new EtlConfException("Field '" + this.target + "' not found in class " + dc.getClass().getName());
		}

		targetField.setAccessible(true);

		try {

			for (String sourcePath : this.parseSourcePaths()) {

				if (List.class.isAssignableFrom(targetField.getType())) {
					this.includeList(dc, targetField, sourcePath);
				} else {
					this.includeSingle(dc, targetField, sourcePath);
				}
			}
		} catch (Exception e) {
			throw new EtlConfException(
					"Error applying include for target '" + this.target + "' from '" + this.srcPath + "'", e);
		}
	}

	private List<String> parseSourcePaths() {
		List<String> sourcePaths = new ArrayList<>();

		for (String path : this.srcPath.split(",", -1)) {
			String normalizedPath = path.trim();

			if (normalizedPath.isEmpty()) {
				throw new EtlConfException("Include srcPath contains an empty path: " + this.srcPath);
			}
			sourcePaths.add(normalizedPath);
		}
		return sourcePaths;
	}

	private void includeSingle(EtlDataConfiguration dc, Field targetField, String sourcePath) throws Exception {

		File file = this.resolveSingleFile(sourcePath);

		ObjectMapper mapper = new ObjectMapperProvider().getContext(targetField.getType());

		Object value = mapper.readValue(
				EtlDataConfiguration.resolvePlaceholders(file, null, this.retrieveAllAvailableTemplateParameters()),
				targetField.getType());

		targetField.set(dc, value);
	}

	@SuppressWarnings({ "rawtypes", "unchecked" })
	private void includeList(EtlDataConfiguration dc, Field targetField, String sourcePath) throws Exception {

		Class<?> itemType = this.resolveListItemType(targetField);

		List<File> files = this.resolveFiles(dc.getRelatedEtlConf().getEtlConfDir(), sourcePath);

		ObjectMapper mapper = new ObjectMapperProvider().getContext(itemType);

		Object currentValue = targetField.get(dc);

		List targetList;

		if (currentValue == null) {
			targetList = new ArrayList<>();
			targetField.set(dc, targetList);
		} else if (currentValue instanceof List<?>) {
			targetList = (List) currentValue;
		} else {
			throw new EtlExceptionImpl("Field '" + targetField.getName() + "' is not a List.");
		}

		for (File file : files) {
			Object item = mapper.readValue(
					EtlDataConfiguration.resolvePlaceholders(file, null, this.retrieveAllAvailableTemplateParameters()),
					itemType);

			targetList.add(item);
		}
	}

	private Class<?> resolveListItemType(Field field) {

		Type genericType = field.getGenericType();
		Type itemType;

		if (!(genericType instanceof ParameterizedType)) {
			throw new EtlExceptionImpl("Cannot determine List item type for field '" + field.getName() + "'.");
		}

		itemType = ((ParameterizedType) genericType).getActualTypeArguments()[0];

		if (itemType instanceof Class<?>) {
			return (Class<?>) itemType;
		}

		if (itemType instanceof ParameterizedType) {
			return (Class<?>) ((ParameterizedType) itemType).getRawType();
		}

		throw new EtlExceptionImpl("Unsupported List item type for field '" + field.getName() + "': " + itemType);
	}

	private File resolveSingleFile(String path) {

		File file = new File(path);

		if (!file.exists() || !file.isFile()) {
			throw new EtlExceptionImpl("Include file not found: " + path);
		}

		return file;
	}

	private List<File> resolveFiles(String confRootDir, String path) throws IOException {

		Path rootPath;
		Path resolvedPath;
		File file;

		if (confRootDir == null || confRootDir.isBlank()) {
			throw new EtlConfException("The confRootDir was not specified!");
		}

		if (path == null || path.isBlank()) {
			throw new EtlConfException("The include path was not specified!");
		}

		rootPath = Paths.get(confRootDir).normalize();

		if (path.contains("*")) {

			int lastSeparator = Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\'));

			String parentPart;
			String pattern;
			Path parentDir;

			if (lastSeparator >= 0) {
				parentPart = path.substring(0, lastSeparator);
				pattern = path.substring(lastSeparator + 1);
			} else {
				parentPart = "";
				pattern = path;
			}

			parentDir = parentPart.isEmpty() ? rootPath : rootPath.resolve(parentPart).normalize();

			if (!parentDir.startsWith(rootPath)) {
				throw new EtlConfException("Invalid include path outside configuration root: " + path);
			}

			if (!Files.exists(parentDir) || !Files.isDirectory(parentDir)) {
				throw new EtlExceptionImpl("Include directory not found: " + parentDir);
			}

			try (DirectoryStream<Path> stream = Files.newDirectoryStream(parentDir, pattern)) {

				List<File> files = new ArrayList<>();

				for (Path item : stream) {

					if (Files.isRegularFile(item)) {
						files.add(item.toFile());
					}
				}

				files.sort(Comparator.comparing(File::getName));

				return files;
			}
		}

		resolvedPath = rootPath.resolve(path).normalize();

		if (!resolvedPath.startsWith(rootPath)) {
			throw new EtlConfException("Invalid include path outside configuration root: " + path);
		}

		file = resolvedPath.toFile();

		if (file.exists() && file.isDirectory()) {
			File[] files = file.listFiles((dir, name) -> name.toLowerCase().endsWith(".json"));
			List<File> result;

			if (files == null) {
				return new ArrayList<>();
			}

			result = new ArrayList<>(Arrays.asList(files));
			result.sort(Comparator.comparing(File::getName));

			return result;
		}

		if (file.exists() && file.isFile()) {
			List<File> result = new ArrayList<>();

			result.add(file);
			return result;
		}

		throw new EtlExceptionImpl("Include path not found: " + resolvedPath);
	}

	private Field findField(Class<?> clazz, String fieldName) {

		Class<?> current = clazz;

		while (current != null && current != Object.class) {

			try {
				return current.getDeclaredField(fieldName);
			} catch (NoSuchFieldException ignored) {
				current = current.getSuperclass();
			}
		}

		return null;
	}

	private void addParameters(Map<String, Object> allParameters, EtlConfiguration etlConfiguration) {

		if (etlConfiguration != null && etlConfiguration.getParams() != null
				&& !etlConfiguration.getParams().isEmpty()) {
			allParameters.putAll(etlConfiguration.getParams());
		}
	}

	@Override
	public Map<String, Object> retrieveAllAvailableTemplateParameters() {
		Map<String, Object> allParameters = new HashMap<>();

		if (this.parent != null) {
			Map<String, Object> parentParameters = this.parent.retrieveAllAvailableTemplateParameters();

			if (parentParameters != null) {
				allParameters.putAll(parentParameters);
			}

			if (this.parent.getRelatedEtlConf() != null) {
				this.addParameters(allParameters, this.parent.getRelatedEtlConf());
			} else {
				this.addParameters(allParameters, this.getRelatedEtlConf());

			}
		} else {
			this.addParameters(allParameters, this.getRelatedEtlConf());
		}

		return allParameters;
	}

}
