package com.beyond.bycontract.deadline.application.service;

import com.beyond.bycontract.contract.domain.model.Contract;
import com.beyond.bycontract.contract.domain.model.ContractFieldRules;
import com.beyond.bycontract.contract.domain.model.ContractStatus;
import com.beyond.bycontract.contract.domain.repository.ContractRepository;
import com.beyond.bycontract.deadline.domain.model.Deadline;
import com.beyond.bycontract.deadline.domain.model.DeadlineOutcome;
import com.beyond.bycontract.deadline.domain.model.DeadlineEventType;
import com.beyond.bycontract.deadline.domain.model.DeadlineType;
import com.beyond.bycontract.deadline.domain.repository.DeadlineRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Aligne les échéances SYSTEM d'un contrat sur son état. Idempotent : appelable autant de fois que nécessaire,
 * il ne crée jamais de doublon. Les échéances CUSTOM ne sont jamais touchées.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DeadlineSyncService {

	private final ContractRepository contractRepository;
	private final DeadlineRepository deadlineRepository;
	private final DeadlineEventService events;
	private final Clock clock;

	@Transactional
	public void syncForContract(UUID contractId) {
		Optional<Contract> found = contractRepository.getContractById(contractId);
		if (found.isEmpty()) {
			return;
		}
		Contract contract = found.get();
		LocalDateTime now = LocalDateTime.now(clock);
		List<Deadline> openSystem = deadlineRepository.findOpenSystemByContractId(contractId);

		boolean finished = contract.isArchived()
				|| contract.getContractStatus() == ContractStatus.EXPIRED
				|| contract.getContractStatus() == ContractStatus.TERMINATED;
		if (finished) {
			dismiss(openSystem, DeadlineOutcome.CONTRACT_ENDED, now);
			return;
		}

		boolean signed = contract.getContractStatus() == ContractStatus.SIGNED || contract.getContractStatus() == ContractStatus.ACTIVE;
		// Les règles du type de contrat (champ masqué) ne s'appliquent qu'à la génération : des échéances déjà créées restent maintenues telles quelles
		ContractFieldRules rules = openSystem.isEmpty() ? ContractFieldRules.of(contract.getContractType()) : ContractFieldRules.ALL_OPTIONAL;
		LocalDate expirationDate = rules.expirationDate().isHidden() ? null : contract.getExpirationDate();
		if (!signed || (expirationDate == null && contract.getTerminationDate() == null)) {
			return;
		}

		Map<DeadlineType, Planned> expected = expectedDeadlines(contract, rules);

		for (Map.Entry<DeadlineType, Planned> entry : expected.entrySet()) {
			Optional<Deadline> existing = openSystem.stream().filter(d -> d.getType() == entry.getKey()).findFirst();
			if (existing.isPresent()) {
				Deadline deadline = existing.get();
				Planned planned = entry.getValue();
				if (!deadline.getDueDate().equals(planned.dueDate()) || !deadline.getTitle().equals(truncate(planned.title()))) {
					LocalDate previousDueDate = deadline.getDueDate();
					deadline.reschedule(planned.title(), planned.dueDate(), now);
					deadlineRepository.save(deadline);
					if (!previousDueDate.equals(planned.dueDate())) {
						events.record(deadline.getId(), null, DeadlineEventType.RECALCULATED,
								"Date d'échéance recalculée : du " + previousDueDate + " au " + planned.dueDate() + ".");
					}
				}
			} else {
				Deadline created = deadlineRepository.save(Deadline.system(contractId, contract.getIdAuthor(), entry.getKey(), entry.getValue().title(), entry.getValue().dueDate(), now));
				events.record(created.getId(), null, DeadlineEventType.CREATED, "Échéance générée à partir du contrat : " + entry.getValue().dueDate() + ".");
			}
		}

		// Échéance ouverte qui ne correspond plus au contrat (ex : préavis supprimé)
		dismiss(openSystem.stream().filter(d -> !expected.containsKey(d.getType())).toList(), DeadlineOutcome.NOT_APPLICABLE, now);
	}

	/**
	 * Échéances attendues d'un contrat en vigueur : une principale, et la fin du préavis si le contrat en a un (même déjà
	 * dépassée : elle sera « en retard »). Une non-reconduction notifiée remplace la reconduction par l'expiration, et une
	 * résiliation annoncée par la fin du contrat à sa date : il n'y a plus de préavis à envoyer.
	 */
	private Map<DeadlineType, Planned> expectedDeadlines(Contract contract, ContractFieldRules rules) {
		Map<DeadlineType, Planned> expected = new LinkedHashMap<>();
		// Un champ masqué par le type du contrat n'engendre aucune échéance
		LocalDate expiration = rules.expirationDate().isHidden() ? null : contract.getExpirationDate();

		if (contract.getTerminationDate() != null) {
			expected.put(DeadlineType.EXPIRATION, new Planned("Fin du contrat — " + contract.getName(), contract.getTerminationDate()));
			return expected;
		}
		if (expiration == null) {
			return expected;
		}

		boolean renewalCancelled = contract.getNonRenewalNotifiedAt() != null;
		boolean autoRenew = !rules.autoRenew().isHidden() && Boolean.TRUE.equals(contract.getAutoRenew());
		if (autoRenew && !renewalCancelled) {
			expected.put(DeadlineType.RENEWAL, new Planned("Reconduction tacite — " + contract.getName(), expiration));
		} else {
			expected.put(DeadlineType.EXPIRATION, new Planned("Expiration — " + contract.getName(), expiration));
		}
		Integer notice = rules.noticePeriodDays().isHidden() ? null : contract.getNoticePeriodDays();
		if (!renewalCancelled && notice != null && notice > 0) {
			expected.put(DeadlineType.NOTICE_PERIOD, new Planned("Fin du préavis — " + contract.getName(), expiration.minusDays(notice)));
		}
		return expected;
	}

	/**
	 * Un avenant vient de modifier les conditions : les échéances système ouvertes dont la date (ou le type) ne correspond plus
	 * sont closes en RENEGOTIATED. Appeler ensuite syncForContract pour créer celles du nouveau cycle. Une modification de
	 * valeur seule ne change aucune date : rien n'est clos.
	 */
	@Transactional
	public void supersedeOutdatedDeadlines(UUID contractId) {
		Optional<Contract> found = contractRepository.getContractById(contractId);
		if (found.isEmpty()) {
			return;
		}
		Contract contract = found.get();
		boolean signed = contract.getContractStatus() == ContractStatus.SIGNED || contract.getContractStatus() == ContractStatus.ACTIVE;
		if (!signed || contract.isArchived() || (contract.getExpirationDate() == null && contract.getTerminationDate() == null)) {
			return;
		}

		// Des échéances existent déjà : elles suivent le contrat tel qu'il est, sans les règles de son type (champ masqué après coup)
		Map<DeadlineType, Planned> expected = expectedDeadlines(contract, ContractFieldRules.ALL_OPTIONAL);
		LocalDateTime now = LocalDateTime.now(clock);
		for (Deadline deadline : deadlineRepository.findOpenSystemByContractId(contractId)) {
			Planned planned = expected.get(deadline.getType());
			if (planned == null || !planned.dueDate().equals(deadline.getDueDate())) {
				deadline.completeBySystem(DeadlineOutcome.RENEGOTIATED, now);
				deadlineRepository.save(deadline);
				events.record(deadline.getId(), null, DeadlineEventType.CLOSED,
						"Remplacée par un avenant : la date ne correspond plus aux nouvelles conditions du contrat (RENEGOTIATED).");
			}
		}
	}

	/**
	 * Une lettre de non-reconduction ou de résiliation a été envoyée dans les délais : les échéances de reconduction et de
	 * préavis ouvertes sont closes au nom de l'utilisateur, définitivement (un envoi ne s'annule pas). L'expiration reste ouverte.
	 * Appeler ensuite syncForContract pour aligner les échéances sur le contrat.
	 *
	 * @return les identifiants des échéances closes
	 */
	@Transactional
	public Set<UUID> closeRenewalAndNoticeDeadlines(UUID contractId, DeadlineOutcome outcome, UUID by, String note, UUID letterId) {
		LocalDateTime now = LocalDateTime.now(clock);
		Set<UUID> closed = new LinkedHashSet<>();
		for (Deadline deadline : deadlineRepository.findOpenSystemByContractId(contractId)) {
			if (deadline.getType() == DeadlineType.RENEWAL || deadline.getType() == DeadlineType.NOTICE_PERIOD) {
				deadline.closeByLetter(by, outcome, note, letterId, now);
				deadlineRepository.save(deadline);
				events.record(deadline.getId(), by, DeadlineEventType.LETTER_SENT, note);
				events.record(deadline.getId(), by, DeadlineEventType.CLOSED, "Clôturée (" + outcome + ") par l'envoi de la lettre.");
				closed.add(deadline.getId());
			}
		}
		return closed;
	}

	/**
	 * Reconduction tacite : les échéances de reconduction et de préavis du cycle terminé sont closes (traitées par le serveur).
	 * Appeler ensuite syncForContract pour créer celles du cycle suivant.
	 */
	@Transactional
	public void completeRenewalDeadlines(UUID contractId) {
		LocalDateTime now = LocalDateTime.now(clock);
		for (Deadline deadline : deadlineRepository.findOpenSystemByContractId(contractId)) {
			if (deadline.getType() == DeadlineType.RENEWAL || deadline.getType() == DeadlineType.NOTICE_PERIOD) {
				deadline.complete(null, null, null, now);
				deadlineRepository.save(deadline);
				events.record(deadline.getId(), null, DeadlineEventType.AUTO_RENEWED, "Aucune lettre envoyée dans les délais : le contrat a été reconduit tacitement.");
			}
		}
	}

	// Suppression d'un contrat : ses échéances (même personnalisées) disparaissent avec lui
	@Transactional
	public void deleteForContract(UUID contractId) {
		deadlineRepository.deleteByContractId(contractId);
	}

	private void dismiss(List<Deadline> deadlines, DeadlineOutcome outcome, LocalDateTime now) {
		for (Deadline deadline : deadlines) {
			deadline.dismiss(outcome, now);
			deadlineRepository.save(deadline);
			events.record(deadline.getId(), null, DeadlineEventType.CLOSED, outcome == DeadlineOutcome.CONTRACT_ENDED
					? "Clôturée automatiquement : le contrat est terminé, expiré ou archivé."
					: "Clôturée automatiquement : cette échéance ne correspond plus aux conditions du contrat.");
		}
	}

	private static String truncate(String title) {
		return title.length() <= Deadline.MAX_TITLE_LENGTH ? title : title.substring(0, Deadline.MAX_TITLE_LENGTH - 1) + "…";
	}

	private record Planned(String title, LocalDate dueDate) {}
}
