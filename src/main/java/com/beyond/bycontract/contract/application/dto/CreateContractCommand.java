package com.beyond.bycontract.contract.application.dto;

import com.beyond.bycontract.contract.domain.model.ContractCurrency;
import com.beyond.bycontract.contract.domain.model.ContractStatus;
import com.beyond.bycontract.contract.domain.model.ContractType;
import com.fasterxml.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record CreateContractCommand(
		String name,
		UUID idAuthor,
		UUID idCompany,
		UUID idParticularStakeholder,
		UUID idTemplate,
		String bodyText,
		JsonNode bodyJson,
		LocalDate effectiveDate,
		LocalDate expirationDate,
		ContractType contractType,
		ContractStatus contractStatus,
		BigDecimal value,
		// Null : devise par défaut (EUR)
		ContractCurrency currency,
		Boolean autoRenew,
		Integer noticePeriodDays,
		Integer renewalPeriodMonths
) {
}
