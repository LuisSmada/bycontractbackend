package com.beyond.bycontract.support;

import com.beyond.bycontract.email.domain.model.SupportConfirmation;
import com.beyond.bycontract.email.domain.model.SupportEmail;
import com.beyond.bycontract.email.domain.repository.EmailRepository;
import com.beyond.bycontract.privacy.application.service.DataRetentionService;
import com.beyond.bycontract.privacy.domain.repository.PersonalDataExporter;
import com.beyond.bycontract.support.application.service.SupportMessageDispatcher;
import com.beyond.bycontract.user.domain.repository.UserDataPurger;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** POST /support/messages tel que le front l'appelle : enregistrement, limites, envoi de l'e-mail, reprise et RGPD. */
@SpringBootTest(properties = "app.support.email=support@test.local")
@AutoConfigureMockMvc
@Transactional
class SupportApiIntegrationTest {

	@MockitoBean
	private EmailRepository emailRepository;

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
	@Autowired
	private Clock clock;
	@Autowired
	private SupportMessageDispatcher dispatcher;
	@Autowired
	private DataRetentionService retentionService;
	@Autowired
	private PersonalDataExporter exporter;
	@Autowired
	private UserDataPurger purger;

	private UUID user;
	private Cookie cookie;

	@BeforeEach
	void seed() throws Exception {
		user = UUID.randomUUID();
		jdbc.update("INSERT INTO users (id, email, first_name, last_name, passwd, role, stripe_subscription_status, created_at, modified_at) VALUES (?, 'ada@test.com', 'Ada', 'Lovelace', ?, 'USER', 'past_due', now(), now())",
				user, passwordEncoder.encode("motdepasse1"));
		cookie = login("ada@test.com");
	}

