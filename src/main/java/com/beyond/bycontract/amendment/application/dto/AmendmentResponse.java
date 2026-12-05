package com.beyond.bycontract.amendment.application.dto;

import com.beyond.bycontract.amendment.domain.model.AmendmentStatus;
import com.beyond.bycontract.signature.application.dto.SignatureRequestResponse;
import com.fasterxml.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public record AmendmentResponse(
		UUID id,
		UUID contractId,
		// Échéance à laquelle l'avenant répond, null s'il n'est lié à aucune
		UUID deadlineId,
		String contractName,
		// Numéro d'ordre dans le contrat : 1, 2, 3...
		int number,
		AmendmentStatus status,
		String title,
		String summary,
		// Date d'effet ; null = à la signature
		LocalDate effectiveDate,
		// En rédaction : ce qui changerait par rapport à l'état actuel du contrat. Appliqué : ce qui a réellement changé.
		List<ChangeDto> changes,
		JsonNode bodyJson,
		String bodyText,
		boolean hasSignedPdf,
		LocalDate signedAt,
		LocalDateTime appliedAt,
		List<String> warnings,
		// Mention à afficher avec l'avenant : modèle indicatif, à faire relire par un juriste
		String disclaimer,
		// Dernière demande de signature de cet avenant, null si aucune
		SignatureRequestResponse signature,
		LocalDateTime createdAt,
		LocalDateTime modifiedAt
) {
	// field : expirationDate, value, noticePeriodDays, autoRenew ou renewalPeriodMonths ; before et after peuvent être null
	public record ChangeDto(String field, String label, JsonNode before, JsonNode after) {}
}
