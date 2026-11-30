package com.beyond.bycontract.letter.application.service;

import com.beyond.bycontract.company.domain.exception.CompanyNotFoundException;
import com.beyond.bycontract.company.domain.model.Company;
import com.beyond.bycontract.company.domain.model.MainContactCompany;
import com.beyond.bycontract.company.domain.model.ParticularStakeholder;
import com.beyond.bycontract.company.domain.repository.CompanyRepository;
import com.beyond.bycontract.company.domain.repository.ParticularStakeholderRepository;
import com.beyond.bycontract.contract.domain.exception.ContractNotfoundException;
import com.beyond.bycontract.contract.domain.exception.ContractStateException;
import com.beyond.bycontract.contract.domain.model.Contract;
import com.beyond.bycontract.contract.domain.model.ContractStatus;
import com.beyond.bycontract.contract.domain.repository.ContractRepository;
import com.beyond.bycontract.letter.application.dto.CreateLetterCommand;
import com.beyond.bycontract.letter.application.dto.LetterResponse;
import com.beyond.bycontract.letter.domain.model.Letter;
import com.beyond.bycontract.letter.domain.model.LetterKind;
import com.beyond.bycontract.letter.domain.model.LetterStatus;
import com.beyond.bycontract.letter.domain.repository.LetterRepository;
import com.beyond.bycontract.letter.infrastructure.pdf.LetterPdfRenderer;
import com.beyond.bycontract.shared.exception.ResourceNotFoundException;
import com.beyond.bycontract.shared.infrastructure.S3StorageService;
import com.beyond.bycontract.shared.utils.AuthorizationUtils;
import com.beyond.bycontract.signature.application.dto.SignerCommand;
import com.beyond.bycontract.signature.application.service.SignatureService;
import com.beyond.bycontract.user.domain.exception.UserNotFoundException;
import com.beyond.bycontract.user.domain.model.User;
import com.beyond.bycontract.user.domain.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class LetterService {

	public static final String DISCLAIMER = "Modèle de lettre fourni à titre indicatif : vérifiez les conditions de résiliation et de préavis prévues dans votre contrat "
			+ "(forme, délai, adresse d'envoi) avant de l'envoyer. Il ne constitue pas un conseil juridique.";

	// Un préavis de moins de ce nombre de jours déclenche un avertissement : un recommandé papier met 2 à 3 jours à arriver
	private static final int URGENT_DAYS = 5;
	private static final Pattern PLACEHOLDER = Pattern.compile("\\[[^\\]\\n]+]");
	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRANCE);

	public record LetterPdf(byte[] content, String filename) {}

	private final LetterRepository letterRepository;
	private final ContractRepository contractRepository;
	private final CompanyRepository companyRepository;
	private final ParticularStakeholderRepository particularStakeholderRepository;
	private final UserRepository userRepository;
	private final SignatureService signatureService;
	private final LetterPdfRenderer pdfRenderer;
	private final S3StorageService storageService;
	private final ObjectMapper objectMapper;
	private final Clock clock;

	@Transactional
	public LetterResponse create(UUID contractId, UUID idRequester, CreateLetterCommand command) {
		Contract contract = loadOwnedContract(contractId, idRequester);
		if (contract.isArchived() || (contract.getContractStatus() != ContractStatus.SIGNED && contract.getContractStatus() != ContractStatus.ACTIVE)) {
			throw new ContractStateException("Une lettre de non-reconduction ou de résiliation ne peut être préparée que pour un contrat signé ou actif et non archivé.");
		}

		LocalDate today = LocalDate.now(clock);
		LocalDate letterDate = command.letterDate() == null ? today : command.letterDate();
		if (letterDate.isBefore(today)) {
			throw new IllegalArgumentException("La date de la lettre ne peut pas être dans le passé.");
		}

		LocalDate expiration = contract.getExpirationDate();
		Integer notice = contract.getNoticePeriodDays();
		LocalDate noticeDeadline = expiration != null && notice != null && notice > 0 ? expiration.minusDays(notice) : null;
		LocalDate endDate = resolveEndDate(command, contract, letterDate);

		User sender = userRepository.getUserById(idRequester).orElseThrow(() -> new UserNotFoundException(idRequester));
		Recipient recipient = resolveRecipient(contract, command.recipientAddress());

		LetterGenerator.Result generated = LetterGenerator.generate(new LetterGenerator.Input(
				command.kind(),
				contract.getName(),
				contract.getContractType().getLabel(),
				contract.getEffectiveDate(),
				expiration,
				notice,
				contract.getRenewalPeriodMonths(),
				blankToNull(command.senderName()) != null ? command.senderName().trim() : sender.getFirstName() + " " + sender.getLastName(),
				command.senderAddress(),
				recipient.name(),
				recipient.contact(),
				recipient.address(),
				command.place(),
				letterDate,
				endDate,
				command.sendingMethod(),
				command.reason()
		), objectMapper);

		Letter letter = Letter.create(contractId, idRequester, command.kind(), generated.title(), generated.body(), generated.plainText(),
				letterDate, noticeDeadline, endDate, LocalDateTime.now(clock));
		return toResponse(letterRepository.save(letter), contract);
	}

	@Transactional(readOnly = true)
	public List<LetterResponse> listForContract(UUID contractId, UUID idRequester) {
		Contract contract = loadOwnedContract(contractId, idRequester);
		return letterRepository.findByContractId(contractId).stream().map(letter -> toResponse(letter, contract)).toList();
	}

	@Transactional(readOnly = true)
	public LetterResponse get(UUID idLetter, UUID idRequester) {
		Letter letter = loadOwnedLetter(idLetter, idRequester);
		return toResponse(letter, loadContract(letter));
	}

	@Transactional
	public LetterResponse update(UUID idLetter, UUID idRequester, String title, com.fasterxml.jackson.databind.JsonNode bodyJson, String bodyText) {
		Letter letter = loadOwnedLetter(idLetter, idRequester);
		letter.update(title, bodyJson, bodyText, LocalDateTime.now(clock));
		return toResponse(letterRepository.save(letter), loadContract(letter));
	}

	@Transactional
	public void delete(UUID idLetter, UUID idRequester) {
		Letter letter = loadOwnedLetter(idLetter, idRequester);
		if (letter.getStatus() != LetterStatus.DRAFT) {
			throw new ContractStateException("Seule une lettre en brouillon peut être supprimée.");
		}
		signatureService.deleteRequestsOfLetter(idLetter);
		letterRepository.deleteById(idLetter);
	}

	/** Lettre signée : le PDF signé ; sinon le brouillon généré à la volée. */
	@Transactional(readOnly = true)
	public LetterPdf pdf(UUID idLetter, UUID idRequester) {
		Letter letter = loadOwnedLetter(idLetter, idRequester);

		byte[] content = null;
		if (letter.getStatus() == LetterStatus.SIGNED && letter.getSignedPdfKey() != null) {
			content = storageService.downloadBytes(letter.getSignedPdfKey()).map(S3StorageService.S3ObjectContent::content).orElse(null);
		}
		if (content == null) {
			content = pdfRenderer.render(letter.getTitle(), letter.getBody(), letter.getPlainText());
		}
		return new LetterPdf(content, filename(letter));
	}

	@Transactional
	public LetterResponse sendForSignature(UUID idLetter, UUID idRequester, List<SignerCommand> extraSigners) {
		signatureService.sendLetterForSignature(idLetter, idRequester, extraSigners);
		return get(idLetter, idRequester);
	}

	@Transactional
	public LetterResponse cancelSignature(UUID idLetter, UUID idRequester) {
		Letter letter = loadOwnedLetter(idLetter, idRequester);
		if (letter.getStatus() != LetterStatus.AWAITING_SIGNATURE) {
			throw new ContractStateException("Aucune signature n'est en cours pour cette lettre.");
		}
		signatureService.cancelPendingLetterRequest(idLetter);
		letter.backToDraft(LocalDateTime.now(clock));
		return toResponse(letterRepository.save(letter), loadContract(letter));
	}

	/** Suppression d'un contrat : ses lettres et leurs demandes de signature disparaissent avec lui. */
	@Transactional
	public void deleteLettersOfContract(UUID contractId) {
		for (Letter letter : letterRepository.findByContractId(contractId)) {
			signatureService.deleteRequestsOfLetter(letter.getId());
		}
		letterRepository.deleteByContractId(contractId);
	}

	// Résiliation : date demandée, sinon expiration du contrat, sinon aujourd'hui + préavis
	private LocalDate resolveEndDate(CreateLetterCommand command, Contract contract, LocalDate letterDate) {
		LocalDate expiration = contract.getExpirationDate();

		if (command.kind() == LetterKind.NON_RENEWAL) {
			if (expiration == null) {
				throw new IllegalArgumentException("Le contrat n'a pas de date d'expiration : une lettre de non-reconduction n'a pas de sens. Utilisez une résiliation.");
			}
			return expiration;
		}

		if (command.terminationDate() != null) {
			if (command.terminationDate().isBefore(letterDate)) {
				throw new IllegalArgumentException("La date de fin ne peut pas précéder la date de la lettre.");
			}
			return command.terminationDate();
		}
		if (expiration != null) {
			return expiration;
		}
		Integer notice = contract.getNoticePeriodDays();
		if (notice != null && notice > 0) {
			return letterDate.plusDays(notice);
		}
		throw new IllegalArgumentException("Indiquez la date de fin du contrat (terminationDate) : le contrat n'a ni expiration ni préavis.");
	}

	private record Recipient(String name, String contact, String address) {}

	private Recipient resolveRecipient(Contract contract, String addressOverride) {
		String override = blankToNull(addressOverride);

		if (contract.getIdCompany() != null) {
			Company company = companyRepository.getCompanyById(contract.getIdCompany())
					.orElseThrow(() -> new CompanyNotFoundException(contract.getIdCompany()));
			MainContactCompany contact = company.getMainContactCompany();
			String contactName = contact == null ? null : blankToNull((nullToEmpty(contact.getFirstName()) + " " + nullToEmpty(contact.getLastName())).trim());
			return new Recipient(company.getName(), contactName, override != null ? override : blankToNull(company.getAddress()));
		}

		ParticularStakeholder particular = particularStakeholderRepository.getParticularStakeholderById(contract.getIdParticularStakeholder())
				.orElseThrow(() -> new ResourceNotFoundException("No particular stakeholder found with id: " + contract.getIdParticularStakeholder()));
		return new Recipient(particular.getFirstName() + " " + particular.getLastName(), null,
				override != null ? override : blankToNull(particular.getAddress()));
	}

	LetterResponse toResponse(Letter letter, Contract contract) {
		LocalDate today = LocalDate.now(clock);
		Long daysUntil = letter.getNoticeDeadline() == null ? null : ChronoUnit.DAYS.between(today, letter.getNoticeDeadline());

		return new LetterResponse(
				letter.getId(),
				letter.getContractId(),
				contract.getName(),
				letter.getKind(),
				letter.getStatus(),
				letter.getTitle(),
				letter.getBody(),
				letter.getPlainText(),
				letter.getLetterDate(),
				letter.getNoticeDeadline(),
				daysUntil,
				letter.getEndDate(),
				warnings(letter, contract, daysUntil),
				DISCLAIMER,
				letter.getSignedPdfKey() != null,
				signatureService.getLatestLetterRequest(letter.getId()).orElse(null),
				letter.getCreatedAt(),
				letter.getModifiedAt()
		);
	}

	static List<String> warnings(Letter letter, Contract contract, Long daysUntilNoticeDeadline) {
		List<String> warnings = new ArrayList<>();

		if (letter.getStatus() == LetterStatus.DRAFT && letter.getPlainText() != null && PLACEHOLDER.matcher(letter.getPlainText()).find()) {
			warnings.add("Complétez les champs entre crochets avant d'envoyer la lettre.");
		}

		if (letter.getStatus() != LetterStatus.SIGNED) {
			if (letter.getKind() == LetterKind.NON_RENEWAL && Boolean.FALSE.equals(contract.getAutoRenew())) {
				warnings.add("Ce contrat n'est pas à reconduction tacite : cette lettre n'est utile que si une clause l'exige.");
			}
			if (letter.getNoticeDeadline() == null && contract.getExpirationDate() != null) {
				warnings.add("Aucun préavis n'est renseigné sur le contrat : vérifiez le délai prévu avant d'envoyer la lettre.");
			}
			if (daysUntilNoticeDeadline != null && daysUntilNoticeDeadline < 0) {
				warnings.add("Le préavis est dépassé depuis le " + DATE.format(letter.getNoticeDeadline())
						+ " : le contrat risque d'être reconduit malgré cette lettre. Vérifiez les conditions du contrat.");
			} else if (daysUntilNoticeDeadline != null && daysUntilNoticeDeadline <= URGENT_DAYS) {
				warnings.add("Il reste " + daysUntilNoticeDeadline + (daysUntilNoticeDeadline > 1 ? " jours" : " jour") + " avant la fin du préavis ("
						+ DATE.format(letter.getNoticeDeadline()) + ") : un recommandé papier met 2 à 3 jours, envoyez la lettre sans attendre.");
			}
		}
		return warnings;
	}

	private Contract loadOwnedContract(UUID contractId, UUID idRequester) {
		Contract contract = contractRepository.getContractById(contractId).orElseThrow(() -> new ContractNotfoundException(contractId));
		AuthorizationUtils.verifyOwnership(contract.getIdAuthor(), idRequester);
		return contract;
	}

	private Letter loadOwnedLetter(UUID idLetter, UUID idRequester) {
		Letter letter = letterRepository.findById(idLetter).orElseThrow(() -> new ResourceNotFoundException("Lettre introuvable : " + idLetter));
		AuthorizationUtils.verifyOwnership(letter.getOwnerId(), idRequester);
		return letter;
	}

	private Contract loadContract(Letter letter) {
		return contractRepository.getContractById(letter.getContractId()).orElseThrow(() -> new ContractNotfoundException(letter.getContractId()));
	}

	private static String filename(Letter letter) {
		String safe = letter.getTitle().replaceAll("[^A-Za-z0-9]+", "-").replaceAll("^-|-$", "");
		return "lettre-" + (safe.isEmpty() ? letter.getId() : safe.substring(0, Math.min(60, safe.length()))) + ".pdf";
	}

	private static String blankToNull(String value) {
		return value == null || value.isBlank() ? null : value;
	}

	private static String nullToEmpty(String value) {
		return value == null ? "" : value;
	}
}
