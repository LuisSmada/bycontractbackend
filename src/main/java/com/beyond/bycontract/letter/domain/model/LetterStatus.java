package com.beyond.bycontract.letter.domain.model;

public enum LetterStatus {
	DRAFT,
	AWAITING_SIGNATURE,
	SIGNED,
	// Envoyée au cocontractant (confirmée par l'utilisateur) : figée
	SENT
}
