package com.beyond.bycontract.support.domain.model;

import java.util.Arrays;

/** Catégories proposées par le front ; le libellé sert d'objet à l'e-mail reçu par le support. */
public enum SupportCategory {
	QUESTION("Une question"),
	BUG("Un problème technique"),
	BILLING("Abonnement et facturation"),
	FEATURE("Une suggestion");

	private final String label;

	SupportCategory(String label) {
		this.label = label;
	}

	public String label() {
		return label;
	}

	public static SupportCategory parse(String value) {
		if (value != null) {
			for (SupportCategory category : values()) {
				if (category.name().equals(value.trim())) {
					return category;
				}
			}
		}
		throw new IllegalArgumentException("Catégorie inconnue : choisissez parmi " + String.join(", ", Arrays.stream(values()).map(Enum::name).toList()) + ".");
	}
}
