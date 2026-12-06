package com.beyond.bycontract.letter.application.dto;

import com.beyond.bycontract.letter.domain.model.LetterKind;
import com.beyond.bycontract.letter.domain.model.LetterStatus;
import com.beyond.bycontract.letter.domain.model.SendingMethod;
import com.beyond.bycontract.signature.application.dto.SignatureRequestResponse;
import com.fasterxml.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public record LetterResponse(
		UUID id,
		UUID contractId,
		// Échéance à laquelle la lettre répond, null si elle n'est liée à aucune
		UUID deadlineId,
		String contractName,
		LetterKind kind,
		LetterStatus status,
		String title,
		JsonNode bodyJson,
		String bodyText,
		LocalDate letterDate,
		// Date limite d'envoi (fin d'échéance moins préavis), null si le contrat n'a pas de préavis
		LocalDate noticeDeadline,
		// Jours restants avant cette date limite (négatif si dépassée), null sans préavis
		Long daysUntilNoticeDeadline,
		// Date de fin du contrat annoncée dans la lettre
		LocalDate endDate,
		// Points d'attention à relire avant l'envoi (préavis dépassé, champs à compléter...)
		List<String> warnings,
		String disclaimer,
		boolean hasSignedPdf,
		// Envoi confirmé par l'utilisateur (statut SENT) : date et mode, null sinon
		LocalDate sentAt,
		SendingMethod sentMethod,
		// Dernière demande de signature de cette lettre, null si aucune
		SignatureRequestResponse signature,
		LocalDateTime createdAt,
		LocalDateTime modifiedAt
) {
}
