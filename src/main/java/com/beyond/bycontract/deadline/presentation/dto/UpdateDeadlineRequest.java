package com.beyond.bycontract.deadline.presentation.dto;

import com.beyond.bycontract.deadline.domain.model.DeadlineOutcome;
import com.beyond.bycontract.deadline.domain.model.DeadlineStatus;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.UUID;

// Corps partiel : un champ absent ou null est inchangé
public record UpdateDeadlineRequest(
		@Size(max = 200) String title,
		LocalDate dueDate,
		LocalDate reminderDate,
		UUID assigneeId,
		// Clôturer (DONE, DISMISSED) ou rouvrir (OPEN) l'échéance
		DeadlineStatus status,
		// Obligatoire pour passer à DONE ou DISMISSED
		DeadlineOutcome outcome,
		@Size(max = 500) String outcomeNote
) {
}
