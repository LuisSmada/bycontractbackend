package com.beyond.bycontract.user;

import com.beyond.bycontract.privacy.domain.repository.PersonalDataExporter;
import com.beyond.bycontract.user.domain.repository.UserDataPurger;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.hamcrest.Matchers.notNullValue;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Visite guidée mémorisée par compte : /auth/me et PUT /users/me/onboarding-tour tels que le front les appelle. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class OnboardingTourApiIntegrationTest {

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
	private PersonalDataExporter exporter;
	@Autowired
	private UserDataPurger purger;

	private UUID user;
	private Cookie cookie;

	@BeforeEach
	void seed() throws Exception {
		user = insertUser("ada@test.com", "active");
		cookie = login("ada@test.com");
	}

	private UUID insertUser(String email, String subscription) {
		UUID id = UUID.randomUUID();
		// Compte créé sans passer par l'inscription : la colonne de la visite guidée n'est pas renseignée
		jdbc.update("INSERT INTO users (id, email, first_name, last_name, passwd, role, stripe_subscription_status, created_at, modified_at) VALUES (?, ?, 'Ada', 'Lovelace', ?, 'USER', ?, now(), now())",
				id, email, passwordEncoder.encode("motdepasse1"), subscription);
		return id;
	}

	private Cookie login(String email) throws Exception {
		Cookie jwt = mvc.perform(post("/api/v1/auth/login").with(request -> {
							request.setRemoteAddr("10.6." + ThreadLocalRandom.current().nextInt(256) + "." + ThreadLocalRandom.current().nextInt(256));
							return request;
						}).contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("email", email, "password", "motdepasse1"))))
				.andExpect(status().isOk()).andReturn().getResponse().getCookie("jwt");
		assertNotNull(jwt);
		return jwt;
	}

	private ResultActions tour(String body) throws Exception {
		return mvc.perform(put("/api/v1/users/me/onboarding-tour").cookie(cookie).contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private ResultActions me() throws Exception {
		return mvc.perform(get("/api/v1/auth/me").cookie(cookie)).andExpect(status().isOk());
	}

	@Test
	void aTourNeverFinishedIsPendingWithNullDateAndStepAndTheFieldIsNeverAbsent() throws Exception {
		String body = me().andExpect(jsonPath("$.onboardingTour.status").value("PENDING"))
				.andExpect(jsonPath("$.onboardingTour.completedAt").value(nullValue()))
				.andExpect(jsonPath("$.onboardingTour.lastStep").value(nullValue()))
				.andReturn().getResponse().getContentAsString();

		// Les clés sont bien présentes avec la valeur null, pas omises
		assertTrue(body.contains("\"onboardingTour\":{\"status\":\"PENDING\",\"completedAt\":null,\"lastStep\":null}"), body);
	}

	@Test
	void completingTheTourReturnsTheUpdatedObjectAndMeReflectsIt() throws Exception {
		tour("{ \"status\": \"COMPLETED\", \"lastStep\": 6 }")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("COMPLETED"))
				.andExpect(jsonPath("$.completedAt").value(notNullValue()))
				.andExpect(jsonPath("$.lastStep").value(6));

		me().andExpect(jsonPath("$.onboardingTour.status").value("COMPLETED"))
				.andExpect(jsonPath("$.onboardingTour.completedAt").value(notNullValue()))
				.andExpect(jsonPath("$.onboardingTour.lastStep").value(6));
	}

	@Test
	void skippingKeepsTheStepWhereTheUserLeft() throws Exception {
		tour("{ \"status\": \"SKIPPED\", \"lastStep\": 3 }")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("SKIPPED"))
				.andExpect(jsonPath("$.lastStep").value(3));

		me().andExpect(jsonPath("$.onboardingTour.status").value("SKIPPED"));
	}

	@Test
	void theStepIsOptional() throws Exception {
		tour("{ \"status\": \"COMPLETED\" }")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("COMPLETED"))
				.andExpect(jsonPath("$.lastStep").value(nullValue()));
	}

	@Test
	void callingTwiceIsHarmlessAndTheLastValueWins() throws Exception {
		tour("{ \"status\": \"COMPLETED\", \"lastStep\": 6 }").andExpect(status().isOk());
		tour("{ \"status\": \"COMPLETED\", \"lastStep\": 6 }").andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("COMPLETED"));

		// Le bouton « Visite » relance la visite, puis l'utilisateur la quitte à l'étape 2
		tour("{ \"status\": \"SKIPPED\", \"lastStep\": 2 }").andExpect(status().isOk());
		me().andExpect(jsonPath("$.onboardingTour.status").value("SKIPPED"))
				.andExpect(jsonPath("$.onboardingTour.lastStep").value(2));

		tour("{ \"status\": \"COMPLETED\", \"lastStep\": 6 }").andExpect(status().isOk());
		me().andExpect(jsonPath("$.onboardingTour.status").value("COMPLETED"));
	}

	@Test
	void anInvalidStatusIsABadRequestWithAFrenchMessageAndChangesNothing() throws Exception {
		for (String body : new String[]{
				"{ \"status\": \"PENDING\" }", "{ \"status\": \"FINISHED\" }", "{ \"status\": \"completed\" }",
				"{ \"status\": \"\" }", "{ \"lastStep\": 3 }", "{}"}) {
			tour(body).andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.message").value("Le statut de la visite guidée doit être COMPLETED ou SKIPPED."));
		}
		me().andExpect(jsonPath("$.onboardingTour.status").value("PENDING"));
	}

	@Test
	void aStepOutsideOneToSixIsABadRequest() throws Exception {
		for (int step : new int[]{0, 7, -3}) {
			tour("{ \"status\": \"COMPLETED\", \"lastStep\": " + step + " }").andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.message").value("L'étape de la visite guidée doit être comprise entre 1 et 6."));
		}
		me().andExpect(jsonPath("$.onboardingTour.status").value("PENDING"));
	}

	@Test
	void anUnknownFieldIsABadRequestLikeEverywhereElse() throws Exception {
		tour("{ \"status\": \"COMPLETED\", \"userId\": \"" + UUID.randomUUID() + "\" }").andExpect(status().isBadRequest());
	}

	@Test
	void aReadOnlyAccountCanStillRecordTheTour() throws Exception {
		jdbc.update("UPDATE users SET stripe_subscription_status = 'canceled' WHERE id = ?", user);
		entityManager.clear();

		tour("{ \"status\": \"SKIPPED\", \"lastStep\": 1 }")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("SKIPPED"));
	}

	@Test
	void aSessionIsRequiredAndOnlyYourOwnStateChanges() throws Exception {
		mvc.perform(put("/api/v1/users/me/onboarding-tour").contentType(MediaType.APPLICATION_JSON).content("{ \"status\": \"COMPLETED\" }"))
				.andExpect(status().isForbidden());

		UUID other = insertUser("bob@test.com", "active");
		tour("{ \"status\": \"COMPLETED\", \"lastStep\": 6 }").andExpect(status().isOk());

		entityManager.flush();
		assertEquals("COMPLETED", jdbc.queryForObject("SELECT onboarding_tour_status FROM users WHERE id = ?", String.class, user));
		assertNull(jdbc.queryForObject("SELECT onboarding_tour_status FROM users WHERE id = ?", String.class, other));
	}

	@Test
	void anAccountCreatedByRegistrationStartsPendingAndIsStoredAsSuch() throws Exception {
		mvc.perform(post("/api/v1/auth/register").with(request -> {
							request.setRemoteAddr("10.7." + ThreadLocalRandom.current().nextInt(256) + "." + ThreadLocalRandom.current().nextInt(256));
							return request;
						}).contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("firstName", "Grace", "lastName", "Hopper", "email", "grace@test.com", "password", "motdepasse1", "acceptTerms", true))))
				.andExpect(status().isOk());

		entityManager.flush();
		assertEquals("PENDING", jdbc.queryForObject("SELECT onboarding_tour_status FROM users WHERE email = 'grace@test.com'", String.class));
	}

	@Test
	void theTourStateIsQueryableByRegistrationPeriod() throws Exception {
		tour("{ \"status\": \"SKIPPED\", \"lastStep\": 3 }").andExpect(status().isOk());
		entityManager.flush();

		Map<String, Object> row = jdbc.queryForMap("SELECT onboarding_tour_status AS status, onboarding_tour_last_step AS step, onboarding_tour_at AS at FROM users WHERE id = ?", user);
		assertEquals("SKIPPED", row.get("status"));
		assertEquals(3, row.get("step"));
		assertNotNull(row.get("at"));
	}

	@Test
	void theTourStateIsNotInThePersonalDataExportAndIsDeletedWithTheAccount() throws Exception {
		tour("{ \"status\": \"COMPLETED\", \"lastStep\": 6 }").andExpect(status().isOk());
		entityManager.flush();

		String account = exporter.export(user).get("account").toString();
		assertFalse(account.toLowerCase().contains("onboarding"), account);

		purger.purge(user, "ada@test.com");
		jdbc.update("DELETE FROM users WHERE id = ?", user);
		entityManager.flush();
		assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM users WHERE id = ? AND onboarding_tour_status IS NOT NULL", Integer.class, user));
	}
}
