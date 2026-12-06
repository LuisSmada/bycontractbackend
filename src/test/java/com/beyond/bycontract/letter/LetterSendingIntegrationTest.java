package com.beyond.bycontract.letter;

import com.beyond.bycontract.contract.application.dto.FindContractResponse;
import com.beyond.bycontract.contract.application.service.ContractService;
import com.beyond.bycontract.contract.domain.exception.ContractStateException;
import com.beyond.bycontract.contract.infrastructure.scheduler.ContractStatusScheduler;
import com.beyond.bycontract.deadline.application.dto.DeadlineResponse;
import com.beyond.bycontract.deadline.application.service.DeadlineService;
import com.beyond.bycontract.deadline.application.service.DeadlineSyncService;
import com.beyond.bycontract.deadline.domain.model.DeadlineOutcome;
import com.beyond.bycontract.deadline.domain.model.DeadlineStatus;
import com.beyond.bycontract.deadline.domain.model.DeadlineType;
import com.beyond.bycontract.deadline.domain.model.DeadlineWorkflowState;
import com.beyond.bycontract.letter.application.dto.CreateLetterCommand;
import com.beyond.bycontract.letter.application.dto.LetterResponse;
import com.beyond.bycontract.letter.application.service.LetterService;
import com.beyond.bycontract.letter.domain.model.LetterKind;
import com.beyond.bycontract.letter.domain.model.LetterStatus;
import com.beyond.bycontract.letter.domain.model.SendingMethod;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Envoi confirmé d'une lettre de non-reconduction ou de résiliation : clôture des échéances, fin du contrat, envoi hors délai.
 * Horloge fixée au 2026-11-29. Contrat : fin au 2027-03-31, préavis de 90 jours (à envoyer avant le 2026-12-31), reconduction de 12 mois.
 */
@SpringBootTest
@Transactional
@Import(LetterSendingIntegrationTest.FixedClockConfig.class)
class LetterSendingIntegrationTest {

	static final LocalDate TODAY = LocalDate.of(2026, 11, 29);

	@TestConfiguration
	static class FixedClockConfig {
		@Bean
		@Primary
		Clock fixedClock() {
			return Clock.fixed(Instant.parse("2026-11-29T09:00:00Z"), ZoneId.of("Europe/Paris"));
		}
	}

	@Autowired
	private LetterService letterService;
	@Autowired
	private DeadlineService deadlineService;
	@Autowired
	private DeadlineSyncService syncService;
	@Autowired
	private ContractService contractService;
	@Autowired
	private ContractStatusScheduler scheduler;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private EntityManager entityManager;

	private UUID owner;
	private UUID other;
	private UUID company;

	@BeforeEach
	void seed() {
		owner = insertUser("owner@test.com");
		other = insertUser("other@test.com");
		company = UUID.randomUUID();
		jdbc.update("INSERT INTO companies (id, id_creator, name, created_at, modified_at) VALUES (?, ?, 'ACME SAS', now(), now())", company, owner);
		jdbc.update("INSERT INTO main_contact_companies (id_company, email, first_name, last_name, created_at, modified_at) VALUES (?, 'c@acme.fr', 'C', 'D', now(), now())", company);
	}

	private UUID insertUser(String email) {
		UUID id = UUID.randomUUID();
		jdbc.update("INSERT INTO users (id, email, first_name, last_name, passwd, role, stripe_subscription_status, created_at, modified_at) VALUES (?, ?, 'Adam', 'Dupont', 'x', 'USER', 'active', now(), now())", id, email);
		return id;
	}

