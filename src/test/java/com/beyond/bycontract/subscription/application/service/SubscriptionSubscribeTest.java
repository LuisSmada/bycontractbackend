package com.beyond.bycontract.subscription.application.service;

import com.beyond.bycontract.subscription.application.dto.PlanResponse;
import com.beyond.bycontract.subscription.application.dto.SubscriptionCreatedResponse;
import com.beyond.bycontract.subscription.application.dto.SubscriptionStatusResponse;
import com.beyond.bycontract.subscription.application.port.PaymentGateway;
import com.beyond.bycontract.subscription.application.port.PaymentGateway.CardPaymentMethod;
import com.beyond.bycontract.subscription.application.port.PaymentGateway.CreatedSubscription;
import com.beyond.bycontract.subscription.domain.exception.BillingInfoRequiredException;
import com.beyond.bycontract.subscription.domain.exception.PaymentFailedException;
import com.beyond.bycontract.subscription.domain.exception.PaymentMethodNotOwnedException;
import com.beyond.bycontract.subscription.domain.model.BillingInfo;
import com.beyond.bycontract.user.domain.model.User;
import com.beyond.bycontract.user.domain.model.UserRole;
import com.beyond.bycontract.user.domain.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Abonnement depuis l'application : essai, prélèvement immédiat, 3D Secure, refus de la banque et conflits. */
@ExtendWith(MockitoExtension.class)
class SubscriptionSubscribeTest {

	private static final UUID ID = UUID.randomUUID();
	private static final PlanResponse PLAN = new PlanResponse("price_1", "BYCONTRACT Pro", new BigDecimal("19.90"), "EUR", "month", 1, null);
	private static final BillingInfo COMPLETE = new BillingInfo("ACME SAS", "compta@acme.fr", "12 rue de la Paix", null, "Paris", "75002", "FR");

	@Mock
	private PaymentGateway gateway;
	@Mock
	private UserRepository userRepository;
	@Mock
	private PlanCatalog planCatalog;

	private SubscriptionService service;

	@BeforeEach
	void setUp() {
		service = new SubscriptionService(gateway, userRepository, planCatalog);
		lenient().when(planCatalog.find("price_1")).thenReturn(Optional.of(PLAN));
		lenient().when(planCatalog.find("price_unknown")).thenReturn(Optional.empty());
		lenient().when(gateway.getBillingInfo("cus_1", "a@b.c")).thenReturn(COMPLETE);
		lenient().when(gateway.getCardPaymentMethod("pm_1")).thenReturn(new CardPaymentMethod("pm_1", "cus_1", "visa", "4242"));
	}

	private User user(String customer, String subscription, String status, LocalDateTime trialEnd) {
		User user = User.builder().id(ID).firstName("Adams").lastName("Ayo").email("a@b.c").role(UserRole.USER)
				.stripeIdCustomer(customer).stripeIdSubscription(subscription).stripeSubscriptionStatus(status)
				.trialEndDate(trialEnd).build();
		lenient().when(userRepository.getUserById(ID)).thenReturn(Optional.of(user));
		lenient().when(userRepository.getUserByIdWithLock(ID)).thenReturn(Optional.of(user));
		lenient().when(userRepository.updateUser(any())).thenAnswer(invocation -> invocation.getArgument(0));
		return user;
	}

	private void givenStripeCreates(CreatedSubscription created) {
		when(gateway.createSubscription(eq(ID), eq("cus_1"), eq("price_1"), eq("pm_1"))).thenReturn(created);
	}

	private static CreatedSubscription created(String status, String secret) {
		return new CreatedSubscription("sub_1", status, 1_800_000_000L, "BYCONTRACT Pro", 19.9, secret);
	}

