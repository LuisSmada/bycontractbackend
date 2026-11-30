package com.beyond.bycontract.privacy.domain.model;

/** Actions sensibles tracées pour prouver le respect des droits RGPD (art. 5.2 « responsabilité »). */
public enum PrivacyAuditAction {
	TERMS_ACCEPTED,
	DATA_EXPORTED,
	PASSWORD_CHANGED,
	PASSWORD_RESET,
	ACCOUNT_DELETED
}
