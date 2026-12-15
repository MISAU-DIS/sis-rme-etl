package org.openmrs.module.epts.etl.conf.physical;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

import org.openmrs.module.epts.etl.conf.Key;
import org.openmrs.module.epts.etl.conf.PrimaryKey;
import org.openmrs.module.epts.etl.conf.UniqueKeyInfo;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

/** Immutable physical primary-key or unique-key description. */
public final class PhysicalKeyMetadata {

	private final String name;
	private final List<PhysicalKeyColumnMetadata> columns;
	private final boolean manuallyConfigured;

	@JsonCreator
	public PhysicalKeyMetadata(@JsonProperty("name") String name,
			@JsonProperty("columns") List<PhysicalKeyColumnMetadata> columns,
			@JsonProperty("manuallyConfigured") boolean manuallyConfigured) {
		this.name = name;
		this.columns = Collections.unmodifiableList(new ArrayList<>(columns));
		this.manuallyConfigured = manuallyConfigured;
	}

	public String getName() {
		return this.name;
	}

	public List<PhysicalKeyColumnMetadata> getColumns() {
		return this.columns;
	}

	public boolean isManuallyConfigured() {
		return this.manuallyConfigured;
	}

	public PrimaryKey toPrimaryKey(TableConfiguration context) {
		PrimaryKey key = new PrimaryKey();

		this.populate(key, context);
		return key;
	}

	public UniqueKeyInfo toUniqueKey(TableConfiguration context) {
		UniqueKeyInfo key = new UniqueKeyInfo();

		this.populate(key, context);
		return key;
	}

	private void populate(UniqueKeyInfo key, TableConfiguration context) {
		key.setKeyName(this.name);
		key.setManualConfigured(this.manuallyConfigured);

		for (PhysicalKeyColumnMetadata column : this.columns) {
			key.addKey(Key.fastCreateTyped(column.getName(), column.getDataType()));
		}

		if (context != null) {
			key.setTabConf(context, false);
		}
	}

	@Override
	public boolean equals(Object object) {
		PhysicalKeyMetadata other;

		if (this == object) {
			return true;
		}

		if (!(object instanceof PhysicalKeyMetadata)) {
			return false;
		}
		other = (PhysicalKeyMetadata) object;
		return this.manuallyConfigured == other.manuallyConfigured && Objects.equals(this.name, other.name)
				&& Objects.equals(this.columns, other.columns);
	}

	@Override
	public int hashCode() {
		return Objects.hash(this.name, this.columns, this.manuallyConfigured);
	}

	@Override
	public String toString() {
		return "PhysicalKeyMetadata{name='" + this.name + "', columns=" + this.columns + ", manuallyConfigured="
				+ this.manuallyConfigured + "}";
	}

	public static PhysicalKeyMetadata fromKey(UniqueKeyInfo key) {
		List<PhysicalKeyColumnMetadata> columns = new ArrayList<>();

		if (key.getFields() != null) {

			for (Key column : key.getFields()) {
				columns.add(new PhysicalKeyColumnMetadata(column.getName(), column.getDataType()));
			}
		}
		return new PhysicalKeyMetadata(key.getKeyName(), columns, key.isManualConfigured());
	}

	public static final class PhysicalKeyColumnMetadata {
		private final String name;
		private final String dataType;

		@JsonCreator
		public PhysicalKeyColumnMetadata(@JsonProperty("name") String name, @JsonProperty("dataType") String dataType) {
			this.name = name;
			this.dataType = dataType;
		}

		public String getName() {
			return this.name;
		}

		public String getDataType() {
			return this.dataType;
		}

		@Override
		public boolean equals(Object object) {
			PhysicalKeyColumnMetadata other;

			if (this == object) {
				return true;
			}

			if (!(object instanceof PhysicalKeyColumnMetadata)) {
				return false;
			}
			other = (PhysicalKeyColumnMetadata) object;
			return Objects.equals(this.name, other.name) && Objects.equals(this.dataType, other.dataType);
		}

		@Override
		public int hashCode() {
			return Objects.hash(this.name, this.dataType);
		}

		@Override
		public String toString() {
			return "PhysicalKeyColumnMetadata{name='" + this.name + "', dataType='" + this.dataType + "'}";
		}
	}
}