	@Test
	void duringTheTrialTheFirstChargeIsImmediateAndTheTrialEnds() {
		User user = user("cus_1", null, "trialing", LocalDateTime.now().plusDays(5));
		givenStripeCreates(created("active", null));

		SubscriptionCreatedResponse response = service.subscribe(ID, "price_1", "pm_1");

		assertEquals("active", response.status());
		assertNull(response.trialEndDate());
		assertFalse(response.readOnly());
		assertNull(response.paymentClientSecret());
		assertEquals("BYCONTRACT Pro", response.planName());
		assertEquals(19.9, response.planPrice());
		assertNotNull(response.currentPeriodEnd());
		assertEquals("visa", response.cardBrand());
		assertEquals("4242", response.cardLast4());
		assertEquals("sub_1", user.getStripeIdSubscription());
		assertNull(user.getTrialEndDate());
		verify(gateway).setDefaultPaymentMethod("cus_1", null, "pm_1");
		verify(gateway, never()).cancelSubscriptionNow(any());
	}

	@Test
	void afterTheTrialTheFirstChargeIsImmediateToo() {
		user("cus_1", null, "inactive", LocalDateTime.now().minusDays(2));
		givenStripeCreates(created("active", null));

		SubscriptionCreatedResponse response = service.subscribe(ID, "price_1", "pm_1");

		assertEquals("active", response.status());
		assertFalse(response.readOnly());
	}

	@Test
	void whenTheBankAsksForThreeDSecureTheClientSecretIsReturnedAndAnExpiredAccountStaysReadOnlyUntilConfirmed() {
		user("cus_1", null, "inactive", null);
		givenStripeCreates(created("incomplete", "pi_1_secret_abc"));

		SubscriptionCreatedResponse response = service.subscribe(ID, "price_1", "pm_1");

		assertEquals("incomplete", response.status());
		assertEquals("pi_1_secret_abc", response.paymentClientSecret());
		assertTrue(response.readOnly());
	}

	@Test
	void whileThreeDSecureIsPendingARunningTrialKeepsItsAccessAndItsDate() {
		LocalDateTime trialEnd = LocalDateTime.now().plusDays(5);
		user("cus_1", null, "trialing", trialEnd);
		givenStripeCreates(created("incomplete", "pi_1_secret_abc"));

		SubscriptionCreatedResponse response = service.subscribe(ID, "price_1", "pm_1");

		assertEquals("incomplete", response.status());
		assertFalse(response.readOnly());
		assertEquals(trialEnd, response.trialEndDate());
	}

	@Test
	void aCardRefusedByTheBankLeavesTheTrialIntact() {
		LocalDateTime trialEnd = LocalDateTime.now().plusDays(5);
		User user = user("cus_1", null, "trialing", trialEnd);
		when(gateway.createSubscription(any(), any(), any(), any())).thenThrow(new PaymentFailedException("Le paiement a été refusé par la banque."));

		assertThrows(PaymentFailedException.class, () -> service.subscribe(ID, "price_1", "pm_1"));

		assertNull(user.getStripeIdSubscription());
		assertEquals("trialing", user.getStripeSubscriptionStatus());
		assertEquals(trialEnd, user.getTrialEndDate());
		assertTrue(user.canWrite());
	}

	@Test
	void anAccountWithAPaymentDeferredToTheEndOfItsTrialIsChargedNowOnANewSubscription() {
		User user = user("cus_1", "sub_deferred", "trialing", LocalDateTime.now().plusDays(5));
		givenStripeCreates(created("active", null));

		SubscriptionCreatedResponse response = service.subscribe(ID, "price_1", "pm_1");

		// L'ancien abonnement jamais payé est résilié sans débit, puis un abonnement neuf est prélevé tout de suite
		InOrder order = inOrder(gateway);
		order.verify(gateway).cancelSubscriptionNow("sub_deferred");
		order.verify(gateway).createSubscription(eq(ID), eq("cus_1"), eq("price_1"), eq("pm_1"));
		assertEquals("active", response.status());
		assertNull(response.trialEndDate());
		assertEquals("sub_1", user.getStripeIdSubscription());
	}

