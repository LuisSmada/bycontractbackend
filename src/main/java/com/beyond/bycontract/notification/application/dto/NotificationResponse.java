package com.beyond.bycontract.notification.application.dto;

import com.beyond.bycontract.notification.domain.model.Notification;
import com.beyond.bycontract.notification.domain.model.NotificationType;

import java.time.LocalDateTime;
import java.util.UUID;

public record NotificationResponse(
		UUID id,
		NotificationType type,
		String title,
		String message,
		UUID contractId,
		UUID deadlineId,
		// Null tant que la notification n'est pas lue
		LocalDateTime readAt,
		LocalDateTime createdAt
) {
	public static NotificationResponse from(Notification n) {
		return new NotificationResponse(n.id(), n.type(), n.title(), n.message(), n.contractId(), n.deadlineId(), n.readAt(), n.createdAt());
	}
}
