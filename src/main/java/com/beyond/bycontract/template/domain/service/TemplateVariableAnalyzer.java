package com.beyond.bycontract.template.domain.service;

import com.beyond.bycontract.template.domain.model.TemplateVariable;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Repère les variables {{key}} utilisées dans le texte d'un modèle (document TipTap) et les compare aux variables définies. */
public final class TemplateVariableAnalyzer {

	private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{\\s*([A-Za-z][A-Za-z0-9_.]*)\\s*}}");

	private TemplateVariableAnalyzer() {
	}

	/** Clés utilisées dans le texte, dans l'ordre d'apparition, sans doublon. */
	public static Set<String> referencedKeys(JsonNode body) {
		Set<String> keys = new LinkedHashSet<>();
		collect(body, keys);
		return keys;
	}

	/** Utilisées dans le texte mais non définies : elles ne pourront pas être remplies. */
	public static List<String> undefined(JsonNode body, List<TemplateVariable> variables) {
		Set<String> defined = lowerKeys(variables);
		return referencedKeys(body).stream().filter(key -> !defined.contains(key.toLowerCase(Locale.ROOT))).toList();
	}

	/** Définies mais jamais utilisées dans le texte. */
	public static List<String> unused(JsonNode body, List<TemplateVariable> variables) {
		Set<String> used = lowerKeys(referencedKeys(body));
		return variables.stream().map(TemplateVariable::key).filter(key -> !used.contains(key.toLowerCase(Locale.ROOT))).toList();
	}

	private static void collect(JsonNode node, Set<String> keys) {
		if (node == null) {
			return;
		}
		if (node.isObject() && "text".equals(node.path("type").asText()) && node.path("text").isTextual()) {
			Matcher matcher = PLACEHOLDER.matcher(node.path("text").asText());
			while (matcher.find()) {
				keys.add(matcher.group(1));
			}
		}
		node.forEach(child -> collect(child, keys));
	}

	private static Set<String> lowerKeys(List<TemplateVariable> variables) {
		return lowerKeys(variables.stream().map(TemplateVariable::key).toList());
	}

	private static Set<String> lowerKeys(Iterable<String> keys) {
		Set<String> lower = new LinkedHashSet<>();
		keys.forEach(key -> lower.add(key.toLowerCase(Locale.ROOT)));
		return lower;
	}
}
