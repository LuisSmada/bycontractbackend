package com.beyond.bycontract.template.presentation.dto;

import com.beyond.bycontract.template.domain.model.TemplateVariable;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record ReplaceTemplateVariablesRequest(
		// Une liste vide supprime toutes les variables
		@NotNull @Size(max = 100) List<TemplateVariable> variables
) {
}
