package com.beyond.bycontract.signature.presentation;

import com.beyond.bycontract.signature.application.service.SignatureWebhookService;
import com.beyond.bycontract.signature.infrastructure.docuseal.DocusealWebhookVerifier;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/webhooks")
@RequiredArgsConstructor
@Slf4j
public class DocusealWebhookController {

	private final DocusealWebhookVerifier verifier;
	private final SignatureWebhookService webhookService;
	private final ObjectMapper objectMapper;

	@PostMapping("/docuseal")
	public ResponseEntity<Void> handle(
			@RequestBody String payload, // Doit rester le corps brut : la signature est calculée dessus
			@RequestHeader(value = "X-Docuseal-Signature", required = false) String signature
	) {
		if (!verifier.verify(signature, payload)) {
			log.warn("Webhook DocuSeal rejeté : signature absente ou invalide");
			return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
		}

		JsonNode event;
		try {
			event = objectMapper.readTree(payload);
		} catch (JsonProcessingException e) {
			return ResponseEntity.badRequest().build();
		}

		try {
			webhookService.handle(event);
		} catch (Exception e) {
			log.error("Erreur lors du traitement de l'évènement DocuSeal {}", event.path("event_type").asText(), e);
			// 500 : DocuSeal rejoue le webhook pendant 48 h
			return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
		}
		return ResponseEntity.ok().build();
	}
}
