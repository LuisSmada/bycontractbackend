package com.beyond.bycontract.signature.application.service;

import com.beyond.bycontract.amendment.application.service.AmendmentApplier;
import com.beyond.bycontract.amendment.domain.repository.AmendmentRepository;
import com.beyond.bycontract.contract.domain.model.Contract;
import com.beyond.bycontract.contract.domain.model.ContractStatus;
import com.beyond.bycontract.contract.domain.repository.ContractRepository;
import com.beyond.bycontract.letter.domain.repository.LetterRepository;
import com.beyond.bycontract.deadline.application.service.DeadlineEventService;
import com.beyond.bycontract.deadline.application.service.DeadlineSyncService;
import com.beyond.bycontract.deadline.domain.model.DeadlineEventType;
import com.beyond.bycontract.notification.application.service.NotificationService;
import com.beyond.bycontract.notification.domain.model.NotificationType;
import com.beyond.bycontract.shared.infrastructure.S3StorageService;
import com.beyond.bycontract.signature.application.port.SignatureGateway;
import com.beyond.bycontract.signature.application.port.SignatureGateway.SubmissionState;
import com.beyond.bycontract.signature.domain.model.SignatureRequest;
import com.beyond.bycontract.signature.domain.repository.SignatureRequestRepository;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

@Service
@RequiredArgsConstructor
@Slf4j
public class SignatureWebhookService {

	private static final byte[] PDF_MAGIC = "%PDF-".getBytes(StandardCharsets.US_ASCII);

	private final SignatureRequestRepository requestRepository;
	private final ContractRepository contractRepository;
	private final LetterRepository letterRepository;
	private final AmendmentRepository amendmentRepository;
	private final AmendmentApplier amendmentApplier;
	private final SignatureGateway gateway;
	private final S3StorageService storageService;
	private final DeadlineSyncService deadlineSyncService;
	private final DeadlineEventService deadlineEventService;
	private final NotificationService notificationService;
	private final Clock clock;

	/**
	 * Traite un évènement DocuSeal déjà authentifié. Tous les évènements sont idempotents : DocuSeal rejoue un webhook en échec.
	 * Une exception provoque une réponse 500, donc un nouvel essai de DocuSeal.
	 */
	@Transactional
	public void handle(JsonNode payload) {
		String eventType = payload.path("event_type").asText("");
		JsonNode data = payload.path("data");

		switch (eventType) {
			case "form.completed" -> onSignerCompleted(data);
			case "form.declined" -> onDeclined(data);
			case "submission.completed" -> onSubmissionCompleted(data.path("id").asText(""));
			case "submission.expired" -> pending(data.path("id").asText("")).ifPresent(request -> {
				request.expire();
				requestRepository.save(request);
				releaseDocument(request);
				notifyOwner(request, NotificationType.SIGNATURE_EXPIRED, "Demande de signature expirée : ");
			});
			// Archivée depuis la console DocuSeal : une annulation faite par BYCONTRACT n'est plus PENDING ici
			case "submission.archived" -> pending(data.path("id").asText("")).ifPresent(request -> {
				request.cancel();
				requestRepository.save(request);
				releaseDocument(request);
			});
			default -> log.debug("Évènement DocuSeal ignoré : {}", eventType);
		}
	}

	// Une lettre ou un avenant dont la demande n'aboutit pas redevient un brouillon modifiable
	private void releaseDocument(SignatureRequest request) {
		if (request.getIdLetter() != null) {
			letterRepository.findById(request.getIdLetter()).ifPresent(letter -> {
				letter.backToDraft(LocalDateTime.now(clock));
				letterRepository.save(letter);
			});
		}
		if (request.getIdAmendment() != null) {
			amendmentRepository.findById(request.getIdAmendment()).ifPresent(amendment -> {
				amendment.backToDraft(LocalDateTime.now(clock));
				amendmentRepository.save(amendment);
			});
		}
	}

	private void onSignerCompleted(JsonNode data) {
		pending(data.path("submission").path("id").asText("")).ifPresent(request -> {
			request.markSignerCompleted(data.path("role").asText(""), Instant.now());
			requestRepository.save(request);
		});
	}

	private void onDeclined(JsonNode data) {
		pending(data.path("submission").path("id").asText("")).ifPresent(request -> {
			String reason = data.path("decline_reason").asText(null);
			request.decline(data.path("role").asText(""), reason != null && reason.length() > 1000 ? reason.substring(0, 1000) : reason);
			requestRepository.save(request);
			releaseDocument(request);
			notifyOwner(request, NotificationType.SIGNATURE_DECLINED, "Signature refusée : ");
		});
	}

	private void notifyOwner(SignatureRequest request, NotificationType type, String titlePrefix) {
		if (request.getIdLetter() != null) {
			letterRepository.findById(request.getIdLetter()).ifPresent(letter ->
					notificationService.notify(letter.getOwnerId(), type, titlePrefix + letter.getTitle(),
							titlePrefix + letter.getTitle() + ".", letter.getContractId(), null));
			return;
		}
		if (request.getIdAmendment() != null) {
			amendmentRepository.findById(request.getIdAmendment()).ifPresent(amendment ->
					notificationService.notify(amendment.getOwnerId(), type, titlePrefix + amendment.getTitle(),
							titlePrefix + amendment.getTitle() + ".", amendment.getContractId(), null));
			return;
		}
		contractRepository.getContractById(request.getIdContract()).ifPresent(contract ->
				notificationService.notify(contract.getIdAuthor(), type, titlePrefix + contract.getName(),
						titlePrefix + contract.getName() + ".", contract.getId(), null));
	}

