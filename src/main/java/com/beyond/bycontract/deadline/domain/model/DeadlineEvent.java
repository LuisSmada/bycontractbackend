package com.beyond.bycontract.deadline.domain.model;

import lombok.AllArgsConstructor;
import lombok.Getter;

import java.time.LocalDateTime;
import java.util.UUID;

@Getter
@AllArgsConstructor
public class DeadlineEvent {

	public static final int MAX_DETAIL_LENGTH = 500;

	private UUID id;
	private UUID deadlineId;
	private LocalDateTime at;
	// Null si l'événement vient du système
	private UUID actorId;
	private DeadlineEventType type;
	private String detail;

	public static DeadlineEvent of(UUID deadlineId, LocalDateTime at, UUID actorId, DeadlineEventType type, String detail) {
		String clean = detail == null ? null : detail.length() <= MAX_DETAIL_LENGTH ? detail : detail.substring(0, MAX_DETAIL_LENGTH - 1) + "…";
		return new DeadlineEvent(null, deadlineId, at, actorId, type, clean);
	}
}
