package com.beyond.bycontract.deadline.application.service;

import com.beyond.bycontract.amendment.domain.model.Amendment;
import com.beyond.bycontract.amendment.domain.repository.AmendmentRepository;
import com.beyond.bycontract.contract.domain.model.Contract;
import com.beyond.bycontract.contract.domain.repository.ContractRepository;
import com.beyond.bycontract.deadline.application.dto.DeadlineImpactResponse;
import com.beyond.bycontract.deadline.domain.model.Deadline;
import com.beyond.bycontract.deadline.domain.model.DeadlineOutcome;
import com.beyond.bycontract.deadline.domain.repository.DeadlineRepository;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Compteur d'impact : ce que le suivi des échéances a permis de traiter. Seules les échéances de reconduction et de préavis comptent
 * (les échéances personnalisées n'ont pas de montant). Un contrat est compté une fois par résultat, jamais une fois par échéance.
 */
@Service
@RequiredArgsConstructor
public class DeadlineImpactService {

	public enum Period {
		YEAR, LAST_90_DAYS, ALL;

		public static Period parse(String value) {
			if (value == null || value.isBlank()) {
				return YEAR;
			}
			return switch (value.trim().toUpperCase()) {
				case "YEAR" -> YEAR;
				case "90D" -> LAST_90_DAYS;
				case "ALL" -> ALL;
				default -> throw new IllegalArgumentException("Période inconnue : " + value + " (YEAR, 90D ou ALL).");
			};
		}
	}

	// Résultats posés par l'utilisateur qui comptent comme une échéance « traitée »
	private static final Set<DeadlineOutcome> HANDLED = Set.of(DeadlineOutcome.NOT_RENEWED, DeadlineOutcome.RENEGOTIATED, DeadlineOutcome.RENEWED, DeadlineOutcome.TERMINATED);
	private static final Set<DeadlineOutcome> NOT_RENEWED_LIKE = Set.of(DeadlineOutcome.NOT_RENEWED, DeadlineOutcome.TERMINATED);

	private final DeadlineRepository deadlineRepository;
	private final AmendmentRepository amendmentRepository;
	private final ContractRepository contractRepository;
	private final Clock clock;

	private record Key(UUID contractId, DeadlineOutcome outcome) {}

	@Transactional(readOnly = true)
	public DeadlineImpactResponse impact(UUID idUser, Period period) {
		LocalDate today = LocalDate.now(clock);
		LocalDate from = switch (period) {
			case YEAR -> LocalDate.of(today.getYear(), 1, 1);
			case LAST_90_DAYS -> today.minusDays(90);
			case ALL -> null;
		};
		LocalDateTime fromTime = from == null ? LocalDateTime.of(1970, 1, 1, 0, 0) : from.atStartOfDay();
		LocalDateTime toTime = today.plusDays(1).atStartOfDay();

		List<Deadline> closed = deadlineRepository.findDoneBetween(idUser, fromTime, toTime).stream()
				.filter(deadline -> DeadlineService.isMoneyBearing(deadline.getType()))
				.toList();

		Map<Key, List<Deadline>> byKey = closed.stream().collect(Collectors.groupingBy(deadline -> new Key(deadline.getContractId(), deadline.getOutcome())));

		Map<DeadlineOutcome, Long> byOutcome = new EnumMap<>(DeadlineOutcome.class);
		byKey.keySet().forEach(key -> byOutcome.merge(key.outcome(), 1L, Long::sum));

		Set<UUID> handledContracts = new HashSet<>();
		for (Deadline deadline : closed) {
			boolean byUser = deadline.getCompletedBy() != null && HANDLED.contains(deadline.getOutcome());
			if (byUser && !deadline.getCompletedAt().toLocalDate().isAfter(deadline.getDueDate())) {
				handledContracts.add(deadline.getContractId());
			}
		}

		Map<UUID, Contract> contracts = byKey.isEmpty() ? Map.of() : contractRepository.getContractsByIds(
				byKey.keySet().stream().map(Key::contractId).collect(Collectors.toSet())).stream()
				.collect(Collectors.toMap(Contract::getId, Function.identity()));

		BigDecimal notRenewed = BigDecimal.ZERO;
		BigDecimal renegotiated = BigDecimal.ZERO;
		BigDecimal missed = BigDecimal.ZERO;
		long verified = 0;
		long declared = 0;
		for (Map.Entry<Key, List<Deadline>> entry : byKey.entrySet()) {
			DeadlineOutcome outcome = entry.getKey().outcome();
			Contract contract = contracts.get(entry.getKey().contractId());
			BigDecimal value = contract == null || contract.getValue() == null ? BigDecimal.ZERO : contract.getValue();

			if (NOT_RENEWED_LIKE.contains(outcome)) {
				notRenewed = notRenewed.add(value);
			} else if (outcome == DeadlineOutcome.RENEGOTIATED) {
				renegotiated = renegotiated.add(value);
			} else if (outcome == DeadlineOutcome.AUTO_RENEWED) {
				missed = missed.add(value);
			}

			if (NOT_RENEWED_LIKE.contains(outcome) || outcome == DeadlineOutcome.RENEGOTIATED) {
				// Appuyé par une lettre envoyée (clôture définitive) ou par un avenant appliqué (clôture du serveur) ; sinon déclaré à la main
				boolean backed = entry.getValue().stream().anyMatch(d -> d.getClosedByLetterId() != null
						|| (outcome == DeadlineOutcome.RENEGOTIATED && d.getCompletedBy() == null));
				if (backed) {
					verified++;
				} else {
					declared++;
				}
			}
		}

		return new DeadlineImpactResponse(
				new DeadlineImpactResponse.PeriodDto(from, today),
				handledContracts.size(),
				byOutcome,
				new DeadlineImpactResponse.AmountConcernedDto(notRenewed, renegotiated, missed),
				renegotiatedReduction(idUser, fromTime, toTime),
				new DeadlineImpactResponse.EvidenceDto(verified, declared)
		);
	}

	// Baisses de valeur réellement appliquées par avenant sur la période
	private BigDecimal renegotiatedReduction(UUID idUser, LocalDateTime from, LocalDateTime to) {
		BigDecimal reduction = BigDecimal.ZERO;
		for (Amendment amendment : amendmentRepository.findAppliedBetween(idUser, from, to)) {
			JsonNode changes = amendment.getAppliedChanges();
			if (changes == null || !changes.isArray()) {
				continue;
			}
			for (JsonNode change : changes) {
				JsonNode before = change.path("before");
				JsonNode after = change.path("after");
				if ("value".equals(change.path("field").asText()) && before.isNumber() && after.isNumber()
						&& after.decimalValue().compareTo(before.decimalValue()) < 0) {
					reduction = reduction.add(before.decimalValue().subtract(after.decimalValue()));
				}
			}
		}
		return reduction;
	}
}
