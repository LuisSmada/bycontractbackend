package com.beyond.bycontract.deadline.application.service;

import com.beyond.bycontract.deadline.application.dto.CalendarFeedResponse;
import com.beyond.bycontract.deadline.application.dto.DeadlineResponse;
import com.beyond.bycontract.deadline.domain.repository.DeadlineRepository;
import com.beyond.bycontract.user.domain.exception.UserNotFoundException;
import com.beyond.bycontract.user.domain.model.User;
import com.beyond.bycontract.user.domain.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Export des échéances ouvertes au format iCalendar. Deux accès :
 * - téléchargement authentifié d'un fichier .ics ;
 * - flux d'abonnement (Google Agenda, Outlook, Apple Calendrier) à une URL secrète : ces applications ne peuvent pas
 *   envoyer de cookie. Seul le hash SHA-256 du jeton est conservé ; l'URL n'est affichée qu'à sa création et peut être
 *   régénérée (ce qui invalide l'ancienne) ou révoquée.
 */
@Service
public class CalendarService {

	private static final SecureRandom RANDOM = new SecureRandom();

	private final DeadlineRepository deadlineRepository;
	private final DeadlineService deadlineService;
	private final UserRepository userRepository;
	private final Clock clock;
	private final String apiBaseUrl;

	public CalendarService(
			DeadlineRepository deadlineRepository,
			DeadlineService deadlineService,
			UserRepository userRepository,
			Clock clock,
			@Value("${app.api-base-url}") String apiBaseUrl
	) {
		this.deadlineRepository = deadlineRepository;
		this.deadlineService = deadlineService;
		this.userRepository = userRepository;
		this.clock = clock;
		this.apiBaseUrl = apiBaseUrl;
	}

	@Transactional(readOnly = true)
	public String buildCalendar(UUID idUser) {
		List<DeadlineResponse> deadlines = deadlineService.toResponses(deadlineRepository.findOpenOfActiveContractsByOwner(idUser));
		return IcsWriter.write(deadlines, Instant.now(clock));
	}

	@Transactional(readOnly = true)
	public Optional<String> buildCalendarForToken(String token) {
		return userRepository.findByCalendarTokenHash(hash(token)).map(user -> buildCalendar(user.getId()));
	}

	@Transactional(readOnly = true)
	public boolean isFeedEnabled(UUID idUser) {
		return findUser(idUser).getCalendarTokenHash() != null;
	}

	/** Crée (ou régénère) le flux ; l'URL en clair n'est renvoyée que cette fois. */
	@Transactional
	public CalendarFeedResponse enableFeed(UUID idUser) {
		User user = findUser(idUser);

		byte[] bytes = new byte[32];
		RANDOM.nextBytes(bytes);
		String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

		user.setCalendarTokenHash(hash(token));
		userRepository.updateUser(user);

		String url = apiBaseUrl + "/api/v1/calendar/" + token + ".ics";
		return new CalendarFeedResponse(true, url, url.replaceFirst("^https?://", "webcal://"));
	}

	@Transactional
	public void disableFeed(UUID idUser) {
		User user = findUser(idUser);
		user.setCalendarTokenHash(null);
		userRepository.updateUser(user);
	}

	private User findUser(UUID idUser) {
		return userRepository.getUserById(idUser).orElseThrow(() -> new UserNotFoundException(idUser));
	}

	static String hash(String token) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 indisponible", e);
		}
	}
}