	private UUID contract(LocalDate expiration, int noticeDays) {
		UUID id = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO contracts (id, name, contract_type, contract_status, id_company, id_author, effective_date, expiration_date, auto_renew,
				                       notice_period_days, renewal_period_months, value, archived, version, created_at, modified_at)
				VALUES (?, 'Contrat de prestation', 'SERVICE', 'ACTIVE', ?, ?, ?, ?, true, ?, 12, 12000, false, 0, now(), now())
				""", id, company, owner, TODAY.minusYears(1), expiration, noticeDays);
		jdbc.update("INSERT INTO contract_contents (id_contract, body, plain_text, modified_at) VALUES (?, '{}'::jsonb, 't', now())", id);
		syncService.syncForContract(id);
		return id;
	}

	private List<DeadlineResponse> deadlines(UUID contractId) {
		entityManager.flush();
		return deadlineService.listForContract(contractId, owner);
	}

	private DeadlineResponse find(UUID contractId, DeadlineType type, DeadlineStatus status) {
		return deadlines(contractId).stream().filter(d -> d.type() == type && d.status() == status).findFirst()
				.orElseThrow(() -> new AssertionError("Aucune échéance " + type + "/" + status + " dans " + deadlines(contractId)));
	}

	private LetterResponse letter(UUID contractId, LetterKind kind, LocalDate terminationDate, UUID deadlineId) {
		return letterService.create(contractId, owner, new CreateLetterCommand(kind, null, terminationDate, null, null, null, "Paris", null, null, deadlineId));
	}

	private String contractColumn(UUID contractId, String column) {
		entityManager.flush();
		return jdbc.queryForObject("SELECT " + column + "::text FROM contracts WHERE id = ?", String.class, contractId);
	}

	@Test
	void aNonRenewalSentInTimeEndsTheTacitRenewalAndTheContractExpiresOnItsEndDate() {
		UUID id = contract(LocalDate.of(2027, 3, 31), 90);
		DeadlineResponse notice = find(id, DeadlineType.NOTICE_PERIOD, DeadlineStatus.OPEN);
		LetterResponse draft = letter(id, LetterKind.NON_RENEWAL, null, notice.id());

		LetterResponse sent = letterService.markSent(draft.id(), owner, null, SendingMethod.REGISTERED_LETTER);

		assertEquals(LetterStatus.SENT, sent.status());
		assertEquals(TODAY, sent.sentAt());
		assertEquals(SendingMethod.REGISTERED_LETTER, sent.sentMethod());
		assertTrue(sent.warnings().isEmpty(), sent.warnings().toString());

		FindContractResponse detail = contractService.getContractById(id, owner);
		assertEquals(TODAY, detail.nonRenewalNotifiedAt());
		assertNull(detail.terminationDate());

		DeadlineResponse closedNotice = find(id, DeadlineType.NOTICE_PERIOD, DeadlineStatus.DONE);
		assertEquals(DeadlineOutcome.NOT_RENEWED, closedNotice.outcome());
		assertEquals(owner, closedNotice.completedBy().id());
		assertEquals(DeadlineWorkflowState.CLOSED, closedNotice.workflowState());
		assertEquals(LetterStatus.SENT, closedNotice.letter().status());
		assertEquals(DeadlineOutcome.NOT_RENEWED, find(id, DeadlineType.RENEWAL, DeadlineStatus.DONE).outcome());
		// Plus de reconduction ni de préavis à venir : seule l'expiration reste à suivre
		DeadlineResponse expiration = find(id, DeadlineType.EXPIRATION, DeadlineStatus.OPEN);
		assertEquals(LocalDate.of(2027, 3, 31), expiration.dueDate());
		assertEquals("Expiration — Contrat de prestation", expiration.title());
		assertEquals(3, deadlines(id).stream().filter(d -> d.status() == DeadlineStatus.OPEN || d.status() == DeadlineStatus.DONE).count());

		// Une resynchronisation ne ressuscite pas la reconduction
		syncService.syncForContract(id);
		assertEquals(1, deadlines(id).stream().filter(d -> d.status() == DeadlineStatus.OPEN).count());

		// À la date de fin le contrat expire au lieu d'être reconduit
		scheduler.runFor(LocalDate.of(2027, 4, 1));
		assertEquals("EXPIRED", contractColumn(id, "contract_status"));
		assertEquals("2027-03-31", contractColumn(id, "expiration_date"));
		assertEquals(DeadlineOutcome.CONTRACT_ENDED, find(id, DeadlineType.EXPIRATION, DeadlineStatus.DISMISSED).outcome());
	}

	@Test
	void withoutTheLetterTheSameContractIsRenewed() {
		UUID id = contract(LocalDate.of(2027, 3, 31), 90);

		scheduler.runFor(LocalDate.of(2027, 4, 1));

		assertEquals("ACTIVE", contractColumn(id, "contract_status"));
		assertEquals("2028-03-31", contractColumn(id, "expiration_date"));
	}

	@Test
	void aLetterSentAfterTheNoticeDeadlineIsRecordedButClosesNothing() {
		// Préavis de 30 jours avant le 2026-12-20 : à envoyer avant le 2026-11-20, déjà dépassé
		UUID id = contract(LocalDate.of(2026, 12, 20), 30);
		DeadlineResponse notice = find(id, DeadlineType.NOTICE_PERIOD, DeadlineStatus.OPEN);
		LetterResponse draft = letter(id, LetterKind.NON_RENEWAL, null, notice.id());

		LetterResponse sent = letterService.markSent(draft.id(), owner, null, null);

		assertEquals(LetterStatus.SENT, sent.status());
		assertTrue(sent.warnings().stream().anyMatch(w -> w.contains("après la date limite du préavis")), sent.warnings().toString());
		assertNull(contractService.getContractById(id, owner).nonRenewalNotifiedAt());
		assertEquals(DeadlineStatus.OPEN, find(id, DeadlineType.NOTICE_PERIOD, DeadlineStatus.OPEN).status());
		assertEquals(DeadlineWorkflowState.LETTER_SENT, find(id, DeadlineType.NOTICE_PERIOD, DeadlineStatus.OPEN).workflowState());

		// La lettre ne protège pas : le contrat est reconduit
		scheduler.runFor(LocalDate.of(2026, 12, 21));
		assertEquals("2027-12-20", contractColumn(id, "expiration_date"));
	}

	@Test
	void aScheduledEndCanBeCancelledAndTheNormalDeadlinesComeBack() {
		UUID id = contract(LocalDate.of(2027, 3, 31), 90);

		contractService.terminateContract(id, owner, LocalDate.of(2027, 1, 31), "Fin de mission");
		FindContractResponse scheduled = contractService.getContractById(id, owner);
		assertEquals(LocalDate.of(2027, 1, 31), scheduled.terminationDate());
		assertEquals(DeadlineStatus.OPEN, find(id, DeadlineType.EXPIRATION, DeadlineStatus.OPEN).status());

		FindContractResponse cancelled = contractService.cancelScheduledTermination(id, owner);

		assertNull(cancelled.terminationDate());
		assertNull(cancelled.terminationReason());
		assertEquals("ACTIVE", cancelled.status().name());
		assertEquals(LocalDate.of(2026, 12, 31), find(id, DeadlineType.NOTICE_PERIOD, DeadlineStatus.OPEN).dueDate());
		assertEquals(LocalDate.of(2027, 3, 31), find(id, DeadlineType.RENEWAL, DeadlineStatus.OPEN).dueDate());
	}

	@Test
	void anEndAnnouncedByASentLetterCannotBeCancelledAndNeitherCanAnEndThatWasNeverScheduled() {
		UUID id = contract(LocalDate.of(2027, 3, 31), 90);
		assertThrows(ContractStateException.class, () -> contractService.cancelScheduledTermination(id, owner));

		LetterResponse draft = letter(id, LetterKind.TERMINATION, LocalDate.of(2027, 2, 28), null);
		letterService.markSent(draft.id(), owner, TODAY.minusDays(2), SendingMethod.EMAIL);

		assertThrows(ContractStateException.class, () -> contractService.cancelScheduledTermination(id, owner));
		assertEquals(LocalDate.of(2027, 2, 28), contractService.getContractById(id, owner).terminationDate());
		assertThrows(AccessDeniedException.class, () -> contractService.cancelScheduledTermination(id, other));
	}

	@Test
	void aTerminationSentInTimeClosesTheDeadlinesAndTheContractEndsTheDayAfterItsAnnouncedEndDate() {
		UUID id = contract(LocalDate.of(2027, 3, 31), 90);
		LetterResponse draft = letter(id, LetterKind.TERMINATION, LocalDate.of(2027, 2, 28), null);

		letterService.markSent(draft.id(), owner, TODAY.minusDays(2), SendingMethod.EMAIL);

		FindContractResponse detail = contractService.getContractById(id, owner);
		assertEquals(LocalDate.of(2027, 2, 28), detail.terminationDate());
		assertNull(detail.nonRenewalNotifiedAt());
		assertEquals("ACTIVE", detail.status().name());
		assertEquals(DeadlineOutcome.TERMINATED, find(id, DeadlineType.NOTICE_PERIOD, DeadlineStatus.DONE).outcome());
		assertEquals(DeadlineOutcome.TERMINATED, find(id, DeadlineType.RENEWAL, DeadlineStatus.DONE).outcome());
		DeadlineResponse end = find(id, DeadlineType.EXPIRATION, DeadlineStatus.OPEN);
		assertEquals(LocalDate.of(2027, 2, 28), end.dueDate());
		assertEquals("Fin du contrat — Contrat de prestation", end.title());

		scheduler.runFor(LocalDate.of(2027, 2, 28));
		assertEquals("ACTIVE", contractColumn(id, "contract_status"));

		scheduler.runFor(LocalDate.of(2027, 3, 1));
		assertEquals("TERMINATED", contractColumn(id, "contract_status"));
		assertEquals(DeadlineOutcome.CONTRACT_ENDED, find(id, DeadlineType.EXPIRATION, DeadlineStatus.DISMISSED).outcome());
	}

	@Test
	void theConfirmationIsValidatedAndTheLetterIsFrozenOnceSent() {
		UUID id = contract(LocalDate.of(2027, 3, 31), 90);
		LetterResponse draft = letter(id, LetterKind.NON_RENEWAL, null, null);

		assertThrows(IllegalArgumentException.class, () -> letterService.markSent(draft.id(), owner, TODAY.plusDays(1), null));
		assertThrows(AccessDeniedException.class, () -> letterService.markSent(draft.id(), other, null, null));
		assertEquals(LetterStatus.DRAFT, letterService.get(draft.id(), owner).status());

		letterService.markSent(draft.id(), owner, null, null);

		assertThrows(ContractStateException.class, () -> letterService.markSent(draft.id(), owner, null, null));
		assertThrows(ContractStateException.class, () -> letterService.update(draft.id(), owner, "Autre titre", null, null));
		assertThrows(ContractStateException.class, () -> letterService.delete(draft.id(), owner));
		assertThrows(ContractStateException.class, () -> letterService.sendForSignature(draft.id(), owner, List.of()));
	}

	@Test
	void aContractThatIsNoLongerInForceCannotReceiveTheConfirmation() {
		UUID id = contract(LocalDate.of(2027, 3, 31), 90);
		LetterResponse draft = letter(id, LetterKind.NON_RENEWAL, null, null);
		entityManager.flush();
		jdbc.update("UPDATE contracts SET contract_status = 'TERMINATED' WHERE id = ?", id);
		entityManager.clear();

		assertThrows(ContractStateException.class, () -> letterService.markSent(draft.id(), owner, null, null));
	}
}
