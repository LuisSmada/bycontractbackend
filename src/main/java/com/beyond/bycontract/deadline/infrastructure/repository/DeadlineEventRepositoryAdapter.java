package com.beyond.bycontract.deadline.infrastructure.repository;

import com.beyond.bycontract.deadline.domain.model.DeadlineEvent;
import com.beyond.bycontract.deadline.domain.repository.DeadlineEventRepository;
import com.beyond.bycontract.deadline.infrastructure.entity.DeadlineEventEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class DeadlineEventRepositoryAdapter implements DeadlineEventRepository {

	private final JpaDeadlineEventRepository jpaRepository;

	@Override
	public DeadlineEvent save(DeadlineEvent event) {
		DeadlineEventEntity entity = new DeadlineEventEntity();
		entity.setDeadlineId(event.getDeadlineId());
		entity.setAt(event.getAt());
		entity.setActorId(event.getActorId());
		entity.setType(event.getType());
		entity.setDetail(event.getDetail());
		return toDomain(jpaRepository.save(entity));
	}

	@Override
	public List<DeadlineEvent> findByDeadlineId(UUID deadlineId) {
		return jpaRepository.findByDeadlineIdOrderByAtAscIdAsc(deadlineId).stream().map(this::toDomain).toList();
	}

	@Override
	public java.util.Optional<DeadlineEvent> findLastByDeadlineId(UUID deadlineId) {
		return jpaRepository.findFirstByDeadlineIdOrderByAtDesc(deadlineId).map(this::toDomain);
	}

	private DeadlineEvent toDomain(DeadlineEventEntity entity) {
		return new DeadlineEvent(entity.getId(), entity.getDeadlineId(), entity.getAt(), entity.getActorId(), entity.getType(), entity.getDetail());
	}
}
