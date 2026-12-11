package org.openmrs.module.epts.etl.model;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;

import org.openmrs.module.epts.etl.conf.datasource.EtlQueryOrderingInfo;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.model.base.VO;
import org.openmrs.module.epts.etl.utilities.CommonUtilities;
import org.openmrs.module.epts.etl.utilities.FuncoesGenericas;
import org.openmrs.module.epts.etl.utilities.db.conn.DBException;
import org.openmrs.module.epts.etl.utilities.db.SQLUtilities;

/**
 * Classe auxiliar para representar as clausulas de uma pesquisa. Uma clausula
 * de pesquisa e composta por uma String, representando uma sequencia de
 * clausulas SQL e uma lista de parametros associada a essas clausula bem como
 * uma sequencia de clausulas para a clausula FROM
 * 
 * @author JPBOANE
 * @version 1.0 18/07/2013 Quelimane
 */
public class SearchClauses<T extends VO> {

	public static final int READ_TYPE = 0;

	static CommonUtilities utilities = CommonUtilities.getInstance();

	/**
	 * Sequencia de clausulas
	 */
	private String clauses;

	/**
	 * Sequencia de clausulas para o havin
	 */
	private String havingClauses;

	/**
	 * Valores dos Paramentros para as clausulas
	 */
	private Object[] parameters;

	/**
	 * Contem as colunas a seleccionar
	 */
	private String columnsToSelect;

	/**
	 * Clausula from e todas as tabelas associadas
	 */
	private String clauseFrom;

	private String groupingFields;

	/**
	 * Indica se o select possui a clausula distinct
	 */
	private boolean distinctSelect;

	/**
	 * Default column to select on distinct selections
	 */
	private String defaultColumnToSelect;

	private AbstractSearchParams<T> searchParameters;

	public SearchClauses(AbstractSearchParams<T> searchParameters) {
		this.clauses = "";
		this.clauseFrom = "";
		this.columnsToSelect = "";
		this.groupingFields = "";
		this.havingClauses = "";
		this.parameters = new Object[0];
		this.searchParameters = searchParameters;
	}

	public String getClauses() {
		return this.clauses;
	}

	public void setClauses(String clauses) {
		this.clauses = clauses;
	}

	/**
	 * @return o valor do atributo {@link #havingClauses}
	 */
	public String getHavingClauses() {
		return this.havingClauses;
	}

	/**
	 * Modifica o valor do atributo {@link #havingClauses} para o valor fornecido
	 * pelo par�metro <code>havingClauses</code>
	 * 
	 * @param havingClauses novo valor para o atributo {@link #havingClauses}
	 */
	public void setHavingClauses(String havingClauses) {
		this.havingClauses = havingClauses;
	}

	public Object[] getParameters() {
		return this.parameters;
	}

	public void setParameters(Object[] parameters) {
		this.parameters = parameters;
	}

	public String getColumnsToSelect() {
		return this.columnsToSelect;
	}

	public void setColumnsToSelect(String columnsToSelect) {
		this.columnsToSelect = columnsToSelect;
	}

	public String getClauseFrom() {
		return this.clauseFrom;
	}

	public void setClauseFrom(String clauseFrom) {
		this.clauseFrom = clauseFrom;
	}

	public String getGroupingFields() {
		return this.groupingFields;
	}

	public boolean isDistinctSelect() {
		return this.distinctSelect;
	}

	public void setDistinctSelect(boolean distinctSelect) {
		this.distinctSelect = distinctSelect;
	}

	public String getDefaultColumnToSelect() {
		return this.defaultColumnToSelect;
	}

	public void setDefaultColumnToSelect(String defaultColumnToSelect) {
		this.defaultColumnToSelect = defaultColumnToSelect;
	}

	public AbstractSearchParams<T> getSearchParameters() {
		return this.searchParameters;
	}

	public void setSearchParameters(AbstractSearchParams<T> searchParameters) {
		this.searchParameters = searchParameters;
	}

	private EtlQueryOrderingInfo getQueryOrderingInfo() {
		return this.searchParameters.getQueryOrderingInfo();
	}

	/**
	 * Adiciona uma coluna ou varias (separadas por virgula) as colunas de selecao
	 * 
	 * @param columnToSelect
	 */
	public void addColumnToSelect(String columnToSelect) {
		this.columnsToSelect += FuncoesGenericas.stringHasValue(this.columnsToSelect) ? "\n" : "";
		this.columnsToSelect = FuncoesGenericas.concatStringsWithSeparator(this.columnsToSelect, columnToSelect, ",");
	}

	public void addToGroupingFields(String field) {
		this.groupingFields += FuncoesGenericas.stringHasValue(this.groupingFields) ? "\n" : "";
		this.groupingFields = FuncoesGenericas.concatStringsWithSeparator(this.groupingFields, field, ",");
	}

	/**
	 * Adiciona todas as colunas actualmente no "columnsToSelect" ao groupingFields
	 */
	public void addAllColumnsToGroupFields() {
		this.groupingFields = this.columnsToSelect;
	}

