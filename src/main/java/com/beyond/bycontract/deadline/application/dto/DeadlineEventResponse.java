package com.beyond.bycontract.deadline.application.dto;

import com.beyond.bycontract.deadline.domain.model.DeadlineEventType;

import java.time.LocalDateTime;
import java.util.UUID;

public record DeadlineEventResponse(
		UUID id,
		LocalDateTime at,
		// Null si l'événement vient du système (génération, rappel, reconduction, contrat terminé...)
		ActorDto actor,
		DeadlineEventType type,
		String detail
) {
	public record ActorDto(UUID id, String firstName, String lastName) {}
}
