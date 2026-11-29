package com.beyond.bycontract.notification.domain.repository;

import com.beyond.bycontract.notification.domain.model.Notification;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface NotificationRepository {

	Notification save(Notification notification);

	Optional<Notification> findById(UUID id);

	// Les plus récentes d'abord
	List<Notification> findByUser(UUID userId, boolean unreadOnly, int limit);

	long countUnread(UUID userId);

	int markAllRead(UUID userId, LocalDateTime now);
}
