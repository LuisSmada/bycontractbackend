package com.beyond.bycontract.contract.application.service;

import com.beyond.bycontract.company.domain.exception.CompanyNotFoundException;
import com.beyond.bycontract.company.domain.model.Company;
import com.beyond.bycontract.company.domain.model.ParticularStakeholder;
import com.beyond.bycontract.company.domain.repository.CompanyRepository;
import com.beyond.bycontract.company.domain.repository.ParticularStakeholderRepository;
import com.beyond.bycontract.contract.application.dto.ContractResponse;
import com.beyond.bycontract.contract.application.dto.CreateContractCommand;
import com.beyond.bycontract.contract.application.dto.FindContractResponse;
import com.beyond.bycontract.contract.application.dto.UpdateContractCommand;
import com.beyond.bycontract.contract.domain.exception.ContractNotfoundException;
import com.beyond.bycontract.contract.domain.exception.ContractStateException;
import com.beyond.bycontract.contract.domain.model.Contract;
import com.beyond.bycontract.contract.domain.model.ContractStatus;
import com.beyond.bycontract.contract.domain.repository.ContractRepository;
import com.beyond.bycontract.contract.presentation.dto.UpdateContractRequest;
import com.beyond.bycontract.deadline.application.service.DeadlineSyncService;
import com.beyond.bycontract.shared.exception.ResourceNotFoundException;
import com.beyond.bycontract.shared.infrastructure.S3StorageService;
import com.beyond.bycontract.shared.utils.AuthorizationUtils;
import com.beyond.bycontract.shared.utils.TransactionUtils;
import com.beyond.bycontract.amendment.application.service.AmendmentService;
import com.beyond.bycontract.amendment.domain.model.Amendment;
import com.beyond.bycontract.amendment.domain.repository.AmendmentRepository;
import com.beyond.bycontract.letter.application.service.LetterService;
import com.beyond.bycontract.signature.application.service.SignatureService;
import com.beyond.bycontract.signature.domain.model.SignatureRequest;
import com.beyond.bycontract.signature.domain.model.SignatureRequestStatus;
import com.beyond.bycontract.signature.domain.repository.SignatureRequestRepository;
import com.beyond.bycontract.user.domain.exception.UserNotFoundException;
import com.beyond.bycontract.user.domain.model.User;
import com.beyond.bycontract.user.domain.repository.UserRepository;
import jakarta.transaction.Transactional;
import com.beyond.bycontract.template.domain.exception.TemplateNotFoundException;
import com.beyond.bycontract.template.domain.model.Template;
import com.beyond.bycontract.template.domain.repository.TemplateRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ContractService {

	private final ContractRepository repository;
	private final UserRepository userRepository;
	private final CompanyRepository companyRepository;
	private final ParticularStakeholderRepository particularStakeholderRepository;
	private final TemplateRepository templateRepository;
	private final S3StorageService s3StorageService;
	private final SignatureService signatureService;
	private final LetterService letterService;
	private final AmendmentService amendmentService;
	private final AmendmentRepository amendmentRepository;
	private final SignatureRequestRepository signatureRequestRepository;
	private final DeadlineSyncService deadlineSyncService;
	private final Clock clock;

	@Transactional
	public ContractResponse create(CreateContractCommand command) throws Exception {

		User author = userRepository.getUserById(command.idAuthor()).orElseThrow(() -> new UserNotFoundException("No user with id: " + command.idAuthor()));

		ContractResponse.CompanyDto companyDto = null;
		ContractResponse.ParticularStakeholderDto particularDto = null;

		if (command.idCompany() != null) {
			Company company = companyRepository.getCompanyById(command.idCompany())
					.orElseThrow(() -> new CompanyNotFoundException("No company found with id: " + command.idCompany()));
			AuthorizationUtils.verifyOwnership(company.getIdCreator(), author.getId());
			companyDto = new ContractResponse.CompanyDto(company.getId(), company.getName());
		}
		if (command.idParticularStakeholder() != null) {
			ParticularStakeholder particular = particularStakeholderRepository
					.getParticularStakeholderById(command.idParticularStakeholder())
					.orElseThrow(() -> new ResourceNotFoundException("No particular stakeholder found with id: " + command.idParticularStakeholder()));
			AuthorizationUtils.verifyOwnership(particular.getIdCreator(), author.getId());
			particularDto = new ContractResponse.ParticularStakeholderDto(
					particular.getId(),
					particular.getFirstName(),
					particular.getLastName(),
					particular.getEmail()
			);
		}
		if (command.idTemplate() != null) {
			Template template = templateRepository.findTemplateById(command.idTemplate())
					.orElseThrow(() -> new TemplateNotFoundException(command.idTemplate()));
			// Ses propres modèles, ou un modèle partagé publié par BYCONTRACT
			if (!template.isUsableBy(author.getId(), author.getRole() == com.beyond.bycontract.user.domain.model.UserRole.SUPER_ADMIN)) {
				throw new org.springframework.security.access.AccessDeniedException("Vous n'êtes pas autorisé à utiliser ce modèle.");
			}
		}

		Contract contract = Contract.create(
				command.name(),
				command.contractType(),
				command.contractStatus(),
				command.idCompany(),
				command.idParticularStakeholder(),
				command.idAuthor(),
				command.idTemplate(),
				command.effectiveDate(),
				command.expirationDate(),
				command.autoRenew(),
				command.noticePeriodDays(),
				command.renewalPeriodMonths(),
				command.value(),
				command.currency(),
				command.bodyJson(),
				command.bodyText()
		);

		Contract savedContract = repository.create(contract);

		return new ContractResponse(
				savedContract.getId(),
				savedContract.getName(),
				savedContract.getContractStatus(),
				savedContract.getContractType(),
				new ContractResponse.AuthorDto(author.getId(), author.getFirstName(), author.getLastName()),
				companyDto,
				particularDto,
				savedContract.getCreatedAt(),
				savedContract.getModifiedAt(),
				savedContract.getExpirationDate(),
				savedContract.getIdTemplate(),
				savedContract.getValue(),
				savedContract.getCurrency(),
				savedContract.isArchived(),
				savedContract.getAutoRenew(),
				savedContract.getNoticePeriodDays(),
				savedContract.getRenewalPeriodMonths(),
				0,
				null,
				null,
				null,
				null
		);

	}

	@Transactional
	public void deleteContractById(UUID id, UUID idRequester) {
		Contract contract = repository.getContractById(id).orElseThrow(() -> new ContractNotfoundException(id));
		AuthorizationUtils.verifyOwnership(contract.getIdAuthor(), idRequester);
		contract.assertDeletable();
		// Annule la demande DocuSeal en cours et supprime l'historique de signature
		letterService.deleteLettersOfContract(id);
		signatureService.deleteRequestsOfContract(id);
		deadlineSyncService.deleteForContract(id);
		repository.deleteContractById(id);
		// Un contrat non signé n'a normalement pas de fichier, mais on ne laisse aucun objet orphelin
		TransactionUtils.afterCommit(() -> deleteContractFilesQuietly(id));
	}

	private void deleteContractFilesQuietly(UUID idContract) {
		try {
			s3StorageService.deletePrefix("contracts/" + idContract + "/");
		} catch (RuntimeException e) {
			log.error("Fichiers S3 du contrat {} non supprimés : à nettoyer manuellement", idContract, e);
		}
	}

	public List<ContractResponse> getAllContracts(UUID idCreator) {

		List<Contract> contracts = (idCreator == null)
				? repository.getAllContracts()
				: repository.getAllContractsByIdCreator(idCreator);

		//AUTHORS
		Set<UUID> idAuthors = contracts.stream()
				.map(Contract::getIdAuthor)
				.collect(Collectors.toSet());

		Map<UUID, User> authorsById = userRepository.getUsersByIds(idAuthors).stream().collect(Collectors.toMap(
				User::getId,
				Function.identity()
		));

		//COMPANIES
		Set<UUID> idCompanies = contracts.stream()
				.map(Contract::getIdCompany)
				.filter(Objects::nonNull)
				.collect(Collectors.toSet());

		Map<UUID, Company> companiesById = idCompanies.isEmpty()
				? Map.of()
				: companyRepository.getCompaniesByIds(idCompanies).stream()
						.collect(Collectors.toMap(Company::getId, Function.identity()
		));

		//PARTICULAR STAKEHOLDERS
		Set<UUID> idParticularStakeholders = contracts.stream()
				.map(Contract::getIdParticularStakeholder)
				.filter(Objects::nonNull)
				.collect(Collectors.toSet());

		Map<UUID, ParticularStakeholder> particularStakeholdersById = idParticularStakeholders.isEmpty()
				? Map.of()
				: particularStakeholderRepository.getParticularStakeholdersByIds(idParticularStakeholders).stream()
						.collect(Collectors.toMap(ParticularStakeholder::getId, Function.identity()
		));

		Set<UUID> contractIds = contracts.stream().map(Contract::getId).collect(Collectors.toSet());
		Map<UUID, Long> amendmentCounts = amendmentRepository.countAppliedByContractIds(contractIds);
		Map<UUID, UUID> openAmendments = amendmentRepository.findOpenIdsByContractIds(contractIds);
		Map<UUID, SignatureRequestStatus> signatureStatuses = signatureRequestRepository.findLatestStatusByContractIds(contractIds);

		return contracts.stream().map(contract -> {
			User author = Optional.ofNullable(authorsById.get(contract.getIdAuthor())).orElseThrow(() -> new UserNotFoundException("No user found with id: " + contract.getIdAuthor()));

			ContractResponse.CompanyDto companyDto = null;
			if(contract.getIdCompany() != null) {
				Company company = Optional.ofNullable(companiesById.get(contract.getIdCompany())).orElseThrow(() -> new CompanyNotFoundException("No company found with id: " + contract.getIdCompany()));
				companyDto = new ContractResponse.CompanyDto(company.getId(), company.getName());
			}

			ContractResponse.ParticularStakeholderDto particularStakeholderDto = null;
			if(contract.getIdParticularStakeholder() != null) {
				ParticularStakeholder particularStakeholder = Optional.ofNullable(particularStakeholdersById.get(contract.getIdParticularStakeholder()))				.orElseThrow(() -> new ResourceNotFoundException("No particular stakeholder found with id: " + contract.getIdParticularStakeholder()));
				particularStakeholderDto = new ContractResponse.ParticularStakeholderDto(particularStakeholder.getId(), particularStakeholder.getFirstName(), particularStakeholder.getLastName(), particularStakeholder.getEmail());
			}

			return new ContractResponse(
					contract.getId(),
					contract.getName(),
					contract.getContractStatus(),
					contract.getContractType(),
					new ContractResponse.AuthorDto(author.getId(), author.getFirstName(), author.getLastName()),
					companyDto,
					particularStakeholderDto,
					contract.getCreatedAt(),
					contract.getModifiedAt(),
					contract.getExpirationDate(),
					contract.getIdTemplate(),
					contract.getValue(),
					contract.getCurrency(),
					contract.isArchived(),
					contract.getAutoRenew(),
					contract.getNoticePeriodDays(),
					contract.getRenewalPeriodMonths(),
					amendmentCounts.getOrDefault(contract.getId(), 0L).intValue(),
					openAmendments.get(contract.getId()),
					signatureStatuses.get(contract.getId()),
					contract.getNonRenewalNotifiedAt(),
					contract.getTerminationDate()
			);
		}).toList();
	}



	private FindContractResponse buildFindContractResponse(Contract contract) {
		User author = userRepository.getUserById(contract.getIdAuthor())
				.orElseThrow(() -> new UserNotFoundException(contract.getIdAuthor()));

		FindContractResponse.CompanyDto companyDto = null;
		if (contract.getIdCompany() != null) {
			Company stakeholder = companyRepository.getCompanyById(contract.getIdCompany())
					.orElseThrow(() -> new CompanyNotFoundException(contract.getIdCompany()));

			FindContractResponse.MainContactDtoFC mainContactDto = null;
			if (stakeholder.getMainContactCompany() != null) {
				mainContactDto = new FindContractResponse.MainContactDtoFC(
						stakeholder.getMainContactCompany().getFirstName(),
						stakeholder.getMainContactCompany().getLastName(),
						stakeholder.getMainContactCompany().getEmail(),
						stakeholder.getMainContactCompany().getPhone()
				);
			}

			companyDto = new FindContractResponse.CompanyDto(
					stakeholder.getId(),
					stakeholder.getName(),
					stakeholder.getSiret(),
					mainContactDto
			);
		}

		FindContractResponse.ParticularStakeholderDto particularDto = null;
		if (contract.getIdParticularStakeholder() != null) {
			ParticularStakeholder particularStakeholder = particularStakeholderRepository
					.getParticularStakeholderById(contract.getIdParticularStakeholder())
					.orElseThrow(() -> new ResourceNotFoundException("No particular stakeholder found with id: " + contract.getIdParticularStakeholder()));

			particularDto = new FindContractResponse.ParticularStakeholderDto(
					particularStakeholder.getId(),
					particularStakeholder.getFirstName(),
					particularStakeholder.getLastName(),
					particularStakeholder.getEmail()
			);
		}

		return new FindContractResponse(
				contract.getId(),
				contract.getAutoRenew(),
				contract.getContractStatus(),
				contract.getContractType(),
				contract.getCreatedAt(),
				contract.getModifiedAt(),
				contract.getEffectiveDate(),
				contract.getExpirationDate(),
				contract.getName(),
				contract.getValue(),
				contract.getCurrency(),
				contract.getVersion(),
				new FindContractResponse.AuthorDto(author.getId(), author.getFirstName(), author.getLastName()),
				companyDto,
				particularDto,
				new FindContractResponse.ContractContentDto(
						contract.getContractContent().getBody(),
						contract.getContractContent().getPlainText(),
						contract.getContractContent().getSignedPdfKey(),
						contract.getContractContent().getModifiedAt()
				),
				contract.getIdTemplate(),
				contract.isArchived(),
				contract.getNoticePeriodDays(),
				contract.getSignedAt(),
				contract.getRenewalPeriodMonths(),
				(int) amendmentRepository.countAppliedByContractId(contract.getId()),
				amendmentRepository.findOpenByContractId(contract.getId()).map(Amendment::getId).orElse(null),
				signatureRequestRepository.findLatestByContractId(contract.getId()).map(SignatureRequest::getStatus).orElse(null),
				contract.getNonRenewalNotifiedAt(),
				contract.getTerminationDate(),
				contract.getTerminationReason()
		);
	}


	public FindContractResponse getContractById(UUID id, UUID idRequester) {
		Contract contract = repository.getContractById(id).orElseThrow(() -> new ContractNotfoundException(id));
		AuthorizationUtils.verifyOwnership(contract.getIdAuthor(), idRequester);
		return buildFindContractResponse(contract);

	}

	@Transactional
	public FindContractResponse updateContractById(UpdateContractCommand command) {
		Contract contract = repository.getContractById(command.idContract()).orElseThrow(() -> new ContractNotfoundException(command.idContract()));
		AuthorizationUtils.verifyOwnership(contract.getIdAuthor(), command.idRequester());

		boolean hasContentChanges = command.name() != null
				|| command.idCompany() != null
				|| command.idParticularStakeholder() != null
				|| command.bodyText() != null
				|| command.bodyJson() != null
				|| command.effectiveDate() != null
				|| command.expirationDate() != null
				|| command.contractType() != null
				|| command.value() != null
				|| command.currency() != null
				|| command.autoRenew() != null
				|| command.renewalPeriodMonths() != null
				|| command.noticePeriodDays() != null;
		boolean hasContractChanges = hasContentChanges || command.contractStatus() != null;

		boolean hasPendingSignature = signatureService.hasPendingRequest(contract.getId());
		boolean leavesAwaitingSignature = command.contractStatus() != null && command.contractStatus() != ContractStatus.AWAITING_SIGNATURE;

		// Le document envoyé en signature est figé : pour le modifier, il faut d'abord repasser le contrat en brouillon ou en relecture
		if (hasPendingSignature && hasContentChanges && !leavesAwaitingSignature) {
			throw new ContractStateException("Le contrat est en cours de signature : repassez-le en brouillon ou en relecture pour le modifier.");
		}

		// Désarchiver est la seule modification d'un contrat archivé : elle passe avant les autres champs de la même requête
		if (Boolean.FALSE.equals(command.archived()) && contract.isArchived()) {
			contract.changeArchived(false);
		}

		if (hasContractChanges) {
			// Refus avant tout accès aux parties : un contrat verrouillé ou archivé n'est jamais modifiable
			contract.assertEditable();

			if (command.idCompany() != null) {
				Company company = companyRepository.getCompanyById(command.idCompany())
						.orElseThrow(() -> new CompanyNotFoundException("No company found with id: " + command.idCompany()));
				AuthorizationUtils.verifyOwnership(company.getIdCreator(), command.idRequester());
			}
			if (command.idParticularStakeholder() != null) {
				ParticularStakeholder particular = particularStakeholderRepository.getParticularStakeholderById(command.idParticularStakeholder())
						.orElseThrow(() -> new ResourceNotFoundException("No particular stakeholder found with id: " + command.idParticularStakeholder()));
				AuthorizationUtils.verifyOwnership(particular.getIdCreator(), command.idRequester());
			}

			contract.update(
					command.name(),
					command.contractType(),
					command.contractStatus(),
					command.idCompany(),
					command.idParticularStakeholder(),
					command.effectiveDate(),
					command.expirationDate(),
					command.autoRenew(),
					command.noticePeriodDays(),
					command.renewalPeriodMonths(),
					command.value(),
					command.currency(),
					command.bodyJson(),
					command.bodyText()
			);

			// En quittant l'attente de signature, la demande DocuSeal en cours n'a plus lieu d'être
			if (hasPendingSignature && contract.getContractStatus() != ContractStatus.AWAITING_SIGNATURE) {
				signatureService.cancelPendingRequest(contract.getId());
			}
		}

		if (command.archived() != null) {
			if (Boolean.TRUE.equals(command.archived()) && !contract.isArchived()) {
				amendmentService.prepareContractClosure(contract.getId());
			}
			contract.changeArchived(command.archived());
		}

		Contract updatedContract = repository.updateContract(contract);
		// Archiver clôt les échéances système, désarchiver les recrée si besoin
		if (command.archived() != null) {
			deadlineSyncService.syncForContract(updatedContract.getId());
		}

		return buildFindContractResponse(updatedContract);
	}

	@Transactional
	public FindContractResponse uploadSignedContract(UUID idContract, MultipartFile file, LocalDate signedAt, UUID idRequester) {
		Contract contract = repository.getContractById(idContract).orElseThrow(() -> new ContractNotfoundException(idContract));
		AuthorizationUtils.verifyOwnership(contract.getIdAuthor(), idRequester);

		// On refuse avant l'upload S3 pour ne pas laisser de fichier orphelin
		contract.assertCanBeSigned();
		// Signé hors de l'application : les champs obligatoires du type sont exigés comme pour un envoi en signature
		contract.assertRequiredFieldsFilled();
		LocalDate today = LocalDate.now(clock);
		// Avant l'upload S3 : une date invalide ne doit pas laisser de fichier orphelin
		Contract.validateSignedAt(signedAt, today);

		if (!isPdf(file)) {
			throw new IllegalArgumentException("Seuls les fichiers PDF sont acceptés");
		}

		// Signé hors de l'application : la demande DocuSeal éventuelle n'a plus lieu d'être
		signatureService.cancelPendingRequest(idContract);

		String s3Key = s3StorageService.uploadSignedContract(idContract, file);
		contract.markAsSigned(s3Key, signedAt, today);

		Contract updatedContract = repository.updateContract(contract);
		deadlineSyncService.syncForContract(idContract);

		return buildFindContractResponse(updatedContract);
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

	@Transactional
	public FindContractResponse terminateContract(UUID idContract, UUID idRequester) {
		return terminateContract(idContract, idRequester, null, null);
	}

	/**
	 * Met fin au contrat. Sans date (ou avec une date passée ou du jour) : résilié et archivé tout de suite ;
	 * avec une date future : la fin est programmée et la tâche quotidienne résilie le contrat le lendemain de cette date.
	 */
	@Transactional
	public FindContractResponse terminateContract(UUID idContract, UUID idRequester, LocalDate endDate, String reason) {
		Contract contract = repository.getContractById(idContract).orElseThrow(() -> new ContractNotfoundException(idContract));
		AuthorizationUtils.verifyOwnership(contract.getIdAuthor(), idRequester);

		LocalDate today = LocalDate.now(clock);
		if (endDate == null || !endDate.isAfter(today)) {
			amendmentService.prepareContractClosure(idContract);
		}
		contract.terminate(today, endDate, reason);

		Contract terminated = repository.updateContract(contract);
		// Les échéances système ouvertes sont clôturées (fin immédiate) ou recalées sur la date de fin programmée
		deadlineSyncService.syncForContract(idContract);

		return buildFindContractResponse(terminated);
	}

	/**
	 * Annule la fin programmée par l'utilisateur. Refusée si la fin a été annoncée par une lettre de résiliation envoyée.
	 */
	@Transactional
	public FindContractResponse cancelScheduledTermination(UUID idContract, UUID idRequester) {
		Contract contract = repository.getContractById(idContract).orElseThrow(() -> new ContractNotfoundException(idContract));
		AuthorizationUtils.verifyOwnership(contract.getIdAuthor(), idRequester);

		if (contract.getTerminationDate() != null && letterService.hasSentTerminationLetter(idContract, contract.getTerminationDate())) {
			throw new ContractStateException("Cette fin a été annoncée par une lettre de résiliation envoyée : elle ne peut pas être annulée.");
		}
		contract.cancelScheduledTermination(LocalDate.now(clock));

		Contract updated = repository.updateContract(contract);
		// Les échéances de reconduction et de préavis reprennent leur cours
		deadlineSyncService.syncForContract(idContract);

		return buildFindContractResponse(updated);
	}

	public String getSignedPdfUrl(UUID idContract, UUID idRequester) {
		Contract contract = repository.getContractById(idContract).orElseThrow(() -> new ContractNotfoundException(idContract));

		AuthorizationUtils.verifyOwnership(contract.getIdAuthor(), idRequester);

		String s3Key = contract.getContractContent().getSignedPdfKey();
		if(s3Key == null) {
			throw new IllegalStateException("Aucun PDF signé n'existe pour ce contrat.");
		}

		return s3StorageService.getPresignedUrl(s3Key);
	}
}
