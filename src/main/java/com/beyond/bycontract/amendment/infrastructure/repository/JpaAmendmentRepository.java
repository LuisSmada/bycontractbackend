package com.beyond.bycontract.amendment.infrastructure.repository;

import com.beyond.bycontract.amendment.domain.model.AmendmentStatus;
import com.beyond.bycontract.amendment.infrastructure.entity.AmendmentEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JpaAmendmentRepository extends JpaRepository<AmendmentEntity, UUID> {

	List<AmendmentEntity> findByContractIdOrderByNumberDesc(UUID contractId);

	Optional<AmendmentEntity> findFirstByContractIdAndStatusNot(UUID contractId, AmendmentStatus status);

	long countByContractIdAndStatus(UUID contractId, AmendmentStatus status);

	@Query("SELECT COALESCE(MAX(a.number), 0) FROM AmendmentEntity a WHERE a.contractId = :contractId")
	int maxNumber(@Param("contractId") UUID contractId);

	@Query("SELECT a FROM AmendmentEntity a WHERE a.status = :status AND (a.effectiveDate IS NULL OR a.effectiveDate <= :today) ORDER BY a.contractId, a.number")
	List<AmendmentEntity> findDue(@Param("status") AmendmentStatus status, @Param("today") LocalDate today);

	@Query("SELECT a.contractId, COUNT(a) FROM AmendmentEntity a WHERE a.contractId IN :ids AND a.status = :status GROUP BY a.contractId")
	List<Object[]> countByContractIds(@Param("ids") Collection<UUID> ids, @Param("status") AmendmentStatus status);

	@Query("SELECT a.contractId, a.id FROM AmendmentEntity a WHERE a.contractId IN :ids AND a.status <> :status")
	List<Object[]> findOpenIds(@Param("ids") Collection<UUID> ids, @Param("status") AmendmentStatus status);

	@Query("SELECT a FROM AmendmentEntity a WHERE a.ownerId = :owner AND a.status = :status AND a.appliedAt >= :from AND a.appliedAt < :to")
	List<AmendmentEntity> findAppliedBetween(@Param("owner") UUID owner, @Param("status") AmendmentStatus status,
											 @Param("from") java.time.LocalDateTime from, @Param("to") java.time.LocalDateTime to);

	void deleteByContractId(UUID contractId);

	List<AmendmentEntity> findByDeadlineIdInOrderByCreatedAtDesc(Collection<UUID> deadlineIds);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("UPDATE AmendmentEntity a SET a.deadlineId = NULL WHERE a.deadlineId = :deadlineId")
	void detachFromDeadline(@Param("deadlineId") UUID deadlineId);
}