	private Cookie login(String email) throws Exception {
		Cookie jwt = mvc.perform(post("/api/v1/auth/login").with(request -> {
							request.setRemoteAddr("10.4." + ThreadLocalRandom.current().nextInt(256) + "." + ThreadLocalRandom.current().nextInt(256));
							return request;
						}).contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("email", email, "password", "motdepasse1"))))
				.andExpect(status().isOk()).andReturn().getResponse().getCookie("jwt");
		assertNotNull(jwt);
		return jwt;
	}

	private org.springframework.test.web.servlet.ResultActions send(String json) throws Exception {
		return mvc.perform(post("/api/v1/support/messages").cookie(cookie).contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private org.springframework.test.web.servlet.ResultActions send(String category, String message) throws Exception {
		return send(objectMapper.writeValueAsString(Map.of("category", category, "message", message, "pagePath", "/fr/contracts")));
	}

	private UUID sendAndGetId(String message) throws Exception {
		MvcResult result = send("BUG", message).andExpect(status().isAccepted()).andReturn();
		return UUID.fromString(objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText());
	}

	private int countMessages() {
		entityManager.flush();
		return jdbc.queryForObject("SELECT count(*) FROM support_messages WHERE user_id = ?", Integer.class, user);
	}

	private String column(UUID id, String column) {
		entityManager.flush();
		return jdbc.queryForObject("SELECT " + column + "::text FROM support_messages WHERE id = ?", String.class, id);
	}

	private LocalDateTime now() {
		return LocalDateTime.now(clock);
	}

	@Test
	void aMessageIsAcceptedStoredAndThenEmailedToTheSupportWithTheAccountAsReplyTo() throws Exception {
		UUID id = sendAndGetId("Le PDF ne se télécharge pas depuis la page Contrats.");

		assertEquals("RECEIVED", column(id, "status"));
		// 202 sans attendre l'e-mail : rien n'est encore parti
		verify(emailRepository, never()).sendSupportMessageEmail(any());

		assertTrue(dispatcher.dispatch(id));

		ArgumentCaptor<SupportEmail> email = ArgumentCaptor.forClass(SupportEmail.class);
		verify(emailRepository).sendSupportMessageEmail(email.capture());
		assertEquals("support@test.local", email.getValue().to());
		assertEquals("ada@test.com", email.getValue().replyTo());
		assertEquals("Un problème technique", email.getValue().categoryLabel());
		assertEquals("Le PDF ne se télécharge pas depuis la page Contrats.", email.getValue().message());
		assertEquals("Ada Lovelace", email.getValue().userName());
		assertEquals(user, email.getValue().userId());
		assertEquals("/fr/contracts", email.getValue().pagePath());
		assertEquals("past_due", email.getValue().subscriptionStatus());
		assertEquals(id, email.getValue().messageId());
		assertEquals("EMAILED", column(id, "status"));
		assertNotNull(column(id, "emailed_at"));
	}

	@Test
	void theResponseCarriesTheIdAndTheReceptionDate() throws Exception {
		send("QUESTION", "Une question").andExpect(status().isAccepted())
				.andExpect(jsonPath("$.id").isNotEmpty())
				.andExpect(jsonPath("$.receivedAt").isNotEmpty());
	}

	@Test
	void anUnpaidOrReadOnlyAccountCanWriteToTheSupport() throws Exception {
		send("BILLING", "Mon paiement a échoué").andExpect(status().isAccepted());

		jdbc.update("UPDATE users SET stripe_subscription_status = 'canceled' WHERE id = ?", user);
		entityManager.flush();
		entityManager.clear();
		send("BILLING", "Je veux me réabonner").andExpect(status().isAccepted());

		assertEquals(2, countMessages());
	}

	@Test
	void invalidRequestsAreBadRequests() throws Exception {
		send("URGENT", "Bonjour").andExpect(status().isBadRequest());
		send("{ \"message\": \"Bonjour\" }").andExpect(status().isBadRequest());
		send("BUG", "   ").andExpect(status().isBadRequest());
		send("{ \"category\": \"BUG\" }").andExpect(status().isBadRequest());
		send("BUG", "a".repeat(2001)).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Le message ne peut pas dépasser 2000 caractères."));
		send("{ \"category\": \"BUG\", \"message\": \"Bonjour\", \"pagePath\": \"/" + "a".repeat(200) + "\" }").andExpect(status().isBadRequest());
		send("{ \"category\": \"BUG\", \"message\": \"Bonjour\", \"surprise\": true }").andExpect(status().isBadRequest());

		send("BUG", "a".repeat(2000)).andExpect(status().isAccepted());
		assertEquals(1, countMessages());
	}

	@Test
	void aSessionIsRequired() throws Exception {
		mvc.perform(post("/api/v1/support/messages").contentType(MediaType.APPLICATION_JSON).content("{ \"category\": \"BUG\", \"message\": \"Bonjour\" }"))
				.andExpect(status().isForbidden());
	}

	@Test
	void theSixthMessageInAnHourIsRefusedWithRetryAfter() throws Exception {
		for (int i = 1; i <= 5; i++) {
			send("BUG", "Message numéro " + i).andExpect(status().isAccepted());
		}

		MvcResult refused = send("BUG", "Message numéro 6").andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.code").value("RATE_LIMITED")).andReturn();

		long retryAfter = Long.parseLong(refused.getResponse().getHeader("Retry-After"));
		assertTrue(retryAfter >= 1 && retryAfter <= 3600, "Retry-After = " + retryAfter);
		assertEquals(5, countMessages());
	}

	@Test
	void theTwentyFirstMessageInADayIsRefusedEvenWhenTheHourIsFree() throws Exception {
		LocalDateTime oldest = now().minusHours(2).minusMinutes(30);
		for (int i = 0; i < 20; i++) {
			jdbc.update("INSERT INTO support_messages (id, user_id, category, message, status, email_attempts, created_at) VALUES (?, ?, 'BUG', ?, 'EMAILED', 1, ?)",
					UUID.randomUUID(), user, "ancien " + i, oldest.plusMinutes(i));
		}

		MvcResult refused = send("BUG", "Encore un").andExpect(status().isTooManyRequests()).andReturn();

		long retryAfter = Long.parseLong(refused.getResponse().getHeader("Retry-After"));
		assertTrue(retryAfter > 3600 && retryAfter <= 86_400, "Retry-After = " + retryAfter);
	}

	@Test
	void theLimitIsPerUser() throws Exception {
		for (int i = 1; i <= 5; i++) {
			send("BUG", "Message " + i).andExpect(status().isAccepted());
		}

		UUID other = UUID.randomUUID();
		jdbc.update("INSERT INTO users (id, email, first_name, last_name, passwd, role, stripe_subscription_status, created_at, modified_at) VALUES (?, 'bob@test.com', 'Bob', 'Martin', ?, 'USER', 'active', now(), now())",
				other, passwordEncoder.encode("motdepasse1"));
		Cookie bob = login("bob@test.com");

		mvc.perform(post("/api/v1/support/messages").cookie(bob).contentType(MediaType.APPLICATION_JSON).content("{ \"category\": \"BUG\", \"message\": \"Bonjour\" }"))
				.andExpect(status().isAccepted());
	}

	@Test
	void theUserGetsAnAcknowledgementOnlyOnceTheSupportHasReceivedTheMessage() throws Exception {
		UUID id = sendAndGetId("Le PDF ne se télécharge pas.");
		// Rien n'est parti tant que le message n'est pas chez le support
		verify(emailRepository, never()).sendSupportConfirmationEmail(any());

		dispatcher.dispatch(id);
		dispatcher.dispatch(id);

		ArgumentCaptor<SupportConfirmation> confirmation = ArgumentCaptor.forClass(SupportConfirmation.class);
		verify(emailRepository, times(1)).sendSupportConfirmationEmail(confirmation.capture());
		assertEquals("ada@test.com", confirmation.getValue().to());
		assertEquals("Ada", confirmation.getValue().firstName());
		assertEquals("Un problème technique", confirmation.getValue().categoryLabel());
		assertEquals("Le PDF ne se télécharge pas.", confirmation.getValue().message());
		assertEquals(id, confirmation.getValue().messageId());
	}

	@Test
	void noAcknowledgementIsSentWhenTheSupportDidNotGetTheMessageAndItIsSentOnTheRetry() throws Exception {
		doThrow(new RuntimeException("SMTP indisponible")).when(emailRepository).sendSupportMessageEmail(any());
		UUID id = sendAndGetId("Panne de messagerie");

		dispatcher.dispatch(id);
		verify(emailRepository, never()).sendSupportConfirmationEmail(any());

		doNothing().when(emailRepository).sendSupportMessageEmail(any());
		assertEquals(1, dispatcher.dispatchDue(now().plusHours(1)));
		verify(emailRepository, times(1)).sendSupportConfirmationEmail(any());
	}

	@Test
	void aFailedAcknowledgementNeverUndoesTheDeliveryToTheSupport() throws Exception {
		doThrow(new RuntimeException("SMTP indisponible")).when(emailRepository).sendSupportConfirmationEmail(any());
		UUID id = sendAndGetId("Accusé en panne");

		assertTrue(dispatcher.dispatch(id));

		assertEquals("EMAILED", column(id, "status"));
		verify(emailRepository, times(1)).sendSupportMessageEmail(any());
	}

	@Test
	void theSameMessageSentTwiceInARowIsStoredAndEmailedOnce() throws Exception {
		UUID first = sendAndGetId("Double clic");
		UUID second = sendAndGetId("Double clic");

		assertEquals(first, second);
		assertEquals(1, countMessages());
		dispatcher.dispatch(first);
		dispatcher.dispatch(second);
		verify(emailRepository, times(1)).sendSupportMessageEmail(any());
	}

	@Test
	void aDuplicateDoesNotCountAgainstTheLimit() throws Exception {
		for (int i = 0; i < 4; i++) {
			send("BUG", "Doublon").andExpect(status().isAccepted());
		}
		for (int i = 1; i <= 4; i++) {
			send("BUG", "Autre " + i).andExpect(status().isAccepted());
		}
		assertEquals(5, countMessages());
		send("BUG", "Autre 5").andExpect(status().isTooManyRequests());
	}

	@Test
	void aMessageThatCouldNotBeSentStaysStoredIsRetriedAndTheFrontStillGets202() throws Exception {
		doThrow(new RuntimeException("SMTP indisponible")).when(emailRepository).sendSupportMessageEmail(any());
		UUID id = sendAndGetId("Panne de messagerie");

		assertFalse(dispatcher.dispatch(id));
		assertEquals("EMAIL_FAILED", column(id, "status"));
		assertEquals("1", column(id, "email_attempts"));

		// Pas encore l'heure de la reprise
		assertEquals(0, dispatcher.dispatchDue(now()));
		verify(emailRepository, times(1)).sendSupportMessageEmail(any());

		// Le service est rétabli : la reprise livre le message
		reset(emailRepository);
		doNothing().when(emailRepository).sendSupportMessageEmail(any());
		assertEquals(1, dispatcher.dispatchDue(now().plusHours(1)));
		assertEquals("EMAILED", column(id, "status"));
		assertEquals(0, dispatcher.dispatchDue(now().plusDays(1)));
	}

	@Test
	void afterThreeFailedAttemptsTheMessageStaysInEmailFailedAndIsNotRetriedAnymore() throws Exception {
		doThrow(new RuntimeException("SMTP indisponible")).when(emailRepository).sendSupportMessageEmail(any());
		UUID id = sendAndGetId("Panne durable");

		dispatcher.dispatch(id);
		dispatcher.dispatchDue(now().plusHours(1));
		dispatcher.dispatchDue(now().plusDays(1));

		assertEquals("EMAIL_FAILED", column(id, "status"));
		assertEquals("3", column(id, "email_attempts"));
		assertNull(column(id, "next_attempt_at"));
		reset(emailRepository);
		assertEquals(0, dispatcher.dispatchDue(now().plusDays(30)));
		verify(emailRepository, never()).sendSupportMessageEmail(any());
	}

	@Test
	void aMessageNobodyPickedUpIsTakenOverByTheScheduledRetry() throws Exception {
		UUID id = sendAndGetId("Arrêt du serveur avant l'envoi");

		assertEquals(0, dispatcher.dispatchDue(now()));
		assertEquals(1, dispatcher.dispatchDue(now().plusMinutes(10)));
		assertEquals("EMAILED", column(id, "status"));
	}

	@Test
	void theMessagesAreInTheExportAndDeletedWithTheAccount() throws Exception {
		sendAndGetId("Mes données");
		entityManager.flush();

		List<?> exported = (List<?>) exporter.export(user).get("supportMessages");
		assertEquals(1, exported.size());
		assertTrue(exported.get(0).toString().contains("Mes données"));

		purger.purge(user, "ada@test.com");

		assertEquals(0, countMessages());
	}

	@Test
	void messagesOlderThanTheRetentionAreDeleted() {
		jdbc.update("INSERT INTO support_messages (id, user_id, category, message, status, email_attempts, created_at) VALUES (?, ?, 'BUG', 'vieux', 'EMAILED', 1, ?)",
				UUID.randomUUID(), user, now().minusDays(366));
		jdbc.update("INSERT INTO support_messages (id, user_id, category, message, status, email_attempts, created_at) VALUES (?, ?, 'BUG', 'récent', 'EMAILED', 1, ?)",
				UUID.randomUUID(), user, now().minusDays(30));
		entityManager.clear();

		retentionService.applyRetention();

		assertEquals(List.of("récent"), jdbc.queryForList("SELECT message FROM support_messages WHERE user_id = ?", String.class, user));
	}
}
