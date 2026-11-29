package com.beyond.bycontract.notification.application.service;

import com.beyond.bycontract.notification.application.dto.NotificationResponse;
import com.beyond.bycontract.notification.domain.model.Notification;
import com.beyond.bycontract.notification.domain.model.NotificationType;
import com.beyond.bycontract.notification.domain.repository.NotificationRepository;
import com.beyond.bycontract.shared.exception.ResourceNotFoundException;
import com.beyond.bycontract.shared.utils.AuthorizationUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class NotificationService {

	private static final int DEFAULT_LIMIT = 50;
	private static final int MAX_LIMIT = 200;

	private final NotificationRepository repository;
	private final Clock clock;

	@Transactional
	public void notify(UUID userId, NotificationType type, String title, String message, UUID contractId, UUID deadlineId) {
		repository.save(new Notification(null, userId, type, cut(title, 200), cut(message, 1000), contractId, deadlineId, null, LocalDateTime.now(clock)));
	}

	@Transactional(readOnly = true)
	public List<NotificationResponse> list(UUID userId, boolean unreadOnly, Integer limit) {
		int effectiveLimit = limit == null ? DEFAULT_LIMIT : Math.max(1, Math.min(limit, MAX_LIMIT));
		return repository.findByUser(userId, unreadOnly, effectiveLimit).stream().map(NotificationResponse::from).toList();
	}

	@Transactional(readOnly = true)
	public long unreadCount(UUID userId) {
		return repository.countUnread(userId);
	}

	@Transactional
	public void markRead(UUID id, UUID userId) {
		Notification notification = repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Notification introuvable : " + id));
		AuthorizationUtils.verifyOwnership(notification.userId(), userId);
		if (!notification.isRead()) {
			repository.save(notification.markRead(LocalDateTime.now(clock)));
		}
	}

	@Transactional
	public void markAllRead(UUID userId) {
		repository.markAllRead(userId, LocalDateTime.now(clock));
	}

	private static String cut(String text, int max) {
		return text.length() <= max ? text : text.substring(0, max - 1) + "…";
	}
}
