package com.beyond.bycontract.subscription;

import com.beyond.bycontract.subscription.application.port.PaymentGateway;
import com.beyond.bycontract.subscription.domain.model.BillingInfo;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Informations de facturation avant le premier paiement : accessibles pendant l'essai et sans abonnement, jamais d'erreur d'état. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class BillingInfoApiIntegrationTest {

	private static final String BODY = """
			{ "name": "ACME SAS", "email": "compta@acme.fr", "line1": "12 rue de la Paix", "line2": "", "city": "Paris", "postalCode": "75002", "country": "fr" }
			""";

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
	private EntityManager entityManager;

	private UUID user;
	private Cookie cookie;

	private void account(String subscriptionStatus, String customer, String trialEnd) throws Exception {
		user = UUID.randomUUID();
		jdbc.update("INSERT INTO users (id, email, first_name, last_name, passwd, role, stripe_subscription_status, stripe_id_customer, trial_end_date, created_at, modified_at) VALUES (?, 'ada@test.com', 'Ada', 'Lovelace', ?, 'USER', ?, ?, " + trialEnd + ", now(), now())",
				user, passwordEncoder.encode("motdepasse1"), subscriptionStatus, customer);
		cookie = mvc.perform(post("/api/v1/auth/login").with(request -> {
							request.setRemoteAddr("10.5." + ThreadLocalRandom.current().nextInt(256) + "." + ThreadLocalRandom.current().nextInt(256));
							return request;
						}).contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("email", "ada@test.com", "password", "motdepasse1"))))
				.andExpect(status().isOk()).andReturn().getResponse().getCookie("jwt");
		assertNotNull(cookie);
	}

	private ResultActions save(String body) throws Exception {
		return mvc.perform(put("/api/v1/subscriptions/billing-info").cookie(cookie).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	@Test
	void anAddressNeverFilledInIsAnEmptyAnswerNotAnError() throws Exception {
		account("trialing", null, "now() + interval '5 days'");

		mvc.perform(get("/api/v1/subscriptions/billing-info").cookie(cookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value(""))
				.andExpect(jsonPath("$.email").value("ada@test.com"))
				.andExpect(jsonPath("$.line1").value(""))
				.andExpect(jsonPath("$.line2").value(nullValue()))
				.andExpect(jsonPath("$.city").value(""))
				.andExpect(jsonPath("$.postalCode").value(""))
				.andExpect(jsonPath("$.country").value("FR"));
		verify(gateway, never()).getBillingInfo(any(), any());
	}

	@Test
	void theOldDetailsPathStillAnswersTheSame() throws Exception {
		account("trialing", null, "now() + interval '5 days'");

		mvc.perform(get("/api/v1/subscriptions/details").cookie(cookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.line1").value(""));
	}

	@ParameterizedTest
	@ValueSource(strings = {"trialing", "inactive", "canceled", "past_due"})
	void theBillingInfoCanBeSavedWhateverTheSubscriptionStateAndWithoutAStripeCustomer(String state) throws Exception {
		account(state, null, "now() + interval '5 days'");
		when(gateway.createCustomer(eq(user), eq("ada@test.com"), eq("Ada Lovelace"))).thenReturn("cus_new");

		save(BODY)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.name").value("ACME SAS"))
				.andExpect(jsonPath("$.line1").value("12 rue de la Paix"))
				.andExpect(jsonPath("$.line2").value(nullValue()))
				.andExpect(jsonPath("$.country").value("FR"));

		verify(gateway).updateBillingInfo("cus_new", new BillingInfo("ACME SAS", "compta@acme.fr", "12 rue de la Paix", null, "Paris", "75002", "FR"));
		entityManager.flush();
		assertEquals("cus_new", jdbc.queryForObject("SELECT stripe_id_customer FROM users WHERE id = ?", String.class, user));
	}

	@Test
	void aSecondSaveReusesTheCustomer() throws Exception {
		account("trialing", null, "now() + interval '5 days'");
		when(gateway.createCustomer(any(), any(), any())).thenReturn("cus_new");

		save(BODY).andExpect(status().isOk());
		entityManager.flush();
		entityManager.clear();
		save(BODY).andExpect(status().isOk());

		verify(gateway, times(1)).createCustomer(any(), any(), any());
		verify(gateway, times(2)).updateBillingInfo(eq("cus_new"), any());
	}

	@Test
	void anAddressSavedBeforeThePaymentIsReturnedAsIs() throws Exception {
		account("trialing", "cus_1", "now() + interval '5 days'");
		when(gateway.getBillingInfo("cus_1", "ada@test.com"))
				.thenReturn(new BillingInfo("ACME SAS", "compta@acme.fr", "12 rue de la Paix", "Bâtiment B", "Paris", "75002", "FR"));

		mvc.perform(get("/api/v1/subscriptions/billing-info").cookie(cookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.line1").value("12 rue de la Paix"))
				.andExpect(jsonPath("$.line2").value("Bâtiment B"));
	}

	@Test
	void validationErrorsAreBadRequestsWithAFrenchMessageToShowAsIs() throws Exception {
		account("trialing", null, "now() + interval '5 days'");

		save("{ \"name\": \"\", \"email\": \"\", \"line1\": \"\", \"city\": \"\", \"postalCode\": \"\", \"country\": \"FR\" }")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Le nom ou la raison sociale est requis. L'e-mail de facturation est requis. L'adresse est requise. La ville est requise. Le code postal est requis."));
		save(BODY.replace("75002", "7500"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Le code postal n'est pas valide pour le pays FR."));
		save(BODY.replace("\"fr\"", "\"de\""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Ce pays n'est pas accepté. Pays disponibles : FR, BE, CH, LU, CA, ES, GB, US."));

		verify(gateway, never()).createCustomer(any(), any(), any());
	}

	@Test
	void aSessionIsRequired() throws Exception {
		mvc.perform(get("/api/v1/subscriptions/billing-info")).andExpect(status().isForbidden());
		mvc.perform(put("/api/v1/subscriptions/billing-info").contentType(MediaType.APPLICATION_JSON).content(BODY)).andExpect(status().isForbidden());
	}
}
