package com.beyond.bycontract.signature.infrastructure.docuseal;

import com.beyond.bycontract.shared.exception.ExternalServiceException;
import com.beyond.bycontract.signature.application.port.SignatureGateway;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Component
@Slf4j
public class DocusealSignatureGateway implements SignatureGateway {

	private static final int MAX_DOWNLOAD_BYTES = 25 * 1024 * 1024;

	private final ObjectMapper objectMapper;
	private final RestClient apiClient;
	private final RestClient fileClient;
	private final String apiKey;
	private final URI baseUri;
	private final String filesHostSuffix;

	public DocusealSignatureGateway(
			ObjectMapper objectMapper,
			@Value("${docuseal.base-url:https://api.docuseal.eu}") String baseUrl,
			@Value("${docuseal.api-key:}") String apiKey,
			@Value("${docuseal.files-host-suffix:}") String filesHostSuffix
	) {
		this.objectMapper = objectMapper;
		this.apiKey = apiKey;
		this.baseUri = URI.create(baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl);

		SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
		factory.setConnectTimeout(5_000);
		// Le rendu HTML -> PDF côté DocuSeal peut prendre quelques secondes
		factory.setReadTimeout(45_000);

		this.apiClient = RestClient.builder().requestFactory(factory).baseUrl(baseUri.toString()).build();
		// Client distinct, sans la clé d'API : elle ne doit jamais partir vers l'hôte des fichiers
		this.fileClient = RestClient.builder().requestFactory(factory).build();

		String host = baseUri.getHost() == null ? "" : baseUri.getHost().toLowerCase(Locale.ROOT);
		this.filesHostSuffix = !filesHostSuffix.isBlank()
				? filesHostSuffix.toLowerCase(Locale.ROOT)
				: (host.startsWith("api.") ? host.substring(4) : host);
	}

	@Override
	public CreatedSubmission createSubmission(CreateSubmissionCommand command) {
		ObjectNode body = objectMapper.createObjectNode();
		body.put("name", command.name());
		body.put("send_email", true);
		// L'ordre est conservé : le signataire suivant est invité quand le précédent a signé
		body.put("order", "preserved");
		if (command.expireAt() != null) {
			body.put("expire_at", command.expireAt().toString());
		}
		if (command.replyTo() != null) {
			body.put("reply_to", command.replyTo());
		}
		if (command.bccCompleted() != null) {
			body.put("bcc_completed", command.bccCompleted());
		}

		ObjectNode message = body.putObject("message");
		message.put("subject", command.messageSubject());
		message.put("body", command.messageBody());

		ObjectNode document = body.putArray("documents").addObject();
		document.put("name", command.name());
		document.put("html", command.html());
		// Pas de pied de page pour un compte abonné : le champ est alors absent
		if (command.htmlFooter() != null) {
			document.put("html_footer", command.htmlFooter());
		}
		document.put("size", "A4");

		ArrayNode submitters = body.putArray("submitters");
		for (SignerInput signer : command.signers()) {
			ObjectNode submitter = submitters.addObject();
			submitter.put("role", signer.role());
			submitter.put("name", signer.name());
			submitter.put("email", signer.email());
			ObjectNode metadata = submitter.putObject("metadata");
			command.metadata().forEach(metadata::put);
		}

		JsonNode response = call("création de la demande de signature", () -> apiClient.post()
				.uri("/submissions/html")
				.header("X-Auth-Token", requireApiKey())
				.contentType(MediaType.APPLICATION_JSON)
				.body(toBytes(body))
				.retrieve()
				.body(JsonNode.class));

		return parseCreated(response);
	}

	// Corps sérialisé à l'avance : Content-Length connu, pas de transfert "chunked"
	private byte[] toBytes(JsonNode body) {
		try {
			return objectMapper.writeValueAsBytes(body);
		} catch (JsonProcessingException e) {
			throw new ExternalServiceException("Impossible de préparer la demande de signature.", e);
		}
	}

