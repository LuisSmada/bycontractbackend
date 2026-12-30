package com.beyond.bycontract.signature.application.service;

import com.beyond.bycontract.amendment.domain.model.Amendment;
import com.beyond.bycontract.amendment.domain.repository.AmendmentRepository;
import com.beyond.bycontract.company.domain.exception.CompanyNotFoundException;
import com.beyond.bycontract.company.domain.model.Company;
import com.beyond.bycontract.company.domain.model.MainContactCompany;
import com.beyond.bycontract.company.domain.model.ParticularStakeholder;
import com.beyond.bycontract.company.domain.repository.CompanyRepository;
import com.beyond.bycontract.company.domain.repository.ParticularStakeholderRepository;
import com.beyond.bycontract.contract.domain.exception.ContractNotfoundException;
import com.beyond.bycontract.contract.domain.model.Contract;
import com.beyond.bycontract.contract.domain.repository.ContractRepository;
import com.beyond.bycontract.letter.domain.model.Letter;
import com.beyond.bycontract.letter.domain.repository.LetterRepository;
import com.beyond.bycontract.media.domain.model.Media;
import com.beyond.bycontract.shared.exception.ConflictException;
import com.beyond.bycontract.shared.exception.ResourceNotFoundException;
import com.beyond.bycontract.shared.infrastructure.S3StorageService;
import com.beyond.bycontract.shared.utils.AuthorizationUtils;
import com.beyond.bycontract.shared.utils.TransactionUtils;
import com.beyond.bycontract.signature.application.dto.SignatureRequestResponse;
import com.beyond.bycontract.signature.application.dto.SignerCommand;
import com.beyond.bycontract.signature.application.port.SignatureGateway;
import com.beyond.bycontract.signature.application.port.SignatureGateway.CreatedSigner;
import com.beyond.bycontract.signature.application.port.SignatureGateway.CreatedSubmission;
import com.beyond.bycontract.signature.application.port.SignatureGateway.SignerInput;
import com.beyond.bycontract.signature.domain.model.SignatureRequest;
import com.beyond.bycontract.signature.domain.model.Signer;
import com.beyond.bycontract.signature.domain.model.SignerStatus;
import com.beyond.bycontract.signature.domain.repository.SignatureRequestRepository;
import com.beyond.bycontract.signature.infrastructure.docuseal.ContractHtmlRenderer;
import com.beyond.bycontract.user.domain.exception.UserNotFoundException;
import com.beyond.bycontract.user.domain.model.User;
import com.beyond.bycontract.user.domain.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

@Service
@Slf4j
public class SignatureService {

	private static final int MAX_SIGNERS = 5;
	private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

	private final SignatureRequestRepository requestRepository;
	private final ContractRepository contractRepository;
	private final LetterRepository letterRepository;
	private final AmendmentRepository amendmentRepository;
	private final UserRepository userRepository;
	private final CompanyRepository companyRepository;
	private final ParticularStakeholderRepository particularStakeholderRepository;
	private final SignatureGateway gateway;
	private final ContractHtmlRenderer renderer;
	private final S3StorageService storageService;
	private final String apiBaseUrl;
	private final int expireDays;

	public SignatureService(
			SignatureRequestRepository requestRepository,
			ContractRepository contractRepository,
			LetterRepository letterRepository,
			AmendmentRepository amendmentRepository,
			UserRepository userRepository,
			CompanyRepository companyRepository,
			ParticularStakeholderRepository particularStakeholderRepository,
			SignatureGateway gateway,
			ContractHtmlRenderer renderer,
			S3StorageService storageService,
			@Value("${app.api-base-url}") String apiBaseUrl,
			@Value("${docuseal.expire-days:30}") int expireDays
	) {
		this.requestRepository = requestRepository;
		this.contractRepository = contractRepository;
		this.letterRepository = letterRepository;
		this.amendmentRepository = amendmentRepository;
		this.userRepository = userRepository;
		this.companyRepository = companyRepository;
		this.particularStakeholderRepository = particularStakeholderRepository;
		this.gateway = gateway;
		this.renderer = renderer;
		this.storageService = storageService;
		this.apiBaseUrl = apiBaseUrl;
		this.expireDays = expireDays;
	}

