package org.openmrs.module.epts.etl.etl.processor.transformer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

public class ArithmeticFieldTransformerParametersTest {

	@Test
	public void namedParametersAreRecognized() {
		assertTrue(ArithmeticFieldTransformer.isNamedParameter("input:@a*@b"));
		assertTrue(ArithmeticFieldTransformer.isNamedParameter("on_error:SET_TO_NULL"));
		assertTrue(ArithmeticFieldTransformer.isNamedParameter("default_value:0"));
	}

	@Test
	public void aPlainExpressionIsNotANamedParameter() {
		assertFalse(ArithmeticFieldTransformer.isNamedParameter("@worked_days*@base"));
		assertFalse(ArithmeticFieldTransformer.isNamedParameter("floor(@a/2500)*2500"));
		assertFalse(ArithmeticFieldTransformer.isNamedParameter("other:1"));
	}

	@Test
	public void expressionWithParenthesesStaysOneParameter() {
		List<Object> params;

		params = FieldTransformerType.tryToLoadTransformerParameters(
				"ARITHMETIC_TRANSFORMER(input:floor(@a/2500)*2500,on_error:USE_DEFAULT,default_value:0)");

		assertEquals(3, params.size());
		assertEquals("input:floor(@a/2500)*2500", params.get(0));
	}
}
