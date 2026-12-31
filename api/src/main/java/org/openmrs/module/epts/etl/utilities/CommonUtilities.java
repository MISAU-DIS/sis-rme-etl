package org.openmrs.module.epts.etl.utilities;

import java.io.IOException;
import java.io.Serializable;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.sql.Clob;
import java.sql.Connection;
import java.sql.SQLException;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.NoSuchElementException;
import java.util.Properties;
import java.util.Set;
import java.util.Stack;
import java.util.UUID;
import java.util.Vector;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Pattern;

import org.openmrs.module.epts.etl.exceptions.EtlExceptionImpl;
import org.openmrs.module.epts.etl.exceptions.ForbiddenOperationException;
import org.openmrs.module.epts.etl.exceptions.MissingFieldException;
import org.openmrs.module.epts.etl.model.EtlDatabaseObject;
import org.openmrs.module.epts.etl.model.base.EtlObject;
import org.openmrs.module.epts.etl.model.base.VO;
import org.openmrs.module.epts.etl.utilities.db.ColumnValues;
import org.openmrs.module.epts.etl.utilities.db.SQLUtilities;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

public class CommonUtilities implements Serializable {

	private static final int MAX_REMEMBERED_NAMES = 20000;

	private static final Map<String, String> SNAKE_CASE_NAMES = new ConcurrentHashMap<>();

	private static final Map<String, String> CAMEL_CASE_NAMES = new ConcurrentHashMap<>();

	private static final long serialVersionUID = 1L;

	protected static CommonUtilities utilities;

	protected CommonUtilities() {
		// if (utilities != null) throw new OperacaoProibidaException("Ja foi criada uma
		// instancia Utilitarios! Use o metodo Utilitarios.getInstance()!!!!");
	}

	public boolean setHasElement(Set<?> set) {
		return set != null && !set.isEmpty();
	}

	public Date getCurrentDate() {
		return DateAndTimeUtilities.getCurrentDate();
	}

	public int getCurrentYear() {
		return this.extractYear(DateAndTimeUtilities.getCurrentDate());
	}

	public String removeNewline(String str) {
		return str.replaceAll("[\\r\\n]+$", "");
	}

	public String garantirXCaracterOnNumber(long number, int x) {
		return FuncoesGenericas.garantirXCaracterOnNumber(number, x);
	}

	public String garantirXCaracteres(String str, int x) {

		if (!this.stringHasValue(str) || str.length() <= x) {
			return str;
		}

		return str.substring(0, x - 3) + "...";
	}

	public String ident(String str, int totalSize) {
		int numberOfCharacterToIncrise = 0;

		numberOfCharacterToIncrise = totalSize - str.length();

		for (int i = 0; i < numberOfCharacterToIncrise; i++)
			str = " " + str;

		return str;
	}

	public String addAtributeToValidationString(String currentString, long field, String scapeStr) {
		return this.concatStringsWithSeparator(currentString, "" + field, scapeStr);
	}

	public String addAtributeToValidationString(String currentString, char field, String scapeStr) {
		return this.concatStringsWithSeparator(currentString, "" + field, scapeStr);
	}

	public String addAtributeToValidationString(String currentString, Object field, String scapeStr) {
		return this.concatStringsWithSeparator(currentString, "" + field, scapeStr);
	}

	/**
	 * Concatena duas strings com String de separacao
	 * 
	 * @param currentString
	 * @param field
	 * @scapeStr Caracteres de escape, por exemplo "\n" "," "<br>
	 *           "
	 * @return
	 */
	public String concatStringsWithSeparator(String currentString, String toConcant, String scapeStr) {
		return FuncoesGenericas.concatStringsWithSeparator(currentString, toConcant, scapeStr);
	}

	public boolean isStringStartWithAlphabeticalChar(String str) {
		return FuncoesGenericas.isStringStartWithAlphabeticalChar(str);
	}

	public List<?> parseObjectToList(Object obj) {
		return FuncoesGenericas.parseObjectToList(obj);
	}

	public <T> List<T> parseObjectToList_(Object obj, Class<T> objClass_) {
		List<Object> list;

		if (obj == null) {
			return null;
		}

		list = new ArrayList<Object>();

		list.add(obj);

		return this.parseList(list, objClass_);
	}

	@SuppressWarnings("unchecked")
	public <T> T[] parseObjectToArray(T... objts) {
		T[] array;

		if (objts == null) {
			return null;
		}

		array = (T[]) Array.newInstance(objts[0].getClass(), objts.length);

		for (int i = 0; i < objts.length; i++) {
			array[i] = objts[i];
		}

		return array;
	}

	/**
	 * Verifica se a String 'value' encontra se na lista especificada em 'inValue'.
	 * Nao ignora o a caixa ('case'), Case sensitive
	 * 
	 * @param value
	 * @param inValue
	 * @return
	 */
	public boolean isStringIn(String value, String... inValues) {
		return FuncoesGenericas.isStringIn(value, inValues);
	}

	public Character parseToCharacter(char chr) {
		return Character.valueOf(chr);
	}

	public Character[] parseToCharacter(char... toParse) {
		Character[] parsed = new Character[toParse.length];

		int i = 0;

		for (char chr : toParse) {
			parsed[i] = this.parseToCharacter(chr);
			i++;
		}

		return parsed;
	}

	/**
	 * Verifica se uma determinada {@link List} contem todos os elementos passados
	 * pelo parametro
	 * 
	 * @param list lista cujo elementos se pretende verificar
	 * @param o    elementos a verificar
	 * @return true se a lista contem todos os elementos ou false no caso contrario
	 */
	public <T> boolean containsAll(List<T> list, @SuppressWarnings("unchecked") T... o) {

		if (utilities.listHasElement(list)) {

			for (T t : o) {

				if (!list.contains(t)) {
					return false;
				}
			}

			return true;
		}

		return false;
	}

	public String concatStrings(String value, String... inValues) {
		return FuncoesGenericas.concatStrings(value, inValues);
	}

	/**
	 * @param qtdObjects
	 * @param params
	 * @param p
	 * @return Insere um novo objecto num array de Objectos e retorna este ultimo
	 */
	public Object[] addToParams(int qtdObjects, Object[] paramsCorrentes, Object paramAAdicionar) {
		return FuncoesGenericas.setParam(qtdObjects, paramsCorrentes, paramAAdicionar);
	}

	public Object[] setParam(Object[] paramsCorrentes, Object[] paramAAdicionar) {
		return FuncoesGenericas.setParam(paramsCorrentes, paramAAdicionar);
	}

