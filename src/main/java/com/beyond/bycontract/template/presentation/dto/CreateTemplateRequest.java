package com.beyond.bycontract.template.presentation.dto;

import com.beyond.bycontract.contract.domain.model.ContractType;
import com.beyond.bycontract.template.application.dto.CreateTemplateCommand;
import com.beyond.bycontract.template.domain.model.TemplateStatus;
import com.beyond.bycontract.template.domain.model.TemplateVariable;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public record CreateTemplateRequest(
		@NotBlank @Size(max = 200) String name,
		// Absent : DRAFT
		TemplateStatus status,
		@NotNull JsonNode body,
		// Type de contrat visé ; absent = tous les types
		ContractType contractType,
		// Variables du modèle ({{key}} dans le texte) ; absent = aucune
		@Size(max = 100) List<TemplateVariable> variables
) {
	public CreateTemplateCommand toCommand(UUID idAuthor) {
		return new CreateTemplateCommand(this.name(), idAuthor, this.status(), this.body(), this.contractType(), this.variables());
	}
}
