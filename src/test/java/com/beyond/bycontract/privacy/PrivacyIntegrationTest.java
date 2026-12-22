package com.beyond.bycontract.privacy;

import com.beyond.bycontract.privacy.application.dto.ConsentStatusResponse;
import com.beyond.bycontract.privacy.application.service.ConsentService;
import com.beyond.bycontract.privacy.application.service.DataRetentionService;
import com.beyond.bycontract.privacy.application.service.PersonalDataExportService;
import com.beyond.bycontract.user.application.service.UserService;
import com.beyond.bycontract.user.domain.exception.UserNotFoundException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class PrivacyIntegrationTest {

	@Autowired
	private PersonalDataExportService exportService;
	@Autowired
	private ConsentService consentService;
	@Autowired
	private DataRetentionService retentionService;
	@Autowired
	private UserService userService;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private ObjectMapper objectMapper;
	@Autowired
	private EntityManager entityManager;

	private UUID owner;
	private UUID other;

	@BeforeEach
	void seed() {
		owner = insertUser("owner@test.com", "Jeanne");
		other = insertUser("other@test.com", "Autre");
	}

	private UUID insertUser(String email, String firstName) {
		UUID id = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO users (id, email, first_name, last_name, passwd, role, stripe_id_customer, stripe_subscription_status, created_at, modified_at)
				VALUES (?, ?, ?, 'Durand', 'secret-hash', 'USER', ?, 'active', now(), now())
				""", id, email, firstName, "cus_" + firstName);
		return id;
	}

	private UUID insertCompany(UUID creator, String name) {
		UUID id = UUID.randomUUID();
		jdbc.update("INSERT INTO companies (id, id_creator, name, siret, created_at, modified_at) VALUES (?, ?, ?, '12345678901234', now(), now())", id, creator, name);
		jdbc.update("INSERT INTO main_contact_companies (id_company, email, first_name, last_name, created_at, modified_at) VALUES (?, 'contact@acme.fr', 'Marc', 'Contact', now(), now())", id);
		return id;
	}

	private UUID insertContract(UUID author, UUID company) {
		UUID id = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO contracts (id, name, contract_type, contract_status, id_company, id_author, archived, version, created_at, modified_at)
				VALUES (?, 'Contrat ACME', 'SERVICE', 'DRAFT', ?, ?, false, 0, now(), now())
				""", id, company, author);
		jdbc.update("INSERT INTO contract_contents (id_contract, body, plain_text, signed_pdf_key, modified_at) VALUES (?, '{\"type\":\"doc\"}'::jsonb, 'texte du contrat', 'contracts/x/signed.pdf', now())", id);
		jdbc.update("""
				INSERT INTO signature_requests (id, id_contract, external_id, status, signers, signed_document_key, version, created_at)
				VALUES (?, ?, 'ext-' || ?::text, 'COMPLETED', '[{"email":"signataire@client.fr"}]'::jsonb, 'contracts/x/doc.pdf', 0, now())
				""", UUID.randomUUID(), id, id);
		jdbc.update("""
				INSERT INTO deadlines (id, contract_id, owner_id, title, type, source, due_date, status, created_at, modified_at)
				VALUES (?, ?, ?, 'Expiration', 'EXPIRATION', 'SYSTEM', current_date, 'OPEN', now(), now())
				""", UUID.randomUUID(), id, author);
		return id;
	}

	@SuppressWarnings("unchecked")
	private Map<String, Object> list0(Object value) {
		return ((List<Map<String, Object>>) value).get(0);
	}

	@Test
	void exportContainsAllOfTheUsersDataAndNothingElse() throws Exception {
		UUID company = insertCompany(owner, "ACME SAS");
		insertContract(owner, company);
		jdbc.update("INSERT INTO particular_stakeholders (id, id_creator, first_name, last_name, email, created_at, modified_at) VALUES (?, ?, 'Paul', 'Tiers', 'paul@tiers.fr', now(), now())", UUID.randomUUID(), owner);
		jdbc.update("INSERT INTO notifications (id, user_id, type, title, message, created_at) VALUES (?, ?, 'DEADLINE_7_DAYS', 'Préavis', 'dans 7 jours', now())", UUID.randomUUID(), owner);
		UUID otherCompany = insertCompany(other, "SECRET SA");
		insertContract(other, otherCompany);

		Map<String, Object> export = exportService.export(owner);

		assertEquals(1, export.get("schemaVersion"));
		assertNotNull(export.get("exportedAt"));
		assertEquals("owner@test.com", ((Map<?, ?>) export.get("account")).get("email"));
		assertEquals("ACME SAS", list0(export.get("companies")).get("name"));
		assertEquals("Marc", ((Map<?, ?>) list0(export.get("companies")).get("mainContact")).get("firstName"));
		assertEquals(1, ((List<?>) export.get("particularStakeholders")).size());
		assertEquals(1, ((List<?>) export.get("notifications")).size());
		assertEquals(1, ((List<?>) export.get("deadlines")).size());

		Map<String, Object> contract = list0(export.get("contracts"));
		// La devise du contrat fait partie de l'export (EUR par défaut pour une ligne créée sans devise)
		assertEquals("EUR", contract.get("currency"));
		Map<?, ?> content = (Map<?, ?>) contract.get("content");
		assertEquals("texte du contrat", content.get("plainText"));
		assertEquals(true, content.get("hasSignedPdf"));
		// Le corps jsonb est exporté comme du JSON, pas comme une chaîne
		assertEquals("doc", ((JsonNode) content.get("body")).get("type").asText());
		Map<?, ?> signature = list0(contract.get("signatureRequests"));
		assertEquals(true, signature.get("hasSignedDocument"));
		assertTrue(((JsonNode) signature.get("signers")).toString().contains("signataire@client.fr"));

		// L'export doit être sérialisable et ne contenir ni secret ni donnée d'un autre utilisateur ni clé technique
		String json = objectMapper.writeValueAsString(export);
		assertFalse(json.contains("secret-hash"));
		assertFalse(json.contains("cus_Jeanne"));
		assertFalse(json.contains("SECRET SA"));
		assertFalse(json.contains("other@test.com"));
		assertFalse(json.contains("ext-"));
		assertFalse(json.contains("signed.pdf"));
	}

	@Test
	void exportIsTracedInTheAuditLog() {
		exportService.export(owner);
		entityManager.flush();

		assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM privacy_audit_log WHERE user_ref = ? AND action = 'DATA_EXPORTED'", Integer.class, owner));
	}

	@Test
	void exportOfAnUnknownUserFails() {
		assertThrows(UserNotFoundException.class, () -> exportService.export(UUID.randomUUID()));
	}

	@Test
	void consentMustBeAcceptedAndIsProvedByVersionAndDate() {
		ConsentStatusResponse before = consentService.status(owner);
		assertFalse(before.upToDate());
		assertNull(before.termsAcceptedAt());

		ConsentStatusResponse after = consentService.accept(owner);

		entityManager.flush();
		assertTrue(after.upToDate());
		assertEquals(consentService.currentTermsVersion(), after.termsVersion());
		assertNotNull(after.termsAcceptedAt());
		assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM privacy_audit_log WHERE user_ref = ? AND action = 'TERMS_ACCEPTED'", Integer.class, owner));
		assertThrows(IllegalArgumentException.class, () -> consentService.requireAcceptance(false));
		assertThrows(IllegalArgumentException.class, () -> consentService.requireAcceptance(null));
		assertDoesNotThrow(() -> consentService.requireAcceptance(true));
	}

	@Test
	void retentionRemovesOnlyExpiredData() {
		jdbc.update("INSERT INTO password_reset_tokens (id, token, id_user, expiry_date) VALUES (?, 'old', ?, now() - interval '1 hour')", UUID.randomUUID(), owner);
		jdbc.update("INSERT INTO password_reset_tokens (id, token, id_user, expiry_date) VALUES (?, 'valid', ?, now() + interval '10 minutes')", UUID.randomUUID(), other);
		jdbc.update("INSERT INTO notifications (id, user_id, type, title, message, created_at) VALUES (?, ?, 'DEADLINE_7_DAYS', 'vieille', 'm', now() - interval '400 days')", UUID.randomUUID(), owner);
		jdbc.update("INSERT INTO notifications (id, user_id, type, title, message, created_at) VALUES (?, ?, 'DEADLINE_7_DAYS', 'récente', 'm', now() - interval '10 days')", UUID.randomUUID(), owner);
		jdbc.update("INSERT INTO privacy_audit_log (id, user_ref, action, created_at) VALUES (?, ?, 'DATA_EXPORTED', now() - interval '400 days')", UUID.randomUUID(), owner);
		jdbc.update("INSERT INTO privacy_audit_log (id, user_ref, action, created_at) VALUES (?, ?, 'DATA_EXPORTED', now() - interval '10 days')", UUID.randomUUID(), owner);

		retentionService.applyRetention();

		assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM password_reset_tokens WHERE token = 'old'", Integer.class));
		assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM password_reset_tokens WHERE token = 'valid'", Integer.class));
		assertEquals(List.of("récente"), jdbc.queryForList("SELECT title FROM notifications WHERE user_id = ?", String.class, owner));
		assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM privacy_audit_log WHERE user_ref = ?", Integer.class, owner));
	}

	@Test
	void deletingAnAccountKeepsAnAnonymousTraceOfTheErasure() {
		insertContract(owner, insertCompany(owner, "ACME SAS"));
		jdbc.update("UPDATE users SET stripe_id_subscription = NULL, stripe_id_customer = NULL WHERE id = ?", owner);

		userService.deleteUserById(owner);
		entityManager.flush();

		assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM users WHERE id = ?", Integer.class, owner));
		assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM contracts WHERE id_author = ?", Integer.class, owner));
		assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM privacy_audit_log WHERE user_ref = ? AND action = 'ACCOUNT_DELETED'", Integer.class, owner));
	}
}