	public void printParams(Object[] params) {
		FuncoesGenericas.printParams(params);
	}

	public String[] trimAll(String[] params) {
		return FuncoesGenericas.trimAll(params);
	}

	public void printParams(List<?> params) {
		FuncoesGenericas.printParams(params);
	}

	/**
	 * Remove a primeira ocorrencia do caracter espa�o
	 * 
	 * @param text
	 * @return
	 */
	public String removeFirstEmptyCharacter(String text) {
		return FuncoesGenericas.removeFirstEmptyCharacter(text);
	}

	public String removeAllEmptySpace(String text) {
		return FuncoesGenericas.removeAllEmptySpace(text);
	}

	public String replaceAllEmptySpace(String text, char replacement) {
		return FuncoesGenericas.replaceAllEmptySpace(text, replacement);
	}

	public String replaceNthOccurrenceWithString(String str, String targetStr, String replacementStr, int n) {
		int occurrenceIndex = -1;
		int currentOccurrence = 0;
		int targetLength;
		StringBuilder sb;

		if (n <= 0) {
			throw new IllegalArgumentException("n must be greater than 0");
		}

		targetLength = targetStr.length();

		for (int i = 0; i <= str.length() - targetLength; i++) {

			if (str.substring(i, i + targetLength).equals(targetStr)) {
				currentOccurrence++;

				if (currentOccurrence == n) {
					occurrenceIndex = i;
					break;
				}
			}
		}

		if (occurrenceIndex == -1) {
			return str; // If the nth occurrence is not found
		}

		// Replace the target substring at the occurrenceIndex with the replacementStr
		sb = new StringBuilder();
		sb.append(str, 0, occurrenceIndex);
		sb.append(replacementStr);
		sb.append(str.substring(occurrenceIndex + targetLength));

		return sb.toString();
	}

	/**
	 * Remove todas as ocorrencias de espa�o superiores a 1
	 * 
	 * @param text
	 * @return
	 */
	public String removeDuplicatedEmptySpace(String text) {
		return FuncoesGenericas.removeDuplicatedEmptySpace(text);
	}

	/**
	 * Forca a aproximacao por excesso do numero recebido pelo parametro
	 * 
	 * @param numero: Valor numerico (inteiro ou decimal)
	 * @return
	 */
	public long forcarAproximacaoPorExcesso(String numero) {
		return FuncoesGenericas.forcarAproximacaoPorExcesso(numero);
	}

	/**
	 * Forca a aproximacao por defeito do numero recebido pelo parametro
	 * 
	 * @param numero: Valor numerico (inteiro ou decimal)
	 * @return
	 */
	public long forcarAproximacaoPorDefeito(String numero) {
		return FuncoesGenericas.forcarAproximacaoPorDefeito(numero);
	}

	/**
	 * Forca a aproximacao por excesso do numero recebido pelo parametro
	 * 
	 * @param numero: Valor numerico (inteiro ou decimal)
	 * @return
	 */
	public long forcarAproximacaoPorExcesso(double numero) {
		return FuncoesGenericas.forcarAproximacaoPorExcesso("" + numero);
	}

	public long aprox(double numero) {
		return FuncoesGenericas.aprox("" + numero);
	}

	public String getNumberInXPrecision(double number, int precision) {
		return FuncoesGenericas.getNumberInXPrecision(number, precision);
	}

	public String formatDateToDDMMYYYY(Date date) {
		return DateAndTimeUtilities.formatToDDMMYYYY(date);
	}

	public String formatDateToDDMMYYYY_HHMISS(Date date) {
		return DateAndTimeUtilities.formatToDDMMYYYY_HHMISS(date);
	}

	/**
	 * Faz o Split de um double, dividindo-o em duas partes atraves do ponto ou
	 * virgula
	 * 
	 * @param numero
	 * @return
	 */
	public long[] splitDoubleNumber(String numero) {
		return FuncoesGenericas.splitDoubleNumber(numero);
	}

	public String[] splitByEmptySpace(String str) {

		if (str == null) {
			return new String[0];
		}

		str = str.trim();

		if (str.isEmpty()) {
			return new String[0];
		}

		return str.split("\\s+");
	}

	public String[] splitByAny(String str, String... tokens) {

		StringBuilder regex;

		if (str == null) {
			return new String[0];
		}

		str = str.trim();

		if (str.isEmpty()) {
			return new String[0];
		}

		regex = new StringBuilder();

		for (String token : tokens) {

			if (token == null || token.isEmpty()) {
				continue;
			}

			if (regex.length() > 0) {
				regex.append("|");
			}

			regex.append(Pattern.quote(token));
		}

		return str.split(regex.toString());
	}

	public String[] splitByAnyAtTopLevel(String str, String... tokens) {

		List<String> result;
		StringBuilder current;
		boolean inSingleQuote = false;
		boolean inDoubleQuote = false;
		int parenthesesLevel = 0;

		if (str == null) {
			return new String[0];
		}

		str = str.trim();

		if (str.isEmpty()) {
			return new String[0];
		}

		result = new ArrayList<>();
		current = new StringBuilder();

		for (int i = 0; i < str.length(); i++) {

			char c = str.charAt(i);

			if (c == '\'' && !inDoubleQuote) {
				inSingleQuote = !inSingleQuote;
				current.append(c);
				continue;
			}

			if (c == '"' && !inSingleQuote) {
				inDoubleQuote = !inDoubleQuote;
				current.append(c);
				continue;
			}

			if (!inSingleQuote && !inDoubleQuote) {

				if (c == '(') {
					parenthesesLevel++;
					current.append(c);
					continue;
				}

				if (c == ')') {
					parenthesesLevel--;

					if (parenthesesLevel < 0) {
						throw new IllegalArgumentException("Unbalanced parentheses in expression: " + str);
					}

					current.append(c);
					continue;
				}

				if (parenthesesLevel == 0) {

					String matchedToken = this.matchTokenAt(str, i, tokens);

					if (matchedToken != null) {
						this.addIfNotBlank(result, current.toString());
						current.setLength(0);

						i += matchedToken.length() - 1;
						continue;
					}
				}
			}

			current.append(c);
		}

		if (parenthesesLevel != 0) {
			throw new IllegalArgumentException("Unbalanced parentheses in expression: " + str);
		}

		this.addIfNotBlank(result, current.toString());

		return result.toArray(new String[0]);
	}

	private void addIfNotBlank(List<String> result, String value) {

		if (value == null) {
			return;
		}

		value = value.trim();

		if (!value.isEmpty()) {
			result.add(value);
		}
	}