	private CreatedSubmission parseCreated(JsonNode response) {
		if (response == null || response.isMissingNode() || response.isNull()) {
			throw new ExternalServiceException("Réponse vide du service de signature.");
		}

		JsonNode first = response.isArray() ? response.path(0) : response;
		JsonNode idNode = response.isArray() ? first.path("submission_id") : response.path("id");
		if (idNode.isMissingNode() || idNode.isNull()) {
			throw new ExternalServiceException("Réponse inattendue du service de signature.");
		}

		JsonNode submitterNodes = response.isArray() ? response : response.path("submitters");
		List<CreatedSigner> signers = new ArrayList<>();
		for (JsonNode submitter : submitterNodes) {
			signers.add(new CreatedSigner(
					submitter.path("role").asText(null),
					submitter.path("email").asText(null),
					submitter.path("id").asText(null)
			));
		}
		return new CreatedSubmission(idNode.asText(), signers);
	}

	@Override
	public SubmissionState getSubmission(String externalId) {
		JsonNode submission = call("lecture de la demande de signature", () -> apiClient.get()
				.uri("/submissions/{id}", externalId)
				.header("X-Auth-Token", requireApiKey())
				.retrieve()
				.body(JsonNode.class));

		String signedUrl = textOrNull(submission, "combined_document_url");
		if (signedUrl == null) {
			JsonNode documents = call("lecture des documents signés", () -> apiClient.get()
					.uri("/submissions/{id}/documents?merge=true", externalId)
					.header("X-Auth-Token", requireApiKey())
					.retrieve()
					.body(JsonNode.class));
			signedUrl = textOrNull(documents == null ? null : documents.path("documents").path(0), "url");
		}

		return new SubmissionState(textOrNull(submission, "status"), signedUrl, textOrNull(submission, "audit_log_url"));
	}

	@Override
	public byte[] download(String url) {
		URI uri = URI.create(url);
		assertTrustedFileUri(uri);

		byte[] content = call("téléchargement du document signé", () -> fileClient.get().uri(uri).retrieve().body(byte[].class));
		if (content == null || content.length == 0 || content.length > MAX_DOWNLOAD_BYTES) {
			throw new ExternalServiceException("Document signé invalide reçu du service de signature.");
		}
		return content;
	}

	@Override
	public void cancelSubmission(String externalId) {
		call("annulation de la demande de signature", () -> apiClient.delete()
				.uri("/submissions/{id}", externalId)
				.header("X-Auth-Token", requireApiKey())
				.retrieve()
				.toBodilessEntity());
	}

	// On ne télécharge que depuis l'hôte DocuSeal configuré : l'URL provient d'une réponse externe
	void assertTrustedFileUri(URI uri) {
		String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
		boolean schemeOk = "https".equalsIgnoreCase(uri.getScheme())
				|| (uri.getScheme() != null && uri.getScheme().equalsIgnoreCase(baseUri.getScheme()) && "http".equalsIgnoreCase(baseUri.getScheme()));
		boolean hostOk = !filesHostSuffix.isEmpty() && (host.equals(filesHostSuffix) || host.endsWith("." + filesHostSuffix));

		if (!schemeOk || !hostOk) {
			throw new ExternalServiceException("Adresse de document signé non autorisée.");
		}
	}

	private String requireApiKey() {
		if (apiKey == null || apiKey.isBlank()) {
			throw new ExternalServiceException("La signature électronique n'est pas configurée sur ce serveur.");
		}
		return apiKey;
	}

	private static String textOrNull(JsonNode node, String field) {
		if (node == null) {
			return null;
		}
		JsonNode value = node.path(field);
		return value.isMissingNode() || value.isNull() || value.asText().isBlank() ? null : value.asText();
	}

	private <T> T call(String action, java.util.function.Supplier<T> request) {
		try {
			return request.get();
		} catch (RestClientResponseException e) {
			String body = e.getResponseBodyAsString();
			log.error("DocuSeal : échec de {} (HTTP {}) : {}", action, e.getStatusCode().value(), body.length() > 500 ? body.substring(0, 500) : body);
			throw new ExternalServiceException(e.getStatusCode().is4xxClientError()
					? "Le service de signature a refusé la demande."
					: "Le service de signature est indisponible, réessayez dans quelques instants.", e);
		} catch (RestClientException e) {
			log.error("DocuSeal : échec de {}", action, e);
			throw new ExternalServiceException("Le service de signature est indisponible, réessayez dans quelques instants.", e);
		}
	}
}