	/**
	 * Adiciona novo (s) elemento (s) a clausula forma
	 * 
	 * @param anotherFromClause Ex: "INNER JOIN PESSOA ON PESSOA.SELF_ID =
	 *                          TABELA_BASE.PESSOA_ID ". Onde TABELA_BASE e uma
	 *                          tabela previamente adicionada�a clausula FROM
	 */
	public void addToClauseFrom(String anotherFromClause) {

		if (!utilities.stringHasValue(anotherFromClause)) {
			return;
		}

		this.clauseFrom += (FuncoesGenericas.stringHasValue(this.clauseFrom) ? "\n" : "");
		this.clauseFrom = FuncoesGenericas.concatStrings(this.clauseFrom, anotherFromClause);
	}

	public void addToClauses(String condition) {

		if (!utilities.stringHasValue(condition)) {
			return;
		}

		this.clauses += (FuncoesGenericas.stringHasValue(this.clauses) ? "\n" : "");
		this.clauses = FuncoesGenericas.concatCondition(this.clauses, "(" + condition + ")");
	}

	public void addToClauses(String condition, String operator) {

		if (!utilities.stringHasValue(condition)) {
			return;
		}

		this.clauses += (FuncoesGenericas.stringHasValue(this.clauses) ? "\n" : "");
		this.clauses = FuncoesGenericas.concatCondition(this.clauses, condition, operator);
	}

	public void addToHavingClauses(String condition) {
		this.havingClauses += (FuncoesGenericas.stringHasValue(this.havingClauses) ? "\n" : "");
		this.havingClauses = FuncoesGenericas.concatCondition(this.havingClauses, "(" + condition + ")");
	}

	public void addToHavingClauses(String condition, String operator) {

		if (!utilities.stringHasValue(condition)) {
			return;
		}

		this.havingClauses += (FuncoesGenericas.stringHasValue(this.havingClauses) ? "\n" : "");
		this.havingClauses = FuncoesGenericas.concatCondition(this.havingClauses, condition, operator);
	}

	public void addToParameters(Object parameter) {
		this.parameters = FuncoesGenericas.setParam(this.parameters.length, this.parameters, parameter);
	}

	public void addToParameters(Object[] parameters) {
		this.parameters = FuncoesGenericas.setParam(this.parameters, parameters);
	}

	public void addToParameters(List<Object> parameters) {
		this.parameters = FuncoesGenericas.setParam(this.parameters, utilities.parseListToArray(parameters));
	}

	public String generateSQL(Connection conn) throws DBException {
		String sql = " SELECT " + (this.isDistinctSelect() ? " DISTINCT " : "") + this.columnsToSelect + " \n";

		sql += " FROM   " + this.clauseFrom + " \n";
		sql += " WHERE  1 = 1 \n";
		sql += (FuncoesGenericas.stringHasValue(this.clauses) ? " AND " + this.clauses : "");

		sql += "			  	 \n"
				+ (FuncoesGenericas.stringHasValue(this.groupingFields) ? "GROUP BY " + this.groupingFields : "");
		sql += "			  	 \n"
				+ (FuncoesGenericas.stringHasValue(this.havingClauses) ? "HAVING " + this.havingClauses : "");
		sql += "			  	 \n"
				+ (this.hasQueryOrderingInfo() ? this.getQueryOrderingInfo().generateQueryOrderingInfo() : "");

		if (this.searchParameters.isPhaseSelected() && !utilities.stringHasValue(this.groupingFields)) {

			if (conn != null) {
				sql = SQLUtilities.createPhasedSelect(sql, this.searchParameters.getStartAt(),
						this.searchParameters.getQtdRecordPerSelected(), conn);
			}
		}

		return sql;
	}

	private boolean hasQueryOrderingInfo() {
		return this.searchParameters.hasQueryOrderingInfo();
	}

	/**
	 * Faz replace de uma coluna na lista de colunas de selecção. Este método é
	 * útil, por exemplo quando uma subclasse de uma determinada classe pretende
	 * usar o SearchClause da super classe Quando há campos sobrepostos.
	 * 
	 * @param column
	 * @param newColumn
	 */
	public void replaceColumn(String column, String newColumn) {
		this.columnsToSelect = this.columnsToSelect.replaceAll(column, newColumn);
	}

	/**
	 * Faz replace de um campo na lista de campos na clausula.
	 * 
	 * @param field
	 * @param newField
	 */
	public void replaceColumnOnClause(String field, String newField) {
		this.clauses = this.clauses.replaceAll(field, newField);
	}

	/**
	 * Remove uma linha da cláusula FROM dada a alinha
	 * 
	 * @param column
	 * @param newColumn
	 */
	public void removeFromClauseFrom(String clauseFromLine) {
		String auxStr[] = this.clauseFrom.split(clauseFromLine);

		if (auxStr.length <= 0) {
			return;
		}

		if (auxStr.length == 1) {
			this.clauseFrom = auxStr[0];
		} else if (auxStr.length == 2) {
			this.clauseFrom = auxStr[0] + auxStr[1];
		} else {
			throw new ForbiddenOperationException("A clausula ocorre mais de uma vez");
		}
	}