	private String matchTokenAt(String str, int index, String... tokens) {

		if (tokens == null || tokens.length == 0) {
			return null;
		}

		for (String token : tokens) {

			if (token == null || token.isEmpty()) {
				continue;
			}

			if (str.regionMatches(true, index, token, 0, token.length())) {
				return token;
			}
		}

		return null;
	}

	/**
	 * Gera o selfId concatenando o id da reparticao (prefixo) com o numero
	 * sequencial.
	 * 
	 * @param numSequencial
	 * @param idReparticao
	 * @return
	 */
	public long generateSelfId(long numSequencial, long idReparticao) {
		return FuncoesGenericas.generateSelfId(numSequencial, idReparticao);
	}

	public UUID generateUUID() {
		return UUID.randomUUID();
	}

	/**
	 * Verifica se o selfId tem a quantidade permitida de digitos e possui o mesmo
	 * prefixo que o reparicaoId
	 * 
	 * @param selfId
	 * @param reparicaoId: reparticao onde foi gerado o id
	 * @param qtdDigitos:  Quantidade de digitos permitidos
	 * @return
	 */
	public boolean isValidSelfId(long selfId, int qtdDigitos, long reparicaoId) {
		return FuncoesGenericas.isValidSelfId(selfId, qtdDigitos, reparicaoId);
	}

	/**
	 * Verifica se o selfId tem a quantidade permitida de digitos
	 * 
	 * @param selfId
	 * @param reparicaoId: reparticao onde foi gerado o id
	 * @param qtdDigitos:  Quantidade de digitos permitidos
	 * @return
	 */
	public boolean isValidSelfId(long selfId, int qtdDigitos) {
		return FuncoesGenericas.isValidSelfId(selfId, qtdDigitos);
	}

	/**
	 * Transforma uma String para o formato de elemento de um array
	 * multi-dimensional. Exemplo: String s = "name.parent"; s =
	 * parseStringToArgArray(s);//s=[name][parent]
	 * 
	 * @param strToParse
	 * @return
	 */
	public String parseStringToArgArray(String strToParse) {
		return FuncoesGenericas.parseStringToArgArray(strToParse);
	}

	/**
	 * Transforma uma String para um array de double. Exemplo: String s =
	 * "14.3,11.4"; double[] d = parseStringToArgArray(s, ",");//d=[14.3][11.4]
	 * 
	 * @param strToParse
	 * @param separator
	 * @return
	 */
	public double[] parseStringToArrayOfDouble(String strToParse, String separator) {
		return FuncoesGenericas.parseStringToArrayOfDouble(strToParse, separator);
	}

	public String parseArrayToString(String[] array) {
		return FuncoesGenericas.parseArrayToString(array);
	}

	/**
	 * Convert uma lista de objectos em lista
	 * 
	 * @param obj
	 * @return
	 */
	@SuppressWarnings("unchecked")
	public <T> List<T> parseToList(T... obj) {
		return FuncoesGenericas.parseToList(obj);
	}

	public <T> List<T> parseArrayToList(T[] array) {
		return FuncoesGenericas.parseArrayToList(array);
	}

	public List<Integer> fillListByInts(int start, int end) {
		return FuncoesGenericas.fillListByInts(start, end);
	}

	public <T> boolean existOnArray(List<T> list, T obj) {
		return FuncoesGenericas.findOnArray(list, obj) != null;
	}

	public <T> boolean existOnArray(T[] array, T obj) {
		return FuncoesGenericas.findOnArray(array, obj) != null;
	}

	public <T> int countQtdOcorrenciaDoRegistoOnList(List<T> list, T obj) {
		return FuncoesGenericas.countQtdOcorrenciaDoRegistoOnList(list, obj);
	}

	public int arraySize(List<?> list) {
		return FuncoesGenericas.arraySize(list);
	}

	public boolean listHasExactlyOneElement(List<?> list) {
		return FuncoesGenericas.arrayHasExactlyOneElement(list);
	}

	public boolean arrayHasMoreThanOneElements(List<?> list) {
		return FuncoesGenericas.arrayHasMoreThanOneElements(list);
	}

	public <T> T getFirstRecordOnArray(List<T> list) {
		return FuncoesGenericas.getFirstRecordOnArray(list);
	}

	public <T> T getLastRecordOnArray(List<T> list) {
		return FuncoesGenericas.getLastRecordOnArray(list);
	}

	/**
	 * Fun��o auxiliar usada para gerar o id do checkbox na tag listcheckbox.tag
	 * 
	 * @return
	 */
	public String generateIdForCheckBox(String name, int pos) {
		return FuncoesGenericas.generateIdForCheckBox(name, pos);
	}

	/**
	 * Concatena duas condicoes dump
	 * 
	 * @param condition
	 * @param otherCondition
	 * @return Condicao SQL composta pela condi��o inicial concatenada a nova
	 *         condi��o
	 */
	public String concatCondition(String condition, String otherCondition) {
		return FuncoesGenericas.concatCondition(condition, otherCondition);
	}

	/**
	 * Concatena duas condicoes dump
	 * 
	 * @param condition
	 * @param otherCondition
	 * @return Condicao SQL composta pela condi��o inicial concatenada a nova
	 *         condi��o
	 */
	public String concatCondition(String condition, String otherCondition, String connector) {
		return FuncoesGenericas.concatCondition(condition, otherCondition, connector);
	}

	public String generateCommaSeparetedNumber(double number) {
		return FuncoesGenericas.generateCommaSeparetedNumber(number);
	}

	/**
	 * /** Verifica se uma determinada String � num�rica ou n�o
	 * 
	 * @param str
	 * @return
	 */
	public boolean isNumeric(String str) {
		return FuncoesGenericas.isNumeric(str);
	}

	/**
	 * Permite formatar um numero para a visualizacao
	 * 
	 * @return
	 */
	public String displayNumberOnStringFormat(double number) {
		return FuncoesGenericas.displayNumberOnStringFormat(number);
	}

	/**
	 * Permite formatar um numero para a visualizacao
	 * 
	 * @return
	 */
	public String displayDoubleOnIntegerFormat(double number) {
		return FuncoesGenericas.displayDoubleOnIntegerFormat(number);
	}

	public double dateDiff(String dataMaior, String dataMenor, String format) throws ParseException {
		return FuncoesGenericas.dateDiff(dataMaior, dataMenor, format);
	}

	public double calculaIdade(String dataMenor, String format) throws ParseException {
		return FuncoesGenericas.calculaIdade(dataMenor, format);
	}

