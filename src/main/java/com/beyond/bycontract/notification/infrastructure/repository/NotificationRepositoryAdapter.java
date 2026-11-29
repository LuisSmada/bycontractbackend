package com.beyond.bycontract.notification.infrastructure.repository;

import com.beyond.bycontract.notification.domain.model.Notification;
import com.beyond.bycontract.notification.domain.repository.NotificationRepository;
import com.beyond.bycontract.notification.infrastructure.entity.NotificationEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class NotificationRepositoryAdapter implements NotificationRepository {

	private final JpaNotificationRepository jpaRepository;

	@Override
	public Notification save(Notification notification) {
		NotificationEntity entity = notification.id() == null
				? new NotificationEntity()
				: jpaRepository.findById(notification.id()).orElseGet(NotificationEntity::new);

		entity.setUserId(notification.userId());
		entity.setType(notification.type());
		entity.setTitle(notification.title());
		entity.setMessage(notification.message());
		entity.setContractId(notification.contractId());
		entity.setDeadlineId(notification.deadlineId());
		entity.setReadAt(notification.readAt());
		entity.setCreatedAt(notification.createdAt());
		return toDomain(jpaRepository.save(entity));
	}

	@Override
	public Optional<Notification> findById(UUID id) {
		return jpaRepository.findById(id).map(this::toDomain);
	}

	@Override
	public List<Notification> findByUser(UUID userId, boolean unreadOnly, int limit) {
		PageRequest page = PageRequest.of(0, limit);
		List<NotificationEntity> entities = unreadOnly
				? jpaRepository.findByUserIdAndReadAtIsNullOrderByCreatedAtDesc(userId, page)
				: jpaRepository.findByUserIdOrderByCreatedAtDesc(userId, page);
		return entities.stream().map(this::toDomain).toList();
	}

	@Override
	public long countUnread(UUID userId) {
		return jpaRepository.countByUserIdAndReadAtIsNull(userId);
	}

	@Override
	public int markAllRead(UUID userId, LocalDateTime now) {
		return jpaRepository.markAllRead(userId, now);
	}

	private Notification toDomain(NotificationEntity e) {
		return new Notification(e.getId(), e.getUserId(), e.getType(), e.getTitle(), e.getMessage(),
				e.getContractId(), e.getDeadlineId(), e.getReadAt(), e.getCreatedAt());
	}
}
