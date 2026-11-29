package com.beyond.bycontract.notification.presentation;

import com.beyond.bycontract.notification.application.dto.NotificationResponse;
import com.beyond.bycontract.notification.application.service.NotificationService;
import com.beyond.bycontract.shared.utils.CustomUserDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
public class NotificationController {

	private final NotificationService service;

	@GetMapping
	public List<NotificationResponse> list(
			@RequestParam(defaultValue = "false") boolean unreadOnly,
			@RequestParam(required = false) Integer limit,
			@AuthenticationPrincipal CustomUserDetails currentUser
	) {
		return service.list(currentUser.getId(), unreadOnly, limit);
	}

	@GetMapping("/unread-count")
	public Map<String, Long> unreadCount(@AuthenticationPrincipal CustomUserDetails currentUser) {
		return Map.of("count", service.unreadCount(currentUser.getId()));
	}

	@PostMapping("/{id}/read")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void markRead(@PathVariable UUID id, @AuthenticationPrincipal CustomUserDetails currentUser) {
		service.markRead(id, currentUser.getId());
	}

	@PostMapping("/read-all")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void markAllRead(@AuthenticationPrincipal CustomUserDetails currentUser) {
		service.markAllRead(currentUser.getId());
	}
}
