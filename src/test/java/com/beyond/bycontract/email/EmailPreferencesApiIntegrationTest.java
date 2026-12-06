package com.beyond.bycontract.email;

import com.beyond.bycontract.email.application.service.UnsubscribeService;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Préférences d'e-mail et désinscription par lien, tels que le front et les clients de messagerie les appellent. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class EmailPreferencesApiIntegrationTest {

	@Autowired
	private MockMvc mvc;
	@Autowired
	private ObjectMapper objectMapper;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private PasswordEncoder passwordEncoder;
	@Autowired
	private UnsubscribeService unsubscribeService;

	private UUID user;
	private Cookie cookie;

	@BeforeEach
	void seed() throws Exception {
		user = UUID.randomUUID();
		jdbc.update("INSERT INTO users (id, email, first_name, last_name, passwd, role, stripe_subscription_status, created_at, modified_at) VALUES (?, 'prefs@test.com', 'Ada', 'Lovelace', ?, 'USER', 'active', now(), now())",
				user, passwordEncoder.encode("motdepasse1"));
		cookie = mvc.perform(post("/api/v1/auth/login").with(request -> {
							// Le limiteur de tentatives est par adresse IP et partagé entre les tests : une adresse distincte par test
							request.setRemoteAddr("10.1." + ThreadLocalRandom.current().nextInt(256) + "." + ThreadLocalRandom.current().nextInt(256));
							return request;
						}).contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("email", "prefs@test.com", "password", "motdepasse1"))))
				.andExpect(status().isOk()).andReturn().getResponse().getCookie("jwt");
		assertNotNull(cookie);
	}

	private String unsubscribeToken() {
		String url = unsubscribeService.urlFor(user);
		return url.substring(url.indexOf("token=") + 6);
	}

	@Test
	void preferencesDefaultToEverythingOnWithTheStandardReminderDays() throws Exception {
		mvc.perform(get("/api/v1/users/me/notification-preferences").cookie(cookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.emailNotifications").value(true))
				.andExpect(jsonPath("$.weeklyDigest").value(true))
				.andExpect(jsonPath("$.reminderOffsetsDays.length()").value(6))
				.andExpect(jsonPath("$.reminderOffsetsDays[0]").value(60))
				.andExpect(jsonPath("$.reminderOffsetsDays[1]").value(30))
				.andExpect(jsonPath("$.reminderOffsetsDays[2]").value(14))
				.andExpect(jsonPath("$.reminderOffsetsDays[3]").value(7))
				.andExpect(jsonPath("$.reminderOffsetsDays[4]").value(1))
				.andExpect(jsonPath("$.reminderOffsetsDays[5]").value(0));
	}

	@Test
	void patchIsPartialAndSortsTheReminderDays() throws Exception {
		mvc.perform(patch("/api/v1/users/me/notification-preferences").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
						.content("{ \"reminderOffsetsDays\": [1, 90, 7], \"weeklyDigest\": false }"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.emailNotifications").value(true))
				.andExpect(jsonPath("$.weeklyDigest").value(false))
				.andExpect(jsonPath("$.reminderOffsetsDays.length()").value(3))
				.andExpect(jsonPath("$.reminderOffsetsDays[0]").value(90))
				.andExpect(jsonPath("$.reminderOffsetsDays[2]").value(1));

		// Les autres champs sont inchangés
		mvc.perform(patch("/api/v1/users/me/notification-preferences").cookie(cookie).contentType(MediaType.APPLICATION_JSON).content("{ \"emailNotifications\": false }"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.emailNotifications").value(false))
				.andExpect(jsonPath("$.weeklyDigest").value(false))
				.andExpect(jsonPath("$.reminderOffsetsDays.length()").value(3));

		// Le même interrupteur que PATCH /users/{id}
		mvc.perform(get("/api/v1/users/me/notification-preferences").cookie(cookie)).andExpect(jsonPath("$.emailNotifications").value(false));

		mvc.perform(patch("/api/v1/users/me/notification-preferences").cookie(cookie).contentType(MediaType.APPLICATION_JSON).content("{ \"reminderOffsetsDays\": [30, 0] }"))
				.andExpect(status().isOk());
		mvc.perform(get("/api/v1/users/me/notification-preferences").cookie(cookie))
				.andExpect(jsonPath("$.reminderOffsetsDays.length()").value(2))
				.andExpect(jsonPath("$.reminderOffsetsDays[0]").value(30))
				.andExpect(jsonPath("$.reminderOffsetsDays[1]").value(0));
	}

	@Test
	void anEmptyListIsOnlyAcceptedWhileEmailsAreSwitchedOff() throws Exception {
		mvc.perform(patch("/api/v1/users/me/notification-preferences").cookie(cookie).contentType(MediaType.APPLICATION_JSON).content("{ \"reminderOffsetsDays\": [] }"))
				.andExpect(status().isBadRequest());

		mvc.perform(patch("/api/v1/users/me/notification-preferences").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
						.content("{ \"emailNotifications\": false, \"reminderOffsetsDays\": [] }"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.emailNotifications").value(false))
				.andExpect(jsonPath("$.reminderOffsetsDays.length()").value(0));

		// Réactiver les e-mails sans choisir de jour est refusé, et rien n'a changé
		mvc.perform(patch("/api/v1/users/me/notification-preferences").cookie(cookie).contentType(MediaType.APPLICATION_JSON).content("{ \"emailNotifications\": true }"))
				.andExpect(status().isBadRequest());
		mvc.perform(get("/api/v1/users/me/notification-preferences").cookie(cookie)).andExpect(jsonPath("$.emailNotifications").value(false));

		mvc.perform(patch("/api/v1/users/me/notification-preferences").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
						.content("{ \"emailNotifications\": true, \"reminderOffsetsDays\": [7] }"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.emailNotifications").value(true))
				.andExpect(jsonPath("$.reminderOffsetsDays.length()").value(1));
	}

	@Test
	void unauthorizedDuplicateOrTooManyReminderDaysAndUnknownFieldsAreRejected() throws Exception {
		mvc.perform(patch("/api/v1/users/me/notification-preferences").cookie(cookie).contentType(MediaType.APPLICATION_JSON).content("{ \"reminderOffsetsDays\": [5] }"))
				.andExpect(status().isBadRequest());
		mvc.perform(patch("/api/v1/users/me/notification-preferences").cookie(cookie).contentType(MediaType.APPLICATION_JSON).content("{ \"reminderOffsetsDays\": [7, 7, 30] }"))
				.andExpect(status().isBadRequest());
		mvc.perform(patch("/api/v1/users/me/notification-preferences").cookie(cookie).contentType(MediaType.APPLICATION_JSON).content("{ \"reminderOffsetsDays\": [90, 60, 30, 14, 7, 3, 1, 0, 0] }"))
				.andExpect(status().isBadRequest());
		mvc.perform(patch("/api/v1/users/me/notification-preferences").cookie(cookie).contentType(MediaType.APPLICATION_JSON).content("{ \"surprise\": true }"))
				.andExpect(status().isBadRequest());
		mvc.perform(get("/api/v1/users/me/notification-preferences")).andExpect(status().isForbidden());

		// Un refus ne change rien
		mvc.perform(get("/api/v1/users/me/notification-preferences").cookie(cookie)).andExpect(jsonPath("$.reminderOffsetsDays.length()").value(6));
	}

	@Test
	void preferencesStayEditableWhenTheAccountIsReadOnly() throws Exception {
		jdbc.update("UPDATE users SET stripe_subscription_status = 'canceled' WHERE id = ?", user);

		mvc.perform(patch("/api/v1/users/me/notification-preferences").cookie(cookie).contentType(MediaType.APPLICATION_JSON).content("{ \"emailNotifications\": false }"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.emailNotifications").value(false));
	}

	@Test
	void theUnsubscribeLinkAsksForConfirmationAndOnlyThePostUnsubscribes() throws Exception {
		mvc.perform(get("/api/v1/email/unsubscribe").param("token", unsubscribeToken()))
				.andExpect(status().isOk())
				.andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
				.andExpect(content().string(containsString("Me désinscrire")));
		mvc.perform(get("/api/v1/users/me/notification-preferences").cookie(cookie)).andExpect(jsonPath("$.emailNotifications").value(true));

		mvc.perform(post("/api/v1/email/unsubscribe").param("token", unsubscribeToken()))
				.andExpect(status().isOk())
				.andExpect(content().string(containsString("Vous êtes désinscrit")));
		mvc.perform(get("/api/v1/users/me/notification-preferences").cookie(cookie)).andExpect(jsonPath("$.emailNotifications").value(false));
	}

	@Test
	void oneClickUnsubscribeFromTheMailClientWorks() throws Exception {
		mvc.perform(post("/api/v1/email/unsubscribe").param("token", unsubscribeToken())
						.contentType(MediaType.APPLICATION_FORM_URLENCODED).content("List-Unsubscribe=One-Click"))
				.andExpect(status().isOk());

		mvc.perform(get("/api/v1/users/me/notification-preferences").cookie(cookie)).andExpect(jsonPath("$.emailNotifications").value(false));
	}

	@Test
	void invalidLinksAreRefusedWithoutEchoingTheToken() throws Exception {
		mvc.perform(get("/api/v1/email/unsubscribe").param("token", "<script>alert(1)</script>"))
				.andExpect(status().isBadRequest())
				.andExpect(content().string(not(containsString("<script>alert"))));
		mvc.perform(post("/api/v1/email/unsubscribe").param("token", user + ".0000")).andExpect(status().isBadRequest());
		mvc.perform(post("/api/v1/email/unsubscribe")).andExpect(status().isBadRequest());

		mvc.perform(get("/api/v1/users/me/notification-preferences").cookie(cookie)).andExpect(jsonPath("$.emailNotifications").value(true));
	}
}
