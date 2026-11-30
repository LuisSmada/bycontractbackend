package com.beyond.bycontract.deadline.application.dto;

import java.math.BigDecimal;

/**
 * Compteurs des échéances ouvertes de contrats non archivés. next : l'échéance ouverte la plus proche (à partir d'aujourd'hui), ou null.
 * amountAtStake : argent qui se reconduit si rien n'est fait. Chaque contrat n'est compté qu'une fois, à la date de sa
 * première échéance de reconduction ou de préavis encore ouverte.
 */
public record DeadlineSummaryResponse(
		long overdue,
		long urgent,
		long upcoming,
		long totalOpen,
		DeadlineResponse next,
		AmountAtStake amountAtStake
) {
	public record AmountAtStake(BigDecimal overdue, BigDecimal urgent, BigDecimal upcoming, BigDecimal total) {}
}
