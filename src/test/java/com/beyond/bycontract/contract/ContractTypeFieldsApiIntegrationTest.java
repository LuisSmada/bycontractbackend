package com.beyond.bycontract.contract;

import com.fasterxml.jackson.databind.JsonNode;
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

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Modalités adaptées au type de contrat : GET /contracts/types, écriture (POST, PATCH) et contrats antérieurs aux règles. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ContractTypeFieldsApiIntegrationTest {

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

	private UUID owner;
	private UUID company;
	private Cookie cookie;

	@BeforeEach
	void seed() throws Exception {
		owner = UUID.randomUUID();
		jdbc.update("INSERT INTO users (id, email, first_name, last_name, passwd, role, stripe_subscription_status, created_at, modified_at) VALUES (?, 'owner@test.com', 'Ada', 'Lovelace', ?, 'USER', 'active', now(), now())",
				owner, passwordEncoder.encode("motdepasse1"));
		company = UUID.randomUUID();
		jdbc.update("INSERT INTO companies (id, id_creator, name, created_at, modified_at) VALUES (?, ?, 'ACME SAS', now(), now())", company, owner);
		jdbc.update("INSERT INTO main_contact_companies (id_company, email, first_name, last_name, created_at, modified_at) VALUES (?, 'c@acme.fr', 'C', 'D', now(), now())", company);

		cookie = mvc.perform(post("/api/v1/auth/login").with(request -> {
							request.setRemoteAddr("10.8." + ThreadLocalRandom.current().nextInt(256) + "." + ThreadLocalRandom.current().nextInt(256));
							return request;
						}).contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("email", "owner@test.com", "password", "motdepasse1"))))
				.andExpect(status().isOk()).andReturn().getResponse().getCookie("jwt");
		assertNotNull(cookie);
	}

	private ResultActions create(String type, String status, String extraFields) throws Exception {
		return mvc.perform(post("/api/v1/contracts").cookie(cookie).contentType(MediaType.APPLICATION_JSON).content("""
				{ "name": "Contrat", "idCompany": "%s", "bodyText": "t", "bodyJson": {}, "effectiveDate": "%s",
				  "contractType": "%s", "status": "%s"%s }
				""".formatted(company, LocalDate.now(), type, status, extraFields)));
	}

	private ResultActions patchContract(UUID id, String json) throws Exception {
		return mvc.perform(patch("/api/v1/contracts/" + id).cookie(cookie).contentType(MediaType.APPLICATION_JSON).content(json));
	}

	private UUID idOf(ResultActions created) throws Exception {
		return UUID.fromString(objectMapper.readTree(created.andReturn().getResponse().getContentAsString()).get("id").asText());
	}

	// Contrat antérieur aux règles : des valeurs sont stockées dans des champs que son type masque désormais
	private UUID legacyContract(String type, String status) {
		UUID id = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO contracts (id, name, contract_type, contract_status, id_company, id_author, effective_date, expiration_date, auto_renew,
				                       notice_period_days, renewal_period_months, value, archived, version, created_at, modified_at)
				VALUES (?, 'Ancien contrat', ?, ?, ?, ?, ?, ?, true, 30, 12, 5000, false, 0, now(), now())
				""", id, type, status, company, owner, LocalDate.now().minusMonths(1), LocalDate.now().plusMonths(11));
		jdbc.update("INSERT INTO contract_contents (id_contract, body, plain_text, modified_at) VALUES (?, '{}'::jsonb, 't', now())", id);
		return id;
	}

	private JsonNode typeEntry(String code) throws Exception {
		JsonNode all = objectMapper.readTree(mvc.perform(get("/api/v1/contracts/types").cookie(cookie))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
		for (JsonNode entry : all) {
			if (code.equals(entry.get("code").asText())) {
				return entry;
			}
		}
		throw new AssertionError("Type absent : " + code);
	}

	// ---------- GET /contracts/types ----------

	@Test
	void theTypeListCarriesTheFieldRulesOfEveryTypeWithAllFiveKeys() throws Exception {
		JsonNode all = objectMapper.readTree(mvc.perform(get("/api/v1/contracts/types").cookie(cookie))
				.andExpect(status().isOk()).andReturn().getResponse().getContentAsString());

		assertEquals(17, all.size());
		for (JsonNode entry : all) {
			JsonNode fields = entry.get("fields");
			for (String key : new String[]{"value", "effectiveDate", "expirationDate", "noticePeriodDays", "autoRenew"}) {
				assertNotNull(fields.get(key), entry.get("code") + " : " + key);
				assertNotNull(fields.get(key).get("mode"), entry.get("code") + " : " + key);
			}
			assertEquals(5, fields.size());
		}
	}

	@Test
	void anNdaHidesValueNoticeAndRenewal() throws Exception {
		JsonNode expected = objectMapper.readTree("""
				{ "code": "NDA", "label": "Accord de confidentialité (NDA)", "category": "PARTNERS", "typicallyRenewable": false,
				  "fields": {
				    "value": { "mode": "HIDDEN" },
				    "effectiveDate": { "mode": "OPTIONAL" },
				    "expirationDate": { "mode": "OPTIONAL", "label": "Fin de la confidentialité" },
				    "noticePeriodDays": { "mode": "HIDDEN" },
				    "autoRenew": { "mode": "HIDDEN" } } }
				""");
		assertEquals(expected, typeEntry("NDA"));
	}

	@Test
	void aCdiHasNoEndDateAndALabelledSalary() throws Exception {
		JsonNode expected = objectMapper.readTree("""
				{ "code": "CDI", "label": "CDI", "category": "EMPLOYMENT", "typicallyRenewable": false,
				  "fields": {
				    "value": { "mode": "OPTIONAL", "label": "Rémunération annuelle brute" },
				    "effectiveDate": { "mode": "OPTIONAL", "label": "Date d'embauche" },
				    "expirationDate": { "mode": "HIDDEN" },
				    "noticePeriodDays": { "mode": "OPTIONAL" },
				    "autoRenew": { "mode": "HIDDEN" } } }
				""");
		assertEquals(expected, typeEntry("CDI"));
	}

	@Test
	void aCddRequiresItsEndDate() throws Exception {
		JsonNode expected = objectMapper.readTree("""
				{ "code": "CDD", "label": "CDD", "category": "EMPLOYMENT", "typicallyRenewable": false,
				  "fields": {
				    "value": { "mode": "OPTIONAL", "label": "Rémunération annuelle brute" },
				    "effectiveDate": { "mode": "OPTIONAL", "label": "Date d'embauche" },
				    "expirationDate": { "mode": "REQUIRED", "label": "Date de fin du CDD" },
				    "noticePeriodDays": { "mode": "HIDDEN" },
				    "autoRenew": { "mode": "HIDDEN" } } }
				""");
		assertEquals(expected, typeEntry("CDD"));
	}

	@Test
	void otherIsAllOptionalWithoutAnyLabel() throws Exception {
		JsonNode expected = objectMapper.readTree("""
				{ "code": "OTHER", "label": "Autre", "category": "OTHER", "typicallyRenewable": false,
				  "fields": {
				    "value": { "mode": "OPTIONAL" },
				    "effectiveDate": { "mode": "OPTIONAL" },
				    "expirationDate": { "mode": "OPTIONAL" },
				    "noticePeriodDays": { "mode": "OPTIONAL" },
				    "autoRenew": { "mode": "OPTIONAL" } } }
				""");
		assertEquals(expected, typeEntry("OTHER"));
	}

	// ---------- Écriture ----------

	@Test
	void valuesSentForHiddenFieldsAreIgnoredWithoutAnError() throws Exception {
		create("NDA", "DRAFT", ", \"value\": 12000, \"currency\": \"CHF\", \"noticePeriodDays\": 30, \"autoRenew\": true, \"renewalPeriodMonths\": 12, \"expirationDate\": \"" + LocalDate.now().plusYears(2) + "\"")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.value").value(nullValue()))
				.andExpect(jsonPath("$.currency").value("EUR"))
				.andExpect(jsonPath("$.noticePeriodDays").value(nullValue()))
				.andExpect(jsonPath("$.autoRenew").value(false))
				.andExpect(jsonPath("$.renewalPeriodMonths").value(nullValue()))
				.andExpect(jsonPath("$.expirationDate").value(LocalDate.now().plusYears(2).toString()));
	}

	@Test
	void aPatchCannotSetAHiddenFieldEither() throws Exception {
		UUID id = idOf(create("NDA", "DRAFT", ""));

		patchContract(id, "{ \"value\": 500, \"noticePeriodDays\": 15, \"autoRenew\": true }").andExpect(status().isOk());

		mvc.perform(get("/api/v1/contracts/" + id).cookie(cookie))
				.andExpect(jsonPath("$.value").value(nullValue()))
				.andExpect(jsonPath("$.noticePeriodDays").value(nullValue()))
				.andExpect(jsonPath("$.autoRenew").value(false));
	}

	@Test
	void aCddDraftNeedsNoEndDateButReadyToSignDoes() throws Exception {
		UUID draft = idOf(create("CDD", "DRAFT", "").andExpect(status().isCreated()));

		create("CDD", "AWAITING_SIGNATURE", "")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("La date de fin du CDD est obligatoire."));

		patchContract(draft, "{ \"status\": \"AWAITING_SIGNATURE\" }")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("La date de fin du CDD est obligatoire."));
		mvc.perform(get("/api/v1/contracts/" + draft).cookie(cookie)).andExpect(jsonPath("$.status").value("DRAFT"));

		patchContract(draft, "{ \"status\": \"AWAITING_SIGNATURE\", \"expirationDate\": \"" + LocalDate.now().plusMonths(6) + "\" }")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("AWAITING_SIGNATURE"));
	}

	@Test
	void aCddReadyToSignWithoutItsEndDateCannotBeSentToSignature() throws Exception {
		// Prêt à signer avant l'introduction de la règle : la date de fin manque
		UUID id = legacyContract("CDD", "AWAITING_SIGNATURE");
		jdbc.update("UPDATE contracts SET expiration_date = NULL, auto_renew = false, notice_period_days = NULL, renewal_period_months = NULL WHERE id = ?", id);
		entityManager.clear();

		mvc.perform(post("/api/v1/contracts/" + id + "/signature-requests").cookie(cookie))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("La date de fin du CDD est obligatoire."));
	}

	@Test
	void changingTheTypeOfADraftClearsTheFieldsThatBecomeHidden() throws Exception {
		UUID id = idOf(create("SERVICE", "DRAFT", ", \"value\": 12000, \"noticePeriodDays\": 30, \"autoRenew\": true, \"renewalPeriodMonths\": 12, \"expirationDate\": \"" + LocalDate.now().plusYears(1) + "\""));

		patchContract(id, "{ \"contractType\": \"NDA\" }")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.contractType").value("NDA"))
				.andExpect(jsonPath("$.value").value(nullValue()))
				.andExpect(jsonPath("$.noticePeriodDays").value(nullValue()))
				.andExpect(jsonPath("$.autoRenew").value(false))
				.andExpect(jsonPath("$.renewalPeriodMonths").value(nullValue()))
				.andExpect(jsonPath("$.expirationDate").value(LocalDate.now().plusYears(1).toString()));
	}

	@Test
	void theTypeOfASignedContractCannotChange() throws Exception {
		UUID id = legacyContract("SERVICE", "ACTIVE");

		patchContract(id, "{ \"contractType\": \"NDA\" }").andExpect(status().isConflict());

		mvc.perform(get("/api/v1/contracts/" + id).cookie(cookie))
				.andExpect(jsonPath("$.contractType").value("SERVICE"))
				.andExpect(jsonPath("$.noticePeriodDays").value(30));
	}

	// ---------- Contrats antérieurs aux règles ----------

	@Test
	void aValueStoredInAFieldNowHiddenIsStillReturnedAndIsNotErasedByAnEdit() throws Exception {
		UUID id = legacyContract("NDA", "DRAFT");

		mvc.perform(get("/api/v1/contracts/" + id).cookie(cookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.noticePeriodDays").value(30))
				.andExpect(jsonPath("$.autoRenew").value(true))
				.andExpect(jsonPath("$.renewalPeriodMonths").value(12))
				.andExpect(jsonPath("$.value").value(5000.0));

		patchContract(id, "{ \"name\": \"Renommé\", \"noticePeriodDays\": 99 }").andExpect(status().isOk());

		mvc.perform(get("/api/v1/contracts/" + id).cookie(cookie))
				.andExpect(jsonPath("$.name").value("Renommé"))
				.andExpect(jsonPath("$.noticePeriodDays").value(30))
				.andExpect(jsonPath("$.value").value(5000.0));
		mvc.perform(get("/api/v1/contracts").cookie(cookie))
				.andExpect(jsonPath("$[?(@.id == '" + id + "')].noticePeriodDays").value(30));
	}
}
