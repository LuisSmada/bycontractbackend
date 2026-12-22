package com.beyond.bycontract.deadline.application.service;

import com.beyond.bycontract.contract.domain.model.ContractCurrency;
import com.beyond.bycontract.deadline.application.dto.DeadlineResponse;
import com.beyond.bycontract.deadline.domain.model.Deadline;
import com.beyond.bycontract.deadline.domain.repository.DeadlineRepository;
import com.beyond.bycontract.email.application.service.UnsubscribeService;
import com.beyond.bycontract.email.domain.model.WeeklyDigest;
import com.beyond.bycontract.email.domain.repository.EmailRepository;
import com.beyond.bycontract.user.domain.model.User;
import com.beyond.bycontract.user.domain.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Récapitulatif hebdomadaire : pour chaque utilisateur qui n'a pas désactivé les emails, ses échéances ouvertes en retard
 * ou à moins de 30 jours. Aucun email n'est envoyé s'il n'y a rien à signaler. Les utilisateurs en lecture seule le reçoivent aussi.
 */
@Service
@Slf4j
public class WeeklyDigestService {

	static final int WINDOW_DAYS = 30;

	private final DeadlineRepository deadlineRepository;
	private final DeadlineService deadlineService;
	private final UserRepository userRepository;
	private final EmailRepository emailRepository;
	private final UnsubscribeService unsubscribeService;
	private final String frontendUrl;
	private final TransactionTemplate transaction;

	public WeeklyDigestService(
			DeadlineRepository deadlineRepository,
			DeadlineService deadlineService,
			UserRepository userRepository,
			EmailRepository emailRepository,
			UnsubscribeService unsubscribeService,
			@Value("${application.cors.allowed-origins}") String frontendUrl,
			PlatformTransactionManager transactionManager
	) {
		this.deadlineRepository = deadlineRepository;
		this.deadlineService = deadlineService;
		this.userRepository = userRepository;
		this.emailRepository = emailRepository;
		this.unsubscribeService = unsubscribeService;
		this.frontendUrl = frontendUrl;
		this.transaction = new TransactionTemplate(transactionManager);
		this.transaction.setReadOnly(true);
	}

	/**
	 * @return le nombre d'emails envoyés
	 */
	public int sendDigests(LocalDate today) {
		Map<UUID, List<DeadlineResponse>> byOwner = transaction.execute(status -> collectByOwner(today));
		if (byOwner == null || byOwner.isEmpty()) {
			return 0;
		}

		Map<UUID, User> users = transaction.execute(status -> userRepository.getUsersByIds(byOwner.keySet()).stream()
				.collect(Collectors.toMap(User::getId, Function.identity())));

		int sent = 0;
		for (Map.Entry<UUID, List<DeadlineResponse>> entry : byOwner.entrySet()) {
			User user = users == null ? null : users.get(entry.getKey());
			if (user == null || !user.wantsEmailNotifications() || !user.wantsWeeklyDigest()) {
				continue;
			}
			try {
				emailRepository.sendWeeklyDigestEmail(user.getEmail(), user.getFirstName(), toDigest(entry.getValue()), frontendUrl, unsubscribeService.urlFor(user.getId()));
				sent++;
			} catch (RuntimeException e) {
				// Un envoi en échec ne doit pas empêcher les autres utilisateurs de recevoir leur récapitulatif
				log.error("Récapitulatif hebdomadaire impossible pour l'utilisateur {}", user.getId(), e);
			}
		}
		log.info("{} récapitulatif(s) hebdomadaire(s) envoyé(s)", sent);
		return sent;
	}

	// Échéances à signaler, regroupées par propriétaire, triées par date
	private Map<UUID, List<DeadlineResponse>> collectByOwner(LocalDate today) {
		List<Deadline> inWindow = deadlineRepository.findAllOpenOfActiveContracts().stream()
				.filter(deadline -> !deadline.getDueDate().isAfter(today.plusDays(WINDOW_DAYS)))
				.sorted(Comparator.comparing(Deadline::getDueDate))
				.toList();

		List<DeadlineResponse> responses = deadlineService.toResponses(inWindow);

		Map<UUID, List<DeadlineResponse>> byOwner = new LinkedHashMap<>();
		for (int i = 0; i < inWindow.size(); i++) {
			byOwner.computeIfAbsent(inWindow.get(i).getOwnerId(), owner -> new ArrayList<>()).add(responses.get(i));
		}
		return byOwner;
	}

	static WeeklyDigest toDigest(List<DeadlineResponse> deadlines) {
		List<WeeklyDigest.Line> overdue = new ArrayList<>();
		List<WeeklyDigest.Line> upcoming = new ArrayList<>();
		Map<UUID, BigDecimal> valueByContract = new HashMap<>();
		Map<UUID, ContractCurrency> currencyByContract = new HashMap<>();

		for (DeadlineResponse deadline : deadlines) {
			long daysLeft = deadline.daysLeft() == null ? 0 : deadline.daysLeft();
			WeeklyDigest.Line line = new WeeklyDigest.Line(
					deadline.dueDate(),
					deadline.title(),
					deadline.contractName(),
					deadline.party() == null ? null : deadline.party().name(),
					daysLeft,
					deadline.amountAtStake(),
					deadline.currency()
			);
			(daysLeft < 0 ? overdue : upcoming).add(line);

			// Un contrat n'est compté qu'une fois, même s'il a une échéance de préavis et une de reconduction
			if (deadline.amountAtStake() != null) {
				valueByContract.put(deadline.contractId(), deadline.amountAtStake());
				currencyByContract.put(deadline.contractId(), deadline.currency());
			}
		}

		// Jamais de somme entre devises : un total par devise
		Map<ContractCurrency, BigDecimal> totals = new EnumMap<>(ContractCurrency.class);
		valueByContract.forEach((contractId, value) -> totals.merge(currencyByContract.get(contractId), value, BigDecimal::add));
		List<WeeklyDigest.Amount> amounts = totals.entrySet().stream()
				.filter(entry -> entry.getValue().signum() != 0)
				.map(entry -> new WeeklyDigest.Amount(entry.getKey(), entry.getValue()))
				.toList();
		return new WeeklyDigest(overdue, upcoming, amounts);
	}
}
