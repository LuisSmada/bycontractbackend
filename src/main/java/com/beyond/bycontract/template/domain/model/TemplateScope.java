package com.beyond.bycontract.template.domain.model;

/** Filtre de la liste des modèles. */
public enum TemplateScope {
	// Les miens et les modèles partagés publiés
	ALL,
	// Seulement ceux que j'ai créés
	MINE,
	// Seulement les modèles fournis par BYCONTRACT
	SHARED
}
