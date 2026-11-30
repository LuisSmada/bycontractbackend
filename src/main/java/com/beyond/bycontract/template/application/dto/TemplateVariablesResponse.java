package com.beyond.bycontract.template.application.dto;

import com.beyond.bycontract.template.domain.model.TemplateVariable;

import java.util.List;

public record TemplateVariablesResponse(
		List<TemplateVariable> variables,
		List<String> undefinedVariables,
		List<String> unusedVariables
) {
}
