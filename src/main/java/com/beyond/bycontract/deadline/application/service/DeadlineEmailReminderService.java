package com.beyond.bycontract.deadline.application.service;

import com.beyond.bycontract.contract.domain.model.Contract;
import com.beyond.bycontract.contract.domain.repository.ContractRepository;
import com.beyond.bycontract.deadline.application.dto.DeadlineResponse;
import com.beyond.bycontract.deadline.domain.model.Deadline;
import com.beyond.bycontract.deadline.domain.model.DeadlineEventType;
import com.beyond.bycontract.deadline.domain.model.DeadlineType;
import com.beyond.bycontract.deadline.domain.repository.DeadlineRepository;
import com.beyond.bycontract.email.application.service.UnsubscribeService;
import com.beyond.bycontract.email.domain.model.DeadlineReminder;
import com.beyond.bycontract.email.domain.repository.EmailRepository;
import com.beyond.bycontract.notification.domain.repository.ReminderLogRepository;
import com.beyond.bycontract.contract.domain.model.ContractCurrency;
import com.beyond.bycontract.user.domain.model.User;
import com.beyond.bycontract.user.domain.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Rappels par e-mail des échéances ouvertes, aux jours choisis par l'utilisateur (par défaut 60, 30, 14, 7, 1 et le jour J avant l'échéance).
 * <ul>
 *   <li>Un rappel n'est envoyé qu'une fois par jour de rappel et par date d'échéance (journal deadline_reminder_log) : relancer la
 *   tâche le même jour n'envoie rien, et une échéance décalée est de nouveau rappelée.</li>
 *   <li>Une échéance créée tardivement ou une tâche manquée ne donnent qu'un seul e-mail (le jour de rappel franchi le plus proche) :
 *   les jours de rappel déjà dépassés sont marqués sans être envoyés.</li>
 *   <li>Un préavis dépassé et encore ouvert déclenche un unique e-mail de retard.</li>
 *   <li>Les rappels des échéances closes s'arrêtent d'eux-mêmes (seules les échéances ouvertes sont examinées).</li>
 *   <li>Respecte l'interrupteur emailNotifications. Les comptes en lecture seule reçoivent aussi leurs rappels.</li>
 * </ul>
 */
@Service
@Slf4j
public class DeadlineEmailReminderService {

	private static final DateTimeFormatter KEY_DATE = DateTimeFormatter.BASIC_ISO_DATE;

	private final DeadlineRepository deadlineRepository;
	private final ContractRepository contractRepository;
	private final UserRepository userRepository;
	private final ReminderLogRepository reminderLog;
	private final DeadlineService deadlineService;
	private final DeadlineEventService events;
	private final EmailRepository emailRepository;
	private final UnsubscribeService unsubscribeService;
	private final String frontendUrl;
	private final String deadlinePath;
	private final long retryDelayMs;
	private final TransactionTemplate transaction;

	public DeadlineEmailReminderService(
			DeadlineRepository deadlineRepository,
			ContractRepository contractRepository,
			UserRepository userRepository,
			ReminderLogRepository reminderLog,
			DeadlineService deadlineService,
			DeadlineEventService events,
			EmailRepository emailRepository,
			UnsubscribeService unsubscribeService,
			@Value("${application.cors.allowed-origins}") String frontendUrl,
			@Value("${app.frontend.deadline-path}") String deadlinePath,
			@Value("${app.reminders.retry-delay-ms:3000}") long retryDelayMs,
			PlatformTransactionManager transactionManager
	) {
		this.deadlineRepository = deadlineRepository;
		this.contractRepository = contractRepository;
		this.userRepository = userRepository;
		this.reminderLog = reminderLog;
		this.deadlineService = deadlineService;
		this.events = events;
		this.emailRepository = emailRepository;
		this.unsubscribeService = unsubscribeService;
		this.frontendUrl = frontendUrl.endsWith("/") ? frontendUrl.substring(0, frontendUrl.length() - 1) : frontendUrl;
		this.deadlinePath = deadlinePath;
		this.retryDelayMs = retryDelayMs;
		this.transaction = new TransactionTemplate(transactionManager);
	}

	private record Pending(Deadline deadline, User recipient, long daysLeft, String kind) {}

	/**
	 * Un échec d'envoi n'est jamais silencieux : l'envoi est retenté une fois après une courte pause ; s'il échoue encore,
	 * le rappel est retiré du journal pour que le prochain passage (le lendemain, ou le passage de midi) le renvoie.
	 *
	 * @return le nombre d'e-mails envoyés
	 */
	public int sendReminders(LocalDate today) {
		List<Deadline> open = transaction.execute(status -> deadlineRepository.findAllOpenOfActiveContracts());
		if (open == null || open.isEmpty()) {
			return 0;
		}

		Map<UUID, Contract> contracts = transaction.execute(status -> contractRepository
				.getContractsByIds(open.stream().map(Deadline::getContractId).collect(Collectors.toSet())).stream()
				.collect(Collectors.toMap(Contract::getId, Function.identity())));
		Set<UUID> recipientIds = open.stream().map(DeadlineEmailReminderService::recipientId).collect(Collectors.toSet());
		Map<UUID, User> users = transaction.execute(status -> userRepository.getUsersByIds(recipientIds).stream()
				.collect(Collectors.toMap(User::getId, Function.identity())));

		int sent = 0;
		int failed = 0;
		for (Deadline deadline : open) {
			Pending pending = null;
			try {
				User recipient = users.get(recipientId(deadline));
				pending = recipient == null ? null : transaction.execute(status -> plan(deadline, recipient, today));
				if (pending != null) {
					sendWithRetry(pending, contracts.get(deadline.getContractId()));
					sent++;
				}
			} catch (RuntimeException e) {
				// Une échéance en erreur ne doit pas empêcher les autres d'être rappelées
				failed++;
				log.error("Rappel par e-mail impossible pour l'échéance {} : il sera retenté au prochain passage", deadline.getId(), e);
				if (pending != null) {
					Pending failedReminder = pending;
					transaction.executeWithoutResult(status -> reminderLog.unregister(failedReminder.deadline().getId(), failedReminder.kind()));
				}
			}
		}
		log.info("{} e-mail(s) de rappel envoyé(s), {} échec(s)", sent, failed);
		return sent;
	}

