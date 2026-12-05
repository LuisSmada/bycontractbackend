package com.beyond.bycontract.deadline.presentation.dto;

import com.beyond.bycontract.deadline.domain.model.DeadlineOutcome;
import jakarta.validation.constraints.Size;

public record CompleteDeadlineRequest(
		@Size(max = 500) String note,
		// Facultatif : OTHER par défaut
		DeadlineOutcome outcome
) {
}
