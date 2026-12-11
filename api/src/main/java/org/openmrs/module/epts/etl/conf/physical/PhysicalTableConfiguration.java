package org.openmrs.module.epts.etl.conf.physical;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.openmrs.module.epts.etl.conf.PrimaryKey;
import org.openmrs.module.epts.etl.conf.UniqueKeyInfo;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.model.Field;

/**
 * Reusable metadata of a physical table. Context-dependent data such as alias,
 * extraction conditions and conflict policies must never be stored here.
 */
public final class PhysicalTableConfiguration {

	private final PhysicalTableIdentity identity;
	private List<PhysicalColumnMetadata> fields;
	private boolean primaryKeyLoaded;
	private PhysicalKeyMetadata primaryKey;
	private boolean uniqueKeysLoaded;
	private List<PhysicalKeyMetadata> uniqueKeys;
	private boolean importedForeignKeysLoaded;
	private List<PhysicalForeignKeyMetadata> importedForeignKeys;
	private boolean exportedForeignKeysLoaded;
	private List<PhysicalExportedForeignKeyMetadata> exportedForeignKeys;

	public PhysicalTableConfiguration(PhysicalTableIdentity identity) {
		this.identity = identity;
	}

	public PhysicalTableIdentity getIdentity() {
		return this.identity;
	}

	public synchronized boolean isPrimaryKeyLoaded() {
		return this.primaryKeyLoaded;
	}

	public synchronized List<PhysicalForeignKeyMetadata> getImportedForeignKeys() {
		return this.importedForeignKeys;
	}

	public synchronized List<PhysicalExportedForeignKeyMetadata> getExportedForeignKeys() {
		return this.exportedForeignKeys;
	}

	public synchronized boolean hasFields() {
		return this.fields != null;
	}

	public synchronized void initializeFields(List<Field> loadedFields) {
		List<PhysicalColumnMetadata> copies;

		if (this.fields != null) {
			return;
		}

		copies = new ArrayList<>(loadedFields.size());

		for (Field field : loadedFields) {
			copies.add(PhysicalColumnMetadata.fromField(field));
		}
		this.fields = Collections.unmodifiableList(copies);
	}

	/**
	 * Returns context-local copies because Field is enriched with contextual
	 * AttDefinedElements later in TableConfiguration.fullLoad().
	 */
	public synchronized List<Field> copyFields() {
		List<Field> copies;

		if (this.fields == null) {
			return null;
		}

		copies = new ArrayList<>(this.fields.size());

		for (PhysicalColumnMetadata field : this.fields) {
			copies.add(field.toField());
		}
		return copies;
	}

	public synchronized void initializePrimaryKey(PrimaryKey loadedPrimaryKey) {

		if (this.primaryKeyLoaded) {
			return;
		}
		this.primaryKey = loadedPrimaryKey == null ? null : PhysicalKeyMetadata.fromKey(loadedPrimaryKey);
		this.primaryKeyLoaded = true;
	}

	public synchronized PrimaryKey copyPrimaryKey(TableConfiguration context) {
		return this.primaryKey == null ? null : this.primaryKey.toPrimaryKey(context);
	}

	public synchronized boolean areUniqueKeysLoaded() {
		return this.uniqueKeysLoaded;
	}

	public synchronized void initializeUniqueKeys(List<UniqueKeyInfo> loadedUniqueKeys) {

		if (this.uniqueKeysLoaded) {
			return;
		}

		if (loadedUniqueKeys == null) {
			this.uniqueKeys = null;
		} else {
			List<PhysicalKeyMetadata> metadata = new ArrayList<>(loadedUniqueKeys.size());

			for (UniqueKeyInfo key : loadedUniqueKeys)
				metadata.add(PhysicalKeyMetadata.fromKey(key));
			this.uniqueKeys = Collections.unmodifiableList(metadata);
		}
		this.uniqueKeysLoaded = true;
	}

	public synchronized List<UniqueKeyInfo> copyUniqueKeys(TableConfiguration context) {
		List<UniqueKeyInfo> copies;

		if (this.uniqueKeys == null) {
			return null;
		}
		copies = new ArrayList<>(this.uniqueKeys.size());
		for (PhysicalKeyMetadata uniqueKey : this.uniqueKeys)
			copies.add(uniqueKey.toUniqueKey(context));
		return copies;
	}

	public synchronized boolean areImportedForeignKeysLoaded() {
		return this.importedForeignKeysLoaded;
	}

	public synchronized void initializeImportedForeignKeys(List<PhysicalForeignKeyMetadata> loadedForeignKeys) {

		if (this.importedForeignKeysLoaded) {
			return;
		}
		this.importedForeignKeys = loadedForeignKeys == null ? null
				: Collections.unmodifiableList(new ArrayList<>(loadedForeignKeys));
		this.importedForeignKeysLoaded = true;
	}

	public synchronized boolean areExportedForeignKeysLoaded() {
		return this.exportedForeignKeysLoaded;
	}

	public synchronized void initializeExportedForeignKeys(List<PhysicalExportedForeignKeyMetadata> loadedForeignKeys) {

		if (this.exportedForeignKeysLoaded) {
			return;
		}
		this.exportedForeignKeys = loadedForeignKeys == null ? null
				: Collections.unmodifiableList(new ArrayList<>(loadedForeignKeys));
		this.exportedForeignKeysLoaded = true;
	}

