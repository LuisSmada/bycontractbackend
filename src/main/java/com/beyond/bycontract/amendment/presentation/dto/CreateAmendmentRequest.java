package com.beyond.bycontract.amendment.presentation.dto;

import com.beyond.bycontract.amendment.application.service.AmendmentService.AmendmentInput;
import com.beyond.bycontract.contract.domain.model.ContractTerms;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Tous les champs sont facultatifs, mais il faut au moins une modification (expirationDate, value, noticePeriodDays,
 * autoRenew, renewalPeriodMonths) ou un objet (summary). Un champ absent ou null signifie « inchangé ».
 */
public record CreateAmendmentRequest(
		@Size(max = 300) String title,
		// Objet de l'avenant en quelques mots, repris dans le texte
		@Size(max = 1000) String summary,
		// Date d'effet ; absente = à la signature
		LocalDate effectiveDate,
		LocalDate expirationDate,
		@DecimalMin("0") BigDecimal value,
		@Min(0) Integer noticePeriodDays,
		Boolean autoRenew,
		@Min(1) Integer renewalPeriodMonths,
		// Échéance (ouverte, de ce contrat) à laquelle l'avenant répond
		UUID deadlineId
) {
	public AmendmentInput toInput() {
		return new AmendmentInput(title, summary, effectiveDate, new ContractTerms(expirationDate, value, noticePeriodDays, autoRenew, renewalPeriodMonths), deadlineId);
	}
}
