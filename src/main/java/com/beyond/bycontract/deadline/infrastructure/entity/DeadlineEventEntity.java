package com.beyond.bycontract.deadline.infrastructure.entity;

import com.beyond.bycontract.deadline.domain.model.DeadlineEventType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "deadline_events", indexes = {
		@Index(name = "idx_deadline_events_deadline", columnList = "deadline_id, occurred_at")
})
@Getter
@Setter
public class DeadlineEventEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	@Column(name = "id")
	private UUID id;

	@Column(name = "deadline_id", nullable = false)
	private UUID deadlineId;

	@Column(name = "occurred_at", nullable = false)
	private LocalDateTime at;

	@Column(name = "actor_id")
	private UUID actorId;

	@Enumerated(EnumType.STRING)
	@Column(name = "type", nullable = false, length = 30)
	private DeadlineEventType type;

	@Column(name = "detail", length = 500)
	private String detail;
}
