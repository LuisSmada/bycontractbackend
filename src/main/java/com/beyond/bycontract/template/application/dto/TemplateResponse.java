package com.beyond.bycontract.template.application.dto;

import com.beyond.bycontract.contract.domain.model.ContractType;
import com.beyond.bycontract.template.domain.model.TemplateStatus;

import java.time.LocalDateTime;
import java.util.UUID;

public record TemplateResponse(
		UUID id,
		String name,
		AuthorDto author,
		TemplateStatus status,
		// Type de contrat visé ; null = tous les types
		ContractType contractType,
		// Modèle fourni par BYCONTRACT : visible de tous, non modifiable par les utilisateurs
		boolean shared,
		// L'utilisateur connecté peut-il le modifier ou le supprimer ?
		boolean editable,
		int variableCount,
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
