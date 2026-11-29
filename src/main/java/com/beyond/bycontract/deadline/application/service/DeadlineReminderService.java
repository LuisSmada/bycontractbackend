package com.beyond.bycontract.deadline.application.service;

import com.beyond.bycontract.contract.domain.model.Contract;
import com.beyond.bycontract.contract.domain.repository.ContractRepository;
import com.beyond.bycontract.deadline.domain.model.Deadline;
import com.beyond.bycontract.deadline.domain.repository.DeadlineRepository;
import com.beyond.bycontract.notification.application.service.NotificationService;
import com.beyond.bycontract.notification.domain.model.NotificationType;
import com.beyond.bycontract.notification.domain.repository.ReminderLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Notifications de rappel des échéances. Pour chaque échéance ouverte, un seul rappel de seuil à la fois (celui qui correspond
 * au nombre de jours restants), et chaque sorte de rappel n'est envoyée qu'une fois (journal deadline_reminder_log).
 * Les utilisateurs en lecture seule reçoivent aussi leurs rappels.
 */
@Service
@Slf4j
public class DeadlineReminderService {

	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

	private final DeadlineRepository deadlineRepository;
	private final ContractRepository contractRepository;
	private final ReminderLogRepository reminderLog;
	private final NotificationService notificationService;
	private final TransactionTemplate transaction;

	public DeadlineReminderService(
			DeadlineRepository deadlineRepository,
			ContractRepository contractRepository,
			ReminderLogRepository reminderLog,
			NotificationService notificationService,
			PlatformTransactionManager transactionManager
	) {
		this.deadlineRepository = deadlineRepository;
		this.contractRepository = contractRepository;
		this.reminderLog = reminderLog;
		this.notificationService = notificationService;
		this.transaction = new TransactionTemplate(transactionManager);
	}

	/**
	 * @return le nombre de notifications créées
	 */
	public int sendReminders(LocalDate today) {
		List<Deadline> open = transaction.execute(status -> deadlineRepository.findAllOpenOfActiveContracts());
		if (open == null || open.isEmpty()) {
			return 0;
		}

		Map<UUID, Contract> contracts = transaction.execute(status -> contractRepository
				.getContractsByIds(open.stream().map(Deadline::getContractId).collect(Collectors.toSet())).stream()
				.collect(Collectors.toMap(Contract::getId, Function.identity())));

		int created = 0;
		for (Deadline deadline : open) {
			try {
				Integer count = transaction.execute(status -> remind(deadline, contracts.get(deadline.getContractId()), today));
				created += count == null ? 0 : count;
			} catch (RuntimeException e) {
				// Une échéance en erreur ne doit pas empêcher les autres de recevoir leur rappel
				log.error("Rappel impossible pour l'échéance {}", deadline.getId(), e);
			}
		}
		log.info("{} notification(s) de rappel créée(s)", created);
		return created;
	}

	private int remind(Deadline deadline, Contract contract, LocalDate today) {
		long daysLeft = ChronoUnit.DAYS.between(today, deadline.getDueDate());
		UUID recipient = deadline.getAssigneeId() != null ? deadline.getAssigneeId() : deadline.getOwnerId();
		String contractName = contract != null ? contract.getName() : "";
		String dueLabel = "Échéance le " + deadline.getDueDate().format(DATE) + (contractName.isEmpty() ? "." : " — contrat « " + contractName + " ».");

		int created = 0;

		NotificationType kind = thresholdKind(daysLeft);
		if (kind != null && reminderLog.tryRegister(deadline.getId(), kind.name())) {
			String title = switch (kind) {
				case DEADLINE_30_DAYS, DEADLINE_7_DAYS -> deadline.getTitle() + " dans " + daysLeft + (daysLeft > 1 ? " jours" : " jour");
				case DEADLINE_DUE_TODAY -> deadline.getTitle() + " : échéance aujourd'hui";
				default -> deadline.getTitle() + " : en retard de " + Math.abs(daysLeft) + (Math.abs(daysLeft) > 1 ? " jours" : " jour");
			};
			notificationService.notify(recipient, kind, title, dueLabel, deadline.getContractId(), deadline.getId());
			created++;
		}

		if (today.equals(deadline.getReminderDate()) && reminderLog.tryRegister(deadline.getId(), NotificationType.DEADLINE_REMINDER.name())) {
			notificationService.notify(recipient, NotificationType.DEADLINE_REMINDER, "Rappel : " + deadline.getTitle(), dueLabel, deadline.getContractId(), deadline.getId());
			created++;
		}
		return created;
	}

	// Un seul seuil à la fois : le plus pertinent pour le nombre de jours restants
	static NotificationType thresholdKind(long daysLeft) {
		if (daysLeft < 0) {
			return NotificationType.DEADLINE_OVERDUE;
		}
		if (daysLeft == 0) {
			return NotificationType.DEADLINE_DUE_TODAY;
		}
		if (daysLeft <= 7) {
			return NotificationType.DEADLINE_7_DAYS;
		}
		if (daysLeft <= 30) {
			return NotificationType.DEADLINE_30_DAYS;
		}
		return null;
	}
}
