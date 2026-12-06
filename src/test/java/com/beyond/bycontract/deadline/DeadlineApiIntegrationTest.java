package com.beyond.bycontract.deadline;

import com.beyond.bycontract.deadline.application.service.DeadlineSyncService;
import com.fasterxml.jackson.databind.JsonNode;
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
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Contrat HTTP des échéances tel que le voit le front : liste filtrée, clôture et réouverture par PATCH, erreurs. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DeadlineApiIntegrationTest {

	// L'application raisonne en heure de Paris, quel que soit le fuseau du serveur de test
	private static final LocalDate PARIS_TODAY = LocalDate.now(ZoneId.of("Europe/Paris"));

	@Autowired
	private MockMvc mvc;
	@Autowired
	private ObjectMapper objectMapper;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private PasswordEncoder passwordEncoder;
	@Autowired
	private DeadlineSyncService syncService;

	private Cookie cookie;
	private UUID contract;

	@BeforeEach
	void seed() throws Exception {
		UUID owner = UUID.randomUUID();
		jdbc.update("INSERT INTO users (id, email, first_name, last_name, passwd, role, stripe_subscription_status, created_at, modified_at) VALUES (?, 'api@test.com', 'Ada', 'Lovelace', ?, 'USER', 'active', now(), now())",
				owner, passwordEncoder.encode("motdepasse1"));
		UUID company = UUID.randomUUID();
		jdbc.update("INSERT INTO companies (id, id_creator, name, created_at, modified_at) VALUES (?, ?, 'ACME SAS', now(), now())", company, owner);
		jdbc.update("INSERT INTO main_contact_companies (id_company, email, first_name, last_name, created_at, modified_at) VALUES (?, 'c@acme.fr', 'C', 'D', now(), now())", company);
		contract = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO contracts (id, name, contract_type, contract_status, id_company, id_author, effective_date, expiration_date, auto_renew,
				                       notice_period_days, renewal_period_months, value, archived, version, created_at, modified_at)
				VALUES (?, 'Maintenance ACME', 'MAINTENANCE', 'ACTIVE', ?, ?, ?, ?, true, 90, 12, 12000, false, 0, now(), now())
				""", contract, company, owner, LocalDate.now().minusMonths(1), LocalDate.now().plusMonths(11));
		jdbc.update("INSERT INTO contract_contents (id_contract, body, plain_text, modified_at) VALUES (?, '{}'::jsonb, 't', now())", contract);
		syncService.syncForContract(contract);

		cookie = mvc.perform(post("/api/v1/auth/login").with(request -> {
							// Le limiteur de tentatives est par adresse IP et partagé entre les tests : une adresse distincte par test
							request.setRemoteAddr("10.2." + ThreadLocalRandom.current().nextInt(256) + "." + ThreadLocalRandom.current().nextInt(256));
							return request;
						}).contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("email", "api@test.com", "password", "motdepasse1"))))
				.andExpect(status().isOk()).andReturn().getResponse().getCookie("jwt");
		assertNotNull(cookie);
	}

	private JsonNode list(String query) throws Exception {
		return objectMapper.readTree(mvc.perform(get("/api/v1/deadlines" + query).cookie(cookie))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
	}

	private String noticeId() throws Exception {
		for (JsonNode deadline : list("")) {
			if ("NOTICE_PERIOD".equals(deadline.get("type").asText())) {
				return deadline.get("id").asText();
			}
		}
		throw new AssertionError("Pas d'échéance de préavis");
	}

	@Test
	void openDeadlinesExposeTheNewStateFields() throws Exception {
		JsonNode first = list("").get(0);

		assertTrue(first.has("outcome") && first.get("outcome").isNull());
		assertTrue(first.has("outcomeNote") && first.get("outcomeNote").isNull());
		assertTrue(first.has("completedBy") && first.get("completedBy").isNull());
		assertEquals("TO_HANDLE", first.get("workflowState").asText());
		assertTrue(first.has("letter") && first.get("letter").isNull());
		assertTrue(first.has("amendment") && first.get("amendment").isNull());
		assertEquals("OPEN", first.get("status").asText());
	}

	@Test
	void patchClosesThenHistoryAndReopenWork() throws Exception {
		String id = noticeId();

		mvc.perform(patch("/api/v1/deadlines/" + id).cookie(cookie).contentType(MediaType.APPLICATION_JSON)
						.content("{ \"status\": \"DONE\", \"outcome\": \"NOT_RENEWED\", \"outcomeNote\": \"Résilié par courrier recommandé\" }"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("DONE"))
				.andExpect(jsonPath("$.outcome").value("NOT_RENEWED"))
				.andExpect(jsonPath("$.outcomeNote").value("Résilié par courrier recommandé"))
				.andExpect(jsonPath("$.completedBy.firstName").value("Ada"))
				.andExpect(jsonPath("$.workflowState").value("CLOSED"));

		assertEquals(1, list("?status=DONE").size());
		assertEquals(id, list("?status=DONE").get(0).get("id").asText());
		assertEquals(2, list("?status=ALL").size());
		assertEquals(1, list("").size());

		mvc.perform(patch("/api/v1/deadlines/" + id).cookie(cookie).contentType(MediaType.APPLICATION_JSON).content("{ \"status\": \"OPEN\" }"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("OPEN"))
				.andExpect(jsonPath("$.outcome").isEmpty());
	}

	@Test
	void invalidRequestsAreRejectedWithTheExpectedCodes() throws Exception {
		String id = noticeId();

		mvc.perform(patch("/api/v1/deadlines/" + id).cookie(cookie).contentType(MediaType.APPLICATION_JSON).content("{ \"status\": \"DONE\" }"))
				.andExpect(status().isBadRequest());
		mvc.perform(patch("/api/v1/deadlines/" + id).cookie(cookie).contentType(MediaType.APPLICATION_JSON)
						.content("{ \"status\": \"DONE\", \"outcome\": \"AUTO_RENEWED\" }"))
				.andExpect(status().isBadRequest());
		mvc.perform(patch("/api/v1/deadlines/" + id).cookie(cookie).contentType(MediaType.APPLICATION_JSON).content("{ \"dueDate\": \"2030-01-01\" }"))
				.andExpect(status().isBadRequest());
		mvc.perform(patch("/api/v1/deadlines/" + id).cookie(cookie).contentType(MediaType.APPLICATION_JSON).content("{ \"surprise\": 1 }"))
				.andExpect(status().isBadRequest());
		mvc.perform(get("/api/v1/deadlines?status=BOGUS").cookie(cookie)).andExpect(status().isBadRequest());
		mvc.perform(get("/api/v1/deadlines?urgency=BOGUS").cookie(cookie)).andExpect(status().isBadRequest());
		mvc.perform(patch("/api/v1/deadlines/" + UUID.randomUUID()).cookie(cookie).contentType(MediaType.APPLICATION_JSON).content("{ \"status\": \"OPEN\" }"))
				.andExpect(status().isNotFound());
	}

	@Test
	void theJournalAndTheImpactCounterAreExposed() throws Exception {
		String id = noticeId();
		mvc.perform(patch("/api/v1/deadlines/" + id).cookie(cookie).contentType(MediaType.APPLICATION_JSON)
						.content("{ \"status\": \"DONE\", \"outcome\": \"NOT_RENEWED\" }"))
				.andExpect(status().isOk());

		mvc.perform(get("/api/v1/deadlines/" + id + "/events").cookie(cookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(2))
				.andExpect(jsonPath("$[0].type").value("CREATED"))
				.andExpect(jsonPath("$[0].actor").isEmpty())
				.andExpect(jsonPath("$[1].type").value("CLOSED"))
				.andExpect(jsonPath("$[1].actor.firstName").value("Ada"))
				.andExpect(jsonPath("$[1].detail").isNotEmpty())
				.andExpect(jsonPath("$[1].at").isNotEmpty());
		mvc.perform(get("/api/v1/deadlines/" + UUID.randomUUID() + "/events").cookie(cookie)).andExpect(status().isNotFound());

		mvc.perform(get("/api/v1/deadlines/impact").cookie(cookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.handledInTime").value(1))
				.andExpect(jsonPath("$.byOutcome.NOT_RENEWED").value(1))
				.andExpect(jsonPath("$.amountConcerned.notRenewed").value(12000.0))
				.andExpect(jsonPath("$.amountConcerned.renegotiated").value(0))
				.andExpect(jsonPath("$.amountConcerned.missed").value(0))
				.andExpect(jsonPath("$.renegotiatedReduction").value(0))
				.andExpect(jsonPath("$.evidence.declared").value(1))
				.andExpect(jsonPath("$.evidence.verified").value(0))
				.andExpect(jsonPath("$.period.to").value(PARIS_TODAY.toString()));
		mvc.perform(get("/api/v1/deadlines/impact?period=ALL").cookie(cookie)).andExpect(status().isOk()).andExpect(jsonPath("$.period.from").isEmpty());
		mvc.perform(get("/api/v1/deadlines/impact?period=90D").cookie(cookie)).andExpect(status().isOk());
		mvc.perform(get("/api/v1/deadlines/impact?period=MONTH").cookie(cookie)).andExpect(status().isBadRequest());
	}

	@Test
	void urgencyFilterAndLinkedDocumentIdAreAcceptedByTheApi() throws Exception {
		assertEquals(0, list("?urgency=OVERDUE").size());
		assertTrue(list("?urgency=LATER").size() + list("?urgency=UPCOMING").size() + list("?urgency=URGENT").size() == 2);

		String body = "{ \"kind\": \"NON_RENEWAL\", \"deadlineId\": \"" + noticeId() + "\" }";
		mvc.perform(post("/api/v1/contracts/" + contract + "/letters").cookie(cookie).contentType(MediaType.APPLICATION_JSON).content(body))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.deadlineId").value(noticeId()));

		mvc.perform(post("/api/v1/contracts/" + contract + "/letters").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
						.content("{ \"kind\": \"NON_RENEWAL\", \"deadlineId\": \"" + UUID.randomUUID() + "\" }"))
				.andExpect(status().isBadRequest());

		JsonNode notice = null;
		for (JsonNode deadline : list("")) {
			if ("NOTICE_PERIOD".equals(deadline.get("type").asText())) {
				notice = deadline;
			}
		}
		assertNotNull(notice);
		assertEquals("LETTER_DRAFT", notice.get("workflowState").asText());
		assertEquals("NON_RENEWAL", notice.get("letter").get("kind").asText());
		assertEquals("DRAFT", notice.get("letter").get("status").asText());

		// Confirmer l'envoi : corps facultatif, la lettre passe à SENT et l'échéance de préavis est close
		String letterId = notice.get("letter").get("id").asText();
		mvc.perform(post("/api/v1/letters/" + letterId + "/sent").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
						.content("{ \"sentAt\": \"" + PARIS_TODAY + "\", \"sentMethod\": \"REGISTERED_LETTER\" }"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("SENT"))
				.andExpect(jsonPath("$.sentAt").value(PARIS_TODAY.toString()))
				.andExpect(jsonPath("$.sentMethod").value("REGISTERED_LETTER"));
		mvc.perform(get("/api/v1/contracts/" + contract).cookie(cookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.nonRenewalNotifiedAt").value(PARIS_TODAY.toString()))
				.andExpect(jsonPath("$.terminationDate").isEmpty());
		mvc.perform(post("/api/v1/letters/" + letterId + "/sent").cookie(cookie)).andExpect(status().isConflict());
		mvc.perform(post("/api/v1/letters/" + letterId + "/sent").cookie(cookie).contentType(MediaType.APPLICATION_JSON).content("{ \"sentAt\": \"2999-01-01\" }"))
				.andExpect(status().isBadRequest());
		mvc.perform(post("/api/v1/letters/" + UUID.randomUUID() + "/sent").cookie(cookie)).andExpect(status().isNotFound());
	}
}
