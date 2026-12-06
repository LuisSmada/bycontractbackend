package com.beyond.bycontract.letter.domain.model;

import com.beyond.bycontract.contract.domain.exception.ContractStateException;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Lettre de non-reconduction ou de résiliation liée à un contrat. Brouillon modifiable, puis figée dès l'envoi en signature.
 */
@Getter
@AllArgsConstructor
public class Letter {

	private UUID id;
	private UUID contractId;
	// Échéance à laquelle cette lettre répond ; null si elle n'est liée à aucune
	private UUID deadlineId;
	private UUID ownerId;
	private LetterKind kind;
	private String title;
	// Document TipTap, comme le corps d'un contrat
	private JsonNode body;
	private String plainText;
	private LocalDate letterDate;
	// Date limite d'envoi : fin d'expiration moins le préavis ; null si le contrat n'a pas de préavis
	private LocalDate noticeDeadline;
	// Date à laquelle le contrat prend fin
	private LocalDate endDate;
	private LetterStatus status;
	private String signedPdfKey;
	// Date et mode d'envoi déclarés par l'utilisateur ; null tant que la lettre n'est pas envoyée
	private LocalDate sentAt;
	private SendingMethod sentMethod;
	private LocalDateTime createdAt;
	private LocalDateTime modifiedAt;

	public static Letter create(UUID contractId, UUID deadlineId, UUID ownerId, LetterKind kind, String title, JsonNode body, String plainText,
								LocalDate letterDate, LocalDate noticeDeadline, LocalDate endDate, LocalDateTime now) {
		return new Letter(null, contractId, deadlineId, ownerId, kind, title, body, plainText, letterDate, noticeDeadline, endDate,
				LetterStatus.DRAFT, null, null, null, now, now);
	}

	public void assertEditable() {
		if (status != LetterStatus.DRAFT) {
			throw new ContractStateException("La lettre est en cours de signature ou signée : elle n'est plus modifiable.");
		}
	}

	public void update(String newTitle, JsonNode newBody, String newPlainText, LocalDateTime now) {
		assertEditable();
		if (newTitle != null && !newTitle.isBlank()) {
			this.title = newTitle.trim();
		}
		if (newBody != null) {
			this.body = newBody;
			this.plainText = newPlainText == null ? "" : newPlainText;
		} else if (newPlainText != null) {
			this.plainText = newPlainText;
		}
		this.modifiedAt = now;
	}

	public void markAwaitingSignature(LocalDateTime now) {
		assertEditable();
		this.status = LetterStatus.AWAITING_SIGNATURE;
		this.modifiedAt = now;
	}

	// Demande de signature annulée, refusée ou expirée : la lettre redevient modifiable
	public void backToDraft(LocalDateTime now) {
		if (status == LetterStatus.AWAITING_SIGNATURE) {
			this.status = LetterStatus.DRAFT;
			this.modifiedAt = now;
		}
	}

	public void markSigned(String signedPdfKey, LocalDateTime now) {
		this.status = LetterStatus.SIGNED;
		this.signedPdfKey = signedPdfKey;
		this.modifiedAt = now;
	}

	/**
	 * Confirmation par l'utilisateur que la lettre a été envoyée. Possible depuis un brouillon (imprimée et signée à la main) ou
	 * une lettre signée dans l'application ; pas pendant une demande de signature (il faut d'abord l'annuler).
	 */
	public void markSent(LocalDate sentAt, SendingMethod method, LocalDateTime now) {
		if (status == LetterStatus.SENT) {
			throw new ContractStateException("Cette lettre est déjà marquée comme envoyée.");
		}
		if (status == LetterStatus.AWAITING_SIGNATURE) {
			throw new ContractStateException("Une signature est en cours pour cette lettre : annulez-la avant de confirmer l'envoi.");
		}
		this.status = LetterStatus.SENT;
		this.sentAt = sentAt;
		this.sentMethod = method;
		this.modifiedAt = now;
	}

	// Envoyée après la date limite d'envoi du préavis : elle ne protège plus de la reconduction
	public boolean wasSentLate() {
		return sentAt != null && noticeDeadline != null && sentAt.isAfter(noticeDeadline);
	}
}
