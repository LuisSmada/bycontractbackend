package com.beyond.bycontract.template.application.dto;

import com.beyond.bycontract.contract.domain.model.ContractType;
import com.beyond.bycontract.template.domain.model.TemplateStatus;
import com.beyond.bycontract.template.domain.model.TemplateVariable;
import com.fasterxml.jackson.databind.JsonNode;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public record FindTemplateResponse(
		UUID id,
		String name,
		AuthorDto author,
		TemplateStatus status,
		ContractType contractType,
		boolean shared,
		boolean editable,
		JsonNode body,
		// Ancien champ libre : utiliser variables
		String variablesDefinition,
		List<TemplateVariable> variables,
		// Utilisées dans le texte ({{key}}) mais non définies
		List<String> undefinedVariables,
		// Définies mais jamais utilisées dans le texte
		List<String> unusedVariables,
		LocalDateTime createdAt,
		LocalDateTime modifiedAt
) {
	public record AuthorDto(
			UUID id,
			String firstName,
			String lastName
	) {
	}
}
