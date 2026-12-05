package com.beyond.bycontract.user.presentation;

import com.beyond.bycontract.shared.utils.CustomUserDetails;
import com.beyond.bycontract.user.application.dto.NotificationPreferencesResponse;
import com.beyond.bycontract.user.application.service.NotificationPreferencesService;
import com.beyond.bycontract.user.presentation.dto.UpdateNotificationPreferencesRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Préférences d'e-mail de l'utilisateur connecté. Modifiables même en lecture seule (abonnement expiré). */
@RestController
@RequestMapping("/api/v1/users/me/notification-preferences")
@RequiredArgsConstructor
public class NotificationPreferencesController {

	private final NotificationPreferencesService service;

	@GetMapping
	public NotificationPreferencesResponse get(@AuthenticationPrincipal CustomUserDetails currentUser) {
		return service.get(currentUser.getId());
	}

	@PatchMapping
	public NotificationPreferencesResponse update(
			@Valid @RequestBody UpdateNotificationPreferencesRequest request,
			@AuthenticationPrincipal CustomUserDetails currentUser
	) {
		return service.update(currentUser.getId(), request.emailNotifications(), request.weeklyDigest(), request.reminderOffsetsDays());
	}
}
