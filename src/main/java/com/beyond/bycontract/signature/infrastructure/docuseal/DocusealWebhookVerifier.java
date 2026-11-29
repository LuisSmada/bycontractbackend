package com.beyond.bycontract.signature.infrastructure.docuseal;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;

/**
 * Vérifie l'en-tête X-Docuseal-Signature : "[timestamp].[signature]" où signature = HMAC-SHA256 hex de "[timestamp].[corps brut]"
 * avec le secret du webhook (whsec_...).
 */
@Component
public class DocusealWebhookVerifier {

	private static final long TOLERANCE_SECONDS = 300;

	private final String secret;

	public DocusealWebhookVerifier(@Value("${docuseal.webhook-secret:}") String secret) {
		this.secret = secret;
	}

	public boolean verify(String header, String rawBody) {
		return verify(header, rawBody, Instant.now().getEpochSecond());
	}

	boolean verify(String header, String rawBody, long nowEpochSeconds) {
		// Sans secret configuré, aucun webhook n'est accepté
		if (secret == null || secret.isBlank() || header == null || rawBody == null) {
			return false;
		}

		int separator = header.indexOf('.');
		if (separator <= 0 || separator == header.length() - 1) {
			return false;
		}

		String timestamp = header.substring(0, separator);
		String signature = header.substring(separator + 1);

		long timestampSeconds;
		try {
			timestampSeconds = Long.parseLong(timestamp);
		} catch (NumberFormatException e) {
			return false;
		}
		if (Math.abs(nowEpochSeconds - timestampSeconds) > TOLERANCE_SECONDS) {
			return false;
		}

		String expected = hmacHex(timestamp + "." + rawBody);
		return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), signature.getBytes(StandardCharsets.UTF_8));
	}

	String hmacHex(String content) {
		try {
			Mac mac = Mac.getInstance("HmacSHA256");
			mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
			return HexFormat.of().formatHex(mac.doFinal(content.getBytes(StandardCharsets.UTF_8)));
		} catch (GeneralSecurityException e) {
			throw new IllegalStateException("HMAC-SHA256 indisponible", e);
		}
	}
}
