package com.beyond.bycontract.notification.domain.model;

import java.time.LocalDateTime;
import java.util.UUID;

public record Notification(
		UUID id,
		UUID userId,
		NotificationType type,
		String title,
		String message,
		UUID contractId,
		UUID deadlineId,
		LocalDateTime readAt,
		LocalDateTime createdAt
) {
	public boolean isRead() {
		return readAt != null;
	}

	public Notification markRead(LocalDateTime now) {
		return isRead() ? this : new Notification(id, userId, type, title, message, contractId, deadlineId, now, createdAt);
	}
}
