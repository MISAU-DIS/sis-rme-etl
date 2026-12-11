package org.openmrs.module.epts.etl.model.pojo.generic;

import org.openmrs.module.epts.etl.conf.Key;
import org.openmrs.module.epts.etl.conf.PrimaryKey;
import org.openmrs.module.epts.etl.conf.interfaces.TableConfiguration;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;

public class Oid extends PrimaryKey {

	private boolean fullLoaded;

	public Oid() {
		super(null);

		this.fullLoaded = false;
	}

	public boolean isFullLoaded() {
		return this.fullLoaded;
	}

	public void setFullLoaded(boolean fullLoaded) {
		this.fullLoaded = fullLoaded;
	}

	public boolean isSimpleId() {
		return !this.isCompositeKey();
	}

	@Override
	public void setTabConf(EtlObjectConfiguration tabConf) {
		super.setTabConf(tabConf, false);
	}

	/**
	 * Retrieves the simple value for this Oid
	 * 
	 * @return the simple value for this oid
	 * @throws ForbiddenOperationException if this oid is not simple
	 */
	public Object getSimpleValue() throws ForbiddenOperationException {

		if (!this.isSimpleId()) {
			throw new ForbiddenOperationException("This oid is not simple. You cannot retrieve a simple value");
		}

		return super.retrieveSimpleKey().getValue();
	}

	public Integer getSimpleValueAsInt() throws ForbiddenOperationException {

		if (utilities.isNumeric(this.getSimpleValue().toString())) {
			return Integer.parseInt(this.getSimpleValue().toString());
		}

		throw new ForbiddenOperationException("The value for this pk is not numeric!");
	}

	@Override
	public boolean equals(Object obj) {
		Oid oid;

		if (!(obj instanceof Oid)) {
			return false;
		}

		oid = (Oid) obj;

		if (!super.equals(obj)) {
			return false;
		}

		for (Key thisKey : this.getFields()) {
			Key otherKey = oid.getKey(thisKey.getName());

			try {

				if (!thisKey.getValue().equals(otherKey.getValue())) {
					return false;
				}
			} catch (NullPointerException e) {
				throw e;
			}
		}

		return true;

	}

	public boolean hasAtLeastOneField() {

		if (!utilities.listHasElement(this.getFields())) {
			return false;
		}

		for (Key field : this.getFields()) {

			if (field.getValue() != null) {
				return true;
			}
		}

		return false;
	}

	public Key asSimpleKey() {

		if (super.isSimpleKey()) {
			return super.getFields().get(0);
		}

		throw new ForbiddenOperationException("The key is composite");
	}

	public Object asSimpleValue() {
		return this.asSimpleKey().getValue();
	}

	public Long asSimpleNumericValue() {

		if (super.isSimpleNumericKey()) {

			if (this.asSimpleKey().hasValue()) {
				return Long.parseLong(this.asSimpleKey().getValue().toString());
			} else {
				return null;
			}
		}

		throw new ForbiddenOperationException("Not numeric key!!");
	}

	public boolean hasFildsFilled() {

		if (this.hasFields()) {

			for (Key f : this.getFields()) {

				if (!f.hasValue()) {
					return false;
				}
			}
			return true;
		} else {
			return false;
		}

	}

	public static Oid fastCreate(TableConfiguration tabConf, Object keyValue) throws ForbiddenOperationException {
		Oid oid;

		if (tabConf.getPrimaryKey().isCompositeKey()) {
			throw new ForbiddenOperationException("Only tabConf with simple key can use this method!");
		}

		oid = tabConf.getPrimaryKey().generateDefaultOid(tabConf);

		oid.asSimpleKey().setValue(keyValue);

		return oid;
	}

	/**
	 * Create a Oid populated with an initial entries passed by parameter
	 * 
	 * @param params the entries which will composite the Oid. It's an array which
	 *               emulate a map entries in this format [key1, val1, key2, val2,
	 *               key3, val3, ..]
	 * @return the generated map
	 * @throws ForbiddenOperationException when the params array length is not odd
	 */
	public static Oid fastCreate(Object... params) throws ForbiddenOperationException {
		Oid oid;
		int paramsSize;

		if (params.length % 2 != 0) {
			throw new ForbiddenOperationException("The parameters for fastCreat must be pars <K1, V1>, <K2, V2>");
		}

		oid = new Oid();

		paramsSize = params.length / 2;

		for (int set = 1; set <= paramsSize; set++) {
			int pos = set * 2 - 1;

			Key k = new Key(((String) params[pos - 1]));

			k.setValue(params[pos]);

			oid.addKey(k);
		}

		return oid;
	}
}
