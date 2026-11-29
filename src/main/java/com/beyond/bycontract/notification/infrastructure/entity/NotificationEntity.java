package com.beyond.bycontract.notification.infrastructure.entity;

import com.beyond.bycontract.notification.domain.model.NotificationType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "notifications", indexes = {
		@Index(name = "idx_notifications_user_created", columnList = "user_id, created_at")
})
@Getter
@Setter
public class NotificationEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	@Column(name = "id")
	private UUID id;

	@Column(name = "user_id", nullable = false)
	private UUID userId;

	@Enumerated(EnumType.STRING)
	@Column(name = "type", nullable = false, length = 30)
	private NotificationType type;

	@Column(name = "title", nullable = false, length = 200)
	private String title;

	@Column(name = "message", nullable = false, length = 1000)
	private String message;

	@Column(name = "contract_id")
	private UUID contractId;

	@Column(name = "deadline_id")
	private UUID deadlineId;

	@Column(name = "read_at")
	private LocalDateTime readAt;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;
}
