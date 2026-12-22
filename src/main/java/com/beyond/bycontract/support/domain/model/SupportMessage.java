package com.beyond.bycontract.support.domain.model;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;

/** Message envoyé au support par un utilisateur connecté. Il est enregistré avant l'envoi de l'e-mail pour ne jamais être perdu. */
@Getter
@AllArgsConstructor
public class SupportMessage {

	public static final int MAX_MESSAGE_LENGTH = 2000;
	public static final int MAX_PAGE_PATH_LENGTH = 200;
	// Premier envoi + 2 reprises
	public static final int MAX_ATTEMPTS = 3;
	// Délai avant qu'une reprise ne ramasse un message que l'envoi immédiat n'a pas traité
	private static final Duration FIRST_RETRY_GRACE = Duration.ofMinutes(5);
	private static final Duration[] RETRY_DELAYS = {Duration.ofMinutes(10), Duration.ofHours(2)};

	private UUID id;
	private UUID userId;
	private SupportCategory category;
	private String message;
	private String pagePath;
	private SupportMessageStatus status;
	private int attempts;
	// Prochaine tentative d'envoi ; null quand il n'y en a plus (envoyé, ou essais épuisés)
	private LocalDateTime nextAttemptAt;
	private LocalDateTime createdAt;
	private LocalDateTime emailedAt;

	public static SupportMessage create(UUID userId, String category, String message, String pagePath, LocalDateTime now) {
		SupportCategory parsedCategory = SupportCategory.parse(category);

		String cleanMessage = message == null ? "" : stripControlCharacters(message).trim();
		if (cleanMessage.isEmpty()) {
			throw new IllegalArgumentException("Le message ne peut pas être vide.");
		}
		if (cleanMessage.length() > MAX_MESSAGE_LENGTH) {
			throw new IllegalArgumentException("Le message ne peut pas dépasser " + MAX_MESSAGE_LENGTH + " caractères.");
		}

		String cleanPath = cleanPagePath(pagePath);
		if (cleanPath != null && cleanPath.length() > MAX_PAGE_PATH_LENGTH) {
			throw new IllegalArgumentException("Le chemin de la page ne peut pas dépasser " + MAX_PAGE_PATH_LENGTH + " caractères.");
		}

		return new SupportMessage(null, userId, parsedCategory, cleanMessage, cleanPath, SupportMessageStatus.RECEIVED, 0,
				now.plus(FIRST_RETRY_GRACE), now, null);
	}

	public void markEmailed(LocalDateTime now) {
		this.status = SupportMessageStatus.EMAILED;
		this.emailedAt = now;
		this.nextAttemptAt = null;
	}

	public void markEmailFailed(LocalDateTime now) {
		this.attempts++;
		this.status = SupportMessageStatus.EMAIL_FAILED;
		this.nextAttemptAt = attempts >= MAX_ATTEMPTS ? null : now.plus(RETRY_DELAYS[Math.min(attempts - 1, RETRY_DELAYS.length - 1)]);
	}

	public boolean isEmailed() {
		return status == SupportMessageStatus.EMAILED;
	}

	// Le chemin ne sert qu'au contexte : on retire les paramètres et le fragment, qui peuvent contenir des jetons ou des identifiants
	private static String cleanPagePath(String pagePath) {
		if (pagePath == null) {
			return null;
		}
		String path = stripControlCharacters(pagePath).trim();
		int cut = path.indexOf('?');
		if (cut >= 0) {
			path = path.substring(0, cut);
		}
		cut = path.indexOf('#');
		if (cut >= 0) {
			path = path.substring(0, cut);
		}
		return path.isEmpty() ? null : path;
	}

	// Le caractère NUL fait échouer l'écriture en base ; les retours à la ligne et tabulations du message sont conservés
	private static String stripControlCharacters(String value) {
		StringBuilder builder = new StringBuilder(value.length());
		for (char c : value.toCharArray()) {
			if (c == '\n' || c == '\r' || c == '\t' || !Character.isISOControl(c)) {
				builder.append(c);
			}
		}
		return builder.toString();
	}
}
