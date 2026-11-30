package com.beyond.bycontract.template.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Variable d'un modèle, insérée dans le texte sous la forme {{key}} (ex. {{client.nom}}).
 * key : lettre puis lettres, chiffres, « _ » ou « . » (60 caractères au plus). Elle ne change plus une fois la variable créée,
 * car le texte du modèle y fait référence.
 */
public record TemplateVariable(
		String key,
		String label,
		VariableType type,
		boolean required,
		// Valeur proposée par défaut, toujours sous forme de texte (nombre, date ISO, « true »/« false », ou une des options)
		String defaultValue,
		String description,
		// Choix possibles, uniquement pour le type SELECT
		List<String> options
) {

	public static final int MAX_VARIABLES = 100;
	private static final Pattern KEY = Pattern.compile("^[A-Za-z][A-Za-z0-9_.]{0,59}$");
	private static final int MAX_OPTIONS = 50;

	/** Retourne une version normalisée et valide (IllegalArgumentException sinon, donc 400). */
	public TemplateVariable validated() {
		String cleanKey = key == null ? "" : key.trim();
		if (!KEY.matcher(cleanKey).matches()) {
			throw new IllegalArgumentException("Nom de variable invalide « " + key + " » : une lettre puis des lettres, chiffres, « _ » ou « . » (60 caractères au plus).");
		}
		if (type == null) {
			throw new IllegalArgumentException("Le type de la variable « " + cleanKey + " » est obligatoire.");
		}

		String cleanLabel = label == null || label.isBlank() ? cleanKey : label.trim();
		if (cleanLabel.length() > 100) {
			throw new IllegalArgumentException("Le libellé de la variable « " + cleanKey + " » ne doit pas dépasser 100 caractères.");
		}
		String cleanDescription = blankToNull(description);
		if (cleanDescription != null && cleanDescription.length() > 300) {
			throw new IllegalArgumentException("La description de la variable « " + cleanKey + " » ne doit pas dépasser 300 caractères.");
		}
		String cleanDefault = blankToNull(defaultValue);
		if (cleanDefault != null && cleanDefault.length() > 500) {
			throw new IllegalArgumentException("La valeur par défaut de la variable « " + cleanKey + " » ne doit pas dépasser 500 caractères.");
		}

		List<String> cleanOptions = cleanOptions(cleanKey);
		validateDefault(cleanKey, cleanDefault, cleanOptions);

		return new TemplateVariable(cleanKey, cleanLabel, type, required, cleanDefault, cleanDescription, cleanOptions);
	}

	/** Valide la liste entière : au plus 100 variables, clés uniques (sans tenir compte de la casse). */
	public static List<TemplateVariable> validatedList(List<TemplateVariable> variables) {
		if (variables == null) {
			return List.of();
		}
		if (variables.size() > MAX_VARIABLES) {
			throw new IllegalArgumentException("Un modèle ne peut pas avoir plus de " + MAX_VARIABLES + " variables.");
		}
		Set<String> seen = new HashSet<>();
		List<TemplateVariable> result = new ArrayList<>();
		for (TemplateVariable variable : variables) {
			if (variable == null) {
				throw new IllegalArgumentException("Une variable est vide.");
			}
			TemplateVariable valid = variable.validated();
			if (!seen.add(valid.key().toLowerCase(Locale.ROOT))) {
				throw new IllegalArgumentException("La variable « " + valid.key() + " » est définie plusieurs fois.");
			}
			result.add(valid);
		}
		return List.copyOf(result);
	}

	private List<String> cleanOptions(String cleanKey) {
		if (type != VariableType.SELECT) {
			if (options != null && !options.isEmpty()) {
				throw new IllegalArgumentException("La variable « " + cleanKey + " » n'est pas de type SELECT : elle n'a pas d'options.");
			}
			return List.of();
		}
		if (options == null || options.isEmpty() || options.size() > MAX_OPTIONS) {
			throw new IllegalArgumentException("La variable « " + cleanKey + " » (SELECT) doit avoir entre 1 et " + MAX_OPTIONS + " options.");
		}
		Set<String> seen = new HashSet<>();
		List<String> clean = new ArrayList<>();
		for (String option : options) {
			String value = option == null ? "" : option.trim();
			if (value.isEmpty() || value.length() > 100) {
				throw new IllegalArgumentException("Les options de la variable « " + cleanKey + " » doivent faire entre 1 et 100 caractères.");
			}
			if (!seen.add(value)) {
				throw new IllegalArgumentException("L'option « " + value + " » de la variable « " + cleanKey + " » est en double.");
			}
			clean.add(value);
		}
		return List.copyOf(clean);
	}

	private void validateDefault(String cleanKey, String value, List<String> cleanOptions) {
		if (value == null) {
			return;
		}
		try {
			switch (type) {
				case NUMBER, CURRENCY -> new BigDecimal(value);
				case DATE -> LocalDate.parse(value);
				case BOOLEAN -> {
					if (!value.equals("true") && !value.equals("false")) {
						throw new IllegalArgumentException();
					}
				}
				case SELECT -> {
					if (!cleanOptions.contains(value)) {
						throw new IllegalArgumentException();
					}
				}
				default -> {
				}
			}
		} catch (DateTimeParseException | IllegalArgumentException e) {
			throw new IllegalArgumentException("La valeur par défaut de la variable « " + cleanKey + " » ne correspond pas à son type " + type + ".");
		}
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}
}