	/**
	 * Fige le document et l'envoie à DocuSeal. Le contrat doit déjà être en AWAITING_SIGNATURE (« Prêt à signer »).
	 * Sans signataires fournis, le cocontractant du contrat (contact principal de l'entreprise ou particulier) signe.
	 */
	@Transactional
	public SignatureRequestResponse sendForSignature(UUID idContract, UUID idRequester, List<SignerCommand> requestedSigners, boolean signAsAuthor) {
		Contract contract = contractRepository.getContractById(idContract).orElseThrow(() -> new ContractNotfoundException(idContract));
		AuthorizationUtils.verifyOwnership(contract.getIdAuthor(), idRequester);

		// Vérifie le statut avant tout appel externe
		contract.assertCanRequestSignature();

		if (requestRepository.existsPendingByContractId(idContract)) {
			throw new ConflictException("Une demande de signature est déjà en cours pour ce contrat.");
		}

		User author = userRepository.getUserById(contract.getIdAuthor()).orElseThrow(() -> new UserNotFoundException(contract.getIdAuthor()));

		List<SignerCommand> signerCommands = new ArrayList<>();
		if (signAsAuthor) {
			signerCommands.add(new SignerCommand(author.getFirstName() + " " + author.getLastName(), author.getEmail()));
		}
		signerCommands.addAll(requestedSigners == null || requestedSigners.isEmpty() ? defaultCounterparty(contract) : requestedSigners);
		List<SignerInput> signerInputs = toSignerInputs(signerCommands);

		String plainText = contract.getContractContent().getPlainText();
		if (contract.getContractContent().getBody() == null && (plainText == null || plainText.isBlank())) {
			throw new IllegalArgumentException("Le contrat est vide : rédigez-le avant de l'envoyer en signature.");
		}

		String html = renderer.render(contract.getName(), contract.getContractContent().getBody(), plainText, signerInputs, imageResolver(contract.getIdAuthor()));
		String documentHash = sha256Hex(html.getBytes(StandardCharsets.UTF_8));

		Instant expireAt = Instant.now().plusSeconds(expireDays * 86_400L);
		String authorName = clean(author.getFirstName() + " " + author.getLastName());
		String contractName = clean(contract.getName());

		CreatedSubmission created = gateway.createSubmission(new SignatureGateway.CreateSubmissionCommand(
				contract.getName(),
				html,
				watermarkFor(author),
				signerInputs,
				author.getEmail(),
				author.getEmail(),
				"Signature demandée : " + contractName,
				"Bonjour,\n\n" + authorName + " vous invite à signer le document « " + contractName + " ».\n\n"
						+ "Pour le consulter et le signer : {{submitter.link}}\n\nCordialement,\nBYCONTRACT",
				expireAt,
				Map.of("contractId", idContract.toString())
		));

		// Si la transaction échoue après cet appel, la demande ne doit pas rester signable chez DocuSeal
		TransactionUtils.afterRollback(() -> cancelQuietly(created.externalId()));

		SignatureRequest request = SignatureRequest.create(
				idContract,
				created.externalId(),
				toSigners(signerInputs, created.signers()),
				documentHash,
				LocalDateTime.ofInstant(expireAt, ZoneId.systemDefault())
		);
		SignatureRequest saved = requestRepository.save(request);

		return toResponse(saved);
	}

	@Transactional(readOnly = true)
	public java.util.Optional<SignatureRequestResponse> getCurrentRequest(UUID idContract, UUID idRequester) {
		Contract contract = contractRepository.getContractById(idContract).orElseThrow(() -> new ContractNotfoundException(idContract));
		AuthorizationUtils.verifyOwnership(contract.getIdAuthor(), idRequester);

		return requestRepository.findLatestByContractId(idContract).map(this::toResponse);
	}

	/**
	 * Annule la demande en cours : elle est marquée annulée en base, puis archivée chez DocuSeal une fois la transaction validée.
	 */
	public void cancelPendingRequest(UUID idContract) {
		requestRepository.findPendingByContractId(idContract).ifPresent(request -> {
			request.cancel();
			requestRepository.save(request);
			TransactionUtils.afterCommit(() -> cancelQuietly(request.getExternalId()));
		});
	}

