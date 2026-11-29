package com.beyond.bycontract.deadline.application.dto;

/**
 * Compteurs des échéances ouvertes de contrats non archivés. next : l'échéance ouverte la plus proche (à partir d'aujourd'hui), ou null.
 */
public record DeadlineSummaryResponse(
		long overdue,
		long urgent,
		long upcoming,
		long totalOpen,
		DeadlineResponse next
) {
}
