package com.beyond.bycontract.template.application.dto;

import com.beyond.bycontract.contract.domain.model.ContractType;
import com.beyond.bycontract.template.domain.model.TemplateStatus;
import com.beyond.bycontract.template.domain.model.TemplateVariable;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;
import java.util.UUID;

public record CreateTemplateCommand(
		String name,
		UUID idAuthor,
		TemplateStatus status,
		JsonNode body,
		ContractType contractType,
		List<TemplateVariable> variables
) {
}