	/**
	 * Envoie une lettre en signature. L'utilisateur signe toujours en premier ; des cosignataires peuvent s'ajouter.
	 * Le contrat n'est pas modifié : seule la lettre passe en AWAITING_SIGNATURE.
	 */
	@Transactional
	public void sendLetterForSignature(UUID idLetter, UUID idRequester, List<SignerCommand> extraSigners) {
		Letter letter = letterRepository.findById(idLetter).orElseThrow(() -> new ResourceNotFoundException("Lettre introuvable : " + idLetter));
		AuthorizationUtils.verifyOwnership(letter.getOwnerId(), idRequester);
		letter.assertEditable();

		if (requestRepository.existsPendingByLetterId(idLetter)) {
			throw new ConflictException("Une demande de signature est déjà en cours pour cette lettre.");
		}
		if (letter.getBody() == null && (letter.getPlainText() == null || letter.getPlainText().isBlank())) {
			throw new IllegalArgumentException("La lettre est vide : rédigez-la avant de l'envoyer en signature.");
		}

		User author = userRepository.getUserById(letter.getOwnerId()).orElseThrow(() -> new UserNotFoundException(letter.getOwnerId()));

		List<SignerCommand> signerCommands = new ArrayList<>();
		signerCommands.add(new SignerCommand(author.getFirstName() + " " + author.getLastName(), author.getEmail()));
		if (extraSigners != null) {
			signerCommands.addAll(extraSigners);
		}
		List<SignerInput> signerInputs = toSignerInputs(signerCommands);

		String html = renderer.render(letter.getTitle(), letter.getBody(), letter.getPlainText(), signerInputs, imageResolver(letter.getOwnerId()));
		String documentHash = sha256Hex(html.getBytes(StandardCharsets.UTF_8));

		Instant expireAt = Instant.now().plusSeconds(expireDays * 86_400L);
		String authorName = clean(author.getFirstName() + " " + author.getLastName());
		String title = clean(letter.getTitle());

		CreatedSubmission created = gateway.createSubmission(new SignatureGateway.CreateSubmissionCommand(
				letter.getTitle(),
				html,
				watermarkFor(author),
				signerInputs,
				author.getEmail(),
				author.getEmail(),
				"Signature demandée : " + title,
				"Bonjour,\n\n" + authorName + " vous invite à signer le document « " + title + " ».\n\n"
						+ "Pour le consulter et le signer : {{submitter.link}}\n\nCordialement,\nBYCONTRACT",
				expireAt,
				Map.of("letterId", idLetter.toString(), "contractId", letter.getContractId().toString())
		));

		TransactionUtils.afterRollback(() -> cancelQuietly(created.externalId()));

		requestRepository.save(SignatureRequest.createForLetter(
				letter.getContractId(),
				idLetter,
				created.externalId(),
				toSigners(signerInputs, created.signers()),
				documentHash,
				LocalDateTime.ofInstant(expireAt, ZoneId.systemDefault())
		));

		letter.markAwaitingSignature(LocalDateTime.now());
		letterRepository.save(letter);
	}

	@Transactional(readOnly = true)
	public java.util.Optional<SignatureRequestResponse> getLatestLetterRequest(UUID idLetter) {
		return requestRepository.findLatestByLetterId(idLetter).map(this::toResponse);
	}

	/** Annule la demande en cours d'une lettre (archivée chez DocuSeal après la transaction). */
	public void cancelPendingLetterRequest(UUID idLetter) {
		requestRepository.findPendingByLetterId(idLetter).ifPresent(request -> {
			request.cancel();
			requestRepository.save(request);
			TransactionUtils.afterCommit(() -> cancelQuietly(request.getExternalId()));
		});
	}

	/** Suppression d'une lettre : on annule ce qui est en cours chez DocuSeal puis on supprime ses demandes. */
	public void deleteRequestsOfLetter(UUID idLetter) {
		cancelPendingLetterRequest(idLetter);
		requestRepository.deleteByLetterId(idLetter);
	}

