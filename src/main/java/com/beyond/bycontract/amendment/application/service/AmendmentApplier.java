package com.beyond.bycontract.amendment.application.service;

import com.beyond.bycontract.amendment.domain.model.Amendment;
import com.beyond.bycontract.amendment.domain.repository.AmendmentRepository;
import com.beyond.bycontract.contract.domain.exception.ContractNotfoundException;
import com.beyond.bycontract.contract.domain.model.Contract;
import com.beyond.bycontract.contract.domain.model.ContractTerms;
import com.beyond.bycontract.contract.domain.repository.ContractRepository;
import com.beyond.bycontract.deadline.application.service.DeadlineEventService;
import com.beyond.bycontract.deadline.application.service.DeadlineSyncService;
import com.beyond.bycontract.deadline.domain.model.DeadlineEventType;
import com.beyond.bycontract.notification.application.service.NotificationService;
import com.beyond.bycontract.notification.domain.model.NotificationType;
import com.beyond.bycontract.shared.exception.ResourceNotFoundException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.beyond.bycontract.contract.domain.exception.ContractStateException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Entrée en vigueur des avenants : enregistre la signature, puis met à jour les conditions du contrat (opération du serveur,
 * le verrouillage des contrats signés ne s'applique pas) et resynchronise ses échéances.
 * Séparé d'AmendmentService pour que le webhook de signature et la tâche quotidienne puissent l'appeler sans dépendance circulaire.
 */
@Service
@Slf4j
public class AmendmentApplier {

	private final AmendmentRepository amendmentRepository;
	private final ContractRepository contractRepository;
	private final DeadlineSyncService deadlineSyncService;
	private final DeadlineEventService deadlineEventService;
	private final NotificationService notificationService;
	private final ObjectMapper objectMapper;
	private final Clock clock;
	private final TransactionTemplate transaction;

	public AmendmentApplier(
			AmendmentRepository amendmentRepository,
			ContractRepository contractRepository,
			DeadlineSyncService deadlineSyncService,
			DeadlineEventService deadlineEventService,
			NotificationService notificationService,
			ObjectMapper objectMapper,
			Clock clock,
			PlatformTransactionManager transactionManager
	) {
		this.amendmentRepository = amendmentRepository;
		this.contractRepository = contractRepository;
		this.deadlineSyncService = deadlineSyncService;
		this.deadlineEventService = deadlineEventService;
		this.notificationService = notificationService;
		this.objectMapper = objectMapper;
		this.clock = clock;
		this.transaction = new TransactionTemplate(transactionManager);
	}

	/**
	 * L'avenant est signé (DocuSeal ou PDF importé) : il est appliqué tout de suite si sa date d'effet est atteinte,
	 * sinon la tâche quotidienne l'appliquera ce jour-là. Si le contrat ne peut plus le recevoir, l'avenant reste signé et
	 * l'utilisateur est prévenu.
	 */
	@Transactional
	public void recordSignature(UUID idAmendment, String signedPdfKey, LocalDate signedAt) {
		Amendment amendment = amendmentRepository.findById(idAmendment).orElseThrow(() -> new ResourceNotFoundException("Avenant introuvable : " + idAmendment));
		LocalDate today = LocalDate.now(clock);

		amendment.markSigned(signedPdfKey, signedAt != null ? signedAt : today, LocalDateTime.now(clock));
		amendmentRepository.save(amendment);

		if (!amendment.isDue(today)) {
			notify(amendment, "Avenant signé : " + amendment.getTitle(),
					"L'avenant sera appliqué au contrat le " + amendment.getEffectiveDate() + ".");
			return;
		}
		try {
			applyNow(amendment);
		} catch (ContractStateException | IllegalArgumentException e) {
			log.warn("Avenant {} signé mais non appliqué : {}", idAmendment, e.getMessage());
			notify(amendment, "Avenant signé mais non appliqué : " + amendment.getTitle(), e.getMessage());
		}
	}

	/**
	 * Tâche quotidienne : applique les avenants signés dont la date d'effet est atteinte. Chaque avenant a sa propre transaction.
	 *
	 * @return le nombre d'avenants appliqués
	 */
	public int applyDue(LocalDate today) {
		List<UUID> ids = transaction.execute(status -> amendmentRepository.findDue(today).stream().map(Amendment::getId).toList());
		if (ids == null) {
			return 0;
		}

		int applied = 0;
		for (UUID id : ids) {
			try {
				transaction.executeWithoutResult(status -> applyNow(amendmentRepository.findById(id).orElseThrow()));
				applied++;
			} catch (RuntimeException e) {
				// Contrat expiré, résilié ou conditions devenues incohérentes : l'avenant reste signé, les autres sont traités
				log.error("Application impossible de l'avenant {}", id, e);
			}
		}
		log.info("{} avenant(s) appliqué(s)", applied);
		return applied;
	}

	private void applyNow(Amendment amendment) {
		Contract contract = contractRepository.getContractById(amendment.getContractId())
				.orElseThrow(() -> new ContractNotfoundException(amendment.getContractId()));

		ContractTerms before = contract.applyAmendedTerms(amendment.getChanges());
		contractRepository.updateContract(contract);

		List<AmendmentGenerator.Change> changes = AmendmentGenerator.describe(before, contract.currentTerms());
		amendment.markApplied(toJson(changes), LocalDateTime.now(clock));
		amendmentRepository.save(amendment);

		// Les échéances dont la date ne correspond plus aux nouvelles conditions sont closes (RENEGOTIATED), puis celles du nouveau cycle sont créées
		deadlineSyncService.supersedeOutdatedDeadlines(amendment.getContractId());
		deadlineSyncService.syncForContract(amendment.getContractId());
		if (amendment.getDeadlineId() != null) {
			deadlineEventService.record(amendment.getDeadlineId(), null, DeadlineEventType.AMENDMENT_APPLIED,
					"Avenant n°" + amendment.getNumber() + " appliqué au contrat" + (changes.isEmpty() ? "." : " : " + changes.size() + " condition(s) mise(s) à jour."));
		}

		notify(amendment, "Avenant appliqué : " + amendment.getTitle(),
				changes.isEmpty() ? "L'avenant est en vigueur." : "L'avenant est en vigueur : " + changes.size() + " condition(s) du contrat mise(s) à jour.");
	}

	private void notify(Amendment amendment, String title, String message) {
		notificationService.notify(amendment.getOwnerId(), NotificationType.SIGNATURE_COMPLETED, title, message, amendment.getContractId(), null);
	}

	// Liste de { field, label, before, after } ; les dates en ISO, les montants et booléens en JSON natif
	JsonNode toJson(List<AmendmentGenerator.Change> changes) {
		ArrayNode array = objectMapper.createArrayNode();
		for (AmendmentGenerator.Change change : changes) {
			ObjectNode node = array.addObject();
			node.put("field", change.field());
			node.put("label", change.label());
			node.set("before", change.before() == null ? objectMapper.nullNode() : objectMapper.valueToTree(change.before()));
			node.set("after", change.after() == null ? objectMapper.nullNode() : objectMapper.valueToTree(change.after()));
		}
		return array;
	}
}
