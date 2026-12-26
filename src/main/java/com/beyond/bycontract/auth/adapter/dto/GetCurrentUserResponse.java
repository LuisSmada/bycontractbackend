package com.beyond.bycontract.auth.adapter.dto;

import com.beyond.bycontract.user.application.dto.OnboardingTourResponse;

import java.util.UUID;

public record GetCurrentUserResponse(
        UUID id,
        String firstName,
        String lastName,
        String email,
        String role,
        boolean termsUpToDate,
        String currentTermsVersion,
        // Jamais absent : PENDING signifie « lancer la visite guidée »
        OnboardingTourResponse onboardingTour
) {
}
