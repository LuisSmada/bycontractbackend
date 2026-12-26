package com.beyond.bycontract.user.presentation.dto;

/** status reste une chaîne : une valeur inconnue reçoit un message d'erreur en français plutôt qu'une erreur de lecture du JSON. */
public record OnboardingTourRequest(String status, Integer lastStep) {
}
