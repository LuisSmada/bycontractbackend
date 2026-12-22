package com.beyond.bycontract.deadline.application.dto;

import com.beyond.bycontract.amendment.domain.model.AmendmentStatus;
import com.beyond.bycontract.contract.domain.model.ContractCurrency;
import com.beyond.bycontract.contract.domain.model.ContractStatus;
import com.beyond.bycontract.deadline.domain.model.DeadlineOutcome;
import com.beyond.bycontract.deadline.domain.model.DeadlineSource;
import com.beyond.bycontract.deadline.domain.model.DeadlineStatus;
import com.beyond.bycontract.deadline.domain.model.DeadlineType;
import com.beyond.bycontract.deadline.domain.model.DeadlineUrgency;
import com.beyond.bycontract.deadline.domain.model.DeadlineWorkflowState;
import com.beyond.bycontract.letter.domain.model.LetterKind;
import com.beyond.bycontract.letter.domain.model.LetterStatus;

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
		// Null tant que l'échéance est ouverte
		DeadlineOutcome outcome,
		String outcomeNote,
		LocalDateTime completedAt,
		// Null si l'échéance est ouverte ou clôturée par le système
		ActorDto completedBy,
		DeadlineWorkflowState workflowState,
		// Dernière lettre / dernier avenant liés à l'échéance, null s'il n'y en a pas
		LinkedLetterDto letter,
		LinkedAmendmentDto amendment,
		AssigneeDto assignee,
		// Null si l'échéance n'est pas ouverte
		Long daysLeft,
		DeadlineUrgency urgency,
		// Valeur du contrat, dans sa devise (currency), null si non renseignée
		BigDecimal contractValue,
		// Devise du contrat ; contractValue et amountAtStake sont exprimés dans cette devise
		ContractCurrency currency,
		// Argent qui se reconduit si l'utilisateur n'agit pas : valeur du contrat pour une reconduction ou un préavis ouvert, sinon null
		BigDecimal amountAtStake,
		LocalDateTime createdAt,
		LocalDateTime modifiedAt
) {
	// type : COMPANY ou INDIVIDUAL
	public record PartyDto(String type, UUID id, String name) {}

	public record AssigneeDto(UUID id, String firstName, String lastName) {}

	public record ActorDto(UUID id, String firstName, String lastName) {}

	public record LinkedLetterDto(UUID id, LetterStatus status, LetterKind kind) {}

	public record LinkedAmendmentDto(UUID id, AmendmentStatus status) {}
}
