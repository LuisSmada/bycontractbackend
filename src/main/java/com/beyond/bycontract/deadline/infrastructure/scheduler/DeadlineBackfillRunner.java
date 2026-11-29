package com.beyond.bycontract.deadline.infrastructure.scheduler;

import com.beyond.bycontract.deadline.application.service.DeadlineSyncService;
import com.beyond.bycontract.deadline.domain.repository.DeadlineRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

/**
 * Reprise des données au déploiement : les contrats déjà signés ou actifs n'ont pas encore d'échéances.
 * Idempotent : seuls les contrats sans aucune échéance système sont traités, donc relancer à chaque démarrage ne coûte presque rien
 * et deux instances qui démarrent en même temps ne créent pas de doublon (index unique partiel).
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class DeadlineBackfillRunner implements ApplicationRunner {

	private final DeadlineRepository deadlineRepository;
	private final DeadlineSyncService syncService;

	@Override
	public void run(ApplicationArguments args) {
		List<UUID> contractIds = deadlineRepository.findSignedContractIdsWithoutSystemDeadline();
		if (contractIds.isEmpty()) {
			return;
		}

		int synced = 0;
		for (UUID contractId : contractIds) {
			try {
				syncService.syncForContract(contractId);
				synced++;
			} catch (RuntimeException e) {
				log.error("Reprise des échéances impossible pour le contrat {}", contractId, e);
			}
		}
		log.info("Reprise des échéances : {}/{} contrat(s) synchronisé(s)", synced, contractIds.size());
	}
}
