package com.beyond.bycontract.deadline.presentation.dto;

import jakarta.validation.constraints.Size;

public record CompleteDeadlineRequest(
		@Size(max = 500) String note
) {
}