	public synchronized void initialize(PhysicalTableMetadata metadata) {

		if (!this.hasFields()) {
			List<Field> loadedFields = new ArrayList<>();

			for (PhysicalColumnMetadata column : metadata.getColumns())
				loadedFields.add(column.toField());
			this.initializeFields(loadedFields);
		}

		if (!this.isPrimaryKeyLoaded()) {
			this.initializePrimaryKey(
					metadata.getPrimaryKey() == null ? null : metadata.getPrimaryKey().toPrimaryKey(null));
		}

		if (!this.areUniqueKeysLoaded()) {
			List<UniqueKeyInfo> loadedKeys = new ArrayList<>();

			for (PhysicalKeyMetadata key : metadata.getUniqueKeys())
				loadedKeys.add(key.toUniqueKey(null));
			this.initializeUniqueKeys(loadedKeys);
		}

		if (!this.areImportedForeignKeysLoaded()) {
			this.initializeImportedForeignKeys(metadata.getImportedForeignKeys());
		}

		if (!this.areExportedForeignKeysLoaded()) {
			this.initializeExportedForeignKeys(metadata.getExportedForeignKeys());
		}
	}

	/**
	 * Replaces the cached physical state with a definitive, complete snapshot. This
	 * is intended for database-model generation after the related table has
	 * completed its loading lifecycle. Runtime/contextual table information must
	 * not be passed through this method.
	 */
	public synchronized void replaceWith(PhysicalTableMetadata metadata) {
		List<PhysicalColumnMetadata> replacementFields = new ArrayList<>(metadata.getColumns());

		this.fields = Collections.unmodifiableList(replacementFields);
		this.primaryKey = metadata.getPrimaryKey();
		this.primaryKeyLoaded = true;
		this.uniqueKeys = Collections.unmodifiableList(new ArrayList<>(metadata.getUniqueKeys()));
		this.uniqueKeysLoaded = true;
		this.importedForeignKeys = Collections.unmodifiableList(new ArrayList<>(metadata.getImportedForeignKeys()));
		this.importedForeignKeysLoaded = true;
		this.exportedForeignKeys = Collections.unmodifiableList(new ArrayList<>(metadata.getExportedForeignKeys()));
		this.exportedForeignKeysLoaded = true;
	}

	/**
	 * Synchronizes the reusable physical state from an already full-loaded table.
	 */
	public synchronized void synchronizeFromLoadedTable(List<Field> loadedFields, PrimaryKey loadedPrimaryKey,
			List<UniqueKeyInfo> loadedUniqueKeys, List<PhysicalForeignKeyMetadata> loadedImportedForeignKeys,
			List<PhysicalExportedForeignKeyMetadata> loadedExportedForeignKeys) {
		List<PhysicalColumnMetadata> synchronizedFields = new ArrayList<>();
		List<PhysicalKeyMetadata> synchronizedUniqueKeys;

		if (this.fields != null) {
			synchronizedFields.addAll(this.fields);
		}

		if (loadedFields != null) {

			for (Field field : loadedFields) {
				synchronizedFields.removeIf(existing -> existing.getName().equalsIgnoreCase(field.getName()));
				synchronizedFields.add(PhysicalColumnMetadata.fromField(field));
			}
		}
		this.fields = Collections.unmodifiableList(synchronizedFields);
		this.primaryKey = loadedPrimaryKey == null ? null : PhysicalKeyMetadata.fromKey(loadedPrimaryKey);
		this.primaryKeyLoaded = true;

		synchronizedUniqueKeys = new ArrayList<>();

		if (loadedUniqueKeys != null) {
			for (UniqueKeyInfo key : loadedUniqueKeys)
				synchronizedUniqueKeys.add(PhysicalKeyMetadata.fromKey(key));
		}
		this.uniqueKeys = Collections.unmodifiableList(synchronizedUniqueKeys);
		this.uniqueKeysLoaded = true;
		this.importedForeignKeys = Collections.unmodifiableList(new ArrayList<>(loadedImportedForeignKeys));
		this.importedForeignKeysLoaded = true;
		this.exportedForeignKeys = Collections.unmodifiableList(new ArrayList<>(loadedExportedForeignKeys));
		this.exportedForeignKeysLoaded = true;
	}

	public synchronized PhysicalTableMetadata toMetadata(PhysicalTableKey key) {

		if (!this.hasFields() || !this.isPrimaryKeyLoaded() || !this.areUniqueKeysLoaded()
				|| !this.areImportedForeignKeysLoaded() || !this.areExportedForeignKeysLoaded()) {
			List<String> pending = new ArrayList<>();

			if (!this.hasFields()) {
				pending.add("fields");
			}

			if (!this.isPrimaryKeyLoaded()) {
				pending.add("primaryKey");
			}

			if (!this.areUniqueKeysLoaded()) {
				pending.add("uniqueKeys");
			}

			if (!this.areImportedForeignKeysLoaded()) {
				pending.add("importedForeignKeys");
			}

			if (!this.areExportedForeignKeysLoaded()) {
				pending.add("exportedForeignKeys");
			}
			throw new IllegalStateException("Physical table configuration is not completely loaded: " + this.identity
					+ ". Pending sections: " + pending);
		}
		return new PhysicalTableMetadata(key, this.fields, this.primaryKey, this.uniqueKeys, this.importedForeignKeys,
				this.exportedForeignKeys);
	}

	@Override
	public synchronized String toString() {
		return "PhysicalTableConfiguration{identity=" + this.identity + ", fields=" + this.fields
				+ ", primaryKeyLoaded=" + this.primaryKeyLoaded + ", primaryKey=" + this.primaryKey
				+ ", uniqueKeysLoaded=" + this.uniqueKeysLoaded + ", uniqueKeys=" + this.uniqueKeys
				+ ", importedForeignKeysLoaded=" + this.importedForeignKeysLoaded + ", importedForeignKeys="
				+ this.importedForeignKeys + ", exportedForeignKeysLoaded=" + this.exportedForeignKeysLoaded
				+ ", exportedForeignKeys=" + this.exportedForeignKeys + "}";
	}
}
