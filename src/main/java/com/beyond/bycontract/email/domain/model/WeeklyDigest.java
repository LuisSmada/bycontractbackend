package com.beyond.bycontract.email.domain.model;

import com.beyond.bycontract.contract.domain.model.ContractCurrency;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Contenu du récapitulatif hebdomadaire des échéances d'un utilisateur. */
public record WeeklyDigest(
		List<Line> overdue,
		List<Line> upcoming,
		// Argent qui se reconduit si rien n'est fait (déjà dédoublonné par contrat), un total par devise ; vide si aucun contrat n'a de valeur
		List<Amount> amountsAtStake
) {
	public record Line(LocalDate dueDate, String title, String contractName, String partyName, long daysLeft, BigDecimal amountAtStake, ContractCurrency currency) {}

	public record Amount(ContractCurrency currency, BigDecimal value) {}
}
