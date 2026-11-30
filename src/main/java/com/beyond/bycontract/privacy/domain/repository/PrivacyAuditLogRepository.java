package com.beyond.bycontract.privacy.domain.repository;

import com.beyond.bycontract.privacy.domain.model.PrivacyAuditAction;

import java.util.UUID;

public interface PrivacyAuditLogRepository {

	/**
	 * Trace une action. La référence utilisateur n'est volontairement pas une clé étrangère :
	 * la trace d'une suppression de compte doit survivre à la suppression. Aucune adresse IP ni email n'est conservé.
	 */
	void record(UUID userRef, PrivacyAuditAction action);
}