	@Test
	void aDeferredPaymentAccountWhoseCardIsRefusedKeepsItsTrialWithoutTheDeferredSubscription() {
		LocalDateTime trialEnd = LocalDateTime.now().plusDays(5);
		User user = user("cus_1", "sub_deferred", "trialing", trialEnd);
		when(gateway.createSubscription(any(), any(), any(), any())).thenThrow(new PaymentFailedException("Le paiement a été refusé par la banque."));

		assertThrows(PaymentFailedException.class, () -> service.subscribe(ID, "price_1", "pm_1"));

		assertNull(user.getStripeIdSubscription());
		assertEquals("trialing", user.getStripeSubscriptionStatus());
		assertEquals(trialEnd, user.getTrialEndDate());
	}

	@Test
	void aDeferredSubscriptionIsLeftUntouchedWhenTheRequestIsInvalid() {
		user("cus_1", "sub_deferred", "trialing", LocalDateTime.now().plusDays(5));
		when(gateway.getBillingInfo("cus_1", "a@b.c")).thenReturn(BillingInfo.empty("a@b.c"));

		assertThrows(BillingInfoRequiredException.class, () -> service.subscribe(ID, "price_1", "pm_1"));

		verify(gateway, never()).cancelSubscriptionNow(any());
	}

	@Test
	void anUnknownOfferIsRefusedBeforeAnyStripeCall() {
		user("cus_1", null, "trialing", LocalDateTime.now().plusDays(5));

		IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () -> service.subscribe(ID, "price_unknown", "pm_1"));

