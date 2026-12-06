package com.beyond.bycontract.contract;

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

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Mettre fin à un contrat : POST /contracts/{id}/terminate, tel que le front l'appelle. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ContractTerminationApiIntegrationTest {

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

	private UUID owner;
	private UUID company;
	private Cookie cookie;

	@BeforeEach
	void seed() throws Exception {
		owner = insertUser("owner@test.com");
		insertUser("other@test.com");
		company = UUID.randomUUID();
		jdbc.update("INSERT INTO companies (id, id_creator, name, created_at, modified_at) VALUES (?, ?, 'ACME SAS', now(), now())", company, owner);
		jdbc.update("INSERT INTO main_contact_companies (id_company, email, first_name, last_name, created_at, modified_at) VALUES (?, 'c@acme.fr', 'C', 'D', now(), now())", company);
		cookie = login("owner@test.com");
	}

	private UUID insertUser(String email) {
		UUID id = UUID.randomUUID();
		jdbc.update("INSERT INTO users (id, email, first_name, last_name, passwd, role, stripe_subscription_status, created_at, modified_at) VALUES (?, ?, 'Ada', 'Lovelace', ?, 'USER', 'active', now(), now())",
				id, email, passwordEncoder.encode("motdepasse1"));
		return id;
	}

	private Cookie login(String email) throws Exception {
		Cookie jwt = mvc.perform(post("/api/v1/auth/login").with(request -> {
							request.setRemoteAddr("10.3." + ThreadLocalRandom.current().nextInt(256) + "." + ThreadLocalRandom.current().nextInt(256));
							return request;
						}).contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("email", email, "password", "motdepasse1"))))
				.andExpect(status().isOk()).andReturn().getResponse().getCookie("jwt");
		assertNotNull(jwt);
		return jwt;
	}

	private UUID contract(String status) {
		UUID id = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO contracts (id, name, contract_type, contract_status, id_company, id_author, effective_date, expiration_date, auto_renew,
				                       value, archived, version, created_at, modified_at)
				VALUES (?, 'Maintenance ACME', 'MAINTENANCE', ?, ?, ?, ?, ?, false, 12000, false, 0, now(), now())
				""", id, status, company, owner, LocalDate.now().minusMonths(6), LocalDate.now().plusMonths(6));
		jdbc.update("INSERT INTO contract_contents (id_contract, body, plain_text, modified_at) VALUES (?, '{}'::jsonb, 't', now())", id);
		return id;
	}

	@Test
	void anActiveContractCanBeTerminatedAndKeepsItsEndDate() throws Exception {
		UUID id = contract("ACTIVE");

		mvc.perform(post("/api/v1/contracts/" + id + "/terminate").cookie(cookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("TERMINATED"))
				.andExpect(jsonPath("$.archived").value(true))
				.andExpect(jsonPath("$.terminationDate").value(notNullValue()));
		mvc.perform(get("/api/v1/contracts/" + id).cookie(cookie))
				.andExpect(jsonPath("$.status").value("TERMINATED"));
	}

	@Test
	void theReasonAndAPastEndDateAreRecorded() throws Exception {
		UUID id = contract("ACTIVE");
		LocalDate end = LocalDate.now().minusDays(3);

		mvc.perform(post("/api/v1/contracts/" + id + "/terminate").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
						.content("{ \"terminationDate\": \"" + end + "\", \"reason\": \"Prestation non conforme\" }"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("TERMINATED"))
				.andExpect(jsonPath("$.terminationDate").value(end.toString()))
				.andExpect(jsonPath("$.terminationReason").value("Prestation non conforme"));
	}

	@Test
	void aFutureEndDateOnlySchedulesTheEndAndLeavesTheContractInForce() throws Exception {
		UUID id = contract("ACTIVE");
		LocalDate end = LocalDate.now().plusDays(30);

		mvc.perform(post("/api/v1/contracts/" + id + "/terminate").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
						.content("{ \"terminationDate\": \"" + end + "\", \"reason\": \"Fin de mission\" }"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("ACTIVE"))
				.andExpect(jsonPath("$.archived").value(false))
				.andExpect(jsonPath("$.terminationDate").value(end.toString()))
				.andExpect(jsonPath("$.terminationReason").value("Fin de mission"));
	}

	@Test
	void anEndDateBeforeTheEffectiveDateOrATooLongReasonIsABadRequest() throws Exception {
		UUID id = contract("ACTIVE");

		mvc.perform(post("/api/v1/contracts/" + id + "/terminate").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
						.content("{ \"terminationDate\": \"" + LocalDate.now().minusYears(3) + "\" }"))
				.andExpect(status().isBadRequest());
		mvc.perform(post("/api/v1/contracts/" + id + "/terminate").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
						.content("{ \"reason\": \"" + "x".repeat(501) + "\" }"))
				.andExpect(status().isBadRequest());
		mvc.perform(get("/api/v1/contracts/" + id).cookie(cookie)).andExpect(jsonPath("$.status").value("ACTIVE"));
	}

	@Test
	void aScheduledEndCanBeCancelledOverHttpButNotWhenNothingIsScheduled() throws Exception {
		UUID id = contract("ACTIVE");
		mvc.perform(delete("/api/v1/contracts/" + id + "/terminate").cookie(cookie)).andExpect(status().isConflict());

		mvc.perform(post("/api/v1/contracts/" + id + "/terminate").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
						.content("{ \"terminationDate\": \"" + LocalDate.now().plusDays(30) + "\", \"reason\": \"Fin de mission\" }"))
				.andExpect(status().isOk());

		mvc.perform(delete("/api/v1/contracts/" + id + "/terminate").cookie(cookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("ACTIVE"))
				.andExpect(jsonPath("$.terminationDate").value(org.hamcrest.Matchers.nullValue()))
				.andExpect(jsonPath("$.terminationReason").value(org.hamcrest.Matchers.nullValue()));
	}

	@Test
	void aTerminatedContractIsLockedAndCannotBeUnarchived() throws Exception {
		UUID id = contract("ACTIVE");
		mvc.perform(post("/api/v1/contracts/" + id + "/terminate").cookie(cookie)).andExpect(status().isOk());

		mvc.perform(patch("/api/v1/contracts/" + id).cookie(cookie).contentType(MediaType.APPLICATION_JSON).content("{ \"name\": \"Autre nom\" }"))
				.andExpect(status().isConflict());
		mvc.perform(patch("/api/v1/contracts/" + id).cookie(cookie).contentType(MediaType.APPLICATION_JSON).content("{ \"archived\": false }"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("Un contrat résilié ne peut pas être désarchivé."));
		mvc.perform(get("/api/v1/contracts/" + id).cookie(cookie)).andExpect(jsonPath("$.archived").value(true));
	}

	@Test
	void anExpiredContractCannotBeUnarchived() throws Exception {
		UUID id = contract("EXPIRED");
		jdbc.update("UPDATE contracts SET archived = true WHERE id = ?", id);
		entityManager.clear();

		mvc.perform(patch("/api/v1/contracts/" + id).cookie(cookie).contentType(MediaType.APPLICATION_JSON).content("{ \"archived\": false }"))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value("Un contrat expiré ne peut pas être désarchivé."));
	}

	@Test
	void onlyASignedOrActiveContractCanBeTerminated() throws Exception {
		for (String status : new String[]{"DRAFT", "AWAITING_SIGNATURE", "EXPIRED", "TERMINATED"}) {
			mvc.perform(post("/api/v1/contracts/" + contract(status) + "/terminate").cookie(cookie))
					.andExpect(status().isConflict());
		}
	}

	@Test
	void onlyTheAuthorCanTerminateAndAReadOnlyAccountCannot() throws Exception {
		UUID id = contract("ACTIVE");

		mvc.perform(post("/api/v1/contracts/" + id + "/terminate").cookie(login("other@test.com"))).andExpect(status().isForbidden());

		jdbc.update("UPDATE users SET stripe_subscription_status = 'canceled' WHERE id = ?", owner);
		entityManager.clear();
		mvc.perform(post("/api/v1/contracts/" + id + "/terminate").cookie(cookie))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.code").value("SUBSCRIPTION_READ_ONLY"));
	}
}
