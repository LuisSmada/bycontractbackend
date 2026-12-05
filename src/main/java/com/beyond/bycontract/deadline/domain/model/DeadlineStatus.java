package com.beyond.bycontract.deadline.domain.model;

public enum DeadlineStatus {
	OPEN,
	DONE,
	// Écartée : clôturée par le système (contrat expiré, résilié ou archivé) ou par l'utilisateur (sans objet)
	DISMISSED
}
