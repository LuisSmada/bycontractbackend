package com.beyond.bycontract.user.domain.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class UserOnboardingTourTest {

	private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 26, 10, 0);

	private static User newUser() {
		return User.create("Ada", "Lovelace", "ada@test.com", "x");
	}

	@Test
	void aNewAccountStartsPendingWithNoDateAndNoStep() {
		User user = newUser();

		assertEquals(OnboardingTourStatus.PENDING, user.onboardingTourStatus());
		assertNull(user.getOnboardingTourAt());
		assertNull(user.getOnboardingTourLastStep());
	}

	@Test
	void anAccountWithoutAStoredValueIsPending() {
		assertEquals(OnboardingTourStatus.PENDING, new User().onboardingTourStatus());
	}

	@Test
	void completingOrSkippingRecordsTheStatusTheStepAndTheDate() {
		User user = newUser();

		user.finishOnboardingTour("COMPLETED", 6, NOW);
		assertEquals(OnboardingTourStatus.COMPLETED, user.onboardingTourStatus());
		assertEquals(6, user.getOnboardingTourLastStep());
		assertEquals(NOW, user.getOnboardingTourAt());

		user.finishOnboardingTour("SKIPPED", 3, NOW.plusDays(1));
		assertEquals(OnboardingTourStatus.SKIPPED, user.onboardingTourStatus());
		assertEquals(3, user.getOnboardingTourLastStep());
		assertEquals(NOW.plusDays(1), user.getOnboardingTourAt());
	}

	@Test
	void sendingTheSameValueAgainChangesNothingButTheDateAndAnAbsentStepClearsTheOldOne() {
		User user = newUser();
		user.finishOnboardingTour("COMPLETED", 6, NOW);

		user.finishOnboardingTour("COMPLETED", 6, NOW);
		assertEquals(6, user.getOnboardingTourLastStep());

		user.finishOnboardingTour("SKIPPED", null, NOW);
		assertNull(user.getOnboardingTourLastStep());
	}

	@Test
	void onlyCompletedAndSkippedAreAcceptedAndNothingChangesOtherwise() {
		User user = newUser();
		user.finishOnboardingTour("SKIPPED", 2, NOW);

		for (String status : new String[]{"PENDING", "completed", "FINISHED", "", " ", null}) {
			IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () -> user.finishOnboardingTour(status, 1, NOW.plusDays(1)));
			assertEquals("Le statut de la visite guidée doit être COMPLETED ou SKIPPED.", error.getMessage());
		}

		assertEquals(OnboardingTourStatus.SKIPPED, user.onboardingTourStatus());
		assertEquals(2, user.getOnboardingTourLastStep());
		assertEquals(NOW, user.getOnboardingTourAt());
	}

	@Test
	void theStepMustBeBetweenOneAndSix() {
		User user = newUser();

		for (int step : new int[]{0, -1, 7, 100}) {
			IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () -> user.finishOnboardingTour("COMPLETED", step, NOW));
			assertEquals("L'étape de la visite guidée doit être comprise entre 1 et 6.", error.getMessage());
		}
		assertEquals(OnboardingTourStatus.PENDING, user.onboardingTourStatus());
		for (int step = 1; step <= 6; step++) {
			int valid = step;
			assertDoesNotThrow(() -> user.finishOnboardingTour("SKIPPED", valid, NOW));
		}
	}
}