	private void sendWithRetry(Pending pending, Contract contract) {
		try {
			send(pending, contract);
		} catch (RuntimeException first) {
			log.warn("Envoi du rappel de l'échéance {} échoué, nouvel essai : {}", pending.deadline().getId(), first.getMessage());
			pause();
			send(pending, contract);
		}
	}

	private void pause() {
		try {
			Thread.sleep(retryDelayMs);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	// Même destinataire que les notifications dans l'application
	private static UUID recipientId(Deadline deadline) {
		return deadline.getAssigneeId() != null ? deadline.getAssigneeId() : deadline.getOwnerId();
	}

	// Décide s'il faut envoyer un e-mail et enregistre le rappel dans le journal (même transaction)
	private Pending plan(Deadline deadline, User recipient, LocalDate today) {
		if (!recipient.wantsEmailNotifications()) {
			return null;
		}
		List<Integer> offsets = recipient.reminderOffsetsDays();
		long daysLeft = ChronoUnit.DAYS.between(today, deadline.getDueDate());
		String suffix = "_" + deadline.getDueDate().format(KEY_DATE);

		if (daysLeft < 0) {
			// Seul un préavis dépassé mérite encore un e-mail : la reconduction va s'appliquer
			String overdueKind = "EMAIL_OVERDUE" + suffix;
			if (deadline.getType() != DeadlineType.NOTICE_PERIOD || !reminderLog.tryRegister(deadline.getId(), overdueKind)) {
				return null;
			}
			return new Pending(deadline, recipient, daysLeft, overdueKind);
		}

		// Le jour de rappel franchi le plus proche : s'il a déjà été traité, les plus lointains l'ont été avant lui
		Integer nearest = offsets.stream().filter(offset -> offset >= daysLeft).min(Integer::compare).orElse(null);
		String kind = nearest == null ? null : "EMAIL_" + nearest + suffix;
		if (nearest == null || !reminderLog.tryRegister(deadline.getId(), kind)) {
			return null;
		}
		// Jours de rappel plus lointains déjà franchis (échéance créée tardivement) : marqués, jamais envoyés
		offsets.stream().filter(offset -> offset > nearest).forEach(offset -> reminderLog.tryRegister(deadline.getId(), "EMAIL_" + offset + suffix));
		return new Pending(deadline, recipient, daysLeft, kind);
	}

	private void send(Pending pending, Contract contract) {
		DeadlineResponse response = transaction.execute(status -> deadlineService.toResponses(List.of(pending.deadline())).get(0));
		Deadline deadline = pending.deadline();
		boolean notice = deadline.getType() == DeadlineType.NOTICE_PERIOD;
		String deadlineUrl = frontendUrl + deadlinePath.replace("{id}", deadline.getId().toString());

		DeadlineReminder reminder = new DeadlineReminder(
				subject(deadline.getType(), response.contractName(), deadline.getTitle(), pending.daysLeft(), response.amountAtStake(), response.currency()),
				deadline.getTitle(),
				response.contractName(),
				response.party() == null ? null : response.party().name(),
				deadline.getDueDate(),
				notice && contract != null ? contract.getExpirationDate() : null,
				pending.daysLeft(),
				response.amountAtStake(),
				response.currency(),
				notice,
				deadlineUrl,
				deadlineUrl + "?action=letter",
				deadlineUrl + "?action=done"
		);
		emailRepository.sendDeadlineReminderEmail(pending.recipient().getEmail(), pending.recipient().getFirstName(), reminder,
				unsubscribeService.urlFor(pending.recipient().getId()));
		events.record(deadline.getId(), null, DeadlineEventType.REMINDER_SENT,
				pending.daysLeft() < 0 ? "Rappel de retard envoyé par e-mail." : "Rappel envoyé par e-mail (échéance dans " + pending.daysLeft() + " jour(s)).");
	}

	static String subject(DeadlineType type, String contractName, String title, long daysLeft, BigDecimal amount, ContractCurrency currency) {
		String contract = contractName == null ? "Contrat" : contractName;
		String when = when(daysLeft);
		String money = amount == null ? null : (currency == null ? ContractCurrency.DEFAULT : currency).format(amount);

		return switch (type) {
			case NOTICE_PERIOD -> daysLeft < 0
					? (money == null ? contract + " : préavis dépassé" : contract + " : préavis dépassé, " + money + " risquent de se reconduire")
					: (money == null ? contract + " : préavis à envoyer " + when : contract + " : " + money + " se reconduisent, préavis à envoyer " + when);
			case RENEWAL -> money == null ? contract + " : reconduction " + when : contract + " : " + money + " se reconduisent " + when;
			case EXPIRATION -> contract + " : expiration " + when;
			case CUSTOM -> title + " — " + contract + ", " + when;
		};
	}

	private static String when(long daysLeft) {
		if (daysLeft == 0) {
			return "aujourd'hui";
		}
		return "dans " + daysLeft + (daysLeft > 1 ? " jours" : " jour");
	}
}
