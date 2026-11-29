package com.beyond.bycontract.deadline.presentation.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.UUID;

public record CreateDeadlineRequest(
		@NotBlank @Size(max = 200) String title,
		@NotNull LocalDate dueDate,
		LocalDate reminderDate,
		UUID assigneeId
) {
}
