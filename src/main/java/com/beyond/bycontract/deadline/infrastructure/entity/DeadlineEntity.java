package com.beyond.bycontract.deadline.infrastructure.entity;

import com.beyond.bycontract.deadline.domain.model.DeadlineOutcome;
import com.beyond.bycontract.deadline.domain.model.DeadlineSource;
import com.beyond.bycontract.deadline.domain.model.DeadlineStatus;
import com.beyond.bycontract.deadline.domain.model.DeadlineType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "deadlines", indexes = {
		@Index(name = "idx_deadlines_contract", columnList = "contract_id"),
		@Index(name = "idx_deadlines_owner_status_due", columnList = "owner_id, status, due_date")
})
@Getter
@Setter
public class DeadlineEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	@Column(name = "id")
	private UUID id;

	@Column(name = "contract_id", nullable = false)
	private UUID contractId;

	@Column(name = "owner_id", nullable = false)
	private UUID ownerId;

	@Column(name = "title", nullable = false, length = 200)
	private String title;

	@Enumerated(EnumType.STRING)
	@Column(name = "type", nullable = false, length = 30)
	private DeadlineType type;

	@Enumerated(EnumType.STRING)
	@Column(name = "source", nullable = false, length = 10)
	private DeadlineSource source;

	@Column(name = "due_date", nullable = false)
	private LocalDate dueDate;

	@Column(name = "reminder_date")
	private LocalDate reminderDate;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 20)
	private DeadlineStatus status;

	@Column(name = "completed_at")
	private LocalDateTime completedAt;

	@Column(name = "completed_by")
	private UUID completedBy;

	@Enumerated(EnumType.STRING)
	@Column(name = "outcome", length = 30)
	private DeadlineOutcome outcome;

	@Column(name = "completion_note", length = 500)
	private String completionNote;

	@Column(name = "closed_by_letter_id")
	private UUID closedByLetterId;

	@Column(name = "assignee_id")
	private UUID assigneeId;

	@Column(name = "created_at")
	private LocalDateTime createdAt;

	@Column(name = "modified_at")
	private LocalDateTime modifiedAt;
}
