package com.beyond.bycontract.contract.presentation.dto;

import com.beyond.bycontract.contract.application.dto.CreateContractCommand;
import com.beyond.bycontract.contract.domain.model.Contract;
import com.beyond.bycontract.contract.domain.model.ContractCurrency;
import com.beyond.bycontract.contract.domain.model.ContractStatus;
import com.beyond.bycontract.contract.domain.model.ContractType;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record CreateContractRequest(
		// Le nom, la valeur et le préavis sont contrôlés par le domaine : 400 avec un message en français
		String name,
		UUID idCompany,
		UUID idParticularStakeholder,
		UUID idTemplate,
		@NotNull String bodyText,
		@NotNull JsonNode bodyJson,
		@NotNull LocalDate effectiveDate,
		LocalDate expirationDate,
		@NotNull ContractType contractType,
		@NotNull ContractStatus status,
		BigDecimal value,
		// Code ISO (EUR, GBP, USD, CAD, AUD, CHF) ; absent : EUR
		String currency,
		Boolean autoRenew,
		Integer noticePeriodDays,
		@Min(1) @Max(Contract.MAX_RENEWAL_PERIOD_MONTHS) Integer renewalPeriodMonths
) {

	@AssertTrue(message = "Vous devez fournir soit idCompany, soit idParticularStakeholder (un seul des deux).")
	public boolean isStakeholderValid() {
		return (idCompany != null) ^ (idParticularStakeholder != null);
	}

	public CreateContractCommand toCommand(@NotNull UUID idRequester) {
		return new CreateContractCommand(
				this.name(),
				idRequester,
				this.idCompany(),
				this.idParticularStakeholder(),
				this.idTemplate(),
				this.bodyText,
				this.bodyJson,
				this.effectiveDate(),
				this.expirationDate(),
				this.contractType(),
				this.status(),
				this.value(),
				this.currency == null ? null : ContractCurrency.parse(this.currency),
				this.autoRenew != null ? this.autoRenew : false,
				this.noticePeriodDays,
				this.renewalPeriodMonths
		);
	}
}
