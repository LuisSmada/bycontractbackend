package com.beyond.bycontract.subscription;

import com.beyond.bycontract.subscription.application.port.PaymentGateway;
import com.beyond.bycontract.subscription.application.port.PaymentGateway.CardPaymentMethod;
import com.beyond.bycontract.subscription.application.port.PaymentGateway.CreatedSubscription;
import com.beyond.bycontract.subscription.application.port.PaymentGateway.Plan;
import com.beyond.bycontract.subscription.domain.exception.PaymentFailedException;
import com.beyond.bycontract.subscription.domain.model.BillingInfo;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Abonnement depuis l'application, tel que le front l'appelle : offres, POST /subscriptions et ses erreurs, accessibles en lecture seule. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SubscribeApiIntegrationTest {

	@MockitoBean
	private PaymentGateway gateway;

	@Autowired
	private MockMvc mvc;
	@Autowired
	private ObjectMapper objectMapper;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private PasswordEncoder passwordEncoder;
	@Autowired
	private jakarta.persistence.EntityManager entityManager;

	private UUID user;
	private Cookie cookie;

	@BeforeEach
	void seed() throws Exception {
		// Essai terminé : compte en lecture seule, client Stripe déjà créé par la saisie de l'adresse
		user = insertUser("sub@test.com", "inactive", "cus_1", null);
		cookie = login("sub@test.com");

		when(gateway.listPlans()).thenReturn(List.of(
				new Plan("price_year", "prod_pro", "BYCONTRACT Pro", 19900, "EUR", "year", 1, "Deux mois offerts"),
				new Plan("price_month", "prod_pro", "BYCONTRACT Pro", 1990, "EUR", "month", 1, "Toutes les fonctionnalités")));
		when(gateway.getBillingInfo("cus_1", "sub@test.com"))
				.thenReturn(new BillingInfo("ACME SAS", "compta@acme.fr", "12 rue de la Paix", null, "Paris", "75002", "FR"));
		when(gateway.getCardPaymentMethod("pm_1")).thenReturn(new CardPaymentMethod("pm_1", "cus_1", "visa", "4242"));
	}

	private UUID insertUser(String email, String status, String customer, String subscription) {
		UUID id = UUID.randomUUID();
		jdbc.update("INSERT INTO users (id, email, first_name, last_name, passwd, role, stripe_subscription_status, stripe_id_customer, stripe_id_subscription, created_at, modified_at) VALUES (?, ?, 'Ada', 'Lovelace', ?, 'USER', ?, ?, ?, now(), now())",
				id, email, passwordEncoder.encode("motdepasse1"), status, customer, subscription);
		return id;
	}

	private Cookie login(String email) throws Exception {
		Cookie jwt = mvc.perform(post("/api/v1/auth/login").with(request -> {
							request.setRemoteAddr("10.8." + ThreadLocalRandom.current().nextInt(256) + "." + ThreadLocalRandom.current().nextInt(256));
							return request;
						}).contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("email", email, "password", "motdepasse1"))))
				.andExpect(status().isOk()).andReturn().getResponse().getCookie("jwt");
		assertNotNull(jwt);
		return jwt;
	}

	private ResultActions subscribe(String body) throws Exception {
		return mvc.perform(post("/api/v1/subscriptions").cookie(cookie).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions subscribe(String priceId, String paymentMethodId) throws Exception {
		return subscribe("{ \"priceId\": \"" + priceId + "\", \"paymentMethodId\": \"" + paymentMethodId + "\" }");
	}

	@Test
	void theOffersAreListedInUnitsAndAvailableToAnAccountInReadOnlyMode() throws Exception {
		mvc.perform(get("/api/v1/subscriptions/plans").cookie(cookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(2))
				.andExpect(jsonPath("$[0].priceId").value("price_month"))
				.andExpect(jsonPath("$[0].name").value("BYCONTRACT Pro"))
				.andExpect(jsonPath("$[0].amount").value(19.90))
				.andExpect(jsonPath("$[0].currency").value("EUR"))
				.andExpect(jsonPath("$[0].interval").value("month"))
				.andExpect(jsonPath("$[0].intervalCount").value(1))
				.andExpect(jsonPath("$[0].description").value("Toutes les fonctionnalités"))
				.andExpect(jsonPath("$[1].interval").value("year"))
				.andExpect(jsonPath("$[1].amount").value(199.00));
	}

	@Test
	void theOffersRequireAuthentication() throws Exception {
		mvc.perform(get("/api/v1/subscriptions/plans")).andExpect(status().isForbidden());
	}

	@Test
	void aReadOnlyAccountCanSubscribeAndGetsTheStatusBodyWithAnEmptyClientSecret() throws Exception {
		when(gateway.createSubscription(any(), any(), any(), any()))
				.thenReturn(new CreatedSubscription("sub_1", "active", 1_800_000_000L, "BYCONTRACT Pro", 19.9, null));

		subscribe("price_month", "pm_1")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("active"))
				.andExpect(jsonPath("$.readOnly").value(false))
				.andExpect(jsonPath("$.cardBrand").value("visa"))
				.andExpect(jsonPath("$.cardLast4").value("4242"))
				.andExpect(jsonPath("$.planName").value("BYCONTRACT Pro"))
				.andExpect(jsonPath("$.planPrice").value(19.9))
				.andExpect(jsonPath("$.paymentClientSecret").value(nullValue()));

		// Le statut relu ensuite est le même, et le compte peut maintenant écrire
		mvc.perform(get("/api/v1/subscriptions/status").cookie(cookie))
				.andExpect(jsonPath("$.status").value("active"))
				.andExpect(jsonPath("$.readOnly").value(false));
	}

	@Test
	void threeDSecureReturnsTheClientSecretAndTheStatusStaysIncomplete() throws Exception {
		when(gateway.createSubscription(any(), any(), any(), any()))
				.thenReturn(new CreatedSubscription("sub_1", "incomplete", 1_800_000_000L, "BYCONTRACT Pro", 19.9, "pi_1_secret_abc"));

		subscribe("price_month", "pm_1")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("incomplete"))
				.andExpect(jsonPath("$.readOnly").value(true))
				.andExpect(jsonPath("$.paymentClientSecret").value("pi_1_secret_abc"));

		// Une fois le 3D Secure confirmé, la relecture du statut ne dépend pas du webhook
		when(gateway.getSubscription("sub_1")).thenReturn(new PaymentGateway.SubscriptionSnapshot("active", false));
		mvc.perform(get("/api/v1/subscriptions/status").cookie(cookie))
				.andExpect(jsonPath("$.status").value("active"))
				.andExpect(jsonPath("$.readOnly").value(false));
	}

	@Test
	void aTrialAccountThatSubscribesIsChargedAtOnceAndGetsAnActiveStatusWithoutTrialDate() throws Exception {
		jdbc.update("UPDATE users SET stripe_subscription_status = 'trialing', trial_end_date = now() + interval '5 days' WHERE id = ?", user);
		entityManager.clear();
		when(gateway.createSubscription(any(), any(), any(), any()))
				.thenReturn(new CreatedSubscription("sub_1", "active", 1_800_000_000L, "BYCONTRACT Pro", 19.9, null));

		subscribe("price_month", "pm_1")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("active"))
				.andExpect(jsonPath("$.trialEndDate").value(nullValue()))
				.andExpect(jsonPath("$.readOnly").value(false))
				.andExpect(jsonPath("$.planName").value("BYCONTRACT Pro"))
				.andExpect(jsonPath("$.planPrice").value(19.9))
				.andExpect(jsonPath("$.currentPeriodEnd").value(containsString("2027-01-15")))
				.andExpect(jsonPath("$.cardBrand").value("visa"))
				.andExpect(jsonPath("$.cardLast4").value("4242"));

		mvc.perform(get("/api/v1/subscriptions/status").cookie(cookie))
				.andExpect(jsonPath("$.status").value("active"))
				.andExpect(jsonPath("$.trialEndDate").value(nullValue()))
				.andExpect(jsonPath("$.readOnly").value(false));
	}

	@Test
	void aRefusedCardLeavesTheRunningTrialIntact() throws Exception {
		jdbc.update("UPDATE users SET stripe_subscription_status = 'trialing', trial_end_date = now() + interval '5 days' WHERE id = ?", user);
		entityManager.clear();
		when(gateway.createSubscription(any(), any(), any(), any()))
				.thenThrow(new PaymentFailedException("Le paiement a été refusé par la banque. Vérifiez votre carte ou essayez-en une autre."));

		subscribe("price_month", "pm_1").andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PAYMENT_FAILED"));

		mvc.perform(get("/api/v1/subscriptions/status").cookie(cookie))
				.andExpect(jsonPath("$.status").value("trialing"))
				.andExpect(jsonPath("$.trialEndDate").value(org.hamcrest.Matchers.notNullValue()))
				.andExpect(jsonPath("$.readOnly").value(false));
	}

	@Test
	void aCardRefusedByTheBankIsABadRequestWithTheCodePaymentFailed() throws Exception {
		when(gateway.createSubscription(any(), any(), any(), any()))
				.thenThrow(new PaymentFailedException("Le paiement a été refusé par la banque. Vérifiez votre carte ou essayez-en une autre."));

		subscribe("price_month", "pm_1")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("PAYMENT_FAILED"))
				.andExpect(jsonPath("$.message").value(containsString("refusé par la banque")));

		mvc.perform(get("/api/v1/subscriptions/status").cookie(cookie)).andExpect(jsonPath("$.status").value("inactive"));
	}

	@Test
	void aCardOfAnotherCustomerIsForbiddenWithTheCodePaymentMethodNotOwned() throws Exception {
		when(gateway.getCardPaymentMethod("pm_other")).thenReturn(new CardPaymentMethod("pm_other", "cus_other", "visa", "4242"));

		subscribe("price_month", "pm_other")
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("PAYMENT_METHOD_NOT_OWNED"));
		verify(gateway, never()).createSubscription(any(), any(), any(), any());
	}

	@Test
	void anAlreadyActiveSubscriptionIsAConflictWithAFrenchMessage() throws Exception {
		insertUser("active@test.com", "active", "cus_2", "sub_2");
		cookie = login("active@test.com");

		subscribe("price_month", "pm_1")
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("Vous avez déjà un abonnement actif."));
		verify(gateway, never()).createSubscription(any(), any(), any(), any());
	}

	@Test
	void aPriceThatIsNotAnOfferCannotBeBought() throws Exception {
		subscribe("price_cheap_hidden", "pm_1")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Cette offre n'existe pas ou n'est plus proposée."));
		verify(gateway, never()).createSubscription(any(), any(), any(), any());
	}

	@Test
	void theBillingAddressMustBeFilledInBeforeTheFirstPayment() throws Exception {
		when(gateway.getBillingInfo("cus_1", "sub@test.com")).thenReturn(BillingInfo.empty("sub@test.com"));

		subscribe("price_month", "pm_1")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("BILLING_INFO_REQUIRED"))
				.andExpect(jsonPath("$.message").value("Renseignez le nom et l'adresse de facturation avant de vous abonner."));
		verify(gateway, never()).createSubscription(any(), any(), any(), any());
	}

	@Test
	void malformedRequestsAreRefusedWithAMessageToDisplay() throws Exception {
		subscribe("{ \"priceId\": \"price_month\" }").andExpect(status().isBadRequest());
		subscribe("{ \"paymentMethodId\": \"pm_1\" }").andExpect(status().isBadRequest());
		subscribe("{ \"priceId\": \"n'importe quoi\", \"paymentMethodId\": \"pm_1\" }")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value(containsString("Identifiant d'offre invalide")));
	}

	@Test
	void subscribingRequiresAuthentication() throws Exception {
		mvc.perform(post("/api/v1/subscriptions").contentType(MediaType.APPLICATION_JSON)
				.content("{ \"priceId\": \"price_month\", \"paymentMethodId\": \"pm_1\" }")).andExpect(status().isForbidden());
	}

	@Test
	void theCheckoutAndPortalRoutesAreGone() throws Exception {
		mvc.perform(post("/api/v1/subscriptions/checkout").cookie(cookie).contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().is4xxClientError());
		mvc.perform(post("/api/v1/subscriptions/customer-portal").cookie(cookie).contentType(MediaType.APPLICATION_JSON).content("{}"))
				.andExpect(status().is4xxClientError());
	}

	@Test
	void afterACancellationTheStatusIsCancelAtPeriodEndAndTheAccountStaysWritable() throws Exception {
		jdbc.update("UPDATE users SET stripe_subscription_status = 'cancel_at_period_end', stripe_id_subscription = 'sub_9', current_period_end = 1800000000 WHERE id = ?", user);
		// L'utilisateur est déjà chargé par la connexion : on vide le cache pour relire la ligne modifiée
		entityManager.clear();

		mvc.perform(get("/api/v1/subscriptions/status").cookie(cookie))
				.andExpect(jsonPath("$.status").value("cancel_at_period_end"))
				.andExpect(jsonPath("$.readOnly").value(false))
				.andExpect(jsonPath("$.currentPeriodEnd").value(containsString("2027-01-15")));
	}
}
