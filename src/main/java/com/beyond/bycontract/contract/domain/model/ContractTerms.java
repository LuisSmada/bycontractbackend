package com.beyond.bycontract.contract.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Conditions d'un contrat qu'un avenant peut modifier. Dans une demande de modification, null signifie « inchangé » ;
 * dans un instantané (état du contrat), null signifie « non renseigné ».
 */
public record ContractTerms(
		LocalDate expirationDate,
		BigDecimal value,
		Integer noticePeriodDays,
		Boolean autoRenew,
		Integer renewalPeriodMonths
) {
	public boolean isEmpty() {
		return expirationDate == null && value == null && noticePeriodDays == null && autoRenew == null && renewalPeriodMonths == null;
	}
}
