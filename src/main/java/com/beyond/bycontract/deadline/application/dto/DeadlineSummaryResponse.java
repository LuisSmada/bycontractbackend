package com.beyond.bycontract.deadline.application.dto;

import com.beyond.bycontract.contract.domain.model.ContractCurrency;

import java.math.BigDecimal;
import java.util.List;

/**
 * Compteurs des échéances ouvertes de contrats non archivés. next : l'échéance ouverte la plus proche (à partir d'aujourd'hui), ou null.
 * amountAtStake : argent qui se reconduit si rien n'est fait. Chaque contrat n'est compté qu'une fois, à la date de sa
 * première échéance de reconduction ou de préavis encore ouverte.
 * Les montants ne se mélangent jamais d'une devise à l'autre : amountAtStake ne contient que les euros, et
 * amountAtStakeByCurrency donne un total par devise utilisée.
 */
public record DeadlineSummaryResponse(
		long overdue,
		long urgent,
		long upcoming,
		long totalOpen,
		DeadlineResponse next,
		AmountAtStake amountAtStake,
		List<AmountByCurrency> amountAtStakeByCurrency
) {
	public record AmountAtStake(BigDecimal overdue, BigDecimal urgent, BigDecimal upcoming, BigDecimal total) {}

	public record AmountByCurrency(ContractCurrency currency, BigDecimal overdue, BigDecimal urgent, BigDecimal upcoming, BigDecimal total) {}
}
