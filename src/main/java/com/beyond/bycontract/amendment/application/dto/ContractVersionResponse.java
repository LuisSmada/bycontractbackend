package com.beyond.bycontract.amendment.application.dto;

import com.beyond.bycontract.contract.domain.model.ContractCurrency;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Une version du contrat : la version 0 est le contrat initial, chaque avenant appliqué en crée une nouvelle.
 * Les reconductions tacites ne créent pas de version.
 */
public record ContractVersionResponse(
		int version,
		String label,
		// Null pour le contrat initial
		UUID amendmentId,
		LocalDate effectiveDate,
		LocalDateTime appliedAt,
		// La dernière version est celle en vigueur
		boolean current,
		TermsDto terms,
		// Ce que cette version a modifié par rapport à la précédente (vide pour la version 0)
		List<AmendmentResponse.ChangeDto> changes
) {
	public record TermsDto(LocalDate expirationDate, BigDecimal value, ContractCurrency currency, Integer noticePeriodDays, Boolean autoRenew, Integer renewalPeriodMonths) {}
}