	/**
	 * Remove uma linha da cláusula das condicoes dada a alinha
	 * 
	 * @param column
	 * @param newColumn
	 */
	public void removeFromConditionClause(String conditionClauseLine) {
		String auxStr[] = this.clauses.split(conditionClauseLine);

		if (auxStr.length < 0) {
			return;
		}

		if (auxStr.length == 1) {
			this.clauses = auxStr[0];
		} else if (auxStr.length == 2) {
			this.clauses = auxStr[0] + auxStr[1];
		} else {
			throw new ForbiddenOperationException("A clausula ocorre mais de uma vez");
		}
	}

	/**
	 * Remove uma linha da cláusula dada a alinha
	 * 
	 * @param column
	 * @param newColumn
	 */
	public void removeFromColumnsToSelect(String columnToSelect) {
		String auxStr[] = this.columnsToSelect.split(",");

		if (auxStr.length < 0) {
			return;
		}

		this.columnsToSelect = "";

		for (String column : auxStr) {
			column = column.trim();

			if (!column.equalsIgnoreCase(columnToSelect)) {
				this.addColumnToSelect(column);
			}
		}
	}

	/**
	 * Remove um campo da clausula Group by
	 * 
	 * @param column
	 * @param newColumn
	 */
	public void removeFromGroupingBy(String columnToRemove) {
		String auxStr[] = this.groupingFields.split(",");

		if (auxStr.length < 0) {
			return;
		}

		this.groupingFields = "";

		for (String column : auxStr) {
			column = column.trim();

			if (!column.equalsIgnoreCase(columnToRemove)) {
				this.addToGroupingFields(column);
			}
		}
	}

	/*
	 * public void clone(SearchClauses<?> toCloneFrom) { this.clauses =
	 * toCloneFrom.clauses; this.parameters = toCloneFrom.parameters;
	 * this.columnsToSelect = toCloneFrom.columnsToSelect; this.clauseFrom =
	 * toCloneFrom.clauseFrom; this.groupingFields = toCloneFrom.groupingFields;
	 * this.queryOrderingInfo = toCloneFrom.queryOrderingInfo; this.distinctSelect =
	 * toCloneFrom.distinctSelect; this.defaultColumnToSelect =
	 * toCloneFrom.defaultColumnToSelect; }
	 */
	/**
	 * Add to this 'clausulasDePesquisa' all the clauses from 'anotherClauses'
	 * 
	 * @param anotherClauses
	 * @param joinTable:     the table to join the two clauses
	 * @param joinCondition: the condition to join de to clauses
	 */
	public void addToAll(SearchClauses<?> anotherClauses, String joinTable, String joinCondition) {
		List<ClauseFromElements> l;

		this.addToClauses(anotherClauses.clauses);
		this.addToParameters(anotherClauses.parameters);
		this.addColumnToSelect(anotherClauses.columnsToSelect);

		l = new ArrayList<ClauseFromElements>();

		ClauseFromElements.generateAllFromClauseFromString(anotherClauses.clauseFrom, l);

		if (utilities.listHasElement(l)) {
			anotherClauses.clauseFrom = "";

			for (ClauseFromElements c : l) {

				if (utilities.isStringIn(joinTable, c.getFirstTab(), c.getSecondTab())) {

					if (c.getFirstTab().equals(joinTable)) {
						this.addToClauseFrom(
								"INNER JOIN " + joinTable + " " + c.getFirstTabAlias() + " ON " + joinCondition);
						c.setFirstTab("");
						c.setFirstTabAlias("");
					} else {

						if (true) {
							throw new ForbiddenOperationException(
									"Actualmente o metodo nao suporta a juncao de clausulas cuja tabela de juncao da 2a clausula nao esta na primeira posicao!");
						}
					}
				}

				if (utilities.stringHasValue(c.getFirstTab()) || utilities.stringHasValue(c.getSecondTab())) {
					this.addToClauseFrom(c.toString());
				}
			}
		}

		this.addToGroupingFields(anotherClauses.groupingFields);
	}

	public void generateAndAddInClause(String field, Object[] inValues) {
		this.generateAndAddInClause(field, utilities.parseArrayToList(inValues));

	}

	public void generateAndAddInClause(String field, List<?> inValues) {
		String auxCondition;

		if (!utilities.listHasElement(inValues)) {
			return;
		}

		auxCondition = field + " IN (?";

		this.addToParameters(inValues.get(0));

		for (int i = 1; i < inValues.size(); i++) {
			auxCondition += ", ?";

			this.addToParameters(inValues.get(i));
		}

		auxCondition += ")";

		this.addToClauses(auxCondition);
	}

	public boolean isToSelectColumn(String name) {
		return this.columnsToSelect.contains(name);
	}

	@Override
	public String toString() {

		try {
			return this.generateSQL(null);
		} catch (DBException e) {
			throw new RuntimeException(e);
		}
	}
}
