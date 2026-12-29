package com.beyond.bycontract.contract.domain.model;

/**
 * Règle d'un champ pour un type de contrat. Le libellé est facultatif : absent, le front garde son libellé par défaut.
 * Le message n'existe que pour un champ obligatoire : il est affiché tel quel quand le champ manque.
 */
public record FieldRule(FieldMode mode, String label, String requiredMessage) {

	public static FieldRule optional() {
		return new FieldRule(FieldMode.OPTIONAL, null, null);
	}

	public static FieldRule optional(String label) {
		return new FieldRule(FieldMode.OPTIONAL, label, null);
	}

	public static FieldRule hidden() {
		return new FieldRule(FieldMode.HIDDEN, null, null);
	}

	public static FieldRule required(String label, String requiredMessage) {
		return new FieldRule(FieldMode.REQUIRED, label, requiredMessage);
	}

	public boolean isHidden() {
		return mode == FieldMode.HIDDEN;
	}

	public boolean isRequired() {
		return mode == FieldMode.REQUIRED;
	}
}
