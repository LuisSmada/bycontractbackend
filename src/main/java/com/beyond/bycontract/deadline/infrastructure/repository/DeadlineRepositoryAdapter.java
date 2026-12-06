package com.beyond.bycontract.deadline.infrastructure.repository;

import com.beyond.bycontract.contract.infrastructure.entity.ContractEntity;
import com.beyond.bycontract.deadline.domain.model.Deadline;
import com.beyond.bycontract.deadline.domain.model.DeadlineSource;
import com.beyond.bycontract.deadline.domain.model.DeadlineStatus;
import com.beyond.bycontract.deadline.domain.model.DeadlineType;
import com.beyond.bycontract.deadline.domain.repository.DeadlineRepository;
import com.beyond.bycontract.deadline.infrastructure.entity.DeadlineEntity;
import com.beyond.bycontract.shared.exception.ResourceNotFoundException;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class DeadlineRepositoryAdapter implements DeadlineRepository {

	private final JpaDeadlineRepository jpaRepository;

	@Override
	public Deadline save(Deadline deadline) {
		DeadlineEntity entity = deadline.getId() == null
				? new DeadlineEntity()
				: jpaRepository.findById(deadline.getId())
				.orElseThrow(() -> new ResourceNotFoundException("Échéance introuvable : " + deadline.getId()));

		entity.setContractId(deadline.getContractId());
		entity.setOwnerId(deadline.getOwnerId());
		entity.setTitle(deadline.getTitle());
		entity.setType(deadline.getType());
		entity.setSource(deadline.getSource());
		entity.setDueDate(deadline.getDueDate());
		entity.setReminderDate(deadline.getReminderDate());
		entity.setStatus(deadline.getStatus());
		entity.setCompletedAt(deadline.getCompletedAt());
		entity.setCompletedBy(deadline.getCompletedBy());
		entity.setOutcome(deadline.getOutcome());
		entity.setCompletionNote(deadline.getCompletionNote());
		entity.setClosedByLetterId(deadline.getClosedByLetterId());
		entity.setAssigneeId(deadline.getAssigneeId());
		entity.setCreatedAt(deadline.getCreatedAt());
		entity.setModifiedAt(deadline.getModifiedAt());

		return toDomain(jpaRepository.save(entity));
	}

	@Override
	public Optional<Deadline> findById(UUID id) {
		return jpaRepository.findById(id).map(this::toDomain);
	}

	@Override
	public List<Deadline> findByContractId(UUID contractId) {
		return jpaRepository.findByContractIdOrderByDueDateAscCreatedAtAsc(contractId).stream().map(this::toDomain).toList();
	}

	@Override
	public List<Deadline> findOpenSystemByContractId(UUID contractId) {
		return jpaRepository.findByContractIdAndStatusAndSource(contractId, DeadlineStatus.OPEN, DeadlineSource.SYSTEM).stream().map(this::toDomain).toList();
	}

	@Override
	public boolean existsOpenSystemByContractIdAndType(UUID contractId, DeadlineType type) {
		return jpaRepository.existsByContractIdAndTypeAndStatusAndSource(contractId, type, DeadlineStatus.OPEN, DeadlineSource.SYSTEM);
	}

	@Override
	public List<Deadline> search(UUID ownerId, Collection<DeadlineStatus> statuses, DeadlineType type, UUID contractId, LocalDate from, LocalDate to,
								 boolean includeArchivedContracts, boolean mostRecentlyClosedFirst, int limit) {
		Specification<DeadlineEntity> spec = (root, query, cb) -> {
			List<Predicate> predicates = new ArrayList<>();
			predicates.add(cb.equal(root.get("ownerId"), ownerId));
			predicates.add(root.get("status").in(statuses));
			if (type != null) {
				predicates.add(cb.equal(root.get("type"), type));
			}
			if (contractId != null) {
				predicates.add(cb.equal(root.get("contractId"), contractId));
			}
			if (from != null) {
				predicates.add(cb.greaterThanOrEqualTo(root.get("dueDate"), from));
			}
			if (to != null) {
				predicates.add(cb.lessThanOrEqualTo(root.get("dueDate"), to));
			}
			if (!includeArchivedContracts) {
				Subquery<UUID> activeContracts = query.subquery(UUID.class);
				Root<ContractEntity> contract = activeContracts.from(ContractEntity.class);
				activeContracts.select(contract.get("id")).where(cb.isFalse(contract.get("archived")));
				predicates.add(root.get("contractId").in(activeContracts));
			}
			return cb.and(predicates.toArray(new Predicate[0]));
		};

		Sort sort = mostRecentlyClosedFirst
				? Sort.by("completedAt").descending().and(Sort.by("dueDate").ascending())
				: Sort.by("dueDate").ascending().and(Sort.by("createdAt").ascending());
		return jpaRepository.findAll(spec, PageRequest.of(0, limit, sort)).stream().map(this::toDomain).toList();
	}

	@Override
	public List<Deadline> findOpenOfActiveContractsByOwner(UUID ownerId) {
		return jpaRepository.findOpenOfActiveContractsByOwner(ownerId).stream().map(this::toDomain).toList();
	}

	@Override
	public List<Deadline> findAllOpenOfActiveContracts() {
		return jpaRepository.findAllOpenOfActiveContracts().stream().map(this::toDomain).toList();
	}

	@Override
	public List<UUID> findSignedContractIdsWithoutSystemDeadline() {
		return jpaRepository.findSignedContractIdsWithoutSystemDeadline();
	}

	@Override
	public List<Deadline> findDoneBetween(UUID ownerId, java.time.LocalDateTime from, java.time.LocalDateTime to) {
		return jpaRepository.findDoneBetween(ownerId, from, to).stream().map(this::toDomain).toList();
	}

	@Override
	public void deleteById(UUID id) {
		jpaRepository.deleteEventsByDeadlineId(id);
		jpaRepository.deleteById(id);
	}

	@Override
	public void deleteByContractId(UUID contractId) {
		jpaRepository.deleteReminderLogsByContractId(contractId);
		jpaRepository.deleteEventsByContractId(contractId);
		jpaRepository.deleteAllByContractId(contractId);
	}

	private Deadline toDomain(DeadlineEntity entity) {
		return new Deadline(
				entity.getId(),
				entity.getContractId(),
				entity.getOwnerId(),
				entity.getTitle(),
				entity.getType(),
				entity.getSource(),
				entity.getDueDate(),
				entity.getReminderDate(),
				entity.getStatus(),
				entity.getCompletedAt(),
				entity.getCompletedBy(),
				entity.getOutcome(),
				entity.getCompletionNote(),
				entity.getClosedByLetterId(),
				entity.getAssigneeId(),
				entity.getCreatedAt(),
				entity.getModifiedAt()
		);
	}
}
