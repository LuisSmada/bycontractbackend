package com.beyond.bycontract.template.domain.model;

/**
 * Origine d'un modèle (champ « scope » des réponses : USER ou GLOBAL) et filtre de la liste (ALL, USER ou GLOBAL).
 * USER : modèle personnel. GLOBAL : modèle fourni par un SUPER_ADMIN, visible de tous une fois publié, non modifiable par les autres.
 */
public enum TemplateScope {
	// Filtre seulement : les miens et les modèles globaux visibles
	ALL,
	USER,
	GLOBAL
}
