package com.beyond.bycontract.support.infrastructure.repository;

import com.beyond.bycontract.support.domain.model.SupportCategory;
import com.beyond.bycontract.support.infrastructure.entity.SupportMessageEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JpaSupportMessageRepository extends JpaRepository<SupportMessageEntity, UUID> {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT m FROM SupportMessageEntity m WHERE m.id = :id")
	Optional<SupportMessageEntity> findByIdForUpdate(@Param("id") UUID id);

	Optional<SupportMessageEntity> findFirstByUserIdAndCategoryAndMessageAndCreatedAtAfterOrderByCreatedAtDesc(
			UUID userId, SupportCategory category, String message, LocalDateTime since);

	@Query("SELECT m.createdAt FROM SupportMessageEntity m WHERE m.userId = :userId AND m.createdAt > :since ORDER BY m.createdAt")
	List<LocalDateTime> findCreatedAtSince(@Param("userId") UUID userId, @Param("since") LocalDateTime since);

	@Query("""
			SELECT m.id FROM SupportMessageEntity m
			WHERE m.status <> com.beyond.bycontract.support.domain.model.SupportMessageStatus.EMAILED
			  AND m.nextAttemptAt IS NOT NULL AND m.nextAttemptAt <= :now
			ORDER BY m.nextAttemptAt
			""")
	List<UUID> findDueIds(@Param("now") LocalDateTime now, Pageable pageable);

	@Query("""
			SELECT COUNT(m) FROM SupportMessageEntity m
			WHERE m.status = com.beyond.bycontract.support.domain.model.SupportMessageStatus.EMAIL_FAILED AND m.nextAttemptAt IS NULL
			""")
	long countExhausted();
}
