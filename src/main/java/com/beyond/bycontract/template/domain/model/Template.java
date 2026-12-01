package com.beyond.bycontract.template.domain.model;

import com.beyond.bycontract.contract.domain.model.ContractType;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Getter
@AllArgsConstructor
@Builder
public class Template {
	private UUID id;
	private String name;
	private JsonNode body;
	// Ancien champ libre, conservé pour compatibilité : utiliser variables
	private String variablesDefinition;
	private List<TemplateVariable> variables;
	// Type de contrat auquel le modèle s'applique ; null = tous les types
	private ContractType contractType;
	// Modèle fourni par un SUPER_ADMIN : visible et utilisable par tous (une fois ACTIVE), modifiable seulement par un SUPER_ADMIN
	private boolean shared;
	private TemplateStatus status;
	private UUID idAuthor;
	private LocalDateTime createdAt;
	private LocalDateTime modifiedAt;

	public Template() {
	}

	public static Template create(String name, TemplateStatus status, JsonNode body, UUID idAuthor, ContractType contractType,
								  List<TemplateVariable> variables, boolean shared) {
		return new Template(null, name, body, "{}", TemplateVariable.validatedList(variables), contractType, shared,
				status == null ? TemplateStatus.DRAFT : status, idAuthor, LocalDateTime.now(), LocalDateTime.now());
	}

	/**
	 * Champs null = inchangés. clearContractType remet le modèle sur « tous les types ». Si variables est fourni, la liste
	 * remplace entièrement l'ancienne.
	 */
	public void update(String name, TemplateStatus status, JsonNode body, String variablesDefinition, ContractType contractType,
					   boolean clearContractType, List<TemplateVariable> variables) {
		if (name != null && !name.isBlank()) {
			this.name = name;
		}
		if (status != null) {
			this.status = status;
		}
		if (body != null) {
			this.body = body;
		}
		if (variablesDefinition != null) {
			this.variablesDefinition = variablesDefinition;
		}
		if (clearContractType) {
			this.contractType = null;
		} else if (contractType != null) {
			this.contractType = contractType;
		}
		if (variables != null) {
			this.variables = TemplateVariable.validatedList(variables);
		}
		this.modifiedAt = LocalDateTime.now();
	}

	public void replaceVariables(List<TemplateVariable> newVariables) {
		this.variables = TemplateVariable.validatedList(newVariables);
		this.modifiedAt = LocalDateTime.now();
	}

	public List<TemplateVariable> getVariables() {
		return variables == null ? List.of() : variables;
	}

	// Un modèle global n'est utilisable par les autres utilisateurs que lorsqu'il est publié (ACTIVE) ; les SUPER_ADMIN voient tous les modèles globaux
	public boolean isUsableBy(UUID idUser, boolean superAdmin) {
		return idAuthor != null && idAuthor.equals(idUser) || (shared && (status == TemplateStatus.ACTIVE || superAdmin));
	}

	// L'auteur, ou n'importe quel SUPER_ADMIN pour un modèle partagé
	public boolean isManageableBy(UUID idUser, boolean superAdmin) {
		return idAuthor != null && idAuthor.equals(idUser) || (shared && superAdmin);
	}

	@Override
	public String toString() {
		return "Template{id=" + id + '}';
	}
}
