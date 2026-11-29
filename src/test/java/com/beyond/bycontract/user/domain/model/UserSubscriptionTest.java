package com.beyond.bycontract.user.domain.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UserSubscriptionTest {

	private User user(String status, LocalDateTime trialEnd, UserRole role) {
		return User.builder().role(role).stripeSubscriptionStatus(status).trialEndDate(trialEnd).build();
	}

	@Test
	void canWriteWhileSubscribedOrInValidTrial() {
		assertTrue(user("active", null, UserRole.USER).canWrite());
		// Annulé mais payé jusqu'à la fin de la période
		assertTrue(user("cancel_at_period_end", null, UserRole.USER).canWrite());
		assertTrue(user("trialing", LocalDateTime.now().plusDays(3), UserRole.USER).canWrite());
	}

	@Test
	void isReadOnlyWhenCanceledPastDueInactiveOrTrialExpired() {
		for (String status : new String[]{"canceled", "past_due", "inactive", "unpaid", "incomplete", "incomplete_expired", "paused", "n'importe quoi"}) {
			assertFalse(user(status, null, UserRole.USER).canWrite(), status);
		}
		assertFalse(user("trialing", LocalDateTime.now().minusMinutes(1), UserRole.USER).canWrite());
		assertFalse(user(null, null, UserRole.USER).canWrite());
	}

	@Test
	void superAdminIsNeverReadOnly() {
		assertTrue(user("canceled", null, UserRole.SUPER_ADMIN).canWrite());
	}

	@Test
	void subscriptionLifecycleTransitions() {
		User user = user("active", null, UserRole.USER);

		user.markPaymentFailed();
		assertEquals("past_due", user.getStripeSubscriptionStatus());
		assertFalse(user.canWrite());

		user.updateSubscriptionStatus("active");
		assertTrue(user.canWrite());

		user.cancelSubscription();
		assertFalse(user.canWrite());
	}
}
