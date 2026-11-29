package com.beyond.bycontract.signature.domain.model;

import java.time.Instant;

/**
 * Un signataire d'une demande de signature. Sérialisé en JSON dans la demande.
 *
 * @param role        rôle utilisé côté DocuSeal pour relier le signataire à ses champs ("Signataire 1"...)
 * @param submitterId identifiant du signataire chez DocuSeal
 */
public record Signer(
		String name,
		String email,
		String role,
		String submitterId,
		SignerStatus status,
		Instant completedAt
) {
	public Signer withStatus(SignerStatus newStatus, Instant at) {
		return new Signer(name, email, role, submitterId, newStatus, at);
	}
}
