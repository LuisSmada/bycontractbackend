package com.beyond.bycontract.deadline.application.service;

import com.beyond.bycontract.amendment.domain.model.Amendment;
import com.beyond.bycontract.amendment.domain.repository.AmendmentRepository;
import com.beyond.bycontract.company.domain.model.Company;
import com.beyond.bycontract.company.domain.model.ParticularStakeholder;
import com.beyond.bycontract.company.domain.repository.CompanyRepository;
import com.beyond.bycontract.company.domain.repository.ParticularStakeholderRepository;
import com.beyond.bycontract.contract.domain.exception.ContractNotfoundException;
import com.beyond.bycontract.contract.domain.exception.ContractStateException;
import com.beyond.bycontract.contract.domain.model.Contract;
import com.beyond.bycontract.contract.domain.model.ContractCurrency;
import com.beyond.bycontract.contract.domain.model.ContractStatus;
import com.beyond.bycontract.contract.domain.repository.ContractRepository;
import com.beyond.bycontract.deadline.application.dto.DeadlineResponse;
import com.beyond.bycontract.deadline.application.dto.DeadlineSummaryResponse;
import com.beyond.bycontract.deadline.domain.model.Deadline;
import com.beyond.bycontract.deadline.domain.model.DeadlineSource;
import com.beyond.bycontract.deadline.domain.model.DeadlineOutcome;
import com.beyond.bycontract.deadline.domain.model.DeadlineEventType;
import com.beyond.bycontract.deadline.domain.model.DeadlineStatus;
import com.beyond.bycontract.deadline.domain.model.DeadlineType;
import com.beyond.bycontract.deadline.domain.model.DeadlineUrgency;
import com.beyond.bycontract.deadline.domain.model.DeadlineWorkflowState;
import com.beyond.bycontract.deadline.domain.repository.DeadlineRepository;
import com.beyond.bycontract.letter.domain.model.Letter;
import com.beyond.bycontract.letter.domain.repository.LetterRepository;
import com.beyond.bycontract.shared.exception.ConflictException;
import com.beyond.bycontract.shared.exception.ResourceNotFoundException;
import com.beyond.bycontract.shared.utils.AuthorizationUtils;
import com.beyond.bycontract.user.domain.model.User;
import com.beyond.bycontract.user.domain.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class DeadlineService {

	private static final int LIST_LIMIT = 500;

	// Champs modifiables ; null = inchangé. status/outcome/outcomeNote : clôture ou réouverture de l'échéance.
	public record DeadlineInput(String title, LocalDate dueDate, LocalDate reminderDate, UUID assigneeId,
								DeadlineStatus status, DeadlineOutcome outcome, String outcomeNote) {
		public DeadlineInput(String title, LocalDate dueDate, LocalDate reminderDate, UUID assigneeId) {
			this(title, dueDate, reminderDate, assigneeId, null, null, null);
		}
	}

	private final DeadlineRepository deadlineRepository;
	private final ContractRepository contractRepository;
	private final CompanyRepository companyRepository;
	private final ParticularStakeholderRepository particularStakeholderRepository;
	private final UserRepository userRepository;
	private final LetterRepository letterRepository;
	private final AmendmentRepository amendmentRepository;
	private final DeadlineEventService events;
	private final Clock clock;

	@Transactional(readOnly = true)
	public List<DeadlineResponse> list(UUID idUser, Collection<DeadlineStatus> statuses, DeadlineType type, UUID contractId, LocalDate from, LocalDate to) {
		return list(idUser, statuses, type, null, contractId, from, to);
	}

	/**
	 * Statuts : OPEN par défaut. Les échéances ouvertes sont triées par date d'échéance, les clôturées par date de clôture
	 * décroissante. Les contrats archivés sont exclus sauf si un contrat précis est demandé.
	 */
	@Transactional(readOnly = true)
	public List<DeadlineResponse> list(UUID idUser, Collection<DeadlineStatus> statuses, DeadlineType type, DeadlineUrgency urgency, UUID contractId, LocalDate from, LocalDate to) {
		Set<DeadlineStatus> effectiveStatuses = statuses == null || statuses.isEmpty() ? EnumSet.of(DeadlineStatus.OPEN) : EnumSet.copyOf(statuses);

		LocalDate effectiveFrom = from;
		LocalDate effectiveTo = to;
		if (urgency != null) {
			// L'urgence n'existe que pour une échéance ouverte
			effectiveStatuses.retainAll(EnumSet.of(DeadlineStatus.OPEN));
			LocalDate today = LocalDate.now(clock);
			LocalDate urgencyFrom = urgency.earliestDueDate(today);
			LocalDate urgencyTo = urgency.latestDueDate(today);
			effectiveFrom = latest(effectiveFrom, urgencyFrom);
			effectiveTo = earliest(effectiveTo, urgencyTo);
			if (effectiveFrom != null && effectiveTo != null && effectiveFrom.isAfter(effectiveTo)) {
				return List.of();
			}
		}
		if (effectiveStatuses.isEmpty()) {
			return List.of();
		}

		boolean closedOnly = !effectiveStatuses.contains(DeadlineStatus.OPEN);
		List<Deadline> found = deadlineRepository.search(idUser, effectiveStatuses, type, contractId, effectiveFrom, effectiveTo, contractId != null, closedOnly, LIST_LIMIT);
		if (!closedOnly && effectiveStatuses.size() > 1) {
			List<Deadline> ordered = new ArrayList<>(found.stream().filter(Deadline::isOpen).toList());
			ordered.addAll(found.stream().filter(deadline -> !deadline.isOpen())
					.sorted(Comparator.comparing(Deadline::getCompletedAt, Comparator.nullsLast(Comparator.reverseOrder()))).toList());
			found = ordered;
		}
		return toResponses(found);
	}

	private static LocalDate latest(LocalDate a, LocalDate b) {
		return a == null ? b : b == null ? a : a.isAfter(b) ? a : b;
	}

	private static LocalDate earliest(LocalDate a, LocalDate b) {
		return a == null ? b : b == null ? a : a.isBefore(b) ? a : b;
	}

	@Transactional(readOnly = true)
	public DeadlineSummaryResponse summary(UUID idUser) {
		LocalDate today = LocalDate.now(clock);
		List<Deadline> open = deadlineRepository.findOpenOfActiveContractsByOwner(idUser);

		long overdue = 0;
		long urgent = 0;
		long upcoming = 0;
		for (Deadline deadline : open) {
			switch (DeadlineUrgency.fromDaysLeft(ChronoUnit.DAYS.between(today, deadline.getDueDate()))) {
				case OVERDUE -> overdue++;
				case URGENT -> urgent++;
				case UPCOMING -> upcoming++;
				case LATER -> {
				}
			}
		}

		// Triées par date : la première non dépassée est la plus proche
		DeadlineResponse next = open.stream()
				.filter(deadline -> !deadline.getDueDate().isBefore(today))
				.findFirst()
				.map(deadline -> toResponses(List.of(deadline)).get(0))
				.orElse(null);

		List<DeadlineSummaryResponse.AmountByCurrency> byCurrency = computeAmountAtStakeByCurrency(open, today);
		// Ancien champ : uniquement les euros, jamais un mélange de devises
		DeadlineSummaryResponse.AmountAtStake amountAtStake = byCurrency.stream()
				.filter(amounts -> amounts.currency() == ContractCurrency.EUR)
				.findFirst()
				.map(amounts -> new DeadlineSummaryResponse.AmountAtStake(amounts.overdue(), amounts.urgent(), amounts.upcoming(), amounts.total()))
				.orElseGet(() -> new DeadlineSummaryResponse.AmountAtStake(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO));

		return new DeadlineSummaryResponse(overdue, urgent, upcoming, open.size(), next, amountAtStake, byCurrency);
	}

	/**
	 * L'argent qui se reconduit : la valeur du contrat, comptée une seule fois par contrat (reconduction et préavis du même
	 * contrat désignent la même somme), au moment de sa première échéance de reconduction ou de préavis encore ouverte.
	 * Les montants ne sont jamais additionnés d'une devise à l'autre : un total par devise.
	 */
	private List<DeadlineSummaryResponse.AmountByCurrency> computeAmountAtStakeByCurrency(List<Deadline> open, LocalDate today) {
		Map<UUID, LocalDate> firstDueByContract = new java.util.HashMap<>();
		for (Deadline deadline : open) {
			if (isMoneyBearing(deadline.getType())) {
				firstDueByContract.merge(deadline.getContractId(), deadline.getDueDate(), (a, b) -> a.isBefore(b) ? a : b);
			}
		}
		if (firstDueByContract.isEmpty()) {
			return List.of();
		}

		Map<ContractCurrency, BigDecimal[]> byCurrency = new java.util.EnumMap<>(ContractCurrency.class);
		for (Contract contract : contractRepository.getContractsByIds(firstDueByContract.keySet())) {
			if (contract.getValue() == null) {
				continue;
			}
			// [overdue, urgent, upcoming, total]
			BigDecimal[] amounts = byCurrency.computeIfAbsent(contract.getCurrency(),
					currency -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO});
			amounts[3] = amounts[3].add(contract.getValue());
			switch (DeadlineUrgency.fromDaysLeft(ChronoUnit.DAYS.between(today, firstDueByContract.get(contract.getId())))) {
				case OVERDUE -> amounts[0] = amounts[0].add(contract.getValue());
				case URGENT -> amounts[1] = amounts[1].add(contract.getValue());
				case UPCOMING -> amounts[2] = amounts[2].add(contract.getValue());
				case LATER -> {
				}
			}
		}
		return byCurrency.entrySet().stream()
				.map(entry -> new DeadlineSummaryResponse.AmountByCurrency(entry.getKey(), entry.getValue()[0], entry.getValue()[1], entry.getValue()[2], entry.getValue()[3]))
				.toList();
	}

	static boolean isMoneyBearing(DeadlineType type) {
		return type == DeadlineType.RENEWAL || type == DeadlineType.NOTICE_PERIOD;
	}

	@Transactional(readOnly = true)
	public List<DeadlineResponse> listForContract(UUID contractId, UUID idRequester) {
		loadOwnedContract(contractId, idRequester);
		return toResponses(deadlineRepository.findByContractId(contractId));
	}

	@Transactional
	public DeadlineResponse create(UUID contractId, UUID idRequester, DeadlineInput input) {
		Contract contract = loadOwnedContract(contractId, idRequester);
		if (contract.isArchived()) {
			throw new ContractStateException("Un contrat archivé ne peut pas recevoir de nouvelle échéance.");
		}
		assertAssigneeIsOwner(input.assigneeId(), contract.getIdAuthor());

		Deadline deadline = Deadline.custom(contractId, contract.getIdAuthor(), input.title(), input.dueDate(), input.reminderDate(),
				LocalDate.now(clock), LocalDateTime.now(clock));
		Deadline created = deadlineRepository.save(deadline);
		events.record(created.getId(), idRequester, DeadlineEventType.CREATED, "Échéance personnalisée créée pour le " + created.getDueDate() + ".");
		return toResponses(List.of(created)).get(0);
	}

	private record Snapshot(DeadlineStatus status, DeadlineOutcome outcome, LocalDate dueDate) {
		static Snapshot of(Deadline deadline) {
			return new Snapshot(deadline.getStatus(), deadline.getOutcome(), deadline.getDueDate());
		}
	}

	// Journalise ce que l'action de l'utilisateur a changé sur l'échéance
	private void recordChanges(Snapshot before, Deadline after, UUID actor) {
		if (!before.dueDate().equals(after.getDueDate())) {
			events.record(after.getId(), actor, DeadlineEventType.RECALCULATED,
					"Date d'échéance modifiée : du " + before.dueDate() + " au " + after.getDueDate() + ".");
		}
		boolean wasOpen = before.status() == DeadlineStatus.OPEN;
		if (!wasOpen && after.isOpen()) {
			events.record(after.getId(), actor, DeadlineEventType.REOPENED, "Échéance rouverte.");
		} else if (!after.isOpen() && (wasOpen || before.status() != after.getStatus() || before.outcome() != after.getOutcome())) {
			String note = after.getCompletionNote() == null ? "" : " — " + after.getCompletionNote();
			events.record(after.getId(), actor, DeadlineEventType.CLOSED,
					(wasOpen ? "Clôturée" : "Clôture modifiée") + " : " + after.getStatus() + " / " + after.getOutcome() + note);
		}
	}

	/**
	 * PATCH : champs de l'échéance et/ou clôture (DONE, DISMISSED avec un résultat) et réouverture (OPEN). Une clôture faite
	 * par le système est définitive. Renvoyer l'état actuel est sans effet.
	 */
	@Transactional
	public DeadlineResponse update(UUID idDeadline, UUID idRequester, DeadlineInput input) {
		Deadline deadline = loadOwnedDeadline(idDeadline, idRequester);
		Snapshot before = Snapshot.of(deadline);
		assertAssigneeIsOwner(input.assigneeId(), deadline.getOwnerId());
		LocalDateTime now = LocalDateTime.now(clock);

		boolean closureData = input.outcome() != null || input.outcomeNote() != null;
		boolean fieldChange = input.title() != null || input.dueDate() != null || input.reminderDate() != null || input.assigneeId() != null;

		DeadlineStatus target = input.status();
		if (target == null && closureData) {
			if (deadline.isOpen()) {
				throw new IllegalArgumentException("Pour renseigner un résultat, passez aussi le statut à DONE ou DISMISSED.");
			}
			target = deadline.getStatus();
		}
		if (target == DeadlineStatus.OPEN && closureData) {
			throw new IllegalArgumentException("Une échéance ouverte n'a ni résultat ni note de clôture.");
		}

		if (!deadline.isOpen() && target == DeadlineStatus.OPEN) {
			assertReopenable(deadline);
			deadline.reopen(now);
		}

		if (fieldChange) {
			deadline.update(input.title(), input.dueDate(), input.reminderDate(), input.assigneeId(), LocalDate.now(clock), now);
		}

		if (target == DeadlineStatus.DONE || target == DeadlineStatus.DISMISSED) {
			if (deadline.isOpen()) {
				if (target == DeadlineStatus.DONE) {
					deadline.complete(idRequester, input.outcome(), input.outcomeNote(), now);
				} else {
					deadline.dismissByUser(idRequester, input.outcome(), input.outcomeNote(), now);
				}
			} else if (target == deadline.getStatus()) {
				if (closureData) {
					deadline.amendClosure(input.outcome(), input.outcomeNote(), now);
				}
			} else {
				// DONE <-> DISMISSED : possible seulement pour une clôture manuelle
				deadline.reopen(now);
				if (target == DeadlineStatus.DONE) {
					deadline.complete(idRequester, input.outcome(), input.outcomeNote(), now);
				} else {
					deadline.dismissByUser(idRequester, input.outcome(), input.outcomeNote(), now);
				}
			}
		}

		return toResponses(List.of(saved(deadline, before, idRequester))).get(0);
	}

	// Enregistre l'échéance puis journalise ce qui a changé
	private Deadline saved(Deadline deadline, Snapshot before, UUID actor) {
		Deadline saved = deadlineRepository.save(deadline);
		recordChanges(before, saved, actor);
		return saved;
	}

	@Transactional
	public DeadlineResponse complete(UUID idDeadline, UUID idRequester, String note) {
		return complete(idDeadline, idRequester, null, note);
	}

	// Sans résultat indiqué, OTHER
	@Transactional
	public DeadlineResponse complete(UUID idDeadline, UUID idRequester, DeadlineOutcome outcome, String note) {
		Deadline deadline = loadOwnedDeadline(idDeadline, idRequester);
		Snapshot before = Snapshot.of(deadline);
		deadline.complete(idRequester, outcome == null ? DeadlineOutcome.OTHER : outcome, note, LocalDateTime.now(clock));
		return toResponses(List.of(saved(deadline, before, idRequester))).get(0);
	}

	@Transactional
	public DeadlineResponse reopen(UUID idDeadline, UUID idRequester) {
		Deadline deadline = loadOwnedDeadline(idDeadline, idRequester);
		if (deadline.isOpen()) {
			return toResponses(List.of(deadline)).get(0);
		}

		Snapshot before = Snapshot.of(deadline);
		assertReopenable(deadline);
		deadline.reopen(LocalDateTime.now(clock));
		return toResponses(List.of(saved(deadline, before, idRequester))).get(0);
	}

	private void assertReopenable(Deadline deadline) {
		if (deadline.isClosedByLetter()) {
			throw new ConflictException("Cette échéance a été close par l'envoi d'une lettre : un envoi est définitif, elle ne peut pas être rouverte.");
		}
		if (!deadline.isClosedManually()) {
			throw new ConflictException("Une échéance clôturée automatiquement ne peut pas être rouverte.");
		}
		Contract contract = contractRepository.getContractById(deadline.getContractId())
				.orElseThrow(() -> new ContractNotfoundException(deadline.getContractId()));
		if (contract.isArchived() || contract.getContractStatus() == ContractStatus.EXPIRED || contract.getContractStatus() == ContractStatus.TERMINATED) {
			throw new ConflictException("Le contrat est terminé ou archivé : l'échéance ne peut pas être rouverte.");
		}
		if (deadline.isSystem() && deadlineRepository.existsOpenSystemByContractIdAndType(deadline.getContractId(), deadline.getType())) {
			throw new ConflictException("Une échéance de ce type est déjà ouverte pour ce contrat.");
		}
	}

	@Transactional
	public void delete(UUID idDeadline, UUID idRequester) {
		Deadline deadline = loadOwnedDeadline(idDeadline, idRequester);
		if (deadline.getSource() != DeadlineSource.USER) {
			throw new ConflictException("Une échéance générée par le contrat ne peut pas être supprimée.");
		}
		letterRepository.detachFromDeadline(idDeadline);
		amendmentRepository.detachFromDeadline(idDeadline);
		deadlineRepository.deleteById(idDeadline);
	}

	private Contract loadOwnedContract(UUID contractId, UUID idRequester) {
		Contract contract = contractRepository.getContractById(contractId).orElseThrow(() -> new ContractNotfoundException(contractId));
		AuthorizationUtils.verifyOwnership(contract.getIdAuthor(), idRequester);
		return contract;
	}

	private Deadline loadOwnedDeadline(UUID idDeadline, UUID idRequester) {
		Deadline deadline = deadlineRepository.findById(idDeadline)
				.orElseThrow(() -> new ResourceNotFoundException("Échéance introuvable : " + idDeadline));
		AuthorizationUtils.verifyOwnership(deadline.getOwnerId(), idRequester);
		return deadline;
	}

	// Pour le MVP, seul le propriétaire du contrat peut être responsable (les membres viendront plus tard)
	private void assertAssigneeIsOwner(UUID assigneeId, UUID ownerId) {
		if (assigneeId != null && !assigneeId.equals(ownerId)) {
			throw new IllegalArgumentException("Pour le moment, le responsable ne peut être que le propriétaire du contrat.");
		}
	}

	/**
	 * Enrichit les échéances avec le contrat, la partie et le responsable, en un nombre constant de requêtes.
	 */
	List<DeadlineResponse> toResponses(List<Deadline> deadlines) {
		if (deadlines.isEmpty()) {
			return List.of();
		}
		LocalDate today = LocalDate.now(clock);

		Set<UUID> contractIds = deadlines.stream().map(Deadline::getContractId).collect(Collectors.toSet());
		Map<UUID, Contract> contracts = contractRepository.getContractsByIds(contractIds).stream()
				.collect(Collectors.toMap(Contract::getId, Function.identity()));

		Set<UUID> companyIds = contracts.values().stream().map(Contract::getIdCompany).filter(Objects::nonNull).collect(Collectors.toSet());
		Map<UUID, Company> companies = companyIds.isEmpty() ? Map.of() : companyRepository.getCompaniesByIds(companyIds).stream()
				.collect(Collectors.toMap(Company::getId, Function.identity()));

		Set<UUID> particularIds = contracts.values().stream().map(Contract::getIdParticularStakeholder).filter(Objects::nonNull).collect(Collectors.toSet());
		Map<UUID, ParticularStakeholder> particulars = particularIds.isEmpty() ? Map.of() : particularStakeholderRepository.getParticularStakeholdersByIds(particularIds).stream()
				.collect(Collectors.toMap(ParticularStakeholder::getId, Function.identity()));

		Set<UUID> userIds = new HashSet<>();
		deadlines.stream().map(Deadline::getAssigneeId).filter(Objects::nonNull).forEach(userIds::add);
		deadlines.stream().map(Deadline::getCompletedBy).filter(Objects::nonNull).forEach(userIds::add);
		Map<UUID, User> users = userIds.isEmpty() ? Map.of() : userRepository.getUsersByIds(userIds).stream()
				.collect(Collectors.toMap(User::getId, Function.identity()));

		Set<UUID> deadlineIds = deadlines.stream().map(Deadline::getId).collect(Collectors.toSet());
		Map<UUID, Letter> letters = letterRepository.findLatestByDeadlineIds(deadlineIds);
		Map<UUID, Amendment> amendments = amendmentRepository.findLatestByDeadlineIds(deadlineIds);

		return deadlines.stream().map(deadline -> {
			Contract contract = contracts.get(deadline.getContractId());

			DeadlineResponse.PartyDto party = null;
			if (contract != null && contract.getIdCompany() != null && companies.containsKey(contract.getIdCompany())) {
				Company company = companies.get(contract.getIdCompany());
				party = new DeadlineResponse.PartyDto("COMPANY", company.getId(), company.getName());
			} else if (contract != null && contract.getIdParticularStakeholder() != null && particulars.containsKey(contract.getIdParticularStakeholder())) {
				ParticularStakeholder particular = particulars.get(contract.getIdParticularStakeholder());
				party = new DeadlineResponse.PartyDto("INDIVIDUAL", particular.getId(), particular.getFirstName() + " " + particular.getLastName());
			}

			User assignee = deadline.getAssigneeId() == null ? null : users.get(deadline.getAssigneeId());
			User completedBy = deadline.getCompletedBy() == null ? null : users.get(deadline.getCompletedBy());
			Letter letter = letters.get(deadline.getId());
			Amendment amendment = amendments.get(deadline.getId());

			Long daysLeft = deadline.isOpen() ? ChronoUnit.DAYS.between(today, deadline.getDueDate()) : null;

			return new DeadlineResponse(
					deadline.getId(),
					deadline.getContractId(),
					contract != null ? contract.getName() : null,
					contract != null ? contract.getContractStatus() : null,
					party,
					deadline.getTitle(),
					deadline.getType(),
					deadline.getSource(),
					deadline.getDueDate(),
					deadline.getReminderDate(),
					deadline.getStatus(),
					deadline.getOutcome(),
					deadline.getCompletionNote(),
					deadline.getCompletedAt(),
					completedBy == null ? null : new DeadlineResponse.ActorDto(completedBy.getId(), completedBy.getFirstName(), completedBy.getLastName()),
					workflowState(deadline, letter, amendment),
					letter == null ? null : new DeadlineResponse.LinkedLetterDto(letter.getId(), letter.getStatus(), letter.getKind()),
					amendment == null ? null : new DeadlineResponse.LinkedAmendmentDto(amendment.getId(), amendment.getStatus()),
					assignee == null ? null : new DeadlineResponse.AssigneeDto(assignee.getId(), assignee.getFirstName(), assignee.getLastName()),
					daysLeft,
					daysLeft == null ? null : DeadlineUrgency.fromDaysLeft(daysLeft),
					contract != null ? contract.getValue() : null,
					contract != null ? contract.getCurrency() : null,
					contract != null && deadline.isOpen() && isMoneyBearing(deadline.getType()) ? contract.getValue() : null,
					deadline.getCreatedAt(),
					deadline.getModifiedAt()
			);
		}).toList();
	}

	// S'appuie sur le dernier document lié ; un avenant déjà appliqué ne décrit plus un traitement en cours
	static DeadlineWorkflowState workflowState(Deadline deadline, Letter letter, Amendment amendment) {
		if (!deadline.isOpen()) {
			return DeadlineWorkflowState.CLOSED;
		}
		boolean letterIsLatest = letter != null && (amendment == null || !letter.getCreatedAt().isBefore(amendment.getCreatedAt()));
		if (letterIsLatest) {
			return switch (letter.getStatus()) {
				case DRAFT -> DeadlineWorkflowState.LETTER_DRAFT;
				case AWAITING_SIGNATURE -> DeadlineWorkflowState.LETTER_AWAITING_SIGNATURE;
				case SIGNED -> DeadlineWorkflowState.LETTER_SIGNED;
				case SENT -> DeadlineWorkflowState.LETTER_SENT;
			};
		}
		if (amendment != null) {
			return switch (amendment.getStatus()) {
				case DRAFT -> DeadlineWorkflowState.AMENDMENT_DRAFT;
				case AWAITING_SIGNATURE -> DeadlineWorkflowState.AMENDMENT_AWAITING_SIGNATURE;
				case SIGNED -> DeadlineWorkflowState.AMENDMENT_SIGNED;
				case APPLIED -> DeadlineWorkflowState.TO_HANDLE;
			};
		}
		return DeadlineWorkflowState.TO_HANDLE;
	}
}
