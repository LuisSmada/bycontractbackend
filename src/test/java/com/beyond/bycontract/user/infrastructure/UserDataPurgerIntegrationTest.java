package com.beyond.bycontract.user.infrastructure;

import com.beyond.bycontract.user.domain.repository.UserDataPurger;
import com.beyond.bycontract.user.domain.repository.UserRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

@SpringBootTest
@Transactional
class UserDataPurgerIntegrationTest {

	@Autowired
	private UserDataPurger purger;
	@Autowired
	private UserRepository userRepository;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private EntityManager entityManager;

	private UUID insertUser(String email) {
		UUID id = UUID.randomUUID();
		jdbc.update("INSERT INTO users (id, email, first_name, last_name, passwd, role, created_at, modified_at) VALUES (?, ?, 'A', 'B', 'x', 'USER', now(), now())", id, email);
		return id;
	}

	private UUID insertCompany(UUID creator) {
		UUID id = UUID.randomUUID();
		jdbc.update("INSERT INTO companies (id, id_creator, name, created_at, modified_at) VALUES (?, ?, 'ACME', now(), now())", id, creator);
		jdbc.update("INSERT INTO main_contact_companies (id_company, email, first_name, last_name, created_at, modified_at) VALUES (?, 'c@acme.fr', 'C', 'D', now(), now())", id);
		return id;
	}

	private UUID insertContract(UUID author, UUID company, UUID template) {
		UUID id = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO contracts (id, name, contract_type, contract_status, id_company, id_author, id_template, archived, version, created_at, modified_at)
				VALUES (?, 'c', 'NDA', 'DRAFT', ?, ?, ?, false, 0, now(), now())
				""", id, company, author, template);
		jdbc.update("INSERT INTO contract_contents (id_contract, body, plain_text, modified_at) VALUES (?, '{}'::jsonb, 't', now())", id);
		return id;
	}

	private int count(String table, String where, Object... args) {
		return jdbc.queryForObject("SELECT count(*) FROM " + table + " WHERE " + where, Integer.class, args);
	}

	@Test
	void purgesEverythingOwnedByTheUserAndNothingElse() {
		UUID owner = insertUser("owner@test.com");
		UUID other = insertUser("other@test.com");

		UUID ownerCompany = insertCompany(owner);
		jdbc.update("INSERT INTO particular_stakeholders (id, id_creator, first_name, last_name, email, created_at, modified_at) VALUES (?, ?, 'P', 'Q', 'p@q.fr', now(), now())", UUID.randomUUID(), owner);
		UUID ownerTemplate = UUID.randomUUID();
		jdbc.update("INSERT INTO templates (id, name, body, template_status, id_author, created_at, modified_at) VALUES (?, 'tpl', '{}'::jsonb, 'ACTIVE', ?, now(), now())", ownerTemplate, owner);
		jdbc.update("INSERT INTO password_reset_tokens (id, token, id_user, expiry_date) VALUES (?, 'tok', ?, now())", UUID.randomUUID(), owner);
		jdbc.update("""
				INSERT INTO pending_registrations (id, email, first_name, last_name, passwd_hash, otp_hash, expires_at, last_sent_at, attempts)
				VALUES (?, 'owner@test.com', 'A', 'B', 'h', 'o', now(), now(), 0)
				""", UUID.randomUUID());

		UUID ownerContract = insertContract(owner, ownerCompany, ownerTemplate);
		jdbc.update("""
				INSERT INTO signature_requests (id, id_contract, external_id, status, signers, version, created_at)
				VALUES (?, ?, 'ext-1', 'PENDING', '[]'::jsonb, 0, now())
				""", UUID.randomUUID(), ownerContract);

		// Un autre utilisateur a créé un contrat à partir du modèle du premier
		UUID otherContract = insertContract(other, insertCompany(other), ownerTemplate);

		UserDataPurger.PurgeResult result = purger.purge(owner, "owner@test.com");

		assertEquals(java.util.List.of(ownerContract), result.contractIds());
		assertEquals(java.util.List.of("ext-1"), result.signatureExternalIds());

		assertEquals(0, count("contracts", "id_author = ?", owner));
		assertEquals(0, count("contract_contents", "id_contract = ?", ownerContract));
		assertEquals(0, count("signature_requests", "id_contract = ?", ownerContract));
		assertEquals(0, count("companies", "id_creator = ?", owner));
		assertEquals(0, count("main_contact_companies", "id_company = ?", ownerCompany));
		assertEquals(0, count("particular_stakeholders", "id_creator = ?", owner));
		assertEquals(0, count("templates", "id_author = ?", owner));
		assertEquals(0, count("password_reset_tokens", "id_user = ?", owner));
		assertEquals(0, count("pending_registrations", "email = 'owner@test.com'"));

		// Les données de l'autre utilisateur sont intactes, seul le lien vers le modèle supprimé disparaît
		assertEquals(1, count("contracts", "id = ?", otherContract));
		assertNull(jdbc.queryForObject("SELECT id_template FROM contracts WHERE id = ?", UUID.class, otherContract));

		// Le compte lui-même peut maintenant être supprimé sans violation de clé étrangère
		userRepository.deleteUserById(owner);
		entityManager.flush();
		assertEquals(0, count("users", "id = ?", owner));
		assertEquals(1, count("users", "id = ?", other));
	}
}
