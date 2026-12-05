package com.beyond.bycontract.user.application.dto;

import java.util.List;

public record NotificationPreferencesResponse(
		// Interrupteur général : false bloque tout e-mail (rappels et récapitulatif)
		boolean emailNotifications,
		// Récapitulatif du lundi
		boolean weeklyDigest,
		// Jours avant l'échéance où un rappel est envoyé, du plus lointain au plus proche
		List<Integer> reminderOffsetsDays
) {
}
