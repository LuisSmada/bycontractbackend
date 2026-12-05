package com.beyond.bycontract.letter.presentation.dto;

import com.beyond.bycontract.letter.application.dto.CreateLetterCommand;
import com.beyond.bycontract.letter.domain.model.LetterKind;
import com.beyond.bycontract.letter.domain.model.SendingMethod;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Tous les champs sauf kind sont facultatifs : l'expéditeur est l'utilisateur, le destinataire est la partie du contrat,
 * la date est celle du jour et l'envoi se fait en recommandé.
 */
public record CreateLetterRequest(
		@NotNull LetterKind kind,
		LocalDate letterDate,
		// Résiliation uniquement ; par défaut la date d'expiration du contrat
		LocalDate terminationDate,
		@Size(max = 200) String senderName,
		@Size(max = 500) String senderAddress,
		@Size(max = 500) String recipientAddress,
		@Size(max = 100) String place,
		SendingMethod sendingMethod,
		@Size(max = 1000) String reason,
		// Échéance (ouverte, de ce contrat) à laquelle la lettre répond
		UUID deadlineId
) {
	public CreateLetterCommand toCommand() {
		return new CreateLetterCommand(kind, letterDate, terminationDate, senderName, senderAddress, recipientAddress, place, sendingMethod, reason, deadlineId);
	}
}
