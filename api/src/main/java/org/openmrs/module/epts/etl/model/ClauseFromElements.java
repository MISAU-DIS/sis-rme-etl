package org.openmrs.module.epts.etl.model;

import java.util.ArrayList;
import java.util.List;

import org.openmrs.module.epts.etl.utilities.CommonUtilities;

public class ClauseFromElements {
	public static final String LEFT_JOIN_CLAUSE = "LEFT";

	public static final String RIGHT_JOIN_CLAUSE = "RIGHT";

	public static final String INNER_JOIN_CLAUSE = "INNER";

	static CommonUtilities utilities = CommonUtilities.getInstance();

	private int firstTabPosition;

	private int firstTabAliasPosition;

	private int secondTabPosition;

	private int secondTabAliasPosition;

	private int onClausePosition;

	private String firstTab;

	private String firstTabAlias;

	private String joinClause;

	private String secondTab;

	private String secondTabAlias;

	private String joinCondition;

	public ClauseFromElements() {
		this.firstTabPosition = -1;
		this.firstTabAliasPosition = -1;

		this.secondTabPosition = -1;
		this.secondTabAliasPosition = -1;

		this.firstTab = "";
		this.firstTabAlias = "";

		this.secondTab = "";
		this.secondTabAlias = "";
	}

	public int getSecondTabAliasPosition() {
		return this.secondTabAliasPosition;
	}

	public void setSecondTabAliasPosition(int secondTabAliasPosition) {
		this.secondTabAliasPosition = secondTabAliasPosition;
	}

	public int getOnClausePosition() {
		return this.onClausePosition;
	}

	public void setOnClausePosition(int onClausePosition) {
		this.onClausePosition = onClausePosition;
	}

	public String getFirstTab() {
		return this.firstTab;
	}

	public void setFirstTab(String firstTab) {
		this.firstTab = firstTab;
	}

	public String getFirstTabAlias() {
		return this.firstTabAlias;
	}

	public void setFirstTabAlias(String firstTabAlias) {
		this.firstTabAlias = firstTabAlias;
	}

	public String getJoinClause() {
		return this.joinClause;
	}

	public void setJoinClause(String joinClause) {
		this.joinClause = joinClause;
	}

	public String getSecondTab() {
		return this.secondTab;
	}

	public void setSecondTab(String secondTab) {
		this.secondTab = secondTab;
	}

	public String getSecondTabAlias() {
		return this.secondTabAlias;
	}

	public void setSecondTabAlias(String secondTabAlias) {
		this.secondTabAlias = secondTabAlias;
	}

	public String getJoinCondition() {
		return this.joinCondition;
	}

	public void setJoinCondition(String joinCondition) {
		this.joinCondition = joinCondition;
	}

	public void changeTablePositions() {
		String bkTable1 = this.firstTab;
		String bkTable1Alias = this.firstTabAlias;

		this.firstTab = this.secondTab;
		this.firstTabAlias = this.secondTabAlias;

		this.secondTab = bkTable1;
		this.secondTabAlias = bkTable1Alias;
	}

	@Override
	public String toString() {
		return (this.firstTab + " " + this.firstTabAlias).trim() + " " + this.joinClause + " JOIN "
				+ (this.secondTab + " " + this.secondTabAlias).trim() + " ON " + this.joinCondition;
	}

	/**
	 * Indica se a string passada pelo parametro é uma clausula de juncao "LEFT",
	 * "INNER", "RIGHT"
	 * 
	 * @param dump
	 * @return
	 */
	public static boolean isJoinClause(String sql) {
		return utilities.isStringIn(sql, LEFT_JOIN_CLAUSE, INNER_JOIN_CLAUSE, RIGHT_JOIN_CLAUSE);
	}

	/**
	 * @param dump
	 * @return
	 */
	public static boolean isConditionConcatenation(String sql) {
		return utilities.isStringIn(sql, "AND", "OR");
	}

	private static boolean isReservedWord(String sql) {
		return utilities.isStringIn(sql, LEFT_JOIN_CLAUSE, INNER_JOIN_CLAUSE, RIGHT_JOIN_CLAUSE, "ON", "AND", "OR");
	}

