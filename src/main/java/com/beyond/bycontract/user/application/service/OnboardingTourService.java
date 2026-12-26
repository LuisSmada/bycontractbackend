package com.beyond.bycontract.user.application.service;

import com.beyond.bycontract.user.application.dto.OnboardingTourResponse;
import com.beyond.bycontract.user.domain.exception.UserNotFoundException;
import com.beyond.bycontract.user.domain.model.OnboardingTourStatus;
import com.beyond.bycontract.user.domain.model.User;
import com.beyond.bycontract.user.domain.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;

/** Mémorise, par compte, si la visite guidée a été terminée ou quittée. Réglage de profil : modifiable même en lecture seule. */
@Service
@RequiredArgsConstructor
public class OnboardingTourService {

	private final UserRepository userRepository;
	private final Clock clock;

	@Transactional(readOnly = true)
	public OnboardingTourResponse get(UUID idUser) {
		return toResponse(load(idUser));
	}

	@Transactional
	public OnboardingTourResponse finish(UUID idUser, String status, Integer lastStep) {
		User user = load(idUser);
		user.finishOnboardingTour(status, lastStep, LocalDateTime.now(clock));
		return toResponse(userRepository.updateUser(user));
	}

	private User load(UUID idUser) {
		return userRepository.getUserById(idUser).orElseThrow(() -> new UserNotFoundException(idUser));
	}

	private static OnboardingTourResponse toResponse(User user) {
		OnboardingTourStatus status = user.onboardingTourStatus();
		boolean finished = status != OnboardingTourStatus.PENDING;
		return new OnboardingTourResponse(status, finished ? user.getOnboardingTourAt() : null, user.getOnboardingTourLastStep());
	}
}
