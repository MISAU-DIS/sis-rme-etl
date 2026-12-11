package org.openmrs.module.epts.etl.conf.physical;

import java.util.Objects;

import org.openmrs.module.epts.etl.model.Field;
import org.openmrs.module.epts.etl.model.TypePrecision;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

/** Immutable, context-free description of one physical database column. */
public final class PhysicalColumnMetadata {

	private final String name;
	private final String dataType;
	private final Integer length;
	private final Integer decimalDigits;
	private final boolean nullable;
	private final boolean autoIncrement;
	private final boolean timestamp;

	@JsonCreator
	public PhysicalColumnMetadata(@JsonProperty("name") String name, @JsonProperty("dataType") String dataType,
			@JsonProperty("length") Integer length, @JsonProperty("decimalDigits") Integer decimalDigits,
			@JsonProperty("nullable") boolean nullable, @JsonProperty("autoIncrement") boolean autoIncrement,
			@JsonProperty("timestamp") boolean timestamp) {
		this.name = name;
		this.dataType = dataType;
		this.length = length;
		this.decimalDigits = decimalDigits;
		this.nullable = nullable;
		this.autoIncrement = autoIncrement;
		this.timestamp = timestamp;
	}

	public String getName() {
		return this.name;
	}

	public String getDataType() {
		return this.dataType;
	}

	public Integer getLength() {
		return this.length;
	}

	public Integer getDecimalDigits() {
		return this.decimalDigits;
	}

	public boolean isNullable() {
		return this.nullable;
	}

	public boolean isAutoIncrement() {
		return this.autoIncrement;
	}

	public boolean isTimestamp() {
		return this.timestamp;
	}

	public Field toField() {
		Field field = new Field(this.name);

		field.setDataType(this.dataType);

		if (this.length != null || this.decimalDigits != null) {
			field.setPrecision(TypePrecision.init(this.length, this.decimalDigits));
		}
		field.setAllowNull(this.nullable);
		field.setAutoIncrement(this.autoIncrement);
		field.setTimeStamp(this.timestamp);
		return field;
	}

	@Override
	public boolean equals(Object object) {
		PhysicalColumnMetadata other;

		if (this == object) {
			return true;
		}

		if (!(object instanceof PhysicalColumnMetadata)) {
			return false;
		}
		other = (PhysicalColumnMetadata) object;
		return this.nullable == other.nullable && this.autoIncrement == other.autoIncrement
				&& this.timestamp == other.timestamp && Objects.equals(this.name, other.name)
				&& Objects.equals(this.dataType, other.dataType) && Objects.equals(this.length, other.length)
				&& Objects.equals(this.decimalDigits, other.decimalDigits);
	}

	@Override
	public int hashCode() {
		return Objects.hash(this.name, this.dataType, this.length, this.decimalDigits, this.nullable,
				this.autoIncrement, this.timestamp);
	}

	@Override
	public String toString() {
		return "PhysicalColumnMetadata{name='" + this.name + "', dataType='" + this.dataType + "', length="
				+ this.length + ", decimalDigits=" + this.decimalDigits + ", nullable=" + this.nullable
				+ ", autoIncrement=" + this.autoIncrement + ", timestamp=" + this.timestamp + "}";
	}

	public static PhysicalColumnMetadata fromField(Field field) {
		TypePrecision precision = field.getPrecision();

		return new PhysicalColumnMetadata(field.getName(), field.getDataType(),
				precision == null ? null : precision.getLength(),
				precision == null ? null : precision.getDecimalDigits(), field.isAllowNull(),
				Boolean.TRUE.equals(field.isAutoIncrement()), Boolean.TRUE.equals(field.isTimeStamp()));
	}
}
