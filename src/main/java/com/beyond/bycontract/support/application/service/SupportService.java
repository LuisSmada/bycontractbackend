package com.beyond.bycontract.support.application.service;

import com.beyond.bycontract.shared.exception.TooManyRequestsException;
import com.beyond.bycontract.support.application.dto.SupportMessageResponse;
import com.beyond.bycontract.support.application.event.SupportMessageReceivedEvent;
import com.beyond.bycontract.support.domain.model.SupportMessage;
import com.beyond.bycontract.support.domain.repository.SupportMessageRepository;
import com.beyond.bycontract.user.domain.exception.UserNotFoundException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.beyond.bycontract.user.domain.repository.UserRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Enregistre un message au support puis laisse {@link SupportMessageDispatcher} l'envoyer par e-mail.
 * Le texte du message n'est jamais écrit dans les logs : seulement l'identifiant, la catégorie et le statut.
 */
@Service
@Slf4j
public class SupportService {

	private static final Duration HOUR = Duration.ofHours(1);
	private static final Duration DAY = Duration.ofDays(1);
	private static final Duration DUPLICATE_WINDOW = Duration.ofSeconds(60);

	private final SupportMessageRepository repository;
	private final UserRepository userRepository;
	private final ApplicationEventPublisher eventPublisher;
	private final Clock clock;
	private final int perHour;
	private final int perDay;

	public SupportService(
			SupportMessageRepository repository,
			UserRepository userRepository,
			ApplicationEventPublisher eventPublisher,
			Clock clock,
			@Value("${app.support.rate-limit.per-hour:5}") int perHour,
			@Value("${app.support.rate-limit.per-day:20}") int perDay
	) {
		this.repository = repository;
		this.userRepository = userRepository;
		this.eventPublisher = eventPublisher;
		this.clock = clock;
		this.perHour = perHour;
		this.perDay = perDay;
	}

	@Transactional
	public SupportMessageResponse submit(UUID userId, String category, String message, String pagePath) {
		LocalDateTime now = LocalDateTime.now(clock);
		SupportMessage candidate = SupportMessage.create(userId, category, message, pagePath, now);

		// Le verrou sur le compte sérialise les envois d'un même utilisateur : la limite et le contrôle des doublons sont fiables
		userRepository.getUserByIdWithLock(userId).orElseThrow(() -> new UserNotFoundException(userId));

		// Double clic : le même message est déjà enregistré, on ne renvoie rien
		var duplicate = repository.findDuplicate(userId, candidate.getCategory(), candidate.getMessage(), now.minus(DUPLICATE_WINDOW));
		if (duplicate.isPresent()) {
			log.info("Message support {} reçu en double, ignoré", duplicate.get().getId());
			return new SupportMessageResponse(duplicate.get().getId(), duplicate.get().getCreatedAt());
		}

		assertWithinRateLimit(userId, now);

		SupportMessage saved = repository.save(candidate);
		log.info("Message support {} enregistré (catégorie {}, statut {})", saved.getId(), saved.getCategory(), saved.getStatus());
		eventPublisher.publishEvent(new SupportMessageReceivedEvent(saved.getId()));
		return new SupportMessageResponse(saved.getId(), saved.getCreatedAt());
	}

	private void assertWithinRateLimit(UUID userId, LocalDateTime now) {
		List<LocalDateTime> lastDay = repository.findCreatedAtSince(userId, now.minus(DAY));
		List<LocalDateTime> lastHour = lastDay.stream().filter(sentAt -> sentAt.isAfter(now.minus(HOUR))).toList();

		long retryAfter = Math.max(
				retryAfterSeconds(lastHour, perHour, HOUR, now),
				retryAfterSeconds(lastDay, perDay, DAY, now));
		if (retryAfter > 0) {
			throw new TooManyRequestsException("Vous avez envoyé trop de messages. Réessayez dans " + retryAfter + " secondes.", retryAfter);
		}
	}

	// Les dates sont triées : tant qu'elles sont au moins {limit} dans la fenêtre, il faut attendre que la plus ancienne en sorte
	private static long retryAfterSeconds(List<LocalDateTime> sentAt, int limit, Duration window, LocalDateTime now) {
		if (limit <= 0 || sentAt.size() < limit) {
			return 0;
		}
		LocalDateTime blockingUntil = sentAt.get(sentAt.size() - limit).plus(window);
		long millis = Duration.between(now, blockingUntil).toMillis();
		return Math.max(1, (millis + 999) / 1000);
	}
}
