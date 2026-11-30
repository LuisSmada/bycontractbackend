package com.beyond.bycontract.letter.domain.model;

public enum SendingMethod {
	REGISTERED_LETTER("Lettre recommandée avec accusé de réception"),
	REGISTERED_EMAIL("Lettre recommandée électronique"),
	EMAIL("Envoyée par email"),
	HAND_DELIVERED("Remise en main propre contre décharge");

	private final String label;

	SendingMethod(String label) {
		this.label = label;
	}

	public String getLabel() {
		return label;
	}
}
