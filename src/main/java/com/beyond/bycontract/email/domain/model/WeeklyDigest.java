package com.beyond.bycontract.email.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Contenu du récapitulatif hebdomadaire des échéances d'un utilisateur. */
public record WeeklyDigest(
		List<Line> overdue,
		List<Line> upcoming,
		// Argent qui se reconduit si rien n'est fait (déjà dédoublonné par contrat), null si aucun contrat n'a de valeur
		BigDecimal amountAtStake
) {
	public record Line(LocalDate dueDate, String title, String contractName, String partyName, long daysLeft, BigDecimal amountAtStake) {}
}
