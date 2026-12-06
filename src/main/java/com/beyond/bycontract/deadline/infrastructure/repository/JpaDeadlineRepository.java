package com.beyond.bycontract.deadline.infrastructure.repository;

import com.beyond.bycontract.deadline.domain.model.DeadlineSource;
import com.beyond.bycontract.deadline.domain.model.DeadlineStatus;
import com.beyond.bycontract.deadline.domain.model.DeadlineType;
import com.beyond.bycontract.deadline.infrastructure.entity.DeadlineEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface JpaDeadlineRepository extends JpaRepository<DeadlineEntity, UUID>, JpaSpecificationExecutor<DeadlineEntity> {

	List<DeadlineEntity> findByContractIdOrderByDueDateAscCreatedAtAsc(UUID contractId);

	List<DeadlineEntity> findByContractIdAndStatusAndSource(UUID contractId, DeadlineStatus status, DeadlineSource source);

	boolean existsByContractIdAndTypeAndStatusAndSource(UUID contractId, DeadlineType type, DeadlineStatus status, DeadlineSource source);

	@Query("""
			SELECT d FROM DeadlineEntity d
			WHERE d.ownerId = :owner AND d.status = com.beyond.bycontract.deadline.domain.model.DeadlineStatus.OPEN
			  AND d.contractId IN (SELECT c.id FROM ContractEntity c WHERE c.archived = false)
			ORDER BY d.dueDate ASC
			""")
	List<DeadlineEntity> findOpenOfActiveContractsByOwner(@Param("owner") UUID owner);

	@Query("""
			SELECT d FROM DeadlineEntity d
			WHERE d.status = com.beyond.bycontract.deadline.domain.model.DeadlineStatus.OPEN
			  AND d.contractId IN (SELECT c.id FROM ContractEntity c WHERE c.archived = false)
			""")
	List<DeadlineEntity> findAllOpenOfActiveContracts();

	@Query("""
			SELECT c.id FROM ContractEntity c
			WHERE c.archived = false
			  AND c.contractStatus IN (com.beyond.bycontract.contract.domain.model.ContractStatus.SIGNED, com.beyond.bycontract.contract.domain.model.ContractStatus.ACTIVE)
			  AND c.expirationDate IS NOT NULL
			  AND NOT EXISTS (SELECT 1 FROM DeadlineEntity d WHERE d.contractId = c.id AND d.source = com.beyond.bycontract.deadline.domain.model.DeadlineSource.SYSTEM)
			""")
	List<UUID> findSignedContractIdsWithoutSystemDeadline();

	@Modifying
	@Query("DELETE FROM DeadlineEntity d WHERE d.contractId = :contractId")
	void deleteAllByContractId(@Param("contractId") UUID contractId);

	@Modifying
	@Query(value = "DELETE FROM deadline_reminder_log WHERE deadline_id IN (SELECT id FROM deadlines WHERE contract_id = :contractId)", nativeQuery = true)
	void deleteReminderLogsByContractId(@Param("contractId") UUID contractId);

	@Modifying
	@Query(value = "DELETE FROM deadline_events WHERE deadline_id IN (SELECT id FROM deadlines WHERE contract_id = :contractId)", nativeQuery = true)
	void deleteEventsByContractId(@Param("contractId") UUID contractId);

	@Modifying
	@Query(value = "DELETE FROM deadline_events WHERE deadline_id = :deadlineId", nativeQuery = true)
	void deleteEventsByDeadlineId(@Param("deadlineId") UUID deadlineId);

	@Query("""
			SELECT d FROM DeadlineEntity d
			WHERE d.ownerId = :owner AND d.status = com.beyond.bycontract.deadline.domain.model.DeadlineStatus.DONE
			  AND d.completedAt >= :from AND d.completedAt < :to
			""")
	List<DeadlineEntity> findDoneBetween(@Param("owner") UUID owner, @Param("from") java.time.LocalDateTime from, @Param("to") java.time.LocalDateTime to);
}