	/**
	 * Envoie un avenant en signature. Sans signataires fournis, le cocontractant du contrat signe ; signAsAuthor ajoute
	 * l'utilisateur en premier signataire. Le contrat n'est pas modifié avant la signature : seul l'avenant passe en AWAITING_SIGNATURE.
	 */
	@Transactional
	public void sendAmendmentForSignature(UUID idAmendment, UUID idRequester, List<SignerCommand> requestedSigners, boolean signAsAuthor) {
		Amendment amendment = amendmentRepository.findById(idAmendment).orElseThrow(() -> new ResourceNotFoundException("Avenant introuvable : " + idAmendment));
		AuthorizationUtils.verifyOwnership(amendment.getOwnerId(), idRequester);
		amendment.assertEditable();

		Contract contract = contractRepository.getContractById(amendment.getContractId()).orElseThrow(() -> new ContractNotfoundException(amendment.getContractId()));
		contract.assertAmendable();
		// Le contrat a pu changer depuis la rédaction : les modifications doivent toujours être cohérentes
		contract.validateAmendedTerms(amendment.getChanges());

		if (requestRepository.existsPendingByAmendmentId(idAmendment)) {
			throw new ConflictException("Une demande de signature est déjà en cours pour cet avenant.");
		}
		if (amendment.getBody() == null && (amendment.getPlainText() == null || amendment.getPlainText().isBlank())) {
			throw new IllegalArgumentException("L'avenant est vide : rédigez-le avant de l'envoyer en signature.");
		}

		User author = userRepository.getUserById(amendment.getOwnerId()).orElseThrow(() -> new UserNotFoundException(amendment.getOwnerId()));

		List<SignerCommand> signerCommands = new ArrayList<>();
		if (signAsAuthor) {
			signerCommands.add(new SignerCommand(author.getFirstName() + " " + author.getLastName(), author.getEmail()));
		}
		signerCommands.addAll(requestedSigners == null || requestedSigners.isEmpty() ? defaultCounterparty(contract) : requestedSigners);
		List<SignerInput> signerInputs = toSignerInputs(signerCommands);

		String html = renderer.render(amendment.getTitle(), amendment.getBody(), amendment.getPlainText(), signerInputs, imageResolver(amendment.getOwnerId()));
		String documentHash = sha256Hex(html.getBytes(StandardCharsets.UTF_8));

		Instant expireAt = Instant.now().plusSeconds(expireDays * 86_400L);
		String authorName = clean(author.getFirstName() + " " + author.getLastName());
		String title = clean(amendment.getTitle());

		CreatedSubmission created = gateway.createSubmission(new SignatureGateway.CreateSubmissionCommand(
				amendment.getTitle(),
				html,
				watermarkFor(author),
				signerInputs,
				author.getEmail(),
				author.getEmail(),
				"Signature demandée : " + title,
				"Bonjour,\n\n" + authorName + " vous invite à signer le document « " + title + " ».\n\n"
						+ "Pour le consulter et le signer : {{submitter.link}}\n\nCordialement,\nBYCONTRACT",
				expireAt,
				Map.of("amendmentId", idAmendment.toString(), "contractId", amendment.getContractId().toString())
		));

		TransactionUtils.afterRollback(() -> cancelQuietly(created.externalId()));

		requestRepository.save(SignatureRequest.createForAmendment(
				amendment.getContractId(),
				idAmendment,
				created.externalId(),
				toSigners(signerInputs, created.signers()),
				documentHash,
				LocalDateTime.ofInstant(expireAt, ZoneId.systemDefault())
		));

		amendment.markAwaitingSignature(LocalDateTime.now());
		amendmentRepository.save(amendment);
	}

	@Transactional(readOnly = true)
	public java.util.Optional<SignatureRequestResponse> getLatestAmendmentRequest(UUID idAmendment) {
		return requestRepository.findLatestByAmendmentId(idAmendment).map(this::toResponse);
	}

	/** Annule la demande en cours d'un avenant (archivée chez DocuSeal après la transaction). */
	public void cancelPendingAmendmentRequest(UUID idAmendment) {
		requestRepository.findPendingByAmendmentId(idAmendment).ifPresent(request -> {
			request.cancel();
			requestRepository.save(request);
			TransactionUtils.afterCommit(() -> cancelQuietly(request.getExternalId()));
		});
	}

	public void deleteRequestsOfAmendment(UUID idAmendment) {
		cancelPendingAmendmentRequest(idAmendment);
		requestRepository.deleteByAmendmentId(idAmendment);
	}

	public boolean hasPendingRequest(UUID idContract) {
		return requestRepository.existsPendingByContractId(idContract);
	}

	/**
	 * Suppression d'un contrat : on annule chez DocuSeal ce qui est encore en cours et on supprime les demandes.
	 */
	public void deleteRequestsOfContract(UUID idContract) {
		cancelPendingRequest(idContract);
		requestRepository.deleteByContractId(idContract);
	}

	private void cancelQuietly(String externalId) {
		try {
			gateway.cancelSubmission(externalId);
		} catch (RuntimeException e) {
			log.error("Impossible d'annuler la demande de signature {} chez DocuSeal : à archiver manuellement", externalId, e);
		}
	}

	private List<SignerCommand> defaultCounterparty(Contract contract) {
		if (contract.getIdCompany() != null) {
			Company company = companyRepository.getCompanyById(contract.getIdCompany())
					.orElseThrow(() -> new CompanyNotFoundException(contract.getIdCompany()));
			MainContactCompany contact = company.getMainContactCompany();
			if (contact == null || contact.getEmail() == null || contact.getEmail().isBlank()) {
				throw new IllegalArgumentException("Aucun email de contact pour l'entreprise « " + company.getName() + " » : indiquez les signataires.");
			}
			return List.of(new SignerCommand(contact.getFirstName() + " " + contact.getLastName(), contact.getEmail()));
		}

		ParticularStakeholder particular = particularStakeholderRepository.getParticularStakeholderById(contract.getIdParticularStakeholder())
				.orElseThrow(() -> new ResourceNotFoundException("No particular stakeholder found with id: " + contract.getIdParticularStakeholder()));
		return List.of(new SignerCommand(particular.getFirstName() + " " + particular.getLastName(), particular.getEmail()));
	}

