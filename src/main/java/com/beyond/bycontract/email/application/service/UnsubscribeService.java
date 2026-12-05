package com.beyond.bycontract.email.application.service;

import com.beyond.bycontract.user.domain.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

/**
 * Lien de désinscription présent dans chaque e-mail récurrent : « identifiant.signature », où la signature est un HMAC-SHA256
 * de l'identifiant. Il n'expire pas (un lien de désinscription doit rester valable) et ne permet qu'une chose : couper les e-mails.
 */
@Service
public class UnsubscribeService {

	private static final String PATH = "/api/v1/email/unsubscribe";

	private final String secret;
	private final String apiBaseUrl;
	private final UserRepository userRepository;

	public UnsubscribeService(
			@Value("${app.unsubscribe.secret}") String secret,
			@Value("${app.api-base-url}") String apiBaseUrl,
			UserRepository userRepository
	) {
		this.secret = secret;
		this.apiBaseUrl = apiBaseUrl.endsWith("/") ? apiBaseUrl.substring(0, apiBaseUrl.length() - 1) : apiBaseUrl;
		this.userRepository = userRepository;
	}

	public String urlFor(UUID idUser) {
		return apiBaseUrl + PATH + "?token=" + token(idUser);
	}

	public String path() {
		return PATH;
	}

	String token(UUID idUser) {
		String payload = idUser.toString();
		return payload + "." + sign(payload);
	}

	/** @return l'utilisateur désigné par un jeton authentique, vide sinon */
	public Optional<UUID> verify(String token) {
		if (token == null) {
			return Optional.empty();
		}
		int separator = token.indexOf('.');
		if (separator <= 0 || separator == token.length() - 1) {
			return Optional.empty();
		}
		String payload = token.substring(0, separator);
		String signature = token.substring(separator + 1);
		if (!MessageDigest.isEqual(sign(payload).getBytes(StandardCharsets.UTF_8), signature.getBytes(StandardCharsets.UTF_8))) {
			return Optional.empty();
		}
		try {
			return Optional.of(UUID.fromString(payload));
		} catch (IllegalArgumentException e) {
			return Optional.empty();
		}
	}

	/**
	 * Désactive tous les e-mails de l'utilisateur. Sans effet (et sans erreur) si le compte n'existe plus.
	 *
	 * @return false si le jeton est invalide
	 */
	@Transactional
	public boolean unsubscribe(String token) {
		Optional<UUID> idUser = verify(token);
		if (idUser.isEmpty()) {
			return false;
		}
		userRepository.getUserById(idUser.get()).ifPresent(user -> {
			user.updateNotificationPreferences(false, null, null);
			userRepository.updateUser(user);
		});
		return true;
	}

	private String sign(String payload) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
			return HexFormat.of().formatHex(mac.doFinal(("unsubscribe:" + payload).getBytes(StandardCharsets.UTF_8)));
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException("HMAC-SHA256 indisponible", e);
		}
	}
}
