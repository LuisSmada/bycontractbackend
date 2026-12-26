package com.beyond.bycontract.user.domain.model;

/** État de la visite guidée d'un compte. PENDING : jamais terminée ni quittée. */
public enum OnboardingTourStatus {
	PENDING,
	COMPLETED,
	SKIPPED
}