	private List<SignerInput> toSignerInputs(List<SignerCommand> commands) {
		if (commands.isEmpty() || commands.size() > MAX_SIGNERS) {
			throw new IllegalArgumentException("Une demande de signature doit comporter entre 1 et " + MAX_SIGNERS + " signataires.");
		}

		Set<String> seenEmails = new HashSet<>();
		List<SignerInput> inputs = new ArrayList<>();
		for (int i = 0; i < commands.size(); i++) {
			SignerCommand command = commands.get(i);
			String email = command.email() == null ? "" : command.email().trim();
			String name = command.name() == null ? "" : command.name().trim();

			if (!EMAIL.matcher(email).matches()) {
				throw new IllegalArgumentException("Email de signataire invalide : " + email);
			}
			if (name.isBlank()) {
				throw new IllegalArgumentException("Le nom du signataire " + email + " est obligatoire.");
			}
			if (!seenEmails.add(email.toLowerCase())) {
				throw new IllegalArgumentException("Le signataire " + email + " est présent plusieurs fois.");
			}
			inputs.add(new SignerInput(name, email, "Signataire " + (i + 1)));
		}
		return inputs;
	}

	private List<Signer> toSigners(List<SignerInput> inputs, List<CreatedSigner> created) {
		return inputs.stream().map(input -> {
			String submitterId = created.stream()
					.filter(c -> input.role().equals(c.role()) || input.email().equalsIgnoreCase(c.email()))
					.map(CreatedSigner::submitterId)
					.findFirst()
					.orElse(null);
			return new Signer(input.name(), input.email(), input.role(), submitterId, SignerStatus.PENDING, null);
		}).toList();
	}

	// Les images de l'éditeur pointent vers l'API (protégée) : DocuSeal ne peut pas les charger, on les intègre au document.
	private UnaryOperator<String> imageResolver(UUID idAuthor) {
		String mediaViewUrl = apiBaseUrl + "/api/v1/media/view";

		return src -> {
			if (src.startsWith(mediaViewUrl)) {
				String encodedKey = UriComponentsBuilder.fromUriString(src).build().getQueryParams().getFirst("key");
				if (encodedKey == null) {
					return null;
				}
				String key = UriUtils.decode(encodedKey, StandardCharsets.UTF_8);
				try {
					if (!idAuthor.equals(Media.extractOwnerIdFromKey(key))) {
						return null;
					}
				} catch (IllegalArgumentException e) {
					return null;
				}
				return storageService.downloadBytes(key)
						.filter(object -> object.contentType() != null && object.contentType().startsWith("image/"))
						.map(object -> "data:" + object.contentType() + ";base64," + Base64.getEncoder().encodeToString(object.content()))
						.orElse(null);
			}
			return src.startsWith("https://") ? src : null;
		};
	}

	SignatureRequestResponse toResponse(SignatureRequest request) {
		String auditLogUrl = request.getAuditLogKey() == null ? null : storageService.getPresignedUrl(request.getAuditLogKey());

		return new SignatureRequestResponse(
				request.getId(),
				request.getIdContract(),
				request.getStatus(),
				request.getSigners().stream()
						.map(signer -> new SignatureRequestResponse.SignerResponse(signer.name(), signer.email(), signer.status(), signer.completedAt()))
						.toList(),
				request.getCreatedAt(),
				request.getExpiresAt(),
				request.getCompletedAt(),
				request.getDocumentHash(),
				request.getSignedDocumentHash(),
				auditLogUrl,
				request.getDeclineReason()
		);
	}

	static String sha256Hex(byte[] content) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 indisponible", e);
		}
	}

	// Filigrane « Document édité grâce à BYCONTRACT » pendant l'essai ; aucun pied de page avec un abonnement payant
	private String watermarkFor(User author) {
		return author.hasPaidSubscription() ? null : renderer.trialWatermark();
	}

	// Les accolades sont des variables dans les emails DocuSeal ({{submitter.link}}) : on neutralise celles saisies par l'utilisateur
	private static String clean(String value) {
		return value == null ? "" : value.replace("{", "").replace("}", "").replaceAll("\\s+", " ").trim();
	}
}
