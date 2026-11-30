package com.beyond.bycontract.deadline.application.service;

import com.beyond.bycontract.company.domain.model.Company;
import com.beyond.bycontract.company.domain.model.ParticularStakeholder;
import com.beyond.bycontract.company.domain.repository.CompanyRepository;
import com.beyond.bycontract.company.domain.repository.ParticularStakeholderRepository;
import com.beyond.bycontract.contract.domain.exception.ContractNotfoundException;
import com.beyond.bycontract.contract.domain.exception.ContractStateException;
import com.beyond.bycontract.contract.domain.model.Contract;
import com.beyond.bycontract.contract.domain.model.ContractStatus;
import com.beyond.bycontract.contract.domain.repository.ContractRepository;
import com.beyond.bycontract.deadline.application.dto.DeadlineResponse;
import com.beyond.bycontract.deadline.application.dto.DeadlineSummaryResponse;
import com.beyond.bycontract.deadline.domain.model.Deadline;
import com.beyond.bycontract.deadline.domain.model.DeadlineSource;
import com.beyond.bycontract.deadline.domain.model.DeadlineStatus;
import com.beyond.bycontract.deadline.domain.model.DeadlineType;
import com.beyond.bycontract.deadline.domain.model.DeadlineUrgency;
import com.beyond.bycontract.deadline.domain.repository.DeadlineRepository;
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
import java.util.Collection;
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

	// Champs modifiables ; null = inchangé
	public record DeadlineInput(String title, LocalDate dueDate, LocalDate reminderDate, UUID assigneeId) {}

	private final DeadlineRepository deadlineRepository;
	private final ContractRepository contractRepository;
	private final CompanyRepository companyRepository;
	private final ParticularStakeholderRepository particularStakeholderRepository;
	private final UserRepository userRepository;
	private final Clock clock;

	@Transactional(readOnly = true)
	public List<DeadlineResponse> list(UUID idUser, Collection<DeadlineStatus> statuses, DeadlineType type, UUID contractId, LocalDate from, LocalDate to) {
		Collection<DeadlineStatus> effectiveStatuses = statuses == null || statuses.isEmpty() ? List.of(DeadlineStatus.OPEN) : statuses;
		return toResponses(deadlineRepository.search(idUser, effectiveStatuses, type, contractId, from, to, LIST_LIMIT));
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

		DeadlineSummaryResponse.AmountAtStake amountAtStake = computeAmountAtStake(open, today);

		return new DeadlineSummaryResponse(overdue, urgent, upcoming, open.size(), next, amountAtStake);
	}

	/**
	 * L'argent qui se reconduit : la valeur du contrat, comptée une seule fois par contrat (reconduction et préavis du même
	 * contrat désignent la même somme), au moment de sa première échéance de reconduction ou de préavis encore ouverte.
	 */
	private DeadlineSummaryResponse.AmountAtStake computeAmountAtStake(List<Deadline> open, LocalDate today) {
		Map<UUID, LocalDate> firstDueByContract = new java.util.HashMap<>();
		for (Deadline deadline : open) {
			if (isMoneyBearing(deadline.getType())) {
				firstDueByContract.merge(deadline.getContractId(), deadline.getDueDate(), (a, b) -> a.isBefore(b) ? a : b);
			}
		}
		if (firstDueByContract.isEmpty()) {
			return new DeadlineSummaryResponse.AmountAtStake(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
		}

		BigDecimal overdue = BigDecimal.ZERO;
		BigDecimal urgent = BigDecimal.ZERO;
		BigDecimal upcoming = BigDecimal.ZERO;
		BigDecimal total = BigDecimal.ZERO;
		for (Contract contract : contractRepository.getContractsByIds(firstDueByContract.keySet())) {
			if (contract.getValue() == null) {
				continue;
			}
			total = total.add(contract.getValue());
			switch (DeadlineUrgency.fromDaysLeft(ChronoUnit.DAYS.between(today, firstDueByContract.get(contract.getId())))) {
				case OVERDUE -> overdue = overdue.add(contract.getValue());
				case URGENT -> urgent = urgent.add(contract.getValue());
				case UPCOMING -> upcoming = upcoming.add(contract.getValue());
				case LATER -> {
				}
			}
		}
		return new DeadlineSummaryResponse.AmountAtStake(overdue, urgent, upcoming, total);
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
		return toResponses(List.of(deadlineRepository.save(deadline))).get(0);
	}

	@Transactional
	public DeadlineResponse update(UUID idDeadline, UUID idRequester, DeadlineInput input) {
		Deadline deadline = loadOwnedDeadline(idDeadline, idRequester);
		assertAssigneeIsOwner(input.assigneeId(), deadline.getOwnerId());

		deadline.update(input.title(), input.dueDate(), input.reminderDate(), input.assigneeId(), LocalDate.now(clock), LocalDateTime.now(clock));
		return toResponses(List.of(deadlineRepository.save(deadline))).get(0);
	}

	@Transactional
	public DeadlineResponse complete(UUID idDeadline, UUID idRequester, String note) {
		Deadline deadline = loadOwnedDeadline(idDeadline, idRequester);
		deadline.complete(idRequester, note, LocalDateTime.now(clock));
		return toResponses(List.of(deadlineRepository.save(deadline))).get(0);
	}

	@Transactional
	public DeadlineResponse reopen(UUID idDeadline, UUID idRequester) {
		Deadline deadline = loadOwnedDeadline(idDeadline, idRequester);
		if (deadline.isOpen()) {
			return toResponses(List.of(deadline)).get(0);
		}

		Contract contract = contractRepository.getContractById(deadline.getContractId())
				.orElseThrow(() -> new ContractNotfoundException(deadline.getContractId()));
		if (contract.isArchived() || contract.getContractStatus() == ContractStatus.EXPIRED || contract.getContractStatus() == ContractStatus.TERMINATED) {
			throw new ConflictException("Le contrat est terminé ou archivé : l'échéance ne peut pas être rouverte.");
		}
		if (deadline.isSystem() && deadlineRepository.existsOpenSystemByContractIdAndType(deadline.getContractId(), deadline.getType())) {
			throw new ConflictException("Une échéance de ce type est déjà ouverte pour ce contrat.");
		}

		deadline.reopen(LocalDateTime.now(clock));
		return toResponses(List.of(deadlineRepository.save(deadline))).get(0);
	}

	@Transactional
	public void delete(UUID idDeadline, UUID idRequester) {
		Deadline deadline = loadOwnedDeadline(idDeadline, idRequester);
		if (deadline.getSource() != DeadlineSource.USER) {
			throw new ConflictException("Une échéance générée par le contrat ne peut pas être supprimée.");
		}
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
		Map<UUID, User> users = userIds.isEmpty() ? Map.of() : userRepository.getUsersByIds(userIds).stream()
				.collect(Collectors.toMap(User::getId, Function.identity()));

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
					deadline.getCompletedAt(),
					assignee == null ? null : new DeadlineResponse.AssigneeDto(assignee.getId(), assignee.getFirstName(), assignee.getLastName()),
					daysLeft,
					daysLeft == null ? null : DeadlineUrgency.fromDaysLeft(daysLeft),
					contract != null ? contract.getValue() : null,
					contract != null && deadline.isOpen() && isMoneyBearing(deadline.getType()) ? contract.getValue() : null,
					deadline.getCreatedAt(),
					deadline.getModifiedAt()
			);
		}).toList();
	}
}