	public double calculaSomaNPrimeirosTermosSerieHarmonica(int n) {
		double soma = 0;

		for (int i = 1; i <= n; i++) {
			double j = i;

			soma += 1 / j;
		}

		return soma;
	}

	public boolean stringHasValue(String string) {
		return FuncoesGenericas.stringHasValue(string);
	}

	public boolean listHasElement(List<?> list) {
		return FuncoesGenericas.arrayHasElement(list);
	}

	public boolean listHasNoElement(List<?> list) {
		return !this.listHasElement(list);
	}

	public boolean listHasElement(ArrayList<?> list) {
		return FuncoesGenericas.arrayHasElement(list);
	}

	public boolean arrayHasElement(Object[] array) {
		return array != null && array.length > 0;
	}

	public int getPosOfElementOnList(List<?> list, Object toFind) {

		if (!this.listHasElement(list)) {
			return -1;
		}

		return list.indexOf(toFind);
	}

	public <T> T findOnList(List<T> list, Object toFind) {
		int pos;

		if (!this.listHasElement(list)) {
			return null;
		}

		pos = this.getPosOfElementOnList(list, toFind);

		return pos >= 0 ? list.get(pos) : null;
	}

	public <T> int getPosOnArray(T[] array, T toFind) {
		return FuncoesGenericas.getPosOnArray(array, toFind);
	}

	public String valorPorExtenso(double num) {
		return FuncoesGenericas.valorPorExtenso(num);
	}

	public ArrayList<String> parseToList(String[] array) {
		return FuncoesGenericas.parseToList(array);
	}

	/**
	 * Procura um elemento na lista passada pelo parametro e retorna a posicao deste
	 * na lista. Se o elemento nao existir na lista, retorna -1;
	 * 
	 * @param list   [Lista contendo todos os elementos]
	 * @param toFind
	 * @return posicao do elemento 'toFind' na lista 'list' ou -1 se o elemento nao
	 *         estiver na lista
	 */
	public int getPosOnArray(List<?> list, Object toFind) throws NoSuchElementException {

		if (list == null) {
			return -1;
		}

		for (int i = 0; i < list.size(); i++)
			if (list.get(i).equals(toFind)) {
				return i;
			}

		throw new NoSuchElementException("O registo não foi encontrado");
	}

	public void removeOnArray(List<?> list, Object toRemove) throws NoSuchElementException {
		int pos;

		if (!FuncoesGenericas.arrayHasElement(list)) {
			throw new NoSuchElementException();
		}
		pos = this.getPosOnArray(list, toRemove);

		list.remove(pos);
	}

	public void removeOnArray(List<?> list, List<?> toRemove) throws NoSuchElementException {

		if (toRemove == null) {
			return;
		}

		for (Object obj : toRemove) {
			int pos = this.getPosOnArray(list, obj);

			list.remove(pos);
		}
	}

	public <E> void updateOnArray(List<E> list, E toUpdate, E newReg) throws NoSuchElementException {
		int pos = this.getPosOnArray(list, toUpdate);

		list.set(pos, newReg);
	}

	/**
	 * Localiza um objecto de uma {@link List}
	 * 
	 * @param list   da qual se pretende recuperar o registo
	 * @param toFind registo a recuperar
	 * @return registo recuperado
	 */
	public <T> T findOnArray(List<T> list, Object toFind) {

		if (list == null || toFind == null) {
			return null;
		}

		for (T current : list)
			if (toFind.equals(current)) {
				return current;
			}

		return null;
	}

	public <T extends Comparable<? super T>> T getMaxOnList(List<T> list) {

		if (!this.listHasElement(list)) {
			return null;
		}

		Collections.sort(list);

		return list.get(list.size() - 1);
	}

	/**
	 * Converte valores clobs para String
	 * 
	 * @param data
	 * @return
	 * @throws RuntimeException: se ocorrer uma SQLException ou IOException
	 */
	public String convertClobToString(java.sql.Clob data) throws RuntimeException {
		return FuncoesGenericas.convertClobToString(data);
	}

	/**
	 * @param data
	 * @param conn
	 * @return
	 * @throws RuntimeException: se ocorrer um SQLException
	 */
	public Clob convertStringToClob(String data, Connection conn) throws RuntimeException, SQLException {
		return FuncoesGenericas.convertStringToClob(data, conn);
	}

	/**
	 * Retorna o caracter na pos-esima posicao no alfabeto portugues A primeira
	 * posicao � a posi��o 1
	 * 
	 * @param pos
	 * @return
	 */
	public char getAlphabeticalCharAt(int pos) {
		return FuncoesGenericas.getAlphabeticalCharAt(pos);
	}

	/**
	 * Retorna o caracter na pos-esima posicao no alfabeto portugues A primeira
	 * posicao � a posi��o 1
	 * 
	 * @param pos
	 * @return
	 */
	public int getPosAlphabeticalChar(char chr) {
		return FuncoesGenericas.getPosAlphabeticalChar(chr);
	}

	public String getFirstCharactersOfString(String originString) {
		String destinationString;

		originString = originString.toUpperCase();

		destinationString = "" + originString.charAt(0);

		for (int i = 1; i < originString.length() - 1; i++) {

			if (originString.charAt(i) == ' ') {
				destinationString += originString.charAt(i + 1);
			}
		}

		return destinationString;
	}

	@SuppressWarnings("unchecked")
	public <T extends Object, S extends Object> List<S> parseList(List<T> list, Class<S> classe) {
		List<S> parsedList;

		if (list == null) {
			return null;
		}

		parsedList = new ArrayList<S>();

		for (T t : list) {
			parsedList.add((S) t);
		}

		return parsedList;
	}

	public <T extends Object> T[] parseListToArray(List<T> list) {

		if (!this.listHasElement(list)) {
			return null;
		}

		@SuppressWarnings("unchecked")
		T[] parsedList = (T[]) Array.newInstance(list.get(0).getClass(), list.size());

		for (int i = 0; i < list.size(); i++) {
			parsedList[i] = list.get(i);
		}

		return parsedList;
	}

	public <T> List<T> cloneList(List<T> list) {
		List<T> parsedList = null;

		if (list == null) {
			return null;
		}

		if (list instanceof ArrayList) {
			parsedList = new ArrayList<T>();
		} else if (list instanceof LinkedList) {
			parsedList = new LinkedList<T>();
		} else if (list instanceof CopyOnWriteArrayList) {
			parsedList = new CopyOnWriteArrayList<T>();
		} else if (list instanceof Stack) {
			parsedList = new Stack<T>();
		} else if (list instanceof Vector) {
			parsedList = new Vector<T>();
		} else if (list instanceof CopyOnWriteArrayList) {
			parsedList = new CopyOnWriteArrayList<T>();
		} else {
			throw new IllegalArgumentException("List not suppotted");
		}

		for (T t : list) {
			parsedList.add((T) t);
		}

		return parsedList;
	}

