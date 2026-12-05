package com.beyond.bycontract.user.application.service;

import com.beyond.bycontract.user.application.dto.NotificationPreferencesResponse;
import com.beyond.bycontract.user.domain.exception.UserNotFoundException;
import com.beyond.bycontract.user.domain.model.User;
import com.beyond.bycontract.user.domain.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class NotificationPreferencesService {

	private final UserRepository userRepository;

	@Transactional(readOnly = true)
	public NotificationPreferencesResponse get(UUID idUser) {
		return toResponse(load(idUser));
	}

	/** Champs absents (null) : inchangés. */
	@Transactional
	public NotificationPreferencesResponse update(UUID idUser, Boolean emailNotifications, Boolean weeklyDigest, List<Integer> reminderOffsetsDays) {
		User user = load(idUser);
		user.updateNotificationPreferences(emailNotifications, weeklyDigest, reminderOffsetsDays);
		return toResponse(userRepository.updateUser(user));
	}

	private User load(UUID idUser) {
		return userRepository.getUserById(idUser).orElseThrow(() -> new UserNotFoundException(idUser));
	}

	private static NotificationPreferencesResponse toResponse(User user) {
		return new NotificationPreferencesResponse(user.wantsEmailNotifications(), user.wantsWeeklyDigest(), user.reminderOffsetsDays());
	}
}
