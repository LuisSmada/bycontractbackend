package com.beyond.bycontract.contract.presentation.dto;

import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * Corps facultatif de POST /contracts/{id}/terminate. Sans corps : résiliation immédiate.
 * terminationDate future : la fin est seulement programmée.
 */
public record TerminateContractRequest(
		LocalDate terminationDate,
		@Size(max = 500, message = "Le motif ne peut pas dépasser 500 caractères") String reason
) {
}
