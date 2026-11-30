package com.beyond.bycontract.amendment.presentation.dto;

import com.beyond.bycontract.amendment.application.service.AmendmentService.AmendmentInput;
import com.beyond.bycontract.contract.domain.model.ContractTerms;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Corps partiel : seuls les champs présents sont modifiés. Les conditions envoyées remplacent celles déjà proposées.
 * Sans bodyJson ni bodyText, le texte de l'avenant est régénéré à partir des conditions ; avec l'un des deux, votre texte est conservé tel quel.
 */
public record UpdateAmendmentRequest(
		@Size(max = 300) String title,
		@Size(max = 1000) String summary,
		LocalDate effectiveDate,
		LocalDate expirationDate,
		@DecimalMin("0") BigDecimal value,
		@Min(0) Integer noticePeriodDays,
		Boolean autoRenew,
		@Min(1) Integer renewalPeriodMonths,
		JsonNode bodyJson,
		@Size(max = 200000) String bodyText
) {
	public AmendmentInput toInput() {
		ContractTerms terms = new ContractTerms(expirationDate, value, noticePeriodDays, autoRenew, renewalPeriodMonths);
		return new AmendmentInput(title, summary, effectiveDate, terms.isEmpty() ? null : terms);
	}
}
