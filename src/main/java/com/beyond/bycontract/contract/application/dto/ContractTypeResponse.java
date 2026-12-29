package com.beyond.bycontract.contract.application.dto;

import com.beyond.bycontract.contract.domain.model.ContractCategory;
import com.beyond.bycontract.contract.domain.model.ContractFieldRules;
import com.beyond.bycontract.contract.domain.model.ContractType;
import com.beyond.bycontract.contract.domain.model.FieldMode;
import com.beyond.bycontract.contract.domain.model.FieldRule;
import com.fasterxml.jackson.annotation.JsonInclude;

public record ContractTypeResponse(
		ContractType code,
		String label,
		ContractCategory category,
		boolean typicallyRenewable,
		// Les cinq clés sont toujours présentes
		Fields fields
) {

	public record Fields(
			Rule value,
			Rule effectiveDate,
			Rule expirationDate,
			Rule noticePeriodDays,
			Rule autoRenew
	) {
		static Fields from(ContractFieldRules rules) {
			return new Fields(Rule.from(rules.value()), Rule.from(rules.effectiveDate()), Rule.from(rules.expirationDate()),
					Rule.from(rules.noticePeriodDays()), Rule.from(rules.autoRenew()));
		}
	}

	// label absent de la réponse quand il n'y en a pas : le front garde son libellé par défaut
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record Rule(FieldMode mode, String label) {
		static Rule from(FieldRule rule) {
			return new Rule(rule.mode(), rule.label());
		}
	}

	public static ContractTypeResponse from(ContractType type) {
		return new ContractTypeResponse(type, type.getLabel(), type.getCategory(), type.isTypicallyRenewable(), Fields.from(type.getFieldRules()));
	}
}
