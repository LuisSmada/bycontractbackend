package com.beyond.bycontract.signature.infrastructure.docuseal;

import com.beyond.bycontract.shared.exception.ExternalServiceException;
import org.junit.jupiter.api.Test;

import java.net.URI;

import static org.junit.jupiter.api.Assertions.*;

class DocusealWebhookVerifierTest {

	private static final String SECRET = "whsec_test";
	private static final String BODY = "{\"event_type\":\"submission.completed\",\"data\":{\"id\":1}}";
	private static final long NOW = 1_800_000_000L;

	private final DocusealWebhookVerifier verifier = new DocusealWebhookVerifier(SECRET);

	private String header(long timestamp, String body) {
		return timestamp + "." + verifier.hmacHex(timestamp + "." + body);
	}

	@Test
	void acceptsAValidSignature() {
		assertTrue(verifier.verify(header(NOW, BODY), BODY, NOW));
	}

	@Test
	void rejectsATamperedBody() {
		assertFalse(verifier.verify(header(NOW, BODY), BODY.replace("\"id\":1", "\"id\":2"), NOW));
	}

	@Test
	void rejectsAWrongSecret() {
		String forged = NOW + "." + new DocusealWebhookVerifier("autre").hmacHex(NOW + "." + BODY);
		assertFalse(verifier.verify(forged, BODY, NOW));
	}

	@Test
	void rejectsStaleOrMalformedHeaders() {
		assertFalse(verifier.verify(header(NOW - 301, BODY), BODY, NOW));
		assertFalse(verifier.verify(header(NOW + 301, BODY), BODY, NOW));
		assertFalse(verifier.verify(null, BODY, NOW));
		assertFalse(verifier.verify("pas-de-point", BODY, NOW));
		assertFalse(verifier.verify("abc.def", BODY, NOW));
		assertFalse(verifier.verify(NOW + ".", BODY, NOW));
	}

	@Test
	void rejectsEverythingWithoutConfiguredSecret() {
		DocusealWebhookVerifier unconfigured = new DocusealWebhookVerifier("");
		assertFalse(unconfigured.verify(NOW + ".abc", BODY, NOW));
	}

	@Test
	void gatewayOnlyDownloadsFromTheDocusealHost() {
		DocusealSignatureGateway gateway = new DocusealSignatureGateway(new com.fasterxml.jackson.databind.ObjectMapper(), "https://api.docuseal.eu", "key", "");

		assertDoesNotThrow(() -> gateway.assertTrustedFileUri(URI.create("https://docuseal.eu/file/abc/doc.pdf")));
		assertDoesNotThrow(() -> gateway.assertTrustedFileUri(URI.create("https://files.docuseal.eu/abc.pdf")));
		assertThrows(ExternalServiceException.class, () -> gateway.assertTrustedFileUri(URI.create("https://evil.com/doc.pdf")));
		assertThrows(ExternalServiceException.class, () -> gateway.assertTrustedFileUri(URI.create("https://docuseal.eu.evil.com/doc.pdf")));
		assertThrows(ExternalServiceException.class, () -> gateway.assertTrustedFileUri(URI.create("http://docuseal.eu/doc.pdf")));
	}
}
