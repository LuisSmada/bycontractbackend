package com.beyond.bycontract.contract.application.dto;

import com.beyond.bycontract.contract.domain.model.ContractCurrency;
import com.beyond.bycontract.contract.domain.model.ContractStatus;
import com.beyond.bycontract.contract.domain.model.ContractType;
import com.beyond.bycontract.signature.domain.model.SignatureRequestStatus;
import com.fasterxml.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

public record FindContractResponse(
		UUID id,
		Boolean autoRenew,
		ContractStatus status,
		ContractType contractType,
		LocalDateTime createdAt,
		LocalDateTime modifiedAt,
		LocalDate effectiveDate,
		LocalDate expirationDate,
		String name,
		BigDecimal value,
		ContractCurrency currency,
		Integer version,
		AuthorDto author,
		CompanyDto company,
		ParticularStakeholderDto particularStakeholder,
		ContractContentDto content,
		UUID idTemplate,
		boolean archived,
		Integer noticePeriodDays,
		LocalDate signedAt,
		Integer renewalPeriodMonths,
		// Nombre d'avenants appliqués
		int amendmentCount,
		// Avenant en cours (en rédaction, en signature ou signé pas encore en vigueur), null s'il n'y en a pas
		UUID openAmendmentId,
		// Statut de la dernière demande de signature du contrat ; null si rien n'a jamais été envoyé
		SignatureRequestStatus signatureRequestStatus,
		// Date d'envoi de la lettre de non-reconduction (plus de reconduction tacite), null sinon
		LocalDate nonRenewalNotifiedAt,
		// Fin du contrat annoncée par une lettre de résiliation envoyée, null sinon
		LocalDate terminationDate,
		// Motif saisi lors de la résiliation, null sinon
		String terminationReason
) {
	public record AuthorDto(
			UUID id,
			String firstName,
			String lastName
	) {
	}

	public record CompanyDto(
			UUID id,
			String name,
			String siret,
			MainContactDtoFC mainContact
	) {
	}

	public record ContractContentDto(
			JsonNode bodyJson,
			String plainText,
			String signedPdfUrl,
			LocalDateTime modifiedAt
	) {
	}

	public record MainContactDtoFC(
			String firstName,
			String lastName,
			String email,
			String phone
	) {
	}

	public record TemplateDto(
			UUID id,
			String name
	) {
	}

	public record ParticularStakeholderDto(UUID id, String firstName, String lastName, String email) {}
}
