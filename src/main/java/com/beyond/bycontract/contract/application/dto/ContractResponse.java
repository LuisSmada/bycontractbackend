package com.beyond.bycontract.contract.application.dto;

import com.beyond.bycontract.contract.domain.model.ContractCurrency;
import com.beyond.bycontract.contract.domain.model.ContractStatus;
import com.beyond.bycontract.contract.domain.model.ContractType;
import com.beyond.bycontract.signature.domain.model.SignatureRequestStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;


public record ContractResponse(
		UUID id,
		String name,
		ContractStatus status,
		ContractType type,
		AuthorDto author,
		CompanyDto company,
		ParticularStakeholderDto particularStakeholder,
		LocalDateTime createdAt,
		LocalDateTime modifiedAt,
		LocalDate expirationDate,
		UUID idTemplate,
		BigDecimal value,
		ContractCurrency currency,
		Boolean archived,
		Boolean autoRenew,
		Integer noticePeriodDays,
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
		LocalDate terminationDate
) {
	public record AuthorDto(
			UUID id,
			String firstName,
			String lastName
	) {
	}

	public record CompanyDto(
			UUID id,
			String name
	) {
	}

	public record ParticularStakeholderDto(UUID id, String firstName, String lastName, String email) {}
}
