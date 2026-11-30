package com.beyond.bycontract.template.presentation.dto;

import com.beyond.bycontract.template.application.service.TemplateService;
import com.beyond.bycontract.template.domain.model.VariableType;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Corps partiel : seuls les champs présents sont modifiés. La clé ne se modifie pas.
 * Une chaîne vide dans defaultValue ou description efface la valeur ; options remplace toute la liste.
 */
public record UpdateTemplateVariableRequest(
		@Size(max = 100) String label,
		VariableType type,
		Boolean required,
		@Size(max = 500) String defaultValue,
		@Size(max = 300) String description,
		@Size(max = 50) List<String> options
) {
	public TemplateService.VariablePatch toPatch() {
		return new TemplateService.VariablePatch(label, type, required, defaultValue, description, options);
	}
}