	/**
	 * Gera
	 * 
	 * @param clauseFlormString
	 * @return
	 */
	public static void generateAllFromClauseFromString(String clauseFromString,
			List<ClauseFromElements> allreadyGeneratedClause) {
		int i = 1;
		String nextClause = "";
		String newClausulaFromString;
		String[] nextElements;

		if (!utilities.stringHasValue(clauseFromString)) {
			return;
		}

		newClausulaFromString = clauseFromString;

		nextElements = newClausulaFromString.split("[\\s*]+");

		nextClause = utilities.concatStringsWithSeparator(nextClause, nextElements[0], " ");

		for (i = 1; i < nextElements.length; i++) {
			boolean isToCut = isNextEndClause(nextElements[i]) && i > 2;// Indica se nao é pra cortar daqui (Se true,
																		// significa que nao é pra cortar)
			boolean isAtTheEnd = i + 1 == nextElements.length;// Indica se esta no fim da clausula

			if (!isToCut && !isAtTheEnd) {
				nextClause = utilities.concatStringsWithSeparator(nextClause, nextElements[i], " ");
			} else {

				if (isAtTheEnd) {
					nextClause = utilities.concatStringsWithSeparator(nextClause, nextElements[i], " ");
					i++;
				}

				allreadyGeneratedClause.add(generateFromFullClauseFromString(nextClause));
				break;
			}
		}

		if (i == 1) {// A clausula so é composta de uma unica tabela
			allreadyGeneratedClause.add(generateFromFullClauseFromString(nextClause));
		}

		nextClause = "";

		for (int j = i; j < nextElements.length; j++) {
			nextClause = utilities.concatStringsWithSeparator(nextClause, nextElements[j], " ");
		}

		generateAllFromClauseFromString(nextClause, allreadyGeneratedClause);
	}

	public static boolean isNextEndClause(String str) {
		return isJoinClause(str);
	}

	/**
	 * Gera os elementos da clausula from de uma unica tabela ou de duas tabelas
	 * unidas por um "JOIN"
	 * 
	 * @param clauseFlormString
	 * @return
	 */
	public static ClauseFromElements generateFromFullClauseFromString(String clauseFlormString) {
		/*
		 * possible structures 1. table1
		 * 
		 * 2. table1 JOIN_CLAUSE JOIN table2 ON FIED 3. table1 aliastab1 JOIN_CLAUSE
		 * JOIN table2 ON condition 4. table1 JOIN_CLAUSE JOIN table2 aliastab2 ON
		 * condition 5. table1 JOIN_CLAUSE JOIN table2 aliastab2 ON condition
		 */

		ClauseFromElements c = new ClauseFromElements();

		String[] elements = clauseFlormString.split("[\\s*]+");

		if (elements.length == 1) {
			c.firstTab = elements[0];
			c.firstTabPosition = 0;
			c.firstTabAliasPosition = 0;
		} else {
			c.firstTabPosition = isJoinClause(elements[0]) ? -1 : 0;// If isJoinClause, assume there is no firstTab

			c.firstTab = c.firstTabPosition >= 0 ? elements[c.firstTabPosition] : "";

			c.firstTabAliasPosition = c.firstTabPosition >= 0
					? (!isReservedWord(elements[c.firstTabPosition + 1]) ? c.firstTabPosition + 1 : c.firstTabPosition)
					: -1;// If the next word is not a reserved word, assume it is a ALIAS

			c.firstTabAlias = c.firstTabPosition != c.firstTabAliasPosition ? elements[c.firstTabAliasPosition] : "";

			c.joinClause = elements[c.firstTabAliasPosition + 1];

			c.secondTabPosition = c.firstTabAliasPosition + 3;

			c.secondTab = elements[c.secondTabPosition];

			c.secondTabAliasPosition = !isReservedWord(elements[c.secondTabPosition + 1]) ? c.secondTabPosition + 1
					: c.secondTabPosition;

			c.secondTabAlias = c.secondTabAliasPosition != c.secondTabPosition ? elements[c.secondTabAliasPosition]
					: "";

			c.onClausePosition = c.secondTabAliasPosition + 1;

			c.joinCondition = "";

			for (int i = c.onClausePosition + 1; i < elements.length; i++) {
				c.joinCondition = utilities.concatStringsWithSeparator(c.joinCondition, elements[i], " ");
			}
		}
		return c;
	}
}
