package com.beyond.bycontract.email.domain.model;

import java.time.LocalDateTime;
import java.util.UUID;

/** Accusé de réception envoyé à l'utilisateur une fois son message transmis au support. */
public record SupportConfirmation(
		String to,
		String firstName,
		String categoryLabel,
		String message,
		UUID messageId,
		LocalDateTime receivedAt
) {
}
