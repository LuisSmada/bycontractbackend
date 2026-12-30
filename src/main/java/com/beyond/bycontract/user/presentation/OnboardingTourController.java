package com.beyond.bycontract.user.presentation;

import com.beyond.bycontract.shared.utils.CustomUserDetails;
import com.beyond.bycontract.user.application.dto.OnboardingTourResponse;
import com.beyond.bycontract.user.application.service.OnboardingTourService;
import com.beyond.bycontract.user.presentation.dto.OnboardingTourRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Visite guidée de l'utilisateur connecté. Toujours « me » : personne ne peut modifier l'état d'un autre compte. */
@RestController
@RequestMapping("/api/v1/users/me/onboarding-tour")
@RequiredArgsConstructor
public class OnboardingTourController {

	private final OnboardingTourService service;

	@PutMapping
	public OnboardingTourResponse finish(@RequestBody OnboardingTourRequest request, @AuthenticationPrincipal CustomUserDetails currentUser) {
		return service.finish(currentUser.getId(), request.status(), request.lastStep());
	}
}
