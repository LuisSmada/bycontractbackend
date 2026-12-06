package com.beyond.bycontract.contract.infrastructure.scheduler;

import com.beyond.bycontract.amendment.application.service.AmendmentApplier;
import com.beyond.bycontract.contract.domain.model.ContractStatus;
import com.beyond.bycontract.contract.infrastructure.entity.ContractEntity;
import com.beyond.bycontract.contract.infrastructure.repository.JpaContractRepository;
import com.beyond.bycontract.deadline.application.service.DeadlineEmailReminderService;
import com.beyond.bycontract.deadline.application.service.DeadlineReminderService;
import com.beyond.bycontract.deadline.application.service.DeadlineSyncService;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Tâche quotidienne (07:00 Europe/Paris), dans cet ordre : entrée en vigueur, avenants, résiliation, expiration, reconduction tacite, rappels.
 * Chaque contrat est traité dans sa propre transaction : un contrat en erreur n'empêche pas les autres.
 * ShedLock garantit qu'une seule instance l'exécute.
 */
@Component
@Slf4j
public class ContractStatusScheduler {

    private final JpaContractRepository jpaContractRepository;
    private final DeadlineSyncService deadlineSyncService;
    private final DeadlineReminderService deadlineReminderService;
    private final DeadlineEmailReminderService deadlineEmailReminderService;
    private final AmendmentApplier amendmentApplier;
    private final Clock clock;
    private final TransactionTemplate transaction;

    public ContractStatusScheduler(
            JpaContractRepository jpaContractRepository,
            DeadlineSyncService deadlineSyncService,
            DeadlineReminderService deadlineReminderService,
            DeadlineEmailReminderService deadlineEmailReminderService,
            AmendmentApplier amendmentApplier,
            Clock clock,
            PlatformTransactionManager transactionManager
    ) {
        this.jpaContractRepository = jpaContractRepository;
        this.deadlineSyncService = deadlineSyncService;
        this.deadlineReminderService = deadlineReminderService;
        this.deadlineEmailReminderService = deadlineEmailReminderService;
        this.amendmentApplier = amendmentApplier;
        this.clock = clock;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    @Scheduled(cron = "0 0 7 * * *", zone = "Europe/Paris")
    @SchedulerLock(name = "contractDailyJob", lockAtMostFor = "PT30M", lockAtLeastFor = "PT1M")
    public void runDaily() {
        LocalDate today = LocalDate.now(clock);
        runFor(today);
        // Après toute la mise à jour des contrats, pour ne jamais rappeler une échéance qui vient d'être close ou décalée
        try {
            deadlineEmailReminderService.sendReminders(today);
        } catch (RuntimeException e) {
            log.error("Rappels par e-mail impossibles", e);
        }
    }

    public void runFor(LocalDate today) {
        log.info("Tâche quotidienne des contrats pour le {}", today);
        activateSignedContracts(today);
        // Avant l'expiration : un avenant signé qui prolonge le contrat doit s'appliquer avant que la date de fin ne soit constatée dépassée
        amendmentApplier.applyDue(today);
        terminateContracts(today);
        expireContracts(today);
        renewContracts(today);
        deadlineReminderService.sendReminders(today);
    }

    // SIGNED -> ACTIVE quand la date d'effet est atteinte
    void activateSignedContracts(LocalDate today) {
        Integer activated = transaction.execute(status -> {
            List<ContractEntity> contracts = jpaContractRepository
                    .findByContractStatusAndEffectiveDateLessThanEqual(ContractStatus.SIGNED, today);
            contracts.forEach(contract -> contract.setContractStatus(ContractStatus.ACTIVE));
            jpaContractRepository.saveAll(contracts);
            return contracts.size();
        });
        log.info("{} contrat(s) passé(s) en statut ACTIVE", activated);
    }

    // SIGNED / ACTIVE -> TERMINATED : la date de fin annoncée par une lettre de résiliation envoyée est passée. Les échéances système sont closes.
    void terminateContracts(LocalDate today) {
        List<UUID> ids = transaction.execute(status -> jpaContractRepository.findIdsToTerminate(today));

        int terminated = 0;
        for (UUID id : ids) {
            try {
                transaction.executeWithoutResult(status -> {
                    ContractEntity contract = jpaContractRepository.findById(id).orElseThrow();
                    contract.setContractStatus(ContractStatus.TERMINATED);
                    // Un contrat résilié va directement aux archives
                    contract.setArchived(true);
                    jpaContractRepository.save(contract);
                    deadlineSyncService.syncForContract(id);
                });
                terminated++;
            } catch (RuntimeException e) {
                log.error("Résiliation impossible pour le contrat {}", id, e);
            }
        }
        log.info("{} contrat(s) passé(s) en statut TERMINATED", terminated);
    }

    // ACTIVE -> EXPIRED : date de fin dépassée et pas de reconduction automatique. Les échéances système sont alors closes.
    void expireContracts(LocalDate today) {
        List<UUID> ids = transaction.execute(status -> jpaContractRepository.findExpiredWithoutAutoRenew(ContractStatus.ACTIVE, today)
                .stream().map(ContractEntity::getId).toList());

        int expired = 0;
        for (UUID id : ids) {
            try {
                transaction.executeWithoutResult(status -> {
                    ContractEntity contract = jpaContractRepository.findById(id).orElseThrow();
                    contract.setContractStatus(ContractStatus.EXPIRED);
                    // Un contrat expiré va directement aux archives
                    contract.setArchived(true);
                    jpaContractRepository.save(contract);
                    deadlineSyncService.syncForContract(id);
                });
                expired++;
            } catch (RuntimeException e) {
                log.error("Expiration impossible pour le contrat {}", id, e);
            }
        }
        log.info("{} contrat(s) passé(s) en statut EXPIRED", expired);
    }

    /**
     * Reconduction tacite : la date de fin avance de renewalPeriodMonths tant qu'elle reste passée. C'est une opération du serveur,
     * le verrouillage des contrats signés ne s'applique pas. Sans durée de reconduction, rien n'est fait.
     */
    void renewContracts(LocalDate today) {
        List<UUID> ids = transaction.execute(status -> jpaContractRepository.findIdsToRenew(ContractStatus.ACTIVE, today));

        int renewed = 0;
        for (UUID id : ids) {
            try {
                transaction.executeWithoutResult(status -> {
                    ContractEntity contract = jpaContractRepository.findById(id).orElseThrow();
                    LocalDate expiration = contract.getExpirationDate();
                    while (expiration.isBefore(today)) {
                        expiration = expiration.plusMonths(contract.getRenewalPeriodMonths());
                    }
                    contract.setExpirationDate(expiration);
                    jpaContractRepository.save(contract);

                    deadlineSyncService.completeRenewalDeadlines(id);
                    deadlineSyncService.syncForContract(id);
                });
                renewed++;
            } catch (RuntimeException e) {
                log.error("Reconduction impossible pour le contrat {}", id, e);
            }
        }
        log.info("{} contrat(s) reconduit(s)", renewed);
    }
}
