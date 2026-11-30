package com.beyond.bycontract.template.presentation.dto;

import com.beyond.bycontract.contract.domain.model.ContractType;
import com.beyond.bycontract.template.application.dto.UpdateTemplateCommand;
import com.beyond.bycontract.template.domain.model.TemplateStatus;
import com.beyond.bycontract.template.domain.model.TemplateVariable;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/**
 * Corps partiel : seuls les champs présents sont modifiés.
 * contractType absent = inchangé ; clearContractType: true remet le modèle sur « tous les types ».
 * variables, s'il est présent, remplace entièrement la liste des variables.
 */
public record UpdateTemplateRequest(
        @Size(max = 200) String name,
        TemplateStatus status,
        JsonNode body,
        // Ancien champ libre, conservé pour compatibilité : préférer variables
        String variablesDefinition,
        ContractType contractType,
        Boolean clearContractType,
        @Size(max = 100) List<TemplateVariable> variables
) {
    public UpdateTemplateCommand toCommand(@NotNull UUID idTemplate, @NotNull UUID idRequester) {
        return new UpdateTemplateCommand(
                idTemplate,
                idRequester,
                this.name(),
                this.status(),
                this.body(),
                this.variablesDefinition(),
                this.contractType(),
                Boolean.TRUE.equals(this.clearContractType()),
                this.variables()
        );
    }
}
