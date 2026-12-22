package com.beyond.bycontract.amendment.application.service;

import com.beyond.bycontract.amendment.application.dto.AmendmentResponse;
import com.beyond.bycontract.amendment.application.dto.ContractVersionResponse;
import com.beyond.bycontract.amendment.domain.model.Amendment;
import com.beyond.bycontract.amendment.domain.model.AmendmentStatus;
import com.beyond.bycontract.amendment.domain.repository.AmendmentRepository;
import com.beyond.bycontract.contract.application.service.ContractCounterpartyResolver;
import com.beyond.bycontract.contract.domain.exception.ContractNotfoundException;
import com.beyond.bycontract.contract.domain.exception.ContractStateException;
import com.beyond.bycontract.contract.domain.model.Contract;
import com.beyond.bycontract.contract.domain.model.ContractCurrency;
import com.beyond.bycontract.contract.domain.model.ContractStatus;
import com.beyond.bycontract.contract.domain.model.ContractTerms;
import com.beyond.bycontract.contract.domain.repository.ContractRepository;
import com.beyond.bycontract.deadline.application.service.DeadlineEventService;
import com.beyond.bycontract.deadline.application.service.DeadlineLinkService;
import com.beyond.bycontract.deadline.domain.model.DeadlineEventType;
import com.beyond.bycontract.letter.infrastructure.pdf.LetterPdfRenderer;
import com.beyond.bycontract.shared.exception.ConflictException;
import com.beyond.bycontract.shared.exception.ResourceNotFoundException;
import com.beyond.bycontract.shared.infrastructure.S3StorageService;
import com.beyond.bycontract.shared.utils.AuthorizationUtils;
import com.beyond.bycontract.signature.application.dto.SignerCommand;
import com.beyond.bycontract.signature.application.service.SignatureService;
import com.beyond.bycontract.user.domain.exception.UserNotFoundException;
import com.beyond.bycontract.user.domain.model.User;
import com.beyond.bycontract.user.domain.repository.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AmendmentService {

	public static final String DISCLAIMER = "Modèle d'avenant fourni à titre indicatif : faites-le relire par un juriste et vérifiez les conditions de modification "
			+ "prévues dans votre contrat (forme, signataires, délais) avant de le signer. Il ne constitue pas un conseil juridique.";

	// Modifications demandées ; null = inchangé. effectiveDate null = à la signature. deadlineId : échéance à laquelle l'avenant répond (création seulement).
	public record AmendmentInput(String title, String summary, LocalDate effectiveDate, ContractTerms changes, UUID deadlineId) {
		public AmendmentInput(String title, String summary, LocalDate effectiveDate, ContractTerms changes) {
			this(title, summary, effectiveDate, changes, null);
		}
	}

	public record AmendmentPdf(byte[] content, String filename) {}

	private final AmendmentRepository amendmentRepository;
	private final DeadlineLinkService deadlineLinkService;
	private final DeadlineEventService deadlineEventService;
	private final ContractRepository contractRepository;
	private final UserRepository userRepository;
	private final ContractCounterpartyResolver counterpartyResolver;
	private final SignatureService signatureService;
	private final AmendmentApplier applier;
	private final LetterPdfRenderer pdfRenderer;
	private final S3StorageService storageService;
	private final ObjectMapper objectMapper;
	private final Clock clock;

	@Transactional
	public AmendmentResponse create(UUID contractId, UUID idRequester, AmendmentInput input) {
		Contract contract = loadOwnedContract(contractId, idRequester);
		contract.assertAmendable();
		UUID deadlineId = deadlineLinkService.validate(input.deadlineId(), contractId, idRequester);

		amendmentRepository.findOpenByContractId(contractId).ifPresent(open -> {
			throw new ConflictException("L'avenant n°" + open.getNumber() + " est déjà en cours : terminez-le ou supprimez-le avant d'en créer un autre.");
		});

		ContractTerms changes = input.changes() == null ? new ContractTerms(null, null, null, null, null) : input.changes();
		validate(contract, changes, input.effectiveDate());
		boolean hasSummary = input.summary() != null && !input.summary().isBlank();
		if (AmendmentGenerator.describe(contract.currentTerms(), AmendmentGenerator.merge(contract.currentTerms(), changes)).isEmpty() && !hasSummary) {
			throw new IllegalArgumentException("Indiquez au moins une modification (fin, valeur, préavis, reconduction) ou l'objet de l'avenant.");
		}

		int number = amendmentRepository.nextNumber(contractId);
		AmendmentGenerator.Result text = generate(contract, idRequester, number, input.summary(), input.effectiveDate(), changes);

		Amendment amendment = Amendment.create(contractId, deadlineId, idRequester, number,
				input.title() != null && !input.title().isBlank() ? input.title().trim() : text.title(),
				hasSummary ? input.summary().trim() : null, input.effectiveDate(), changes, text.body(), text.plainText(), LocalDateTime.now(clock));
		Amendment createdAmendment = amendmentRepository.save(amendment);
		if (deadlineId != null) {
			deadlineEventService.record(deadlineId, idRequester, DeadlineEventType.AMENDMENT_CREATED, "Avenant n°" + number + " créé : " + createdAmendment.getTitle() + ".");
		}
		return toResponse(createdAmendment, contract);
	}

	@Transactional(readOnly = true)
	public List<AmendmentResponse> listForContract(UUID contractId, UUID idRequester) {
		Contract contract = loadOwnedContract(contractId, idRequester);
		return amendmentRepository.findByContractId(contractId).stream().map(amendment -> toResponse(amendment, contract)).toList();
	}

	@Transactional(readOnly = true)
	public AmendmentResponse get(UUID idAmendment, UUID idRequester) {
		Amendment amendment = loadOwnedAmendment(idAmendment, idRequester);
		return toResponse(amendment, loadContract(amendment));
	}

	/**
	 * Modifie un brouillon. Les conditions envoyées remplacent celles déjà proposées ; sans corps fourni, le texte est
	 * régénéré à partir des conditions, sinon le texte de l'utilisateur est conservé tel quel.
	 */
	@Transactional
	public AmendmentResponse update(UUID idAmendment, UUID idRequester, AmendmentInput input, JsonNode bodyJson, String bodyText) {
		Amendment amendment = loadOwnedAmendment(idAmendment, idRequester);
		amendment.assertEditable();
		Contract contract = loadContract(amendment);
		contract.assertAmendable();

		ContractTerms merged = mergeProposed(amendment.getChanges(), input.changes());
		LocalDate effectiveDate = input.effectiveDate() != null ? input.effectiveDate() : amendment.getEffectiveDate();
		validate(contract, merged, effectiveDate);

		boolean termsTouched = input.changes() != null || input.summary() != null || input.effectiveDate() != null;
		amendment.updateTerms(input.title(), input.summary(), input.effectiveDate(), merged, LocalDateTime.now(clock));

		if (bodyJson != null || bodyText != null) {
			amendment.updateContent(bodyJson != null ? bodyJson : amendment.getBody(), bodyText != null ? bodyText : amendment.getPlainText(), LocalDateTime.now(clock));
		} else if (termsTouched) {
			AmendmentGenerator.Result text = generate(contract, idRequester, amendment.getNumber(), amendment.getSummary(), amendment.getEffectiveDate(), merged);
			amendment.updateContent(text.body(), text.plainText(), LocalDateTime.now(clock));
		}
		return toResponse(amendmentRepository.save(amendment), contract);
	}

	@Transactional
	public void delete(UUID idAmendment, UUID idRequester) {
		Amendment amendment = loadOwnedAmendment(idAmendment, idRequester);
		if (amendment.getStatus() != AmendmentStatus.DRAFT) {
			throw new ContractStateException("Seul un avenant en rédaction peut être supprimé.");
		}
		signatureService.deleteRequestsOfAmendment(idAmendment);
		amendmentRepository.deleteById(idAmendment);
	}

	/** Avenant signé : le PDF signé ; sinon le brouillon généré à la volée. */
	@Transactional(readOnly = true)
	public AmendmentPdf pdf(UUID idAmendment, UUID idRequester) {
		Amendment amendment = loadOwnedAmendment(idAmendment, idRequester);

		byte[] content = null;
		if (amendment.getSignedPdfKey() != null) {
			content = storageService.downloadBytes(amendment.getSignedPdfKey()).map(S3StorageService.S3ObjectContent::content).orElse(null);
		}
		if (content == null) {
			content = pdfRenderer.render(amendment.getTitle(), amendment.getBody(), amendment.getPlainText());
		}
		return new AmendmentPdf(content, filename(amendment));
	}

	@Transactional
	public AmendmentResponse sendForSignature(UUID idAmendment, UUID idRequester, List<SignerCommand> signers, boolean signAsAuthor) {
		signatureService.sendAmendmentForSignature(idAmendment, idRequester, signers, signAsAuthor);
		return get(idAmendment, idRequester);
	}

	@Transactional
	public AmendmentResponse cancelSignature(UUID idAmendment, UUID idRequester) {
		Amendment amendment = loadOwnedAmendment(idAmendment, idRequester);
		if (amendment.getStatus() != AmendmentStatus.AWAITING_SIGNATURE) {
			throw new ContractStateException("Aucune signature n'est en cours pour cet avenant.");
		}
		signatureService.cancelPendingAmendmentRequest(idAmendment);
		amendment.backToDraft(LocalDateTime.now(clock));
		return toResponse(amendmentRepository.save(amendment), loadContract(amendment));
	}

	/**
	 * Avenant signé hors de l'application : l'utilisateur importe le PDF signé. L'avenant est appliqué tout de suite si
	 * sa date d'effet est atteinte.
	 */
	@Transactional
	public AmendmentResponse uploadSigned(UUID idAmendment, MultipartFile file, LocalDate signedAt, UUID idRequester) {
		Amendment amendment = loadOwnedAmendment(idAmendment, idRequester);
		if (amendment.getStatus() != AmendmentStatus.DRAFT && amendment.getStatus() != AmendmentStatus.AWAITING_SIGNATURE) {
			throw new ContractStateException("Seul un avenant en rédaction ou en attente de signature peut recevoir un PDF signé.");
		}
		Contract contract = loadContract(amendment);
		contract.assertAmendable();
		contract.validateAmendedTerms(amendment.getChanges());
		// Avant l'upload S3 : une date invalide ne doit pas laisser de fichier orphelin
		Contract.validateSignedAt(signedAt, LocalDate.now(clock));
		if (!isPdf(file)) {
			throw new IllegalArgumentException("Seuls les fichiers PDF sont acceptés");
		}

		// Signé hors de l'application : la demande DocuSeal éventuelle n'a plus lieu d'être
		signatureService.cancelPendingAmendmentRequest(idAmendment);

		String key = "contracts/%s/amendments/%s/signed_%d.pdf".formatted(amendment.getContractId(), idAmendment, System.currentTimeMillis());
		try {
			storageService.uploadBytes(key, file.getBytes(), "application/pdf");
		} catch (IOException e) {
			throw new IllegalArgumentException("Impossible de lire le fichier fourni");
		}

		applier.recordSignature(idAmendment, key, signedAt);
		return get(idAmendment, idRequester);
	}

	/**
	 * Avant de résilier ou d'archiver un contrat : un avenant en cours de signature ou signé mais pas encore en vigueur
	 * bloque l'opération (il faut d'abord l'annuler) ; les brouillons sont supprimés.
	 */
	@Transactional
	public void prepareContractClosure(UUID contractId) {
		for (Amendment amendment : amendmentRepository.findByContractId(contractId)) {
			if (amendment.getStatus() == AmendmentStatus.AWAITING_SIGNATURE || amendment.getStatus() == AmendmentStatus.SIGNED) {
				throw new ConflictException("L'avenant n°" + amendment.getNumber() + " est en cours de signature ou en attente d'entrée en vigueur : "
						+ "annulez-le avant de résilier le contrat.");
			}
		}
		for (Amendment amendment : amendmentRepository.findByContractId(contractId)) {
			if (amendment.getStatus() == AmendmentStatus.DRAFT) {
				signatureService.deleteRequestsOfAmendment(amendment.getId());
				amendmentRepository.deleteById(amendment.getId());
			}
		}
	}

	/** Historique des versions du contrat : la version 0 est le contrat initial, puis une version par avenant appliqué. */
	@Transactional(readOnly = true)
	public List<ContractVersionResponse> versions(UUID contractId, UUID idRequester) {
		Contract contract = loadOwnedContract(contractId, idRequester);
		List<Amendment> applied = amendmentRepository.findByContractId(contractId).stream()
				.filter(amendment -> amendment.getStatus() == AmendmentStatus.APPLIED)
				.sorted(Comparator.comparingInt(Amendment::getNumber))
				.toList();

		// Version 0 : les conditions actuelles, avec chaque avenant défait en partant du dernier
		ContractTerms running = contract.currentTerms();
		for (int i = applied.size() - 1; i >= 0; i--) {
			running = applyChanges(running, applied.get(i).getAppliedChanges(), "before");
		}

		List<ContractVersionResponse> versions = new ArrayList<>();
		LocalDate initialDate = contract.getSignedAt() != null ? contract.getSignedAt() : contract.getEffectiveDate();
		versions.add(new ContractVersionResponse(0, "Contrat initial", null, initialDate, null, applied.isEmpty(), toTermsDto(running, contract.getCurrency()), List.of()));

		for (int i = 0; i < applied.size(); i++) {
			Amendment amendment = applied.get(i);
			running = applyChanges(running, amendment.getAppliedChanges(), "after");
			versions.add(new ContractVersionResponse(
					amendment.getNumber(),
					"Avenant n°" + amendment.getNumber(),
					amendment.getId(),
					amendment.getEffectiveDate() != null ? amendment.getEffectiveDate() : amendment.getSignedAt(),
					amendment.getAppliedAt(),
					i == applied.size() - 1,
					toTermsDto(running, contract.getCurrency()),
					toChangeDtos(amendment.getAppliedChanges())
			));
		}
		return versions;
	}

	// ---------- Réponse ----------

	AmendmentResponse toResponse(Amendment amendment, Contract contract) {
		List<AmendmentResponse.ChangeDto> changes;
		if (amendment.getStatus() == AmendmentStatus.APPLIED) {
			changes = toChangeDtos(amendment.getAppliedChanges());
		} else {
			ContractTerms current = contract.currentTerms();
			changes = AmendmentGenerator.describe(current, AmendmentGenerator.merge(current, amendment.getChanges())).stream()
					.map(change -> new AmendmentResponse.ChangeDto(change.field(), change.label(), value(change.before()), value(change.after())))
					.toList();
		}

		return new AmendmentResponse(
				amendment.getId(),
				amendment.getContractId(),
				amendment.getDeadlineId(),
				contract.getName(),
				amendment.getNumber(),
				amendment.getStatus(),
				amendment.getTitle(),
				amendment.getSummary(),
				amendment.getEffectiveDate(),
				changes,
				amendment.getBody(),
				amendment.getPlainText(),
				amendment.getSignedPdfKey() != null,
				amendment.getSignedAt(),
				amendment.getAppliedAt(),
				warnings(amendment, contract, changes.isEmpty()),
				DISCLAIMER,
				signatureService.getLatestAmendmentRequest(amendment.getId()).orElse(null),
				amendment.getCreatedAt(),
				amendment.getModifiedAt()
		);
	}

	private List<String> warnings(Amendment amendment, Contract contract, boolean noChange) {
		List<String> warnings = new ArrayList<>();
		if (!amendment.isOpen()) {
			return warnings;
		}
		LocalDate today = LocalDate.now(clock);

		if (noChange) {
			warnings.add("Cet avenant ne modifie aucune condition du contrat (fin, valeur, préavis, reconduction) : seul son texte sera conservé.");
		}
		if (amendment.getChanges().expirationDate() != null && amendment.getChanges().expirationDate().isBefore(today)) {
			warnings.add("La nouvelle date de fin est déjà passée : le contrat expirera ou sera reconduit dès la prochaine tâche quotidienne.");
		}
		if (amendment.getEffectiveDate() != null && amendment.getEffectiveDate().isAfter(today)) {
			warnings.add("L'avenant ne sera appliqué au contrat qu'à partir du " + amendment.getEffectiveDate() + ".");
		}
		ContractStatus status = contract.getContractStatus();
		if (contract.isArchived() || (status != ContractStatus.SIGNED && status != ContractStatus.ACTIVE)) {
			warnings.add("Le contrat n'est plus en vigueur : cet avenant ne pourra pas être appliqué.");
		}
		return warnings;
	}

	private List<AmendmentResponse.ChangeDto> toChangeDtos(JsonNode appliedChanges) {
		List<AmendmentResponse.ChangeDto> dtos = new ArrayList<>();
		if (appliedChanges != null && appliedChanges.isArray()) {
			for (JsonNode node : appliedChanges) {
				dtos.add(new AmendmentResponse.ChangeDto(node.path("field").asText(), node.path("label").asText(), node.path("before"), node.path("after")));
			}
		}
		return dtos;
	}

	private JsonNode value(Object value) {
		return value == null ? objectMapper.nullNode() : objectMapper.valueToTree(value);
	}

	private static ContractVersionResponse.TermsDto toTermsDto(ContractTerms terms, ContractCurrency currency) {
		return new ContractVersionResponse.TermsDto(terms.expirationDate(), terms.value(), currency, terms.noticePeriodDays(), terms.autoRenew(), terms.renewalPeriodMonths());
	}

	// Remplace chaque champ modifié par sa valeur « before » ou « after » (null conservé : le champ était vide)
	static ContractTerms applyChanges(ContractTerms terms, JsonNode appliedChanges, String side) {
		LocalDate expiration = terms.expirationDate();
		BigDecimal value = terms.value();
		Integer notice = terms.noticePeriodDays();
		Boolean autoRenew = terms.autoRenew();
		Integer renewal = terms.renewalPeriodMonths();

		if (appliedChanges != null && appliedChanges.isArray()) {
			for (JsonNode change : appliedChanges) {
				JsonNode node = change.path(side);
				boolean empty = node.isMissingNode() || node.isNull();
				switch (change.path("field").asText()) {
					case "expirationDate" -> expiration = empty ? null : LocalDate.parse(node.asText());
					case "value" -> value = empty ? null : node.decimalValue();
					case "noticePeriodDays" -> notice = empty ? null : node.asInt();
					case "autoRenew" -> autoRenew = empty ? null : node.asBoolean();
					case "renewalPeriodMonths" -> renewal = empty ? null : node.asInt();
					default -> {
					}
				}
			}
		}
		return new ContractTerms(expiration, value, notice, autoRenew, renewal);
	}

	// ---------- Utilitaires ----------

	private AmendmentGenerator.Result generate(Contract contract, UUID idRequester, int number, String summary, LocalDate effectiveDate, ContractTerms changes) {
		User sender = userRepository.getUserById(idRequester).orElseThrow(() -> new UserNotFoundException(idRequester));
		ContractCounterpartyResolver.Counterparty counterparty = counterpartyResolver.resolve(contract, null);

		return AmendmentGenerator.generate(new AmendmentGenerator.Input(
				number,
				contract.getName(),
				contract.getContractType().getLabel(),
				contract.getEffectiveDate(),
				contract.getCurrency(),
				contract.currentTerms(),
				changes,
				sender.getFirstName() + " " + sender.getLastName(),
				counterparty.name(),
				counterparty.contact(),
				summary,
				effectiveDate,
				LocalDate.now(clock)
		), objectMapper);
	}

	private void validate(Contract contract, ContractTerms changes, LocalDate effectiveDate) {
		contract.validateAmendedTerms(changes);
		if (effectiveDate != null && contract.getEffectiveDate() != null && effectiveDate.isBefore(contract.getEffectiveDate())) {
			throw new IllegalArgumentException("La date d'effet de l'avenant ne peut pas précéder la date d'effet du contrat.");
		}
	}

	// Les champs renseignés dans la requête remplacent ceux déjà proposés ; les autres sont conservés
	private static ContractTerms mergeProposed(ContractTerms existing, ContractTerms requested) {
		if (requested == null) {
			return existing;
		}
		return new ContractTerms(
				requested.expirationDate() != null ? requested.expirationDate() : existing.expirationDate(),
				requested.value() != null ? requested.value() : existing.value(),
				requested.noticePeriodDays() != null ? requested.noticePeriodDays() : existing.noticePeriodDays(),
				requested.autoRenew() != null ? requested.autoRenew() : existing.autoRenew(),
				requested.renewalPeriodMonths() != null ? requested.renewalPeriodMonths() : existing.renewalPeriodMonths()
		);
	}

	private Contract loadOwnedContract(UUID contractId, UUID idRequester) {
		Contract contract = contractRepository.getContractById(contractId).orElseThrow(() -> new ContractNotfoundException(contractId));
		AuthorizationUtils.verifyOwnership(contract.getIdAuthor(), idRequester);
		return contract;
	}

	private Amendment loadOwnedAmendment(UUID idAmendment, UUID idRequester) {
		Amendment amendment = amendmentRepository.findById(idAmendment).orElseThrow(() -> new ResourceNotFoundException("Avenant introuvable : " + idAmendment));
		AuthorizationUtils.verifyOwnership(amendment.getOwnerId(), idRequester);
		return amendment;
	}

	private Contract loadContract(Amendment amendment) {
		return contractRepository.getContractById(amendment.getContractId()).orElseThrow(() -> new ContractNotfoundException(amendment.getContractId()));
	}

	// Le content-type est déclaré par le client : on vérifie aussi la signature du fichier ("%PDF-")
	private boolean isPdf(MultipartFile file) {
		if (!"application/pdf".equals(file.getContentType())) {
			return false;
		}
		try (InputStream in = file.getInputStream()) {
			return Arrays.equals(in.readNBytes(5), "%PDF-".getBytes(StandardCharsets.US_ASCII));
		} catch (IOException e) {
			throw new IllegalArgumentException("Impossible de lire le fichier fourni");
		}
	}

	private static String filename(Amendment amendment) {
		String safe = amendment.getTitle().replaceAll("[^A-Za-z0-9]+", "-").replaceAll("^-|-$", "");
		return "avenant-" + amendment.getNumber() + "-" + (safe.isEmpty() ? amendment.getId() : safe.substring(0, Math.min(50, safe.length()))) + ".pdf";
	}
}
