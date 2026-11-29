package com.beyond.bycontract.signature.application.dto;

import com.beyond.bycontract.signature.domain.model.SignatureRequestStatus;
import com.beyond.bycontract.signature.domain.model.SignerStatus;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public record SignatureRequestResponse(
		UUID id,
		UUID idContract,
		SignatureRequestStatus status,
		List<SignerResponse> signers,
		LocalDateTime createdAt,
		LocalDateTime expiresAt,
		LocalDateTime completedAt,
		// SHA-256 du document envoyé à la signature
		String documentHash,
		// SHA-256 du PDF signé
		String signedDocumentHash,
		// Lien temporaire (15 min) vers le journal d'audit, une fois la signature terminée
		String auditLogUrl,
		String declineReason
) {
	public record SignerResponse(String name, String email, SignerStatus status, Instant completedAt) {}
}