	public double max(double... num) {
		return FuncoesGenericas.max(num);
	}

	public double min(double... num) {
		return FuncoesGenericas.min(num);
	}

	public <T> List<T> copyList(List<T> list, int start, int end) {
		List<T> parsedList = null;

		if (list == null) {
			return null;
		}

		if (list instanceof ArrayList) {
			parsedList = new ArrayList<T>();
		} else if (list instanceof LinkedList) {
			parsedList = new LinkedList<T>();
		} else if (list instanceof CopyOnWriteArrayList) {
			parsedList = new CopyOnWriteArrayList<T>();
		} else if (list instanceof Stack) {
			parsedList = new Stack<T>();
		} else if (list instanceof Vector) {
			parsedList = new Vector<T>();
		} else if (list instanceof CopyOnWriteArrayList) {
			parsedList = new CopyOnWriteArrayList<T>();
		} else {
			throw new IllegalArgumentException("List not suppotted");
		}

		for (int i = start; i <= end; i++) {
			parsedList.add((T) list.get(i));
		}

		return parsedList;
	}

	public boolean isBetween(double number, double interval_1, double interval_N) {
		return FuncoesGenericas.isBetween(number, interval_1, interval_N);
	}

	public boolean isValidAno(int ano) {
		return DateAndTimeUtilities.isValidAno(ano);
	}

	public boolean isValidAno(int ano, int minAno, int maxAno) {
		return DateAndTimeUtilities.isValidAno(ano, minAno, maxAno);
	}

	public String formatDateToYYYY(Date date) {
		return "" + DateAndTimeUtilities.getYear(date);
	}

	public int extractYear(Date date) {
		return DateAndTimeUtilities.getYear(date);
	}

	public int extractHours(Date date) {
		return DateAndTimeUtilities.getHours(date);
	}

	public int extractMinutes(Date date) {
		return DateAndTimeUtilities.getMinutes(date);
	}

	public String capitalize(String str) {

		if (!this.stringHasValue(str)) {
			return str;
		}

		return str.toUpperCase().charAt(0) + str.toLowerCase().substring(1);
	}

	public String deCapitalize(String str) {

		if (!this.stringHasValue(str)) {
			return str;
		}

		return str.toLowerCase().charAt(0) + str.substring(1);
	}

