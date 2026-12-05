package com.beyond.bycontract.deadline.application.service;

import com.beyond.bycontract.contract.domain.model.Contract;
import com.beyond.bycontract.contract.domain.model.ContractStatus;
import com.beyond.bycontract.contract.domain.repository.ContractRepository;
import com.beyond.bycontract.deadline.domain.model.Deadline;
import com.beyond.bycontract.deadline.domain.model.DeadlineOutcome;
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
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
		if (!signed || contract.getExpirationDate() == null) {
			return;
		}

		// Échéances attendues : une principale, et la fin du préavis si le contrat en a un (même déjà dépassée : elle sera "en retard")
		Map<DeadlineType, Planned> expected = new LinkedHashMap<>();
		LocalDate expiration = contract.getExpirationDate();
		if (Boolean.TRUE.equals(contract.getAutoRenew())) {
			expected.put(DeadlineType.RENEWAL, new Planned("Reconduction tacite — " + contract.getName(), expiration));
		} else {
			expected.put(DeadlineType.EXPIRATION, new Planned("Expiration — " + contract.getName(), expiration));
		}
		Integer notice = contract.getNoticePeriodDays();
		if (notice != null && notice > 0) {
			expected.put(DeadlineType.NOTICE_PERIOD, new Planned("Fin du préavis — " + contract.getName(), expiration.minusDays(notice)));
		}

		for (Map.Entry<DeadlineType, Planned> entry : expected.entrySet()) {
			Optional<Deadline> existing = openSystem.stream().filter(d -> d.getType() == entry.getKey()).findFirst();
			if (existing.isPresent()) {
				Deadline deadline = existing.get();
				Planned planned = entry.getValue();
				if (!deadline.getDueDate().equals(planned.dueDate()) || !deadline.getTitle().equals(truncate(planned.title()))) {
					deadline.reschedule(planned.title(), planned.dueDate(), now);
					deadlineRepository.save(deadline);
				}
			} else {
				deadlineRepository.save(Deadline.system(contractId, contract.getIdAuthor(), entry.getKey(), entry.getValue().title(), entry.getValue().dueDate(), now));
			}
		}

		// Échéance ouverte qui ne correspond plus au contrat (ex : préavis supprimé)
		dismiss(openSystem.stream().filter(d -> !expected.containsKey(d.getType())).toList(), DeadlineOutcome.NOT_APPLICABLE, now);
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
		}
	}

	private static String truncate(String title) {
		return title.length() <= Deadline.MAX_TITLE_LENGTH ? title : title.substring(0, Deadline.MAX_TITLE_LENGTH - 1) + "…";
	}

	private record Planned(String title, LocalDate dueDate) {}
}
