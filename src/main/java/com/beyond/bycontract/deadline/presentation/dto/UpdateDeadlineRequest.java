package com.beyond.bycontract.deadline.presentation.dto;

import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.UUID;

// Corps partiel : un champ absent ou null est inchangé
public record UpdateDeadlineRequest(
		@Size(max = 200) String title,
		LocalDate dueDate,
		LocalDate reminderDate,
		UUID assigneeId
) {
}
