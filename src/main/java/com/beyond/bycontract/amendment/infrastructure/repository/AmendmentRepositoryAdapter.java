package com.beyond.bycontract.amendment.infrastructure.repository;

import com.beyond.bycontract.amendment.domain.model.Amendment;
import com.beyond.bycontract.amendment.domain.model.AmendmentStatus;
import com.beyond.bycontract.amendment.domain.repository.AmendmentRepository;
import com.beyond.bycontract.amendment.infrastructure.entity.AmendmentEntity;
import com.beyond.bycontract.contract.domain.model.ContractTerms;
import com.beyond.bycontract.shared.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class AmendmentRepositoryAdapter implements AmendmentRepository {

	private final JpaAmendmentRepository jpaRepository;

	@Override
	public Amendment save(Amendment amendment) {
		AmendmentEntity entity = amendment.getId() == null
				? new AmendmentEntity()
				: jpaRepository.findById(amendment.getId()).orElseThrow(() -> new ResourceNotFoundException("Avenant introuvable : " + amendment.getId()));

		entity.setContractId(amendment.getContractId());
		entity.setDeadlineId(amendment.getDeadlineId());
		entity.setOwnerId(amendment.getOwnerId());
		entity.setNumber(amendment.getNumber());
		entity.setTitle(amendment.getTitle());
		entity.setStatus(amendment.getStatus());
		entity.setSummary(amendment.getSummary());
		entity.setEffectiveDate(amendment.getEffectiveDate());
		entity.setNewExpirationDate(amendment.getChanges().expirationDate());
		entity.setNewValue(amendment.getChanges().value());
		entity.setNewNoticePeriodDays(amendment.getChanges().noticePeriodDays());
		entity.setNewAutoRenew(amendment.getChanges().autoRenew());
		entity.setNewRenewalPeriodMonths(amendment.getChanges().renewalPeriodMonths());
		entity.setBody(amendment.getBody());
		entity.setPlainText(amendment.getPlainText());
		entity.setAppliedChanges(amendment.getAppliedChanges());
		entity.setSignedAt(amendment.getSignedAt());
		entity.setSignedPdfKey(amendment.getSignedPdfKey());
		entity.setAppliedAt(amendment.getAppliedAt());
		entity.setCreatedAt(amendment.getCreatedAt());
		entity.setModifiedAt(amendment.getModifiedAt());

		return toDomain(jpaRepository.save(entity));
	}

	@Override
	public Optional<Amendment> findById(UUID id) {
		return jpaRepository.findById(id).map(this::toDomain);
	}

	@Override
	public List<Amendment> findByContractId(UUID contractId) {
		return jpaRepository.findByContractIdOrderByNumberDesc(contractId).stream().map(this::toDomain).toList();
	}

	@Override
	public Optional<Amendment> findOpenByContractId(UUID contractId) {
		return jpaRepository.findFirstByContractIdAndStatusNot(contractId, AmendmentStatus.APPLIED).map(this::toDomain);
	}

	@Override
	public int nextNumber(UUID contractId) {
		return jpaRepository.maxNumber(contractId) + 1;
	}

	@Override
	public long countAppliedByContractId(UUID contractId) {
		return jpaRepository.countByContractIdAndStatus(contractId, AmendmentStatus.APPLIED);
	}

	@Override
	public Map<UUID, Long> countAppliedByContractIds(Collection<UUID> contractIds) {
		if (contractIds.isEmpty()) {
			return Map.of();
		}
		Map<UUID, Long> counts = new HashMap<>();
		for (Object[] row : jpaRepository.countByContractIds(contractIds, AmendmentStatus.APPLIED)) {
			counts.put((UUID) row[0], (Long) row[1]);
		}
		return counts;
	}

	@Override
	public Map<UUID, UUID> findOpenIdsByContractIds(Collection<UUID> contractIds) {
		if (contractIds.isEmpty()) {
			return Map.of();
		}
		Map<UUID, UUID> open = new HashMap<>();
		for (Object[] row : jpaRepository.findOpenIds(contractIds, AmendmentStatus.APPLIED)) {
			open.put((UUID) row[0], (UUID) row[1]);
		}
		return open;
	}

	@Override
	public List<Amendment> findDue(LocalDate today) {
		return jpaRepository.findDue(AmendmentStatus.SIGNED, today).stream().map(this::toDomain).toList();
	}

	@Override
	public List<Amendment> findAppliedBetween(UUID ownerId, java.time.LocalDateTime from, java.time.LocalDateTime to) {
		return jpaRepository.findAppliedBetween(ownerId, AmendmentStatus.APPLIED, from, to).stream().map(this::toDomain).toList();
	}

	@Override
	public void deleteById(UUID id) {
		jpaRepository.deleteById(id);
	}

	@Override
	public void deleteByContractId(UUID contractId) {
		jpaRepository.deleteByContractId(contractId);
	}

	@Override
	public Map<UUID, Amendment> findLatestByDeadlineIds(Collection<UUID> deadlineIds) {
		if (deadlineIds.isEmpty()) {
			return Map.of();
		}
		Map<UUID, Amendment> latest = new HashMap<>();
		// Plus récents d'abord : le premier rencontré pour une échéance est le dernier créé
		for (AmendmentEntity entity : jpaRepository.findByDeadlineIdInOrderByCreatedAtDesc(deadlineIds)) {
			latest.putIfAbsent(entity.getDeadlineId(), toDomain(entity));
		}
		return latest;
	}

	@Override
	public void detachFromDeadline(UUID deadlineId) {
		jpaRepository.detachFromDeadline(deadlineId);
	}

	private Amendment toDomain(AmendmentEntity entity) {
		return new Amendment(
				entity.getId(),
				entity.getContractId(),
				entity.getDeadlineId(),
				entity.getOwnerId(),
				entity.getNumber(),
				entity.getTitle(),
				entity.getStatus(),
				entity.getSummary(),
				entity.getEffectiveDate(),
				new ContractTerms(entity.getNewExpirationDate(), entity.getNewValue(), entity.getNewNoticePeriodDays(),
						entity.getNewAutoRenew(), entity.getNewRenewalPeriodMonths()),
				entity.getBody(),
				entity.getPlainText(),
				entity.getAppliedChanges(),
				entity.getSignedAt(),
				entity.getSignedPdfKey(),
				entity.getAppliedAt(),
				entity.getCreatedAt(),
				entity.getModifiedAt()
		);
	}
}
