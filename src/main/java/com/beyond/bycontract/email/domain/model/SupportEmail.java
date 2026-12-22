package com.beyond.bycontract.email.domain.model;

import java.time.LocalDateTime;
import java.util.UUID;

/** Message d'un utilisateur à transmettre au support. Le contenu du message n'est jamais écrit dans les logs. */
public record SupportEmail(
		String to,
		// Adresse e-mail du compte : le support répond en un clic
		String replyTo,
		String categoryLabel,
		String message,
		UUID messageId,
		UUID userId,
		String userName,
		String pagePath,
		// Statut d'abonnement du compte (active, past_due...), null s'il n'en a pas
		String subscriptionStatus,
		LocalDateTime receivedAt
) {
}
