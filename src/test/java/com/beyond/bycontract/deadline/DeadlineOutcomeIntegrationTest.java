package com.beyond.bycontract.deadline;

import com.beyond.bycontract.amendment.application.dto.AmendmentResponse;
import com.beyond.bycontract.amendment.application.service.AmendmentService;
import com.beyond.bycontract.amendment.application.service.AmendmentService.AmendmentInput;
import com.beyond.bycontract.amendment.domain.model.AmendmentStatus;
import com.beyond.bycontract.contract.application.service.ContractService;
import com.beyond.bycontract.contract.domain.model.ContractTerms;
import com.beyond.bycontract.contract.infrastructure.scheduler.ContractStatusScheduler;
import com.beyond.bycontract.deadline.application.dto.DeadlineResponse;
import com.beyond.bycontract.deadline.application.service.DeadlineLinkService;
import com.beyond.bycontract.deadline.application.service.DeadlineService;
import com.beyond.bycontract.deadline.application.service.DeadlineService.DeadlineInput;
import com.beyond.bycontract.deadline.application.service.DeadlineSyncService;
import com.beyond.bycontract.deadline.domain.model.DeadlineOutcome;
import com.beyond.bycontract.deadline.domain.model.DeadlineStatus;
import com.beyond.bycontract.deadline.domain.model.DeadlineType;
import com.beyond.bycontract.deadline.domain.model.DeadlineUrgency;
import com.beyond.bycontract.deadline.domain.model.DeadlineWorkflowState;
import com.beyond.bycontract.letter.application.dto.CreateLetterCommand;
import com.beyond.bycontract.letter.application.dto.LetterResponse;
import com.beyond.bycontract.letter.application.service.LetterService;
import com.beyond.bycontract.letter.domain.model.LetterKind;
import com.beyond.bycontract.letter.domain.model.LetterStatus;
import com.beyond.bycontract.shared.exception.ConflictException;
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
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Résultat des échéances, clôture et réouverture par PATCH, filtres de liste et liens lettre/avenant. Horloge fixée au 2026-11-29. */
@SpringBootTest
@Transactional
@Import(DeadlineOutcomeIntegrationTest.FixedClockConfig.class)
class DeadlineOutcomeIntegrationTest {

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
	private DeadlineService deadlineService;
	@Autowired
	private DeadlineSyncService syncService;
	@Autowired
	private DeadlineLinkService linkService;
	@Autowired
	private LetterService letterService;
	@Autowired
	private AmendmentService amendmentService;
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
		jdbc.update("INSERT INTO users (id, email, first_name, last_name, passwd, role, created_at, modified_at) VALUES (?, ?, 'Adam', 'Dupont', 'x', 'USER', now(), now())", id, email);
		return id;
	}

	private UUID signedExampleContract() {
		UUID id = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO contracts (id, name, contract_type, contract_status, id_company, id_author, effective_date, expiration_date, auto_renew,
				                       notice_period_days, renewal_period_months, value, archived, version, created_at, modified_at)
				VALUES (?, 'Contrat de prestation', 'SERVICE', 'ACTIVE', ?, ?, ?, ?, true, 90, 12, 12000, false, 0, now(), now())
				""", id, company, owner, TODAY, LocalDate.of(2027, 3, 31));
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
				.orElseThrow(() -> new AssertionError("Aucune échéance " + type + "/" + status));
	}

	private DeadlineResponse custom(UUID contractId, String title, int inDays) {
		return deadlineService.create(contractId, owner, new DeadlineInput(title, TODAY.plusDays(inDays), null, null));
	}

	private DeadlineResponse patch(UUID id, DeadlineStatus status, DeadlineOutcome outcome, String note) {
		return deadlineService.update(id, owner, new DeadlineInput(null, null, null, null, status, outcome, note));
	}

	// ---------- Clôture ----------

	@Test
	void closingNeedsAnOutcomeAllowedForTheTargetStatus() {
		UUID id = signedExampleContract();
		DeadlineResponse renewal = find(id, DeadlineType.RENEWAL, DeadlineStatus.OPEN);

		assertThrows(IllegalArgumentException.class, () -> patch(renewal.id(), DeadlineStatus.DONE, null, null));
		for (DeadlineOutcome forbidden : new DeadlineOutcome[]{DeadlineOutcome.AUTO_RENEWED, DeadlineOutcome.CONTRACT_ENDED, DeadlineOutcome.NOT_APPLICABLE}) {
			assertThrows(IllegalArgumentException.class, () -> patch(renewal.id(), DeadlineStatus.DONE, forbidden, null));
		}
		assertThrows(IllegalArgumentException.class, () -> patch(renewal.id(), DeadlineStatus.DISMISSED, null, null));
		assertThrows(IllegalArgumentException.class, () -> patch(renewal.id(), DeadlineStatus.DISMISSED, DeadlineOutcome.RENEWED, null));
		assertThrows(IllegalArgumentException.class, () -> patch(renewal.id(), DeadlineStatus.DISMISSED, DeadlineOutcome.CONTRACT_ENDED, null));
		assertThrows(IllegalArgumentException.class, () -> patch(renewal.id(), DeadlineStatus.DONE, DeadlineOutcome.NOT_RENEWED, "x".repeat(501)));
		// Un résultat sans clôture n'a pas de sens, ni sur une échéance ouverte
		assertThrows(IllegalArgumentException.class, () -> patch(renewal.id(), null, DeadlineOutcome.OTHER, null));
		assertThrows(IllegalArgumentException.class, () -> patch(renewal.id(), DeadlineStatus.OPEN, DeadlineOutcome.OTHER, null));

		assertEquals(DeadlineStatus.OPEN, find(id, DeadlineType.RENEWAL, DeadlineStatus.OPEN).status());
	}

	@Test
	void patchingToDoneRecordsOutcomeNoteAndAuthorAndAppliesTheReminderInTheSameCall() {
		UUID id = signedExampleContract();
		DeadlineResponse notice = find(id, DeadlineType.NOTICE_PERIOD, DeadlineStatus.OPEN);
		assertNull(notice.outcome());
		assertEquals(DeadlineWorkflowState.TO_HANDLE, notice.workflowState());

		DeadlineResponse done = deadlineService.update(notice.id(), owner, new DeadlineInput(null, null, LocalDate.of(2026, 12, 15), null,
				DeadlineStatus.DONE, DeadlineOutcome.NOT_RENEWED, "Résilié par courrier recommandé"));

		assertEquals(DeadlineStatus.DONE, done.status());
		assertEquals(DeadlineOutcome.NOT_RENEWED, done.outcome());
		assertEquals("Résilié par courrier recommandé", done.outcomeNote());
		assertEquals(owner, done.completedBy().id());
		assertEquals("Adam", done.completedBy().firstName());
		assertNotNull(done.completedAt());
		assertEquals(DeadlineWorkflowState.CLOSED, done.workflowState());
		assertEquals(LocalDate.of(2026, 12, 15), done.reminderDate());
		assertNull(done.daysLeft());
		assertNull(done.amountAtStake());

		// Renvoyer le même état ne change rien
		DeadlineResponse again = patch(notice.id(), DeadlineStatus.DONE, DeadlineOutcome.NOT_RENEWED, "Résilié par courrier recommandé");
		assertEquals(done.completedAt(), again.completedAt());
		assertEquals(DeadlineOutcome.NOT_RENEWED, again.outcome());
		assertEquals(done.status(), patch(notice.id(), DeadlineStatus.DONE, null, null).status());
	}

	@Test
	void userClosuresCanBeCorrectedSwitchedAndReopened() {
		UUID id = signedExampleContract();
		DeadlineResponse devis = custom(id, "Devis", 10);

		DeadlineResponse dismissed = patch(devis.id(), DeadlineStatus.DISMISSED, DeadlineOutcome.NOT_APPLICABLE, null);
		assertEquals(DeadlineStatus.DISMISSED, dismissed.status());
		assertEquals(owner, dismissed.completedBy().id());

		DeadlineResponse done = patch(devis.id(), DeadlineStatus.DONE, DeadlineOutcome.RENEWED, "Finalement reconduit");
		assertEquals(DeadlineStatus.DONE, done.status());
		assertEquals(DeadlineOutcome.RENEWED, done.outcome());

		// Corriger le résultat sans changer le statut ; un résultat interdit pour ce statut reste refusé
		DeadlineResponse corrected = patch(devis.id(), null, DeadlineOutcome.RENEGOTIATED, null);
		assertEquals(DeadlineStatus.DONE, corrected.status());
		assertEquals(DeadlineOutcome.RENEGOTIATED, corrected.outcome());
		assertEquals("Finalement reconduit", corrected.outcomeNote());
		assertThrows(IllegalArgumentException.class, () -> patch(devis.id(), null, DeadlineOutcome.NOT_APPLICABLE, null));

		DeadlineResponse reopened = patch(devis.id(), DeadlineStatus.OPEN, null, null);
		assertEquals(DeadlineStatus.OPEN, reopened.status());
		assertNull(reopened.outcome());
		assertNull(reopened.outcomeNote());
		assertNull(reopened.completedAt());
		assertNull(reopened.completedBy());
	}

	@Test
	void closuresMadeByTheSystemAreFinal() {
		UUID renewing = signedExampleContract();
		scheduler.runFor(LocalDate.of(2027, 4, 1));
		DeadlineResponse autoRenewed = find(renewing, DeadlineType.RENEWAL, DeadlineStatus.DONE);

		assertEquals(DeadlineOutcome.AUTO_RENEWED, autoRenewed.outcome());
		assertNull(autoRenewed.completedBy());
		assertEquals(DeadlineWorkflowState.CLOSED, autoRenewed.workflowState());
		assertThrows(ConflictException.class, () -> patch(autoRenewed.id(), DeadlineStatus.OPEN, null, null));
		assertThrows(ConflictException.class, () -> patch(autoRenewed.id(), DeadlineStatus.DISMISSED, DeadlineOutcome.OTHER, null));
		assertThrows(ConflictException.class, () -> patch(autoRenewed.id(), null, DeadlineOutcome.OTHER, null));
		assertThrows(ConflictException.class, () -> deadlineService.reopen(autoRenewed.id(), owner));
		assertEquals(DeadlineStatus.DONE, patch(autoRenewed.id(), DeadlineStatus.DONE, null, null).status());

		UUID terminated = signedExampleContract();
		contractService.terminateContract(terminated, owner);
		DeadlineResponse ended = find(terminated, DeadlineType.RENEWAL, DeadlineStatus.DISMISSED);
		assertEquals(DeadlineOutcome.CONTRACT_ENDED, ended.outcome());
		assertThrows(ConflictException.class, () -> patch(ended.id(), DeadlineStatus.OPEN, null, null));
	}

	@Test
	void reopeningIsRefusedWhenTheContractIsArchived() {
		UUID id = signedExampleContract();
		DeadlineResponse devis = custom(id, "Devis", 10);
		patch(devis.id(), DeadlineStatus.DONE, DeadlineOutcome.OTHER, null);
		entityManager.flush();
		jdbc.update("UPDATE contracts SET archived = true WHERE id = ?", id);
		entityManager.clear();

		assertThrows(ConflictException.class, () -> patch(devis.id(), DeadlineStatus.OPEN, null, null));
	}

	@Test
	void theLegacyCompleteEndpointDefaultsToOtherAndStillValidatesTheOutcome() {
		UUID id = signedExampleContract();

		DeadlineResponse done = deadlineService.complete(custom(id, "À traiter", 5).id(), owner, "fait");
		assertEquals(DeadlineOutcome.OTHER, done.outcome());
		assertEquals("fait", done.outcomeNote());

		DeadlineResponse withOutcome = deadlineService.complete(custom(id, "Autre", 6).id(), owner, DeadlineOutcome.TERMINATED, null);
		assertEquals(DeadlineOutcome.TERMINATED, withOutcome.outcome());

		UUID forbidden = custom(id, "Interdit", 7).id();
		assertThrows(IllegalArgumentException.class, () -> deadlineService.complete(forbidden, owner, DeadlineOutcome.AUTO_RENEWED, null));
	}

	// ---------- Liste ----------

	@Test
	void listFiltersByUrgencyAndOrdersOpenByDueDateThenClosedByCompletionDesc() {
		UUID id = signedExampleContract();
		DeadlineResponse soon = custom(id, "Dans 5 jours", 5);
		DeadlineResponse later = custom(id, "Dans 40 jours", 40);
		DeadlineResponse closedEarly = custom(id, "Close tôt", 2);
		DeadlineResponse closedLate = custom(id, "Close tard", 3);
		patch(closedEarly.id(), DeadlineStatus.DONE, DeadlineOutcome.OTHER, null);
		patch(closedLate.id(), DeadlineStatus.DISMISSED, DeadlineOutcome.NOT_APPLICABLE, null);
		entityManager.flush();
		jdbc.update("UPDATE deadlines SET completed_at = ? WHERE id = ?", LocalDateTime.of(2026, 11, 20, 10, 0), closedEarly.id());
		jdbc.update("UPDATE deadlines SET completed_at = ? WHERE id = ?", LocalDateTime.of(2026, 11, 25, 10, 0), closedLate.id());
		entityManager.clear();

		List<DeadlineResponse> open = deadlineService.list(owner, null, null, null, null, null);
		assertEquals(open.stream().map(DeadlineResponse::dueDate).sorted().toList(), open.stream().map(DeadlineResponse::dueDate).toList());
		assertTrue(open.stream().allMatch(d -> d.status() == DeadlineStatus.OPEN));

		List<DeadlineResponse> urgent = deadlineService.list(owner, null, null, DeadlineUrgency.URGENT, null, null, null);
		assertTrue(urgent.stream().allMatch(d -> d.urgency() == DeadlineUrgency.URGENT));
		assertTrue(urgent.stream().anyMatch(d -> d.id().equals(soon.id())));
		assertFalse(urgent.stream().anyMatch(d -> d.id().equals(later.id())));
		assertTrue(deadlineService.list(owner, null, null, DeadlineUrgency.UPCOMING, null, null, null).stream().anyMatch(d -> d.id().equals(later.id())));
		int total = 0;
		for (DeadlineUrgency urgency : DeadlineUrgency.values()) {
			total += deadlineService.list(owner, null, null, urgency, null, null, null).size();
		}
		assertEquals(open.size(), total);

		List<DeadlineResponse> history = deadlineService.list(owner, EnumSet.of(DeadlineStatus.DONE, DeadlineStatus.DISMISSED), null, null, null, null, null);
		assertEquals(List.of(closedLate.id(), closedEarly.id()), history.stream().map(DeadlineResponse::id).toList());

		List<DeadlineResponse> all = deadlineService.list(owner, EnumSet.allOf(DeadlineStatus.class), null, null, null, null, null);
		assertEquals(open.size() + 2, all.size());
		assertTrue(all.subList(0, open.size()).stream().allMatch(d -> d.status() == DeadlineStatus.OPEN));
		assertEquals(List.of(closedLate.id(), closedEarly.id()), all.subList(open.size(), all.size()).stream().map(DeadlineResponse::id).toList());

		// L'urgence ne s'applique qu'aux échéances ouvertes
		assertTrue(deadlineService.list(owner, EnumSet.of(DeadlineStatus.DONE), null, DeadlineUrgency.URGENT, null, null, null).isEmpty());
	}

	@Test
	void archivedContractsAreHiddenUnlessTheContractIsRequested() {
		UUID id = signedExampleContract();
		entityManager.flush();
		jdbc.update("UPDATE contracts SET archived = true WHERE id = ?", id);
		entityManager.clear();

		assertTrue(deadlineService.list(owner, EnumSet.allOf(DeadlineStatus.class), null, null, null, null).isEmpty());
		assertFalse(deadlineService.list(owner, EnumSet.allOf(DeadlineStatus.class), null, null, id, null, null).isEmpty());
	}

	// ---------- Liens lettre / avenant ----------

	@Test
	void aLetterLinkedToADeadlineIsExposedOnBothSides() {
		UUID id = signedExampleContract();
		DeadlineResponse notice = find(id, DeadlineType.NOTICE_PERIOD, DeadlineStatus.OPEN);

		LetterResponse letter = letterService.create(id, owner, new CreateLetterCommand(LetterKind.NON_RENEWAL, null, null, null, null, null, "Paris", null, null, notice.id()));

		assertEquals(notice.id(), letter.deadlineId());
		assertEquals(notice.id(), letterService.get(letter.id(), owner).deadlineId());
		DeadlineResponse linked = find(id, DeadlineType.NOTICE_PERIOD, DeadlineStatus.OPEN);
		assertEquals(DeadlineWorkflowState.LETTER_DRAFT, linked.workflowState());
		assertEquals(letter.id(), linked.letter().id());
		assertEquals(LetterStatus.DRAFT, linked.letter().status());
		assertEquals(LetterKind.NON_RENEWAL, linked.letter().kind());
		assertNull(linked.amendment());

		assertNull(letterService.create(id, owner, new CreateLetterCommand(LetterKind.NON_RENEWAL, null, null, null, null, null, "Paris", null, null)).deadlineId());
	}

	@Test
	void anAmendmentLinkedToADeadlineIsExposedOnBothSides() {
		UUID id = signedExampleContract();
		DeadlineResponse renewal = find(id, DeadlineType.RENEWAL, DeadlineStatus.OPEN);

		AmendmentResponse amendment = amendmentService.create(id, owner, new AmendmentInput(null, "Prolongation", null,
				new ContractTerms(LocalDate.of(2028, 3, 31), null, null, null, null), renewal.id()));

		assertEquals(renewal.id(), amendment.deadlineId());
		DeadlineResponse linked = find(id, DeadlineType.RENEWAL, DeadlineStatus.OPEN);
		assertEquals(DeadlineWorkflowState.AMENDMENT_DRAFT, linked.workflowState());
		assertEquals(amendment.id(), linked.amendment().id());
		assertEquals(AmendmentStatus.DRAFT, linked.amendment().status());
		assertNull(linked.letter());
	}

	@Test
	void theLinkedDeadlineMustBeAnOpenOneOfTheSameContractAndOfTheRequester() {
		UUID id = signedExampleContract();
		UUID otherContract = signedExampleContract();
		DeadlineResponse mine = find(id, DeadlineType.RENEWAL, DeadlineStatus.OPEN);
		DeadlineResponse ofAnotherContract = find(otherContract, DeadlineType.RENEWAL, DeadlineStatus.OPEN);
		DeadlineResponse closed = custom(id, "Close", 5);
		patch(closed.id(), DeadlineStatus.DONE, DeadlineOutcome.OTHER, null);

		assertEquals(mine.id(), linkService.validate(mine.id(), id, owner));
		assertNull(linkService.validate(null, id, owner));
		assertThrows(IllegalArgumentException.class, () -> linkService.validate(ofAnotherContract.id(), id, owner));
		assertThrows(IllegalArgumentException.class, () -> linkService.validate(closed.id(), id, owner));
		assertThrows(IllegalArgumentException.class, () -> linkService.validate(mine.id(), id, other));
		assertThrows(IllegalArgumentException.class, () -> linkService.validate(UUID.randomUUID(), id, owner));

		CreateLetterCommand withForeignDeadline = new CreateLetterCommand(LetterKind.NON_RENEWAL, null, null, null, null, null, "Paris", null, null, ofAnotherContract.id());
		assertThrows(IllegalArgumentException.class, () -> letterService.create(id, owner, withForeignDeadline));
	}

	@Test
	void deletingACustomDeadlineLeavesNoDanglingLink() {
		UUID id = signedExampleContract();
		DeadlineResponse devis = custom(id, "Devis", 10);
		LetterResponse letter = letterService.create(id, owner, new CreateLetterCommand(LetterKind.TERMINATION, null, null, null, null, null, "Paris", null, null, devis.id()));
		assertEquals(devis.id(), letter.deadlineId());

		deadlineService.delete(devis.id(), owner);

		assertNull(letterService.get(letter.id(), owner).deadlineId());
	}
}
