package com.beyond.bycontract.contract.domain.model;

/** Comportement d'un champ de modalité selon le type de contrat. */
public enum FieldMode {
	HIDDEN,
	OPTIONAL,
	// Exigé à l'envoi en signature, pas à l'enregistrement du brouillon
	REQUIRED
}
