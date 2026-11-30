package com.beyond.bycontract.privacy.infrastructure.entity;

import com.beyond.bycontract.privacy.domain.model.PrivacyAuditAction;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "privacy_audit_log", indexes = {
		@Index(name = "idx_privacy_audit_user", columnList = "user_ref"),
		@Index(name = "idx_privacy_audit_created", columnList = "created_at")
})
@Getter
@Setter
public class PrivacyAuditLogEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	@Column(name = "id")
	private UUID id;

	// Pas de clé étrangère : la trace reste après la suppression du compte
	@Column(name = "user_ref", nullable = false)
	private UUID userRef;

	@Enumerated(EnumType.STRING)
	@Column(name = "action", nullable = false, length = 30)
	private PrivacyAuditAction action;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;
}
