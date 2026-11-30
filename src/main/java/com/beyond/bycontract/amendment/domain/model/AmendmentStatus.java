package com.beyond.bycontract.amendment.domain.model;

public enum AmendmentStatus {
	// Rédaction : modifiable
	DRAFT,
	// Envoyé en signature : figé
	AWAITING_SIGNATURE,
	// Signé, en attente de sa date d'effet
	SIGNED,
	// En vigueur : les conditions du contrat ont été mises à jour
	APPLIED
}
