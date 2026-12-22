package com.beyond.bycontract.contract.application.dto;

import com.beyond.bycontract.contract.domain.model.ContractCurrency;
import com.beyond.bycontract.contract.domain.model.ContractStatus;
import com.beyond.bycontract.contract.domain.model.ContractType;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record UpdateContractCommand (
        UUID idContract,
         UUID idRequester,
         String name,
         UUID idCompany,
            UUID idParticularStakeholder,
         String bodyText,
         JsonNode bodyJson,
         LocalDate effectiveDate,
        LocalDate expirationDate,
         ContractType contractType,
         ContractStatus contractStatus,
        BigDecimal value,
        // Null : devise inchangée
        ContractCurrency currency,
        Boolean autoRenew,
        Integer noticePeriodDays,
        Integer renewalPeriodMonths,
        Boolean archived
){
}
