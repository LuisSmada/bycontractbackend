package com.beyond.bycontract.deadline.domain.model;

public enum DeadlineStatus {
	OPEN,
	DONE,
	// Clôturée automatiquement (contrat expiré, résilié ou archivé)
	DISMISSED
}
