package com.beyond.bycontract.deadline.application.dto;

import com.beyond.bycontract.contract.domain.model.ContractStatus;
import com.beyond.bycontract.deadline.domain.model.DeadlineSource;
import com.beyond.bycontract.deadline.domain.model.DeadlineStatus;
import com.beyond.bycontract.deadline.domain.model.DeadlineType;
import com.beyond.bycontract.deadline.domain.model.DeadlineUrgency;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import java.math.BigDecimal;

public record DeadlineResponse(
		UUID id,
		UUID contractId,
		String contractName,
		ContractStatus contractStatus,
		PartyDto party,
		String title,
		DeadlineType type,
		DeadlineSource source,
		LocalDate dueDate,
		LocalDate reminderDate,
		DeadlineStatus status,
		LocalDateTime completedAt,
		AssigneeDto assignee,
		// Null si l'échéance n'est pas ouverte
		Long daysLeft,
		DeadlineUrgency urgency,
		// Valeur du contrat (en euros), null si non renseignée
		BigDecimal contractValue,
		// Argent qui se reconduit si l'utilisateur n'agit pas : valeur du contrat pour une reconduction ou un préavis ouvert, sinon null
		BigDecimal amountAtStake,
		LocalDateTime createdAt,
		LocalDateTime modifiedAt
) {
	// type : COMPANY ou INDIVIDUAL
	public record PartyDto(String type, UUID id, String name) {}

	public record AssigneeDto(UUID id, String firstName, String lastName) {}
}