		assertEquals("Cette offre n'existe pas ou n'est plus proposée.", error.getMessage());
		verifyNoInteractions(gateway);
	}

	@Test
	void anActiveSubscriptionCannotBeDoubled() {
		user("cus_1", "sub_1", "active", null);

		IllegalStateException error = assertThrows(IllegalStateException.class, () -> service.subscribe(ID, "price_1", "pm_1"));

		assertEquals("Vous avez déjà un abonnement actif.", error.getMessage());
		verify(gateway, never()).createSubscription(any(), any(), any(), any());
	}

	@Test
	void aSubscriptionEndingWithThePeriodMustBeReactivatedInstead() {
		user("cus_1", "sub_1", "cancel_at_period_end", null);

		IllegalStateException error = assertThrows(IllegalStateException.class, () -> service.subscribe(ID, "price_1", "pm_1"));

		assertTrue(error.getMessage().contains("réactivez-le"));
	}

	@Test
	void anUnpaidSubscriptionMustGetANewCardInstead() {
		user("cus_1", "sub_1", "past_due", null);

		IllegalStateException error = assertThrows(IllegalStateException.class, () -> service.subscribe(ID, "price_1", "pm_1"));

		assertTrue(error.getMessage().contains("mettez à jour votre carte"));
	}

	@Test
	void anAbandonedThreeDSecureAttemptIsReleasedSoTheUserCanTryAgain() {
		user("cus_1", "sub_old", "incomplete", null);
		givenStripeCreates(created("active", null));

		SubscriptionCreatedResponse response = service.subscribe(ID, "price_1", "pm_1");

		verify(gateway).cancelSubscriptionNow("sub_old");
		assertEquals("active", response.status());
	}

	@Test
	void withoutAStripeCustomerTheBillingInfoIsRequiredAndNoCustomerIsCreated() {
		user(null, null, "trialing", LocalDateTime.now().plusDays(5));

		assertThrows(BillingInfoRequiredException.class, () -> service.subscribe(ID, "price_1", "pm_1"));

		verify(gateway, never()).createCustomer(any(), anyString(), anyString());
		verify(gateway, never()).createSubscription(any(), any(), any(), any());
	}

	@Test
	void anIncompleteBillingAddressStopsTheSubscriptionBeforeAnyCharge() {
		user("cus_1", null, "trialing", LocalDateTime.now().plusDays(5));
		when(gateway.getBillingInfo("cus_1", "a@b.c")).thenReturn(BillingInfo.empty("a@b.c"));

		BillingInfoRequiredException error = assertThrows(BillingInfoRequiredException.class, () -> service.subscribe(ID, "price_1", "pm_1"));

		assertEquals("Renseignez le nom et l'adresse de facturation avant de vous abonner.", error.getMessage());
		verify(gateway, never()).createSubscription(any(), any(), any(), any());
	}

	@Test
	void aCardOfAnotherCustomerIsForbidden() {
		user("cus_1", null, "trialing", LocalDateTime.now().plusDays(5));
		when(gateway.getCardPaymentMethod("pm_1")).thenReturn(new CardPaymentMethod("pm_1", "cus_OTHER", "visa", "4242"));

		assertThrows(PaymentMethodNotOwnedException.class, () -> service.subscribe(ID, "price_1", "pm_1"));

		verify(gateway, never()).setDefaultPaymentMethod(any(), any(), any());
		verify(gateway, never()).createSubscription(any(), any(), any(), any());
	}

	@Test
	void aCardNotYetAttachedToAnyCustomerIsAttachedToTheirs() {
		user("cus_1", null, "inactive", null);
		when(gateway.getCardPaymentMethod("pm_1")).thenReturn(new CardPaymentMethod("pm_1", null, "visa", "4242"));
		when(gateway.attachPaymentMethod("cus_1", "pm_1")).thenReturn(new CardPaymentMethod("pm_1", "cus_1", "visa", "4242"));
		givenStripeCreates(created("active", null));

		service.subscribe(ID, "price_1", "pm_1");

		verify(gateway).attachPaymentMethod("cus_1", "pm_1");
	}

	@Test
	void readingTheStatusOfAThreeDSecureAttemptPicksUpTheActivationWithoutWaitingForTheWebhook() {
		User user = user("cus_1", "sub_1", "incomplete", null);
		when(gateway.getSubscription("sub_1")).thenReturn(new PaymentGateway.SubscriptionSnapshot("active", false));

		SubscriptionStatusResponse status = service.getSubscriptionData(ID);

		assertEquals("active", status.status());
		assertFalse(status.readOnly());
		assertEquals("active", user.getStripeSubscriptionStatus());
	}

	@Test
	void aThreeDSecureAttemptThatExpiredGivesBackTheRunningTrial() {
		LocalDateTime trialEnd = LocalDateTime.now().plusDays(3);
		User user = user("cus_1", "sub_1", "incomplete", trialEnd);
		when(gateway.getSubscription("sub_1")).thenReturn(new PaymentGateway.SubscriptionSnapshot("incomplete_expired", false));

		SubscriptionStatusResponse status = service.getSubscriptionData(ID);

		assertEquals("trialing", status.status());
		assertFalse(status.readOnly());
		assertNull(user.getStripeIdSubscription());
		assertEquals(trialEnd, status.trialEndDate());
	}

	@Test
	void aSubscribedTrialWhoseDateHasPassedIsReadFromStripeAndNotShownAsExpired() {
		user("cus_1", "sub_1", "trialing", LocalDateTime.now().minusMinutes(5));
		when(gateway.getSubscription("sub_1")).thenReturn(new PaymentGateway.SubscriptionSnapshot("active", false));

		assertEquals("active", service.getSubscriptionData(ID).status());
	}

	@Test
	void anUnsubscribedExpiredTrialStillShowsTrialExpiredWithoutCallingStripe() {
		user("cus_1", null, "trialing", LocalDateTime.now().minusDays(1));

		SubscriptionStatusResponse status = service.getSubscriptionData(ID);

		assertEquals("trial_expired", status.status());
		assertTrue(status.readOnly());
		verifyNoInteractions(gateway);
	}
}
