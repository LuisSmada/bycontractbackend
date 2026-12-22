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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Devise du contrat et contrôles du serveur sur POST/PATCH /contracts, tels que le front les appelle. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ContractCurrencyApiIntegrationTest {

	private static final String UNKNOWN_CURRENCY = "Devise inconnue : choisissez parmi EUR, GBP, USD, CAD, AUD, CHF.";

	@Autowired
	private MockMvc mvc;
	@Autowired
	private ObjectMapper objectMapper;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private PasswordEncoder passwordEncoder;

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
							request.setRemoteAddr("10.4." + ThreadLocalRandom.current().nextInt(256) + "." + ThreadLocalRandom.current().nextInt(256));
							return request;
						}).contentType(MediaType.APPLICATION_JSON)
						.content(objectMapper.writeValueAsString(Map.of("email", "owner@test.com", "password", "motdepasse1"))))
				.andExpect(status().isOk()).andReturn().getResponse().getCookie("jwt");
		assertNotNull(cookie);
	}

	// Insertion directe, sans devise : comme un contrat antérieur à la migration
	private UUID contract(String status, boolean archived, String currency, int value) {
		UUID id = UUID.randomUUID();
		if (currency == null) {
			jdbc.update("""
					INSERT INTO contracts (id, name, contract_type, contract_status, id_company, id_author, effective_date, expiration_date, auto_renew,
					                       value, archived, version, created_at, modified_at)
					VALUES (?, 'Maintenance ACME', 'MAINTENANCE', ?, ?, ?, ?, ?, false, ?, ?, 0, now(), now())
					""", id, status, company, owner, LocalDate.now().minusMonths(6), LocalDate.now().plusMonths(6), value, archived);
		} else {
			jdbc.update("""
					INSERT INTO contracts (id, name, contract_type, contract_status, id_company, id_author, effective_date, expiration_date, auto_renew,
					                       value, currency, archived, version, created_at, modified_at)
					VALUES (?, 'Maintenance ACME', 'MAINTENANCE', ?, ?, ?, ?, ?, false, ?, ?, ?, 0, now(), now())
					""", id, status, company, owner, LocalDate.now().minusMonths(6), LocalDate.now().plusMonths(6), value, currency, archived);
		}
		jdbc.update("INSERT INTO contract_contents (id_contract, body, plain_text, modified_at) VALUES (?, '{}'::jsonb, 't', now())", id);
		return id;
	}

	private ResultActions create(String extraFields) throws Exception {
		return mvc.perform(post("/api/v1/contracts").cookie(cookie).contentType(MediaType.APPLICATION_JSON).content("""
				{ "name": "Contrat", "idCompany": "%s", "bodyText": "t", "bodyJson": {}, "effectiveDate": "%s",
				  "contractType": "SERVICE", "status": "DRAFT"%s }
				""".formatted(company, LocalDate.now(), extraFields)));
	}

	private ResultActions patchContract(UUID id, String json) throws Exception {
		return mvc.perform(patch("/api/v1/contracts/" + id).cookie(cookie).contentType(MediaType.APPLICATION_JSON).content(json));
	}

	// ---------- Devise ----------

	@Test
	void aContractCreatedWithoutCurrencyIsInEuros() throws Exception {
		create(", \"value\": 12000").andExpect(status().isCreated()).andExpect(jsonPath("$.currency").value("EUR"));
	}

	@Test
	void aContractIsCreatedInAnyAcceptedCurrencyIncludingTheSwissFranc() throws Exception {
		for (String currency : new String[]{"EUR", "GBP", "USD", "CAD", "AUD", "CHF"}) {
			create(", \"value\": 100, \"currency\": \"" + currency + "\"").andExpect(status().isCreated()).andExpect(jsonPath("$.currency").value(currency));
		}
	}

	@Test
	void anUnknownCurrencyIsRefusedWithAMessageInFrench() throws Exception {
		create(", \"currency\": \"JPY\"").andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value(UNKNOWN_CURRENCY));

		UUID id = contract("DRAFT", false, null, 100);
		patchContract(id, "{ \"currency\": \"XXX\" }").andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value(UNKNOWN_CURRENCY));
	}

	@Test
	void everyContractResponseCarriesItsCurrencyAndOlderContractsAreInEuros() throws Exception {
		UUID legacy = contract("ACTIVE", false, null, 12000);
		UUID pounds = contract("ACTIVE", false, "GBP", 5000);

		mvc.perform(get("/api/v1/contracts").cookie(cookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[?(@.id == '" + legacy + "')].currency").value("EUR"))
				.andExpect(jsonPath("$[?(@.id == '" + pounds + "')].currency").value("GBP"));
		mvc.perform(get("/api/v1/contracts/" + legacy).cookie(cookie)).andExpect(jsonPath("$.currency").value("EUR"));
		mvc.perform(get("/api/v1/contracts/" + pounds).cookie(cookie)).andExpect(jsonPath("$.currency").value("GBP"));
	}

	@Test
	void patchChangesTheCurrencyOnlyWhenItIsProvided() throws Exception {
		UUID id = contract("DRAFT", false, "USD", 100);

		patchContract(id, "{ \"name\": \"Renommé\" }").andExpect(status().isOk()).andExpect(jsonPath("$.currency").value("USD"));
		patchContract(id, "{ \"currency\": \"chf\" }").andExpect(status().isOk()).andExpect(jsonPath("$.currency").value("CHF"));
		mvc.perform(get("/api/v1/contracts/" + id).cookie(cookie)).andExpect(jsonPath("$.currency").value("CHF"));
	}

	@Test
	void theCurrencyOfALockedContractCannotBeChanged() throws Exception {
		UUID id = contract("ACTIVE", false, "EUR", 100);

		patchContract(id, "{ \"currency\": \"GBP\" }").andExpect(status().isConflict());
		mvc.perform(get("/api/v1/contracts/" + id).cookie(cookie)).andExpect(jsonPath("$.currency").value("EUR"));
	}

	@Test
	void amendmentVersionsExposeTheCurrencyOfTheContract() throws Exception {
		UUID id = contract("ACTIVE", false, "GBP", 5000);

		mvc.perform(get("/api/v1/contracts/" + id + "/versions").cookie(cookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].terms.currency").value("GBP"));
	}

	// ---------- Échéances ----------

	@Test
	void theDeadlineSummaryNeverMixesCurrencies() throws Exception {
		UUID euros = contract("ACTIVE", false, "EUR", 12000);
		UUID pounds = contract("ACTIVE", false, "GBP", 5000);
		for (UUID id : new UUID[]{euros, pounds}) {
			jdbc.update("INSERT INTO deadlines (id, contract_id, owner_id, title, type, source, due_date, status, assignee_id, created_at, modified_at) VALUES (?, ?, ?, 'Reconduction', 'RENEWAL', 'SYSTEM', ?, 'OPEN', ?, now(), now())",
					UUID.randomUUID(), id, owner, LocalDate.now().plusDays(10), owner);
		}

		mvc.perform(get("/api/v1/deadlines/summary").cookie(cookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.amountAtStake.total").value(12000))
				.andExpect(jsonPath("$.amountAtStakeByCurrency.length()").value(2))
				.andExpect(jsonPath("$.amountAtStakeByCurrency[?(@.currency == 'EUR')].total").value(12000.0))
				.andExpect(jsonPath("$.amountAtStakeByCurrency[?(@.currency == 'GBP')].total").value(5000.0))
				.andExpect(jsonPath("$.amountAtStakeByCurrency[?(@.currency == 'GBP')].urgent").value(5000.0));

		mvc.perform(get("/api/v1/deadlines").cookie(cookie))
				.andExpect(jsonPath("$[?(@.contractId == '" + pounds + "')].currency").value("GBP"))
				.andExpect(jsonPath("$[?(@.contractId == '" + pounds + "')].contractValue").value(5000.0))
				.andExpect(jsonPath("$[?(@.contractId == '" + pounds + "')].amountAtStake").value(5000.0));
	}

	// ---------- Contrôles du serveur (400 en français) ----------

	@Test
	void createRefusesAnEmptyName() throws Exception {
		mvc.perform(post("/api/v1/contracts").cookie(cookie).contentType(MediaType.APPLICATION_JSON).content("""
						{ "name": "  ", "idCompany": "%s", "bodyText": "t", "bodyJson": {}, "effectiveDate": "%s", "contractType": "SERVICE", "status": "DRAFT" }
						""".formatted(company, LocalDate.now())))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("Le nom du contrat est obligatoire."));
	}

	@Test
	void createRefusesAnExpirationBeforeTheEffectiveDate() throws Exception {
		create(", \"expirationDate\": \"" + LocalDate.now().minusDays(1) + "\"")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("La date d'expiration ne peut pas être antérieure à la date d'effet."));
	}

	@Test
	void createRefusesANegativeValue() throws Exception {
		create(", \"value\": -1")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("La valeur du contrat ne peut pas être négative."));
	}

	@Test
	void createRefusesANoticePeriodOutsideZeroToThreeThousandSixHundredFifty() throws Exception {
		for (int invalid : new int[]{-1, 3651}) {
			create(", \"noticePeriodDays\": " + invalid)
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.message").value("Le préavis doit être compris entre 0 et 3650 jours."));
		}
		create(", \"noticePeriodDays\": 3650").andExpect(status().isCreated());
		create(", \"noticePeriodDays\": 0").andExpect(status().isCreated());
	}

	@Test
	void patchRefusesInvalidValuesAndLeavesTheContractUntouched() throws Exception {
		UUID id = contract("DRAFT", false, null, 100);

		patchContract(id, "{ \"name\": \"\" }").andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Le nom du contrat est obligatoire."));
		patchContract(id, "{ \"value\": -5 }").andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("La valeur du contrat ne peut pas être négative."));
		patchContract(id, "{ \"noticePeriodDays\": 4000 }").andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Le préavis doit être compris entre 0 et 3650 jours."));
		patchContract(id, "{ \"expirationDate\": \"" + LocalDate.now().minusYears(5) + "\" }").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("La date d'expiration ne peut pas être antérieure à la date d'effet."));

		mvc.perform(get("/api/v1/contracts/" + id).cookie(cookie))
				.andExpect(jsonPath("$.name").value("Maintenance ACME"))
				.andExpect(jsonPath("$.value").value(100));
	}

	// ---------- Contrat archivé ----------

	@Test
	void anArchivedContractCannotBeEditedExceptToUnarchiveIt() throws Exception {
		UUID id = contract("DRAFT", true, null, 100);

		patchContract(id, "{ \"name\": \"Autre nom\" }").andExpect(status().isConflict());
		patchContract(id, "{ \"currency\": \"GBP\" }").andExpect(status().isConflict());

		patchContract(id, "{ \"archived\": false }").andExpect(status().isOk()).andExpect(jsonPath("$.archived").value(false));
		patchContract(id, "{ \"name\": \"Autre nom\" }").andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Autre nom"));
	}
}