	private void onSubmissionCompleted(String externalId) {
		Optional<SignatureRequest> found = pending(externalId);
		if (found.isEmpty()) {
			return;
		}
		SignatureRequest request = found.get();

		// On relit l'état chez DocuSeal plutôt que de faire confiance aux URLs du webhook
		SubmissionState state = gateway.getSubmission(externalId);
		if (!"completed".equals(state.status()) || state.signedDocumentUrl() == null) {
			throw new IllegalStateException("La demande " + externalId + " n'est pas encore finalisée chez DocuSeal.");
		}

		byte[] signedPdf = gateway.download(state.signedDocumentUrl());
		if (!startsWithPdfMagic(signedPdf)) {
			throw new IllegalStateException("Le document signé reçu pour la demande " + externalId + " n'est pas un PDF.");
		}

		// Clés déterministes : un rejeu du webhook écrase les mêmes objets au lieu d'en créer d'autres
		// Les fichiers d'une lettre vivent sous le dossier du contrat : la suppression du contrat ou du compte les emporte
		String folder = request.getIdLetter() != null
				? "contracts/%s/letters/%s/".formatted(request.getIdContract(), request.getIdLetter())
				: request.getIdAmendment() != null
				? "contracts/%s/amendments/%s/".formatted(request.getIdContract(), request.getIdAmendment())
				: "contracts/%s/".formatted(request.getIdContract());
		String signedKey = folder + "signed_%s.pdf".formatted(externalId);
		storageService.uploadBytes(signedKey, signedPdf, "application/pdf");

		String auditKey = null;
		if (state.auditLogUrl() != null) {
			auditKey = folder + "audit_%s.pdf".formatted(externalId);
			storageService.uploadBytes(auditKey, gateway.download(state.auditLogUrl()), "application/pdf");
		}

		request.complete(signedKey, auditKey, SignatureService.sha256Hex(signedPdf));
		requestRepository.save(request);

		if (request.getIdLetter() != null) {
			completeLetter(request, signedKey);
			return;
		}
		if (request.getIdAmendment() != null) {
			// Applique l'avenant au contrat si sa date d'effet est atteinte
			amendmentApplier.recordSignature(request.getIdAmendment(), signedKey, LocalDate.now(clock));
			log.info("Avenant {} signé via DocuSeal (demande {})", request.getIdAmendment(), externalId);
			return;
		}

		Optional<Contract> contract = contractRepository.getContractById(request.getIdContract());
		if (contract.isPresent() && contract.get().getContractStatus() == ContractStatus.AWAITING_SIGNATURE) {
			contract.get().markAsSigned(signedKey, LocalDate.now(clock));
			contractRepository.updateContract(contract.get());
			// Échéances de fin / reconduction / préavis du contrat qui vient d'être signé
			deadlineSyncService.syncForContract(request.getIdContract());
			notificationService.notify(contract.get().getIdAuthor(), NotificationType.SIGNATURE_COMPLETED,
					"Contrat signé : " + contract.get().getName(), "Tous les signataires ont signé « " + contract.get().getName() + " ».",
					request.getIdContract(), null);
			log.info("Contrat {} signé via DocuSeal (demande {})", request.getIdContract(), externalId);
		} else {
			log.warn("Demande {} terminée mais le contrat {} n'est plus en attente de signature : statut inchangé", externalId, request.getIdContract());
		}
	}

	// Une lettre signée ne change ni le statut du contrat ni ses échéances : l'utilisateur doit encore l'envoyer au destinataire
	private void completeLetter(SignatureRequest request, String signedKey) {
		letterRepository.findById(request.getIdLetter()).ifPresentOrElse(letter -> {
			letter.markSigned(signedKey, LocalDateTime.now(clock));
			letterRepository.save(letter);
			if (letter.getDeadlineId() != null) {
				deadlineEventService.record(letter.getDeadlineId(), null, DeadlineEventType.LETTER_SIGNED, "Lettre signée via la signature électronique.");
			}
			String deadline = letter.getNoticeDeadline() == null ? "" : " avant le " + letter.getNoticeDeadline().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"));
			notificationService.notify(letter.getOwnerId(), NotificationType.SIGNATURE_COMPLETED,
					"Lettre signée : " + letter.getTitle(),
					"La lettre « " + letter.getTitle() + " » est signée. Pensez à l'envoyer à votre cocontractant" + deadline + ".",
					letter.getContractId(), null);
			log.info("Lettre {} signée via DocuSeal (demande {})", letter.getId(), request.getExternalId());
		}, () -> log.warn("Demande {} terminée mais la lettre {} n'existe plus", request.getExternalId(), request.getIdLetter()));
	}

	// Verrouille la demande ; inconnue ou déjà traitée : on l'ignore (réponse 200 pour que DocuSeal ne rejoue pas)
	private Optional<SignatureRequest> pending(String externalId) {
		if (externalId.isBlank()) {
			return Optional.empty();
		}
		Optional<SignatureRequest> request = requestRepository.findByExternalIdForUpdate(externalId);
		if (request.isEmpty()) {
			log.warn("Évènement DocuSeal reçu pour une demande inconnue : {}", externalId);
			return Optional.empty();
		}
		return request.filter(SignatureRequest::isPending);
	}

	private static boolean startsWithPdfMagic(byte[] content) {
		if (content.length < PDF_MAGIC.length) {
			return false;
		}
		for (int i = 0; i < PDF_MAGIC.length; i++) {
			if (content[i] != PDF_MAGIC[i]) {
				return false;
			}
		}
		return true;
	}
}