	/**
	 * Converte um Json em objecto
	 * 
	 * @param clazz Classe do objecto
	 * @param json  a converter
	 * @return objecto convertido
	 */
	public <T> T loadObjectFormJSON(Class<T> clazz, String json) {

		try {
			return new ObjectMapperProvider().getContext(clazz).readValue(json, clazz);
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}

	/**
	 * Converte um objecto em Json
	 * 
	 * @param objecto a converter
	 * @return O JSON correspondente a este objecto
	 */
	public String parseToJSON(Object objecto) {

		try {
			return new ObjectMapperProvider().getContext(objecto.getClass()).writeValueAsString(objecto);
		} catch (JsonProcessingException e) {
			throw new RuntimeException(e);
		}
	}

	/**
	 * Converte um objecto em Json
	 * 
	 * @param objecto a converter
	 * @return O JSON correspondente a este objecto
	 */
	public String parseListToJSON(List<? extends Object> objecto) {

		try {
			return new ObjectMapperProvider().getContext(List.class).writeValueAsString(objecto);
		} catch (JsonProcessingException e) {
			throw new RuntimeException(e);
		}
	}

	public String parseToJSON(Map<String, Object> map) {
		List<Map<String, Object>> mapers = new ArrayList<Map<String, Object>>();

		mapers.add(map);

		return this.parseToJSON(mapers);
	}

	private JsonNode parseToArrayNode(List<Map<String, Object>> maps) {
		ObjectMapper mapper = new ObjectMapper();

		if (maps.size() == 1) {
			return this.createJSONNode(mapper, maps.get(0));
		} else {
			ArrayNode arrayNode = mapper.createArrayNode();

			for (Map<String, Object> map : maps) {

				ObjectNode objectNode = this.createJSONNode(mapper, map);

				arrayNode.add(objectNode);
			}
			return arrayNode;
		}
	}

	@SuppressWarnings("deprecation")
	public <T extends Object> T createInstance(Class<T> instanceClass) {

		try {
			return instanceClass.newInstance();
		} catch (InstantiationException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		} catch (IllegalAccessException e) {
			e.printStackTrace();

			throw new RuntimeException(e);
		}
	}

	@SuppressWarnings("unchecked")
	private ObjectNode createJSONNode(ObjectMapper mapper, Map<String, Object> map) {
		ObjectNode objectNode = mapper.createObjectNode();

		for (Map.Entry<String, Object> entry : map.entrySet()) {

			if (entry.getValue() instanceof List) {
				objectNode.putPOJO(entry.getKey(), this.parseToArrayNode((List<Map<String, Object>>) entry.getValue()));
			} else if (entry.getValue() instanceof Map) {
				objectNode.putPOJO(entry.getKey(), this.parseToArrayNode((Map<String, Object>) entry.getValue()));
			} else {
				this.putObjectOnNode(objectNode, entry);
			}
		}
		return objectNode;
	}

	private JsonNode parseToArrayNode(Map<String, Object> map) {
		List<Map<String, Object>> mapers = new ArrayList<Map<String, Object>>();

		mapers.add(map);
		return this.parseToArrayNode(mapers);
	}

	public String parseToJSON(List<Map<String, Object>> maps) {
		return this.parseToArrayNode(maps).toString();
		/*
		 * ObjectMapper mapper = new ObjectMapper(); try {
		 * 
		 * return
		 * mapper.writerWithDefaultPrettyPrinter().writeValueAsString(parseToArrayNode(
		 * maps)); } catch (JsonProcessingException e) { throw new RuntimeException(e);
		 * }
		 */
	}

	private void putObjectOnNode(ObjectNode objectNode, Map.Entry<String, Object> entry) {

		if (entry.getValue() instanceof String) {
			objectNode.put(entry.getKey(), entry.getValue().toString());
		} else if (entry.getValue() instanceof Long) {
			objectNode.put(entry.getKey(), Long.parseLong(entry.getValue().toString()));
		} else if (entry.getValue() instanceof Integer) {
			objectNode.put(entry.getKey(), Integer.parseInt(entry.getValue().toString()));
		} else {
			throw new ForbiddenOperationException("Tipo de dado nao suportado");
		}
	}

	public JsonNode parseToJSONObject(String json) {

		try {
			return new ObjectMapper().readTree(json);
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}

	public <T extends VO> String generateCsvHeader(T firstObj, List<String> excludedFields, String delimiter) {
		StringBuilder csvBuilder = new StringBuilder();

		List<org.openmrs.module.epts.etl.model.Field> allFields = firstObj.getFields();

		List<org.openmrs.module.epts.etl.model.Field> fieldsToInclude;
		List<String> headers;

		if (excludedFields != null) {
			fieldsToInclude = new ArrayList<>();

			for (org.openmrs.module.epts.etl.model.Field field : allFields) {

				if (utilities.containsAll(excludedFields, field.getName())) {
					continue;
				}

				fieldsToInclude.add(field);
			}
		} else {
			fieldsToInclude = allFields;
		}

		headers = org.openmrs.module.epts.etl.model.Field.parseAllToListOfName(fieldsToInclude);

		csvBuilder.append(String.join(delimiter, headers)).append("\n");

		return csvBuilder.toString();
	}

	public String parseToCSVWithoutHeader(List<? extends VO> objs, List<String> excludedFields, String delimiter) {
		StringBuilder csvBuilder;

		if (objs == null || objs.isEmpty()) {
			return "";
		}

		csvBuilder = new StringBuilder();

		for (VO obj : objs) {
			List<String> values = obj.getFieldValuesAsString(excludedFields);

			csvBuilder.append(String.join(delimiter, values)).append("\n");
		}

		return csvBuilder.toString();
	}

	public <T extends VO> String generateTabDelimitedHeader(T firstObj) {
		StringBuilder csvBuilder = new StringBuilder();

		List<String> headers = org.openmrs.module.epts.etl.model.Field.parseAllToListOfName(firstObj.getFields());

		csvBuilder.append(String.join("\t\t\t\t", headers)).append("\n");

		return csvBuilder.toString();
	}

	public String parseToTabDelimitedWithoutHeader(List<? extends VO> objs) {
		StringBuilder tabBuilder;

		if (objs == null || objs.isEmpty()) {
			return "";
		}

		tabBuilder = new StringBuilder();

		for (VO obj : objs) {
			List<String> values = obj.getFieldValuesAsString();

			// Join the values with tabs and append to the StringBuilder with a newline
			tabBuilder.append(String.join("\t\t\t\t", values)).append("\n");
		}

		return tabBuilder.toString();
	}

	public String toUpperCase(String str) {

		if (this.stringHasValue(str)) {
			return str.toUpperCase();
		}

		return str;
	}

	public String toLowerCase(String str) {

		if (this.stringHasValue(str)) {
			return str.toLowerCase();
		}

		return str;
	}

	public String convertTableAttNameToClassAttName(String tableAttName) {
		String[] attParts = tableAttName.split("_");

		String attName = attParts[0];

		for (int i = 1; i < attParts.length; i++) {
			attName += utilities.capitalize(attParts[i]);
		}

		return attName;
	}

	public boolean isValidUUID(String str) {

		try {
			UUID.fromString(str);
			return true;
		} catch (IllegalArgumentException ex) {
			return false;
		}
	}

	public String scapeQuotationMarks(String str) {

		if (str == null) {
			return null;
		}

		str = new String(str.replaceAll("\"", "\\\\\""));

		str = str.replaceAll("\\\\\\\\", "\\\\\\\\\\\\");

		return str;
	}

	public String removeEscapedQuotes(String value) {

		if (value == null || value.isEmpty()) {
			return value;
		}

		return value.replace("\\\"", "\"");
	}

	public String delemeterWithCotationMarks(String str) {
		return this.quote(str);
	}

	public String removeLastChar(String str) {
		return str.substring(0, str.length() - 1);
	}

	public String removeFirsChar(String str) {
		return str.substring(1, str.length());
	}

	public String removeCharactersOnString(String str, String... characters) {

		if (!this.stringHasValue(str) || characters == null) {
			return str;
		}

		for (String c : characters) {
			str = str.replaceAll(c, "");
		}

		return str;
	}

	public String resolveScapeCharacter(String str) {
		char scapeCaracter = '\\';
		String resolved = "";

		if (!this.stringHasValue(str)) {
			return str;
		}

		for (int i = 0; i < str.length(); i++) {

			if (str.charAt(i) == scapeCaracter) {

				if (i + 1 < str.length()) {

					if (!this.isSpecialCharacter(str.charAt(i + 1))) {
						// Force to be scaped
						resolved += str.charAt(i) + "\\";
					} else {
						resolved += str.charAt(i);
					}
				} else {
					// Force to be scaped
					resolved += str.charAt(i) + "\\";
				}
			} else {
				resolved += str.charAt(i);
			}
		}

		return resolved;
	}

	private boolean isSpecialCharacter(char charAt) {
		char[] spectials = { '\\', '\"' };

		return this.getPosOnArray(spectials, charAt) >= 0;
	}

	private int getPosOnArray(char[] array, char toFind) {

		for (int i = 0; i < array.length; i++) {

			if (array[i] == toFind) {
				return i;
			}
		}

		return -1;
	}

	public String quote(String strToQuote) {

		if (strToQuote == null) {
			return strToQuote;
		}

		return "\"" + strToQuote + "\"";
	}

	/**
	 * Create a map populated with an initial entries passed by parameter
	 * 
	 * @param params the entries which will populate the map. It's an array which
	 *               emulate a map entries in this format [key1, val1, key2, val2,
	 *               key3, val3, ..]
	 * @return the generated map
	 * @throws ForbiddenOperationException when the params array length is not odd
	 */
	public Map<String, Object> fastCreateMap(Object... params) throws ForbiddenOperationException {
		Map<String, Object> map;
		int paramsSize;

		if (params.length % 2 != 0) {
			throw new ForbiddenOperationException("The parameters for fastCreatMap must be pars <K1, V1>, <K2, V2>");
		}

		map = new HashMap<>();

		paramsSize = params.length / 2;

		for (int set = 1; set <= paramsSize; set++) {
			int pos = set * 2 - 1;

			map.put(((String) params[pos - 1]), params[pos]);
		}

		return map;
	}

	public Object getFieldValueOnFieldList(List<org.openmrs.module.epts.etl.model.Field> fields, String fieldName)
			throws ForbiddenOperationException {

		if (!utilities.listHasElement(fields)) {
			return null;
		}

		for (int i = 0; i < fields.size(); i++) {
			org.openmrs.module.epts.etl.model.Field field = fields.get(i);

			if (field.getName().equals(fieldName)) {
				return field.getValue();
			}
		}

		throw new ForbiddenOperationException("The field '" + fieldName + "' was not found on list of fields");

	}

	public Object getFieldValue(EtlObject obj, String fieldName) throws ForbiddenOperationException {
		return this.getFieldValue(obj.getObjectName(), obj, fieldName);
	}

	public Object getFieldValue(Object obj, String fieldName) throws MissingFieldException {
		return this.getFieldValue(obj.getClass().getName(), obj, fieldName);
	}

	private Object getFieldValue(String objectName, Object obj, String fieldName) throws MissingFieldException {

		for (Field field : this.getInstanceFields(obj)) {

			if (utilities.equalsFieldsName(field.getName(), fieldName)) {

				try {
					return field.get(obj);
				} catch (IllegalArgumentException e) {
					throw new RuntimeException(e);
				} catch (IllegalAccessException e) {
					throw new RuntimeException(e);
				}
			}
		}

		throw new MissingFieldException(fieldName, objectName);
	}

	public void setFieldValue(Object obj, String fieldName, Object fieldValue) {
		Field f = this.getField(obj, fieldName);

		if (f != null) {

			try {
				f.set(obj, fieldValue);
			} catch (IllegalArgumentException | IllegalAccessException e) {
				throw new EtlExceptionImpl(e);
			}
		} else {
			throw new EtlExceptionImpl("Field '" + fieldName + "' not found on object " + obj);
		}

	}

	public Field getField(Object obj, String fieldName) throws ForbiddenOperationException {

		for (Field field : this.getInstanceFields(obj)) {

			if (field.getName().equals(fieldName)) {
				return field;
			}
		}

		throw new ForbiddenOperationException(
				"The field '" + fieldName + "' was not found on object '" + obj.getClass().getName() + "'");

	}

	public Class<?> getFieldType(Object obj, String fieldName) {
		return this.getField(obj, fieldName).getType();
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	public Object parseValue(Object value, Class<?> destinationType) {

		String str;
		boolean isBoolean;

		if (value == null) {
			return null;
		}

		// 🔹 já compatível
		if (destinationType.isAssignableFrom(value.getClass())) {
			return value;
		}

		str = value.toString().trim();

		// 🔹 String
		if (destinationType == String.class) {
			return str;
		}

		// 🔹 Boolean
		isBoolean = utilities.isStringIn(value.toString(), "true", "false");// Forcado devido a um bug dificil
																			// de analiisar

		if (isBoolean || destinationType == Boolean.class || destinationType == boolean.class) {
			return this.parseBoolean(str);
		}

		// 🔹 Integer
		if (destinationType == Integer.class || destinationType == int.class) {
			return ColumnValues.toInteger(parseNumber(str));
		}

		// 🔹 Long
		if (destinationType == Long.class || destinationType == long.class) {
			return ColumnValues.toLong(parseNumber(str));
		}

		// 🔹 Double
		if (destinationType == Double.class || destinationType == double.class) {
			return ColumnValues.toDecimal(parseNumber(str));
		}

		if (destinationType == Number.class) {
			return ColumnValues.toNumber(parseNumber(str));
		}

		// 🔹 Character
		if (destinationType == Character.class || destinationType == char.class) {

			if (str.length() != 1) {
				throw new IllegalArgumentException("Cannot convert to char: " + str);
			}
			return str.charAt(0);
		}

		// 🔹 Enum
		if (destinationType.isEnum()) {
			return Enum.valueOf((Class<Enum>) destinationType, str);
		}

		// 🔹 LocalDate
		if (destinationType == java.time.LocalDate.class) {
			return java.time.LocalDate.parse(str);
		}

		// 🔹 LocalDateTime
		if (destinationType == java.time.LocalDateTime.class) {
			return java.time.LocalDateTime.parse(str);
		}

		// 🔹 Date (java.util.Date)
		if (destinationType == java.util.Date.class) {

			try {
				String format = DateAndTimeUtilities.determineDateFormat(str);
				java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat(format);

				return sdf.parse(str);
			} catch (Exception e) {
				throw new RuntimeException("Error parsing date: " + str, e);
			}
		}

		// 🔹 fallback
		throw new IllegalArgumentException(
				"Unsupported conversion from " + value.getClass() + " to " + destinationType);
	}

	public Boolean parseBoolean(Object obj) {

		if (obj instanceof Boolean) {
			return (Boolean) obj;
		}

		return utilities.isStringIn(obj.toString().toLowerCase(), "true", "1");
	}

	/**
	 * Retorna todos os atributos de instancia de da classe de um objecto
	 * independentemento do modificador de acesso
	 * 
	 * @return todos os atributos de instancia de da classe de um objecto
	 *         independentemento do modificador de acesso
	 */
	public List<Field> getInstanceFields(Object obj) {
		List<Field> fields = new ArrayList<Field>();
		Class<?> cl = obj.getClass();

		while (cl != null) {
			Field[] in = cl.getDeclaredFields();

			for (int i = 0; i < in.length; i++) {
				Field field = in[i];

				if (Modifier.isStatic(field.getModifiers())) {
					continue;
				}
				field.setAccessible(true);
				fields.add(field);
			}
			cl = cl.getSuperclass();
		}
		return fields;
	}

	public void throwReviewMethodException() {
		throw new ForbiddenOperationException("Review the method calling me");
	}

	public void throwForbiddenMethodException() {
		throw new ForbiddenOperationException("This method is forbidden");
	}

	public int getAvailableProcessors() {
		Runtime runtime = Runtime.getRuntime();

		return runtime.availableProcessors();
	}

	/**
	 * Converte o nome de um atributo para snake_case.
	 *
	 * Exemplos: imageFile => image_file etl.openmrs.base_url =>
	 * etl_openmrs_base_url patientId => patient_id
	 *
	 * @param fieldName nome do atributo
	 * @return nome da coluna correspondente ao atributo
	 */
	public String parsetoSnakeCase(String fieldName) {
		String name;

		if (fieldName == null || fieldName.isEmpty()) {
			return fieldName;
		}

		name = SNAKE_CASE_NAMES.get(fieldName);

		if (name == null) {
			name = this.convertToSnakeCase(fieldName);

			remember(SNAKE_CASE_NAMES, fieldName, name);
		}

		return name;
	}

	private String convertToSnakeCase(String fieldName) {
		return fieldName.replace('.', '_').replaceAll("([a-z])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT);
	}

	public String parseToCamelCase(String token) {
		String name;

		if (token == null || token.isBlank()) {
			return token;
		}

		name = CAMEL_CASE_NAMES.get(token);

		if (name == null) {
			name = this.convertToCamelCase(token);

			remember(CAMEL_CASE_NAMES, token, name);
		}

		return name;
	}

	private String convertToCamelCase(String token) {

		StringBuilder camelCase;
		String[] parts;
		boolean firstPart = true;

		// Already a single token: just ensure camelCase starts lowercase
		if (!token.contains("_")) {
			return Character.toLowerCase(token.charAt(0)) + token.substring(1);
		}

		camelCase = new StringBuilder();

		parts = token.replace('.', '_').split("_+");

		for (String part : parts) {

			if (part.isEmpty()) {
				continue;
			}

			if (firstPart) {

				camelCase.append(part.toLowerCase(Locale.ROOT));

				firstPart = false;

				continue;
			}

			camelCase.append(Character.toUpperCase(part.charAt(0)));

			if (part.length() > 1) {

				camelCase.append(part.substring(1).toLowerCase(Locale.ROOT));
			}
		}

		return camelCase.toString();
	}

	/**
	 * Removes spaces between the next word and the previous within a "."
	 * 
	 * @param input
	 * @return
	 */
	public String removeSpacesBeforeAndAfterPeriod(String input) {
		// Remove spaces before the period
		String noSpaceBeforePeriod = input.replaceAll("\\s+\\.", ".");

		// Remove spaces after the period
		return noSpaceBeforePeriod.replaceAll("\\.\\s+", ".");
	}

	/**
	 * Masks the ocurrence of token by a given mask E.g <br>
	 * String input = "love is blind";<br>
	 * String token = "love";<br>
	 * char maskChar = '#';<br>
	 * result="#### is blind"
	 * 
	 * @param input    the input to mask
	 * @param token    the token to be masked
	 * @param maskChar the mask
	 * @return the input which masked token
	 */
	public String maskToken(String input, String token, char maskChar) {
		String mask;

		if (input == null || token == null || token.isEmpty()) {
			return input;
		}

		mask = new String(new char[token.length()]).replace('\0', maskChar);

		return input.replace(token, mask);
	}

	public boolean isNumericType(Class<?> fieldType) {
		return Number.class.isAssignableFrom(fieldType) || fieldType == int.class || fieldType == long.class
				|| fieldType == double.class || fieldType == float.class || fieldType == short.class
				|| fieldType == byte.class;
	}

	public boolean isBooleanType(Class<?> fieldType) {
		return Boolean.class.isAssignableFrom(fieldType) || fieldType == boolean.class;
	}

	public boolean isDateType(Class<?> fieldType) {
		return Date.class.isAssignableFrom(fieldType) || fieldType == Date.class;
	}

	public <T> T tryToReplacePlaceholders(T toReplace, EtlDatabaseObject src) {

		if (src != null) {
			return SQLUtilities.tryToReplaceParamsInQuery(toReplace, src);
		}

		return toReplace;
	}

	public <T> List<T> tryToReplacePlaceholdersAll(List<T> toReplace, EtlDatabaseObject src) {

		List<T> replaced;

		if (toReplace == null) {
			return null;
		}

		replaced = new ArrayList<>(toReplace.size());

		for (T r : toReplace) {
			replaced.add(utilities.tryToReplacePlaceholders(r, src));
		}

		return replaced;
	}

	public boolean objectHasValue(Object obj) {
		return obj != null && this.stringHasValue(obj.toString());
	}

	public <T> List<T> fastCreateList() {
		return new ArrayList<>();
	}

	public List<org.openmrs.module.epts.etl.model.Field> generateObjectFields(Object obj) {
		List<org.openmrs.module.epts.etl.model.Field> fields = new ArrayList<>();
		Class<?> cl = obj.getClass();

		while (cl != null) {
			java.lang.reflect.Field[] in = cl.getDeclaredFields();

			for (int i = 0; i < in.length; i++) {
				java.lang.reflect.Field instanceField = in[i];
				org.openmrs.module.epts.etl.model.Field f;

				if (Modifier.isStatic(instanceField.getModifiers())) {
					continue;
				}

				instanceField.setAccessible(true);

				f = org.openmrs.module.epts.etl.model.Field.fastCreateWithType(instanceField.getName(),
						instanceField.getType().getTypeName());

				f.setAttDefinedElements(null);

				try {
					f.setValue(instanceField.get(obj));
				} catch (IllegalArgumentException | IllegalAccessException e) {
					throw new EtlExceptionImpl(e);
				}

				fields.add(f);
			}
			cl = cl.getSuperclass();
		}

		return fields;
	}

	public Properties toProperties(Map<String, ?> map) {

		Properties props = new Properties();

		if (map == null || map.isEmpty()) {
			return props;
		}

		for (Map.Entry<String, ?> entry : map.entrySet()) {

			if (entry.getKey() == null) {
				continue;
			}

			props.setProperty(entry.getKey(), entry.getValue() == null ? "" : entry.getValue().toString());
		}

		return props;
	}

	public boolean containsSpace(String name) {
		return name != null && name.contains(" ");
	}

	public boolean contains(Collection<String> avaliableTableAliases, String str) {
		return this.hasElement(avaliableTableAliases) && avaliableTableAliases.contains(str);
	}

	public boolean hasElement(Collection<String> avaliableTableAliases) {
		return avaliableTableAliases != null && !avaliableTableAliases.isEmpty();
	}

	public boolean hasNoElement(Collection<String> avaliableTableAliases) {
		return !this.hasElement(avaliableTableAliases);
	}

	public boolean equalsFieldsName(String fieldName1, String fieldName2) {
		String camelFieldName;
		String snakeFieldName;

		if (fieldName1.equals(fieldName2)) {
			return true;
		}

		camelFieldName = utilities.parseToCamelCase(fieldName1);
		snakeFieldName = utilities.parsetoSnakeCase(fieldName1);

		return camelFieldName.equals(fieldName2) || snakeFieldName.equals(fieldName2);
	}

	private static Number parseNumber(String text) {

		try {
			return new BigDecimal(text);
		} catch (NumberFormatException e) {
			return Double.parseDouble(text);
		}
	}

	/**
	 * The same names of columns are converted for each record
	 */
	private static void remember(Map<String, String> names, String original, String converted) {

		if (names.size() < MAX_REMEMBERED_NAMES) {
			names.put(original, converted);
		}
	}

	public static synchronized CommonUtilities getInstance() {

		if (utilities == null) {
			utilities = new CommonUtilities();
		}

		return utilities;
	}
}
