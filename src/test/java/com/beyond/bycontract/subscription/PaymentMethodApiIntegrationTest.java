package com.beyond.bycontract.subscription;

import com.beyond.bycontract.subscription.application.port.PaymentGateway;
import com.beyond.bycontract.subscription.application.port.PaymentGateway.CardPaymentMethod;
import com.beyond.bycontract.subscription.domain.exception.PaymentFailedException;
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
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Changement de carte dans l'application : un compte impayé (lecture seule) doit pouvoir payer, et un refus de la banque donne 400. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PaymentMethodApiIntegrationTest {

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

	private UUID user;
	private Cookie cookie;

	@BeforeEach
	void seed() throws Exception {
		user = UUID.randomUUID();
		jdbc.update("INSERT INTO users (id, email, first_name, last_name, passwd, role, stripe_subscription_status, stripe_id_customer, stripe_id_subscription, created_at, modified_at) VALUES (?, 'card@test.com', 'Ada', 'Lovelace', ?, 'USER', 'past_due', 'cus_1', 'sub_1', now(), now())",
				user, passwordEncoder.encode("motdepasse1"));
		cookie = mvc.perform(post("/api/v1/auth/login").with(request -> {
							request.setRemoteAddr("10.2." + ThreadLocalRandom.current().nextInt(256) + "." + ThreadLocalRandom.current().nextInt(256));
							return request;
						}).contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("email", "card@test.com", "password", "motdepasse1"))))
				.andExpect(status().isOk()).andReturn().getResponse().getCookie("jwt");
		assertNotNull(cookie);
	}

	private org.springframework.test.web.servlet.ResultActions putCard(String paymentMethodId) throws Exception {
		return mvc.perform(put("/api/v1/subscriptions/payment-method").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
				.content("{ \"paymentMethodId\": \"" + paymentMethodId + "\" }"));
	}

	@Test
	void anUnpaidAccountCanStillGetASetupIntent() throws Exception {
		when(gateway.createSetupIntent(eq(user), eq("cus_1"))).thenReturn("seti_1_secret_abc");

		mvc.perform(post("/api/v1/subscriptions/setup-intent").cookie(cookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.clientSecret").value("seti_1_secret_abc"));
	}

	@Test
	void anUnpaidAccountCanPayWithANewCardAndGetsTheCardBack() throws Exception {
		when(gateway.getCardPaymentMethod("pm_ok")).thenReturn(new CardPaymentMethod("pm_ok", "cus_1", "visa", "4242"));
		when(gateway.getSubscription("sub_1")).thenReturn(new PaymentGateway.SubscriptionSnapshot("active", false));

		putCard("pm_ok")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("active"))
				.andExpect(jsonPath("$.cardBrand").value("visa"))
				.andExpect(jsonPath("$.cardLast4").value("4242"));
	}

	@Test
	void aPaymentRefusedByTheBankIsABadRequestNotA402() throws Exception {
		when(gateway.getCardPaymentMethod("pm_bad")).thenReturn(new CardPaymentMethod("pm_bad", "cus_1", "visa", "0341"));
		doThrow(new PaymentFailedException("Le paiement a été refusé par la banque. Vérifiez votre carte ou essayez-en une autre."))
				.when(gateway).payLatestOpenInvoice(anyString(), anyString());

		putCard("pm_bad")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("refusé par la banque")));
	}

	@Test
	void aCardOfAnotherCustomerIsForbidden() throws Exception {
		when(gateway.getCardPaymentMethod("pm_other")).thenReturn(new CardPaymentMethod("pm_other", "cus_other", "visa", "4242"));

		putCard("pm_other")
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("PAYMENT_METHOD_NOT_OWNED"));
		org.mockito.Mockito.verify(gateway, org.mockito.Mockito.never()).setDefaultPaymentMethod(any(), any(), any());
	}

	@Test
	void bothRoutesRequireAuthentication() throws Exception {
		// Sans session : 403 sans corps, donc sans code
		mvc.perform(post("/api/v1/subscriptions/setup-intent")).andExpect(status().isForbidden())
				.andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().string(""));
		mvc.perform(put("/api/v1/subscriptions/payment-method").contentType(MediaType.APPLICATION_JSON).content("{ \"paymentMethodId\": \"pm_1\" }"))
				.andExpect(status().isForbidden());
	}
}
