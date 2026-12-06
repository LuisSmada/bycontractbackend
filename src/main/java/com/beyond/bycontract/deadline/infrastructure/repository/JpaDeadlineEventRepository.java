package com.beyond.bycontract.deadline.infrastructure.repository;

import com.beyond.bycontract.deadline.infrastructure.entity.DeadlineEventEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface JpaDeadlineEventRepository extends JpaRepository<DeadlineEventEntity, UUID> {

	List<DeadlineEventEntity> findByDeadlineIdOrderByAtAscIdAsc(UUID deadlineId);

	java.util.Optional<DeadlineEventEntity> findFirstByDeadlineIdOrderByAtDesc(UUID deadlineId);
}
