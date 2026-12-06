package com.beyond.bycontract.deadline.application.service;

import com.beyond.bycontract.deadline.application.dto.DeadlineEventResponse;
import com.beyond.bycontract.deadline.domain.model.Deadline;
import com.beyond.bycontract.deadline.domain.model.DeadlineEvent;
import com.beyond.bycontract.deadline.domain.model.DeadlineEventType;
import com.beyond.bycontract.deadline.domain.repository.DeadlineEventRepository;
import com.beyond.bycontract.deadline.domain.repository.DeadlineRepository;
import com.beyond.bycontract.shared.exception.ResourceNotFoundException;
import com.beyond.bycontract.shared.utils.AuthorizationUtils;
import com.beyond.bycontract.user.domain.model.User;
import com.beyond.bycontract.user.domain.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Journal de traitement d'une échéance : qui a fait quoi et quand. Il documente ce qui a été fait dans l'application ;
 * il ne prouve ni l'envoi ni la réception d'un courrier.
 */
@Service
@RequiredArgsConstructor
public class DeadlineEventService {

	private final DeadlineEventRepository eventRepository;
	private final DeadlineRepository deadlineRepository;
	private final UserRepository userRepository;
	private final Clock clock;

	/** @param actorId null pour une action du système */
	@Transactional
	public void record(UUID deadlineId, UUID actorId, DeadlineEventType type, String detail) {
		LocalDateTime at = LocalDateTime.now(clock).truncatedTo(ChronoUnit.MICROS);
		// Ordre strict : un événement est toujours postérieur au précédent de la même échéance, même enregistré dans la même microseconde
		LocalDateTime last = eventRepository.findLastByDeadlineId(deadlineId).map(DeadlineEvent::getAt).orElse(null);
		if (last != null && !at.isAfter(last)) {
			at = last.plus(1, ChronoUnit.MICROS);
		}
		eventRepository.save(DeadlineEvent.of(deadlineId, at, actorId, type, detail));
	}

	@Transactional(readOnly = true)
	public List<DeadlineEventResponse> list(UUID idDeadline, UUID idRequester) {
		Deadline deadline = deadlineRepository.findById(idDeadline)
				.orElseThrow(() -> new ResourceNotFoundException("Échéance introuvable : " + idDeadline));
		AuthorizationUtils.verifyOwnership(deadline.getOwnerId(), idRequester);

		List<DeadlineEvent> events = eventRepository.findByDeadlineId(idDeadline);
		Set<UUID> actorIds = events.stream().map(DeadlineEvent::getActorId).filter(Objects::nonNull).collect(Collectors.toSet());
		Map<UUID, User> actors = actorIds.isEmpty() ? Map.of() : userRepository.getUsersByIds(actorIds).stream()
				.collect(Collectors.toMap(User::getId, Function.identity()));

		return events.stream().map(event -> {
			User actor = event.getActorId() == null ? null : actors.get(event.getActorId());
			return new DeadlineEventResponse(
					event.getId(),
					event.getAt(),
					actor == null ? null : new DeadlineEventResponse.ActorDto(actor.getId(), actor.getFirstName(), actor.getLastName()),
					event.getType(),
					event.getDetail()
			);
		}).toList();
	}
}
