package com.beyond.bycontract.contract.application.dto;

import com.beyond.bycontract.contract.domain.model.ContractCategory;
import com.beyond.bycontract.contract.domain.model.ContractType;

public record ContractTypeResponse(
		ContractType code,
		String label,
		ContractCategory category,
		boolean typicallyRenewable
) {
	public static ContractTypeResponse from(ContractType type) {
		return new ContractTypeResponse(type, type.getLabel(), type.getCategory(), type.isTypicallyRenewable());
	}
}
