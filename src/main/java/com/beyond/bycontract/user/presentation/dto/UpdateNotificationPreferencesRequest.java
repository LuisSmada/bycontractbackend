package com.beyond.bycontract.user.presentation.dto;

import jakarta.validation.constraints.Size;

import java.util.List;

// Corps partiel : un champ absent ou null est inchangé
public record UpdateNotificationPreferencesRequest(
		Boolean emailNotifications,
		Boolean weeklyDigest,
		// Valeurs autorisées : 90, 60, 30, 14, 7, 3, 1, 0
		@Size(max = 8) List<Integer> reminderOffsetsDays
) {
}
