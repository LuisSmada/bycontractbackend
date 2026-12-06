package com.beyond.bycontract.deadline.presentation;

import com.beyond.bycontract.deadline.application.dto.DeadlineEventResponse;
import com.beyond.bycontract.deadline.application.dto.DeadlineImpactResponse;
import com.beyond.bycontract.deadline.application.dto.DeadlineResponse;
import com.beyond.bycontract.deadline.application.dto.DeadlineSummaryResponse;
import com.beyond.bycontract.deadline.application.service.DeadlineEventService;
import com.beyond.bycontract.deadline.application.service.DeadlineImpactService;
import com.beyond.bycontract.deadline.application.service.DeadlineService;
import com.beyond.bycontract.deadline.application.service.DeadlineService.DeadlineInput;
import com.beyond.bycontract.deadline.domain.model.DeadlineStatus;
import com.beyond.bycontract.deadline.domain.model.DeadlineType;
import com.beyond.bycontract.deadline.domain.model.DeadlineUrgency;
import com.beyond.bycontract.deadline.presentation.dto.CompleteDeadlineRequest;
import com.beyond.bycontract.deadline.presentation.dto.CreateDeadlineRequest;
import com.beyond.bycontract.deadline.presentation.dto.UpdateDeadlineRequest;
import com.beyond.bycontract.shared.utils.CustomUserDetails;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class DeadlineController {

	private final DeadlineService service;
	private final DeadlineEventService eventService;
	private final DeadlineImpactService impactService;

	// status : liste séparée par des virgules, ou ALL pour tous (défaut OPEN)
	@GetMapping("/deadlines")
	public List<DeadlineResponse> list(
			@RequestParam(required = false) List<String> status,
			@RequestParam(required = false) DeadlineType type,
			@RequestParam(required = false) DeadlineUrgency urgency,
			@RequestParam(required = false) UUID contractId,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
			@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
			@AuthenticationPrincipal CustomUserDetails currentUser
	) {
		return service.list(currentUser.getId(), parseStatuses(status), type, urgency, contractId, from, to);
	}

	private static Set<DeadlineStatus> parseStatuses(List<String> raw) {
		if (raw == null || raw.isEmpty()) {
			return null;
		}
		Set<DeadlineStatus> statuses = EnumSet.noneOf(DeadlineStatus.class);
		for (String value : raw) {
			if ("ALL".equalsIgnoreCase(value.trim())) {
				return EnumSet.allOf(DeadlineStatus.class);
			}
			try {
				statuses.add(DeadlineStatus.valueOf(value.trim().toUpperCase(Locale.ROOT)));
			} catch (IllegalArgumentException e) {
				throw new IllegalArgumentException("Statut inconnu : " + value + " (OPEN, DONE, DISMISSED ou ALL).");
			}
		}
		return statuses;
	}

	@GetMapping("/deadlines/impact")
	public DeadlineImpactResponse impact(@RequestParam(required = false) String period, @AuthenticationPrincipal CustomUserDetails currentUser) {
		return impactService.impact(currentUser.getId(), DeadlineImpactService.Period.parse(period));
	}

	@GetMapping("/deadlines/{id}/events")
	public List<DeadlineEventResponse> events(@PathVariable UUID id, @AuthenticationPrincipal CustomUserDetails currentUser) {
		return eventService.list(id, currentUser.getId());
	}

	@GetMapping("/deadlines/summary")
	public DeadlineSummaryResponse summary(@AuthenticationPrincipal CustomUserDetails currentUser) {
		return service.summary(currentUser.getId());
	}

	@GetMapping("/contracts/{idContract}/deadlines")
	public List<DeadlineResponse> listForContract(@PathVariable UUID idContract, @AuthenticationPrincipal CustomUserDetails currentUser) {
		return service.listForContract(idContract, currentUser.getId());
	}

	@PostMapping("/contracts/{idContract}/deadlines")
	@ResponseStatus(HttpStatus.CREATED)
	public DeadlineResponse create(
			@PathVariable UUID idContract,
			@Valid @RequestBody CreateDeadlineRequest request,
			@AuthenticationPrincipal CustomUserDetails currentUser
	) {
		return service.create(idContract, currentUser.getId(),
				new DeadlineInput(request.title(), request.dueDate(), request.reminderDate(), request.assigneeId()));
	}

	@PatchMapping("/deadlines/{id}")
	public DeadlineResponse update(
			@PathVariable UUID id,
			@Valid @RequestBody UpdateDeadlineRequest request,
			@AuthenticationPrincipal CustomUserDetails currentUser
	) {
		return service.update(id, currentUser.getId(),
				new DeadlineInput(request.title(), request.dueDate(), request.reminderDate(), request.assigneeId(),
						request.status(), request.outcome(), request.outcomeNote()));
	}

	@PostMapping("/deadlines/{id}/complete")
	public DeadlineResponse complete(
			@PathVariable UUID id,
			@Valid @RequestBody(required = false) CompleteDeadlineRequest request,
			@AuthenticationPrincipal CustomUserDetails currentUser
	) {
		return service.complete(id, currentUser.getId(), request == null ? null : request.outcome(), request == null ? null : request.note());
	}

	@PostMapping("/deadlines/{id}/reopen")
	public DeadlineResponse reopen(@PathVariable UUID id, @AuthenticationPrincipal CustomUserDetails currentUser) {
		return service.reopen(id, currentUser.getId());
	}

	@DeleteMapping("/deadlines/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable UUID id, @AuthenticationPrincipal CustomUserDetails currentUser) {
		service.delete(id, currentUser.getId());
	}
}
