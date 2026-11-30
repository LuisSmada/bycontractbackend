package com.beyond.bycontract.signature.domain.model;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Getter
@AllArgsConstructor
public class SignatureRequest {

	private UUID id;
	private UUID idContract;
	// Identifiant de la demande (submission) chez DocuSeal
	private String externalId;
	private SignatureRequestStatus status;
	private List<Signer> signers;
	// SHA-256 du document figé envoyé à la signature
	private String documentHash;
	private String signedDocumentKey;
	private String auditLogKey;
	// SHA-256 du PDF signé final
	private String signedDocumentHash;
	private String declineReason;
	private LocalDateTime expiresAt;
	private LocalDateTime createdAt;
	private LocalDateTime completedAt;
	// Renseigné quand la demande concerne une lettre du contrat et non le contrat lui-même
	private UUID idLetter;
	// Renseigné quand la demande concerne un avenant du contrat
	private UUID idAmendment;

	public static SignatureRequest create(UUID idContract, String externalId, List<Signer> signers, String documentHash, LocalDateTime expiresAt) {
		return new SignatureRequest(null, idContract, externalId, SignatureRequestStatus.PENDING, List.copyOf(signers),
				documentHash, null, null, null, null, expiresAt, LocalDateTime.now(), null, null, null);
	}

	public static SignatureRequest createForLetter(UUID idContract, UUID idLetter, String externalId, List<Signer> signers, String documentHash, LocalDateTime expiresAt) {
		return new SignatureRequest(null, idContract, externalId, SignatureRequestStatus.PENDING, List.copyOf(signers),
				documentHash, null, null, null, null, expiresAt, LocalDateTime.now(), null, idLetter, null);
	}

	public static SignatureRequest createForAmendment(UUID idContract, UUID idAmendment, String externalId, List<Signer> signers, String documentHash, LocalDateTime expiresAt) {
		return new SignatureRequest(null, idContract, externalId, SignatureRequestStatus.PENDING, List.copyOf(signers),
				documentHash, null, null, null, null, expiresAt, LocalDateTime.now(), null, null, idAmendment);
	}

	public boolean isPending() {
		return status == SignatureRequestStatus.PENDING;
	}

	public void markSignerCompleted(String role, Instant at) {
		updateSigner(role, SignerStatus.COMPLETED, at);
	}

	public void decline(String role, String reason) {
		updateSigner(role, SignerStatus.DECLINED, null);
		this.status = SignatureRequestStatus.DECLINED;
		this.declineReason = reason;
	}

	public void complete(String signedDocumentKey, String auditLogKey, String signedDocumentHash) {
		Instant now = Instant.now();
		this.signers = signers.stream()
				.map(signer -> signer.status() == SignerStatus.COMPLETED ? signer : signer.withStatus(SignerStatus.COMPLETED, now))
				.toList();
		this.status = SignatureRequestStatus.COMPLETED;
		this.signedDocumentKey = signedDocumentKey;
		this.auditLogKey = auditLogKey;
		this.signedDocumentHash = signedDocumentHash;
		this.completedAt = LocalDateTime.now();
	}

	public void cancel() {
		this.status = SignatureRequestStatus.CANCELED;
	}

	public void expire() {
		this.status = SignatureRequestStatus.EXPIRED;
	}

	private void updateSigner(String role, SignerStatus newStatus, Instant at) {
		this.signers = signers.stream()
				.map(signer -> signer.role().equals(role) ? signer.withStatus(newStatus, at) : signer)
				.toList();
	}
}
