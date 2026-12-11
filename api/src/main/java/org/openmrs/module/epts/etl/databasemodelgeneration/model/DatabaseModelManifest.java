package org.openmrs.module.epts.etl.databasemodelgeneration.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

/** Versioned index connecting generated classes to their physical snapshots. */
public final class DatabaseModelManifest {

	public static final int CURRENT_FORMAT_VERSION = 2;

	private final int formatVersion;
	private final List<Entry> entries;

	@JsonCreator
	public DatabaseModelManifest(@JsonProperty("formatVersion") int formatVersion,
			@JsonProperty("entries") List<Entry> entries) {
		this.formatVersion = formatVersion;
		this.entries = entries == null ? Collections.emptyList()
				: Collections.unmodifiableList(new ArrayList<>(entries));
	}

	public DatabaseModelManifest(List<Entry> entries) {
		this(CURRENT_FORMAT_VERSION, entries);
	}

	public int getFormatVersion() {
		return this.formatVersion;
	}

	public List<Entry> getEntries() {
		return this.entries;
	}

	@Override
	public String toString() {
		return "DatabaseModelManifest{formatVersion=" + this.formatVersion + ", entries=" + this.entries + "}";
	}

	public static final class Entry {
		private final String metadataKey;
		private final String generatedClassName;
		private final String metadataFingerprint;

		@JsonCreator
		public Entry(@JsonProperty("metadataKey") String metadataKey,
				@JsonProperty("generatedClassName") String generatedClassName,
				@JsonProperty("metadataFingerprint") String metadataFingerprint) {
			this.metadataKey = metadataKey;
			this.generatedClassName = generatedClassName;
			this.metadataFingerprint = metadataFingerprint;
		}

		public Entry(String metadataKey, String generatedClassName) {
			this(metadataKey, generatedClassName, null);
		}

		public String getMetadataKey() {
			return this.metadataKey;
		}

		public String getGeneratedClassName() {
			return this.generatedClassName;
		}

		public String getMetadataFingerprint() {
			return this.metadataFingerprint;
		}

		@Override
		public boolean equals(Object object) {
			Entry other;

			if (this == object) {
				return true;
			}

			if (!(object instanceof Entry)) {
				return false;
			}
			other = (Entry) object;
			return Objects.equals(this.metadataKey, other.metadataKey)
					&& Objects.equals(this.generatedClassName, other.generatedClassName)
					&& Objects.equals(this.metadataFingerprint, other.metadataFingerprint);
		}

		@Override
		public int hashCode() {
			return Objects.hash(this.metadataKey, this.generatedClassName, this.metadataFingerprint);
		}

		@Override
		public String toString() {
			return "Entry{metadataKey='" + this.metadataKey + "', generatedClassName='" + this.generatedClassName
					+ "', metadataFingerprint='" + this.metadataFingerprint + "'}";
		}
	}
}
