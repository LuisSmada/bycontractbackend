package com.beyond.bycontract.deadline.domain.model;

/** Où en est le traitement d'une échéance, déduit du dernier document (lettre ou avenant) qui lui est lié. */
public enum DeadlineWorkflowState {
	// Ouverte, aucun document lié
	TO_HANDLE,
	LETTER_DRAFT,
	LETTER_AWAITING_SIGNATURE,
	// Lettre signée : il reste à l'envoyer
	LETTER_SIGNED,
	// Envoyée (confirmée par l'utilisateur) alors que l'échéance est restée ouverte : envoyée après la date limite du préavis
	LETTER_SENT,
	AMENDMENT_DRAFT,
	AMENDMENT_AWAITING_SIGNATURE,
	// Avenant signé, pas encore en vigueur
	AMENDMENT_SIGNED,
	// Échéance clôturée
	CLOSED
}
