package com.beyond.bycontract.contract.infrastructure.scheduler;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Transactional
class ContractStatusSchedulerIntegrationTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 6, 15);

	@Autowired
	private ContractStatusScheduler scheduler;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private EntityManager entityManager;

	private UUID idAuthor;
	private UUID idCompany;

	@BeforeEach
	void seedAuthorAndCompany() {
		idAuthor = UUID.randomUUID();
		idCompany = UUID.randomUUID();
		jdbc.update("INSERT INTO users (id, email, first_name, last_name, passwd, role, created_at, modified_at) VALUES (?, ?, 'A', 'B', 'x', 'USER', now(), now())",
				idAuthor, idAuthor + "@test.com");
		jdbc.update("INSERT INTO companies (id, id_creator, name, created_at, modified_at) VALUES (?, ?, 'ACME', now(), now())", idCompany, idAuthor);
		jdbc.update("INSERT INTO main_contact_companies (id_company, email, first_name, last_name, created_at, modified_at) VALUES (?, 'c@acme.fr', 'C', 'D', now(), now())", idCompany);
	}

	private UUID contract(String status, LocalDate effectiveDate, LocalDate expirationDate, boolean autoRenew) {
		UUID id = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO contracts (id, name, contract_type, contract_status, id_company, id_author, effective_date, expiration_date, auto_renew, archived, version, created_at, modified_at)
				VALUES (?, 'c', 'NDA', ?, ?, ?, ?, ?, ?, false, 0, now(), now())
				""", id, status, idCompany, idAuthor, effectiveDate, expirationDate, autoRenew);
		jdbc.update("INSERT INTO contract_contents (id_contract, body, plain_text, modified_at) VALUES (?, '{}'::jsonb, 't', now())", id);
		return id;
	}

	private String statusOf(UUID id) {
		entityManager.flush();
		return jdbc.queryForObject("SELECT contract_status FROM contracts WHERE id = ?", String.class, id);
	}

	private boolean archivedOf(UUID id) {
		entityManager.flush();
		return Boolean.TRUE.equals(jdbc.queryForObject("SELECT archived FROM contracts WHERE id = ?", Boolean.class, id));
	}

	@Test
	void signedContractsBecomeActiveWhenEffectiveDateIsReached() {
		UUID due = contract("SIGNED", TODAY, TODAY.plusYears(1), false);
		UUID future = contract("SIGNED", TODAY.plusDays(1), TODAY.plusYears(1), false);

		scheduler.runFor(TODAY);

		assertEquals("ACTIVE", statusOf(due));
		assertEquals("SIGNED", statusOf(future));
	}

	@Test
	void expiredContractsGoStraightToTheArchivesAndOthersStayOut() {
		UUID expired = contract("ACTIVE", TODAY.minusYears(1), TODAY.minusDays(1), false);
		UUID active = contract("ACTIVE", TODAY.minusYears(1), TODAY.plusDays(30), false);

		scheduler.runFor(TODAY);

		assertEquals("EXPIRED", statusOf(expired));
		assertTrue(archivedOf(expired));
		assertFalse(archivedOf(active));
	}

	@Test
	void aContractWhoseAnnouncedEndHasPassedIsTerminatedAndArchived() {
		UUID id = contract("ACTIVE", TODAY.minusYears(1), TODAY.plusMonths(6), false);
		jdbc.update("UPDATE contracts SET termination_date = ? WHERE id = ?", TODAY.minusDays(1), id);
		entityManager.clear();

		scheduler.runFor(TODAY);

		assertEquals("TERMINATED", statusOf(id));
		assertTrue(archivedOf(id));
	}

	@Test
	void activeContractsExpireOnlyWhenPastExpirationWithoutAutoRenew() {
		UUID expired = contract("ACTIVE", TODAY.minusYears(1), TODAY.minusDays(1), false);
		UUID endsToday = contract("ACTIVE", TODAY.minusYears(1), TODAY, false);
		UUID autoRenewed = contract("ACTIVE", TODAY.minusYears(1), TODAY.minusDays(1), true);
		UUID draft = contract("DRAFT", TODAY.minusYears(1), TODAY.minusDays(1), false);

		scheduler.runFor(TODAY);

		assertEquals("EXPIRED", statusOf(expired));
		assertEquals("ACTIVE", statusOf(endsToday));
		assertEquals("ACTIVE", statusOf(autoRenewed));
		assertEquals("DRAFT", statusOf(draft));
	}

	@Test
	void signedContractWhoseTermIsAlreadyOverGoesThroughActiveToExpired() {
		UUID id = contract("SIGNED", TODAY.minusMonths(6), TODAY.minusDays(1), false);

		scheduler.runFor(TODAY);

		assertEquals("EXPIRED", statusOf(id));
	}
}
