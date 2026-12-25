package com.beyond.bycontract.subscription.application.service;

import com.beyond.bycontract.subscription.application.dto.FacturationInformationsResponse;
import com.beyond.bycontract.subscription.application.dto.SubscriptionStatusResponse;
import com.beyond.bycontract.subscription.application.port.PaymentGateway;
import com.beyond.bycontract.subscription.application.port.PaymentGateway.CardPaymentMethod;
import com.beyond.bycontract.subscription.application.port.PaymentGateway.SubscriptionSnapshot;
import com.beyond.bycontract.subscription.domain.exception.PaymentFailedException;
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
import org.springframework.security.access.AccessDeniedException;

import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SubscriptionPaymentMethodTest {

	private static final UUID ID = UUID.randomUUID();

	@Mock
	private PaymentGateway gateway;
	@Mock
	private UserRepository userRepository;

	private SubscriptionService service;

	@BeforeEach
	void setUp() {
		service = new SubscriptionService(gateway, userRepository);
	}

	private User user(String customer, String subscription, String status) {
		return User.builder().id(ID).firstName("Adams").lastName("Ayo").email("a@b.c").role(UserRole.USER)
				.stripeIdCustomer(customer).stripeIdSubscription(subscription).stripeSubscriptionStatus(status)
				.trialEndDate(LocalDateTime.now().plusDays(5)).build();
	}

	private void givenUser(User user) {
		lenient().when(userRepository.getUserById(ID)).thenReturn(Optional.of(user));
		lenient().when(userRepository.getUserByIdWithLock(ID)).thenReturn(Optional.of(user));
		lenient().when(userRepository.updateUser(any())).thenAnswer(invocation -> invocation.getArgument(0));
	}

	// ----- setup-intent -----

	@Test
	void setupIntentCreatesTheStripeCustomerWhenTheTrialUserHasNone() {
		User user = user(null, null, "trialing");
		givenUser(user);
		when(gateway.createCustomer(ID, "a@b.c", "Adams Ayo")).thenReturn("cus_new");
		when(gateway.createSetupIntent(ID, "cus_new")).thenReturn("seti_secret");

		assertEquals("seti_secret", service.createSetupIntent(ID));

		assertEquals("cus_new", user.getStripeIdCustomer());
		verify(userRepository).updateUser(user);
	}

	@Test
	void setupIntentReusesTheExistingCustomer() {
		givenUser(user("cus_1", "sub_1", "active"));
		when(gateway.createSetupIntent(ID, "cus_1")).thenReturn("seti_secret");

		assertEquals("seti_secret", service.createSetupIntent(ID));

		verify(gateway, never()).createCustomer(any(), anyString(), anyString());
	}

	// ----- payment-method -----

	@Test
	void rejectsACardThatBelongsToAnotherCustomer() {
		givenUser(user("cus_1", "sub_1", "active"));
		when(gateway.getCardPaymentMethod("pm_x")).thenReturn(new CardPaymentMethod("pm_x", "cus_OTHER", "visa", "4242"));

		assertThrows(AccessDeniedException.class, () -> service.updatePaymentMethod(ID, "pm_x"));

		verify(gateway, never()).setDefaultPaymentMethod(any(), any(), any());
		verify(userRepository, never()).updateUser(any());
	}

	@Test
	void rejectsACardNotAttachedToAnyCustomer() {
		givenUser(user("cus_1", "sub_1", "active"));
		when(gateway.getCardPaymentMethod("pm_x")).thenReturn(new CardPaymentMethod("pm_x", null, "visa", "4242"));

		assertThrows(IllegalArgumentException.class, () -> service.updatePaymentMethod(ID, "pm_x"));
		verify(gateway, never()).setDefaultPaymentMethod(any(), any(), any());
	}

	@Test
	void rejectsWhenThereIsNoStripeCustomerYet() {
		givenUser(user(null, null, "trialing"));

		assertThrows(IllegalStateException.class, () -> service.updatePaymentMethod(ID, "pm_x"));
		verifyNoInteractions(gateway);
	}

	@Test
	void setsTheDefaultCardOnCustomerAndSubscriptionAndStoresItLocally() {
		User user = user("cus_1", "sub_1", "active");
		givenUser(user);
		when(gateway.getCardPaymentMethod("pm_ok")).thenReturn(new CardPaymentMethod("pm_ok", "cus_1", "mastercard", "4444"));
		when(gateway.getSubscription("sub_1")).thenReturn(new SubscriptionSnapshot("active", false));

		SubscriptionStatusResponse response = service.updatePaymentMethod(ID, "pm_ok");

		verify(gateway).setDefaultPaymentMethod("cus_1", "sub_1", "pm_ok");
		verify(gateway, never()).payLatestOpenInvoice(any(), any());
		assertEquals("mastercard", user.getCardBrand());
		assertEquals("4444", user.getCardLast4());
		assertEquals("mastercard", response.cardBrand());
		assertEquals("4444", response.cardLast4());
		assertEquals("active", response.status());
	}

	@Test
	void pastDueRetriesTheOpenInvoiceAndReactivatesLocally() {
		User user = user("cus_1", "sub_1", "past_due");
		givenUser(user);
		when(gateway.getCardPaymentMethod("pm_ok")).thenReturn(new CardPaymentMethod("pm_ok", "cus_1", "visa", "4242"));
		when(gateway.getSubscription("sub_1")).thenReturn(new SubscriptionSnapshot("active", false));

		SubscriptionStatusResponse response = service.updatePaymentMethod(ID, "pm_ok");

		InOrder inOrder = inOrder(gateway);
		inOrder.verify(gateway).setDefaultPaymentMethod("cus_1", "sub_1", "pm_ok");
		inOrder.verify(gateway).payLatestOpenInvoice("cus_1", "pm_ok");
		assertEquals("active", response.status());
		assertFalse(response.readOnly());
	}

	@Test
	void pastDueWithARefusedPaymentStoresTheCardButFailsWithPaymentFailed() {
		User user = user("cus_1", "sub_1", "past_due");
		givenUser(user);
		when(gateway.getCardPaymentMethod("pm_bad")).thenReturn(new CardPaymentMethod("pm_bad", "cus_1", "visa", "0002"));
		doThrow(new PaymentFailedException("refusé")).when(gateway).payLatestOpenInvoice("cus_1", "pm_bad");

		assertThrows(PaymentFailedException.class, () -> service.updatePaymentMethod(ID, "pm_bad"));

		assertEquals("0002", user.getCardLast4());
		assertEquals("past_due", user.getStripeSubscriptionStatus());
		assertTrue(!user.canWrite());
		verify(userRepository).updateUser(user);
		verify(gateway, never()).getSubscription(any());
	}

	@Test
	void cancelAtPeriodEndIsPreservedAfterTheChange() {
		User user = user("cus_1", "sub_1", "cancel_at_period_end");
		givenUser(user);
		when(gateway.getCardPaymentMethod("pm_ok")).thenReturn(new CardPaymentMethod("pm_ok", "cus_1", "visa", "4242"));
		when(gateway.getSubscription("sub_1")).thenReturn(new SubscriptionSnapshot("active", true));

		assertEquals("cancel_at_period_end", service.updatePaymentMethod(ID, "pm_ok").status());
	}

	@Test
	void trialUserWithoutSubscriptionOnlyGetsTheCustomerDefault() {
		User user = user("cus_1", null, "trialing");
		givenUser(user);
		when(gateway.getCardPaymentMethod("pm_ok")).thenReturn(new CardPaymentMethod("pm_ok", "cus_1", "visa", "4242"));

		SubscriptionStatusResponse response = service.updatePaymentMethod(ID, "pm_ok");

		verify(gateway).setDefaultPaymentMethod("cus_1", null, "pm_ok");
		verify(gateway, never()).getSubscription(any());
		assertEquals("trialing", response.status());
	}

	// ----- billing screens during the trial (no Stripe customer yet) -----

	@Test
	void billingScreensWorkBeforeAnyStripeCustomerExists() {
		givenUser(user(null, null, "trialing"));

		FacturationInformationsResponse details = service.getFacturationInformations(ID);
		assertEquals(new FacturationInformationsResponse("", "a@b.c", "", null, "", "", "FR"), details);

		assertTrue(service.getUserInvoices(ID).isEmpty());

		SubscriptionStatusResponse status = service.getSubscriptionData(ID);
		assertEquals("trialing", status.status());
		assertFalse(status.readOnly());

		verifyNoInteractions(gateway);
	}

	// ----- billing info before the first payment -----

	private static FacturationInformationsResponse entry() {
		return new FacturationInformationsResponse(" ACME SAS ", "compta@acme.fr", "12 rue de la Paix", "", "Paris", "75002", "fr");
	}

	@Test
	void savingTheBillingInfoDuringTheTrialCreatesTheCustomerThenStoresTheAddress() {
		User user = user(null, null, "trialing");
		givenUser(user);
		when(gateway.createCustomer(ID, "a@b.c", "Adams Ayo")).thenReturn("cus_new");

		FacturationInformationsResponse saved = service.updateFacturationInformations(ID, entry());

		assertEquals(new FacturationInformationsResponse("ACME SAS", "compta@acme.fr", "12 rue de la Paix", null, "Paris", "75002", "FR"), saved);
		assertEquals("cus_new", user.getStripeIdCustomer());
		InOrder inOrder = inOrder(gateway);
		inOrder.verify(gateway).createCustomer(ID, "a@b.c", "Adams Ayo");
		inOrder.verify(gateway).updateBillingInfo("cus_new", new BillingInfo("ACME SAS", "compta@acme.fr", "12 rue de la Paix", null, "Paris", "75002", "FR"));
	}

	@Test
	void savingTheBillingInfoReusesTheExistingCustomer() {
		givenUser(user("cus_1", null, "inactive"));

		service.updateFacturationInformations(ID, entry());

		verify(gateway, never()).createCustomer(any(), any(), any());
		verify(gateway).updateBillingInfo(eq("cus_1"), any());
	}

	@Test
	void anInvalidEntryChangesNothingAndCreatesNoCustomer() {
		givenUser(user(null, null, "trialing"));

		assertThrows(IllegalArgumentException.class, () -> service.updateFacturationInformations(ID,
				new FacturationInformationsResponse("ACME", "compta@acme.fr", "12 rue de la Paix", null, "Paris", "7500", "FR")));

		verifyNoInteractions(gateway);
	}

	@Test
	void anExistingAddressIsReadFromTheStripeCustomer() {
		givenUser(user("cus_1", null, "trialing"));
		BillingInfo stored = new BillingInfo("ACME SAS", "compta@acme.fr", "12 rue de la Paix", null, "Paris", "75002", "FR");
		when(gateway.getBillingInfo("cus_1", "a@b.c")).thenReturn(stored);

		assertEquals(new FacturationInformationsResponse("ACME SAS", "compta@acme.fr", "12 rue de la Paix", null, "Paris", "75002", "FR"),
				service.getFacturationInformations(ID));
	}

	// ----- checkout -----

	@Test
	void checkoutCreatesTheStripeCustomerFirstSoTheAddressCanBeCollectedOnIt() {
		User user = user(null, null, "trialing");
		givenUser(user);
		when(gateway.createCustomer(ID, "a@b.c", "Adams Ayo")).thenReturn("cus_new");
		when(gateway.createCheckoutSession(ID, "cus_new", "price_1", "https://ok", "https://ko")).thenReturn("https://checkout");

		assertEquals("https://checkout", service.createCheckoutSession(ID, "price_1", "https://ok", "https://ko"));

		assertEquals("cus_new", user.getStripeIdCustomer());
	}

	@Test
	void checkoutReusesTheCustomerThatAlreadyHoldsTheBillingInfo() {
		givenUser(user("cus_1", null, "trialing"));
		when(gateway.createCheckoutSession(ID, "cus_1", "price_1", "https://ok", "https://ko")).thenReturn("https://checkout");

		service.createCheckoutSession(ID, "price_1", "https://ok", "https://ko");

		verify(gateway, never()).createCustomer(any(), any(), any());
	}
}
