package com.beyond.bycontract.contract.presentation.dto;

import com.beyond.bycontract.contract.application.dto.UpdateContractCommand;
import com.beyond.bycontract.contract.domain.model.Contract;
import com.beyond.bycontract.contract.domain.model.ContractCurrency;
import com.beyond.bycontract.contract.domain.model.ContractStatus;
import com.beyond.bycontract.contract.domain.model.ContractType;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

// Requête partielle : seuls les champs fournis sont modifiés (ex: { "archived": true })
public record UpdateContractRequest(
        String name,
        UUID idCompany,
        UUID idParticularStakeholder,
        UUID idTemplate,
        String bodyText,
        JsonNode bodyJson,
        LocalDate effectiveDate,
        LocalDate expirationDate,
        ContractType contractType,
        ContractStatus status,
        BigDecimal value,
        // Code ISO (EUR, GBP, USD, CAD, AUD, CHF) ; absent : devise inchangée
        String currency,
        Boolean autoRenew,
        Integer noticePeriodDays,
        @Min(1) @Max(Contract.MAX_RENEWAL_PERIOD_MONTHS) Integer renewalPeriodMonths,
        Boolean archived
) {

    @AssertTrue(message = "Vous ne pouvez fournir qu'un seul des deux : idCompany ou idParticularStakeholder.")
    public boolean isStakeholderValid() {
        return idCompany == null || idParticularStakeholder == null;
    }

    public UpdateContractCommand toCommand(UUID idContract, UUID idRequester) {
        return new UpdateContractCommand(
                idContract,
                idRequester,
                this.name(),
                this.idCompany(),
                this.idParticularStakeholder(),
                this.bodyText(),
                this.bodyJson(),
                this.effectiveDate(),
                this.expirationDate(),
                this.contractType(),
                this.status(),
                this.value(),
                this.currency == null ? null : ContractCurrency.parse(this.currency),
                this.autoRenew(),
                this.noticePeriodDays(),
                this.renewalPeriodMonths(),
                this.archived()
        );
    }
}
