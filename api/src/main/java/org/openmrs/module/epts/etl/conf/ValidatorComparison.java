package org.openmrs.module.epts.etl.conf;

/**
 * The "comparison" form of a validator: the parts of an expression given
 * separately.
 *
 * <pre>
 * "comparison": {
 *    "leftOperand": "SQL(select service_concept_id from clinical_service where location_id = 1)",
 *    "operator": "=",
 *    "rightOperand": 1872
 * }
 * </pre>
 *
 * The operands are written like the operands of an expression (a literal or
 * SQL(...)); they can also be a JSON number, boolean or (for IN / NOT IN) a
 * JSON list. The rightOperand is not used with IS [NOT] NULL and [NOT] EXISTS
 * (with EXISTS the query is the leftOperand).
 */
public class ValidatorComparison {

	private Object leftOperand;

	private String operator;

	private Object rightOperand;

	public Object getLeftOperand() {
		return this.leftOperand;
	}

	public void setLeftOperand(Object leftOperand) {
		this.leftOperand = leftOperand;
	}

	public String getOperator() {
		return this.operator;
	}

	public void setOperator(String operator) {
		this.operator = operator;
	}

	public Object getRightOperand() {
		return this.rightOperand;
	}

	public void setRightOperand(Object rightOperand) {
		this.rightOperand = rightOperand;
	}

	public ValidatorCheckExpression toExpression() {
		return ValidatorCheckExpression.of(this.leftOperand, this.operator, this.rightOperand);
	}
}
