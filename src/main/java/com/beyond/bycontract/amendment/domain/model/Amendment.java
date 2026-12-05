package com.beyond.bycontract.amendment.domain.model;

import com.beyond.bycontract.contract.domain.exception.ContractStateException;
import com.beyond.bycontract.contract.domain.model.ContractTerms;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Avenant à un contrat signé : un document daté qui modifie les conditions du contrat. Brouillon modifiable, figé dès
 * l'envoi en signature, puis appliqué au contrat à sa date d'effet. Un seul avenant non appliqué à la fois par contrat.
 */
@Getter
@AllArgsConstructor
public class Amendment {

	private UUID id;
	private UUID contractId;
	// Échéance à laquelle cet avenant répond ; null s'il n'est lié à aucune
	private UUID deadlineId;
	private UUID ownerId;
	// Numéro d'ordre dans le contrat : 1, 2, 3...
	private int number;
	private String title;
	private AmendmentStatus status;
	// Objet de l'avenant en quelques mots (facultatif)
	private String summary;
	// Date à laquelle l'avenant prend effet ; null = à sa signature
	private LocalDate effectiveDate;
	// Modifications demandées ; null = inchangé
	private ContractTerms changes;
	private JsonNode body;
	private String plainText;
	// Modifications réellement appliquées (champ, avant, après), renseignées à l'application
	private JsonNode appliedChanges;
	private LocalDate signedAt;
	private String signedPdfKey;
	private LocalDateTime appliedAt;
	private LocalDateTime createdAt;
	private LocalDateTime modifiedAt;

	public static Amendment create(UUID contractId, UUID deadlineId, UUID ownerId, int number, String title, String summary, LocalDate effectiveDate,
								   ContractTerms changes, JsonNode body, String plainText, LocalDateTime now) {
		return new Amendment(null, contractId, deadlineId, ownerId, number, title, AmendmentStatus.DRAFT, summary, effectiveDate, changes,
				body, plainText, null, null, null, null, now, now);
	}

	public void assertEditable() {
		if (status != AmendmentStatus.DRAFT) {
			throw new ContractStateException("L'avenant est en cours de signature ou signé : il n'est plus modifiable.");
		}
	}

	public boolean isOpen() {
		return status != AmendmentStatus.APPLIED;
	}

	// Modifie les conditions demandées ; le texte doit ensuite être régénéré ou fourni
	public void updateTerms(String newTitle, String newSummary, LocalDate newEffectiveDate, ContractTerms newChanges, LocalDateTime now) {
		assertEditable();
		if (newTitle != null && !newTitle.isBlank()) {
			this.title = newTitle.trim();
		}
		if (newSummary != null) {
			this.summary = newSummary.isBlank() ? null : newSummary.trim();
		}
		if (newEffectiveDate != null) {
			this.effectiveDate = newEffectiveDate;
		}
		this.changes = newChanges;
		this.modifiedAt = now;
	}

	public void updateContent(JsonNode newBody, String newPlainText, LocalDateTime now) {
		assertEditable();
		this.body = newBody;
		this.plainText = newPlainText;
		this.modifiedAt = now;
	}

	public void markAwaitingSignature(LocalDateTime now) {
		assertEditable();
		this.status = AmendmentStatus.AWAITING_SIGNATURE;
		this.modifiedAt = now;
	}

	// Demande de signature annulée, refusée ou expirée : l'avenant redevient modifiable
	public void backToDraft(LocalDateTime now) {
		if (status == AmendmentStatus.AWAITING_SIGNATURE) {
			this.status = AmendmentStatus.DRAFT;
			this.modifiedAt = now;
		}
	}

	public void markSigned(String signedPdfKey, LocalDate signedAt, LocalDateTime now) {
		if (status != AmendmentStatus.DRAFT && status != AmendmentStatus.AWAITING_SIGNATURE) {
			throw new ContractStateException("Seul un avenant en rédaction ou en attente de signature peut être signé.");
		}
		this.status = AmendmentStatus.SIGNED;
		this.signedPdfKey = signedPdfKey;
		this.signedAt = signedAt;
		this.modifiedAt = now;
	}

	// À sa date d'effet, ou à sa signature si elle est déjà atteinte
	public boolean isDue(LocalDate today) {
		return status == AmendmentStatus.SIGNED && (effectiveDate == null || !effectiveDate.isAfter(today));
	}

	public void markApplied(JsonNode appliedChanges, LocalDateTime now) {
		this.status = AmendmentStatus.APPLIED;
		this.appliedChanges = appliedChanges;
		this.appliedAt = now;
		this.modifiedAt = now;
	}
}
