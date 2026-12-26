package com.beyond.bycontract.user.application.dto;

import com.beyond.bycontract.user.domain.model.OnboardingTourStatus;

import java.time.LocalDateTime;

/** completedAt : date de la dernière mise à jour vers COMPLETED ou SKIPPED, null tant que la visite est PENDING. */
public record OnboardingTourResponse(
		OnboardingTourStatus status,
		LocalDateTime completedAt,
		Integer lastStep
) {
}
