package com.beyond.bycontract.letter.infrastructure.repository;

import com.beyond.bycontract.letter.infrastructure.entity.LetterEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface JpaLetterRepository extends JpaRepository<LetterEntity, UUID> {

	List<LetterEntity> findByContractIdOrderByCreatedAtDesc(UUID contractId);

	List<LetterEntity> findByDeadlineIdInOrderByCreatedAtDesc(Collection<UUID> deadlineIds);

	void deleteByContractId(UUID contractId);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("UPDATE LetterEntity l SET l.deadlineId = NULL WHERE l.deadlineId = :deadlineId")
	void detachFromDeadline(@Param("deadlineId") UUID deadlineId);
}
