package com.beyond.bycontract.deadline;

import com.beyond.bycontract.deadline.application.dto.DeadlineResponse;
import com.beyond.bycontract.deadline.application.service.DeadlineService;
import com.beyond.bycontract.deadline.application.service.DeadlineSyncService;
import com.beyond.bycontract.deadline.domain.model.DeadlineStatus;
import com.beyond.bycontract.deadline.domain.model.DeadlineType;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Aucune échéance n'est créée pour un champ masqué par le type du contrat ; celles qui existent déjà restent telles quelles. */
@SpringBootTest
@Transactional
class ContractTypeDeadlinesIntegrationTest {

	@Autowired
	private DeadlineSyncService syncService;
	@Autowired
	private DeadlineService deadlineService;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private EntityManager entityManager;

	private UUID owner;
	private UUID company;

	@BeforeEach
	void seed() {
		owner = UUID.randomUUID();
		jdbc.update("INSERT INTO users (id, email, first_name, last_name, passwd, role, stripe_subscription_status, created_at, modified_at) VALUES (?, 'owner@test.com', 'Ada', 'Lovelace', 'x', 'USER', 'active', now(), now())", owner);
		company = UUID.randomUUID();
		jdbc.update("INSERT INTO companies (id, id_creator, name, created_at, modified_at) VALUES (?, ?, 'ACME SAS', now(), now())", company, owner);
		jdbc.update("INSERT INTO main_contact_companies (id_company, email, first_name, last_name, created_at, modified_at) VALUES (?, 'c@acme.fr', 'C', 'D', now(), now())", company);
	}

	// Contrat en vigueur avec toutes les modalités renseignées, comme avant l'introduction des règles par type
	private UUID contract(String type, LocalDate expiration) {
		UUID id = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO contracts (id, name, contract_type, contract_status, id_company, id_author, effective_date, expiration_date, auto_renew,
				                       notice_period_days, renewal_period_months, value, archived, version, created_at, modified_at)
				VALUES (?, 'Contrat', ?, 'ACTIVE', ?, ?, ?, ?, true, 30, 12, 12000, false, 0, now(), now())
				""", id, type, company, owner, LocalDate.now().minusMonths(1), expiration);
		jdbc.update("INSERT INTO contract_contents (id_contract, body, plain_text, modified_at) VALUES (?, '{}'::jsonb, 't', now())", id);
		return id;
	}

	private List<DeadlineResponse> sync(UUID contract) {
		entityManager.flush();
		entityManager.clear();
		syncService.syncForContract(contract);
		entityManager.flush();
		return deadlineService.listForContract(contract, owner);
	}

	private static Set<DeadlineType> types(List<DeadlineResponse> deadlines) {
		return deadlines.stream().filter(d -> d.status() == DeadlineStatus.OPEN).map(DeadlineResponse::type).collect(Collectors.toSet());
	}

	@Test
	void aTypeWithoutRestrictionGetsTheRenewalAndTheNotice() {
		UUID id = contract("SERVICE", LocalDate.now().plusMonths(11));

		assertEquals(Set.of(DeadlineType.RENEWAL, DeadlineType.NOTICE_PERIOD), types(sync(id)));
	}

	@Test
	void anNdaGetsOnlyTheEndOfTheConfidentialityEvenWithAStoredNoticeAndRenewal() {
		UUID id = contract("NDA", LocalDate.now().plusMonths(11));

		assertEquals(Set.of(DeadlineType.EXPIRATION), types(sync(id)));
	}

	@Test
	void aLeasingGetsItsEndAndNoTacitRenewal() {
		UUID id = contract("LEASING", LocalDate.now().plusMonths(11));

		assertEquals(Set.of(DeadlineType.EXPIRATION, DeadlineType.NOTICE_PERIOD), types(sync(id)));
	}

	@Test
	void aCdiGetsNoDeadlineEvenWithAStoredEndDateAndNotice() {
		UUID id = contract("CDI", LocalDate.now().plusMonths(11));

		assertTrue(sync(id).isEmpty());
	}

	@Test
	void aCddGetsItsEndButNoNoticeNorRenewal() {
		UUID id = contract("CDD", LocalDate.now().plusMonths(11));

		assertEquals(Set.of(DeadlineType.EXPIRATION), types(sync(id)));
	}

	@Test
	void deadlinesAlreadyCreatedStayAsTheyAreWhenTheTypeHidesTheirFieldAfterwards() {
		UUID id = contract("SERVICE", LocalDate.now().plusMonths(11));
		List<DeadlineResponse> before = sync(id);
		assertEquals(Set.of(DeadlineType.RENEWAL, DeadlineType.NOTICE_PERIOD), types(before));

		// Le contrat devient un NDA (les champs de ses échéances sont désormais masqués) : rien ne bouge
		jdbc.update("UPDATE contracts SET contract_type = 'NDA' WHERE id = ?", id);
		List<DeadlineResponse> after = sync(id);

		assertEquals(Set.of(DeadlineType.RENEWAL, DeadlineType.NOTICE_PERIOD), types(after));
		assertEquals(before.stream().map(DeadlineResponse::id).collect(Collectors.toSet()), after.stream().map(DeadlineResponse::id).collect(Collectors.toSet()));
	}
}
