package com.beyond.bycontract.letter.presentation.dto;

import com.beyond.bycontract.letter.domain.model.SendingMethod;
import com.fasterxml.jackson.annotation.JsonAlias;

import java.time.LocalDate;

/** Tous les champs sont facultatifs : date d'envoi = aujourd'hui, mode d'envoi non précisé. */
public record MarkLetterSentRequest(
		// Jour où la lettre a réellement été envoyée (pas dans le futur)
		LocalDate sentAt,
		// Même nom que dans la réponse (sentMethod) ou sendingMethod, comme à la création de la lettre
		@JsonAlias("sentMethod") SendingMethod sendingMethod
) {
}
