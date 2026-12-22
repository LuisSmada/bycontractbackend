package com.beyond.bycontract.support.domain.model;

public enum SupportMessageStatus {
	// Enregistré, pas encore livré au support
	RECEIVED,
	EMAILED,
	// Dernier envoi échoué : retenté tant qu'il reste des essais
	EMAIL_FAILED
}
