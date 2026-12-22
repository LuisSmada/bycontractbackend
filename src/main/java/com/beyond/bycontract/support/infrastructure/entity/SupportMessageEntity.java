package com.beyond.bycontract.support.infrastructure.entity;

import com.beyond.bycontract.support.domain.model.SupportCategory;
import com.beyond.bycontract.support.domain.model.SupportMessageStatus;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "support_messages", indexes = {
		@Index(name = "idx_support_messages_user_created", columnList = "user_id, created_at"),
		@Index(name = "idx_support_messages_next_attempt", columnList = "status, next_attempt_at")
})
@Getter
@Setter
public class SupportMessageEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	@Column(name = "id")
	private UUID id;

	@Column(name = "user_id", nullable = false)
	private UUID userId;

	@Enumerated(EnumType.STRING)
	@Column(name = "category", nullable = false, length = 20)
	private SupportCategory category;

	@Column(name = "message", nullable = false, length = 2000)
	private String message;

	@Column(name = "page_path", length = 200)
	private String pagePath;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 20)
	private SupportMessageStatus status;

	@Column(name = "email_attempts", nullable = false)
	private int emailAttempts;

	@Column(name = "next_attempt_at")
	private LocalDateTime nextAttemptAt;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	@Column(name = "emailed_at")
	private LocalDateTime emailedAt;
}
