package com.beyond.bycontract.deadline.domain.model;

/** Ce qui s'est passé sur une échéance, dans l'ordre chronologique : sert de journal de traitement. */
public enum DeadlineEventType {
	CREATED,
	REMINDER_SENT,
	LETTER_CREATED,
	LETTER_SIGNED,
	LETTER_SENT,
	AMENDMENT_CREATED,
	AMENDMENT_APPLIED,
	CLOSED,
	REOPENED,
	// Date d'échéance modifiée (utilisateur ou recalcul du contrat)
	RECALCULATED,
	AUTO_RENEWED
}
