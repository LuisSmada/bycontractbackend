package com.beyond.bycontract.deadline;

import com.beyond.bycontract.amendment.application.dto.AmendmentResponse;
import com.beyond.bycontract.amendment.application.service.AmendmentService;
import com.beyond.bycontract.amendment.application.service.AmendmentService.AmendmentInput;
import com.beyond.bycontract.contract.domain.model.ContractTerms;
import com.beyond.bycontract.contract.infrastructure.scheduler.ContractStatusScheduler;
import com.beyond.bycontract.deadline.application.dto.DeadlineEventResponse;
import com.beyond.bycontract.deadline.application.dto.DeadlineImpactResponse;
import com.beyond.bycontract.deadline.application.dto.DeadlineResponse;
import com.beyond.bycontract.deadline.application.service.DeadlineEventService;
import com.beyond.bycontract.deadline.application.service.DeadlineImpactService;
import com.beyond.bycontract.deadline.application.service.DeadlineImpactService.Period;
import com.beyond.bycontract.deadline.application.service.DeadlineService;
import com.beyond.bycontract.deadline.application.service.DeadlineService.DeadlineInput;
import com.beyond.bycontract.deadline.application.service.DeadlineSyncService;
import com.beyond.bycontract.deadline.domain.model.DeadlineEventType;
import com.beyond.bycontract.deadline.domain.model.DeadlineOutcome;
import com.beyond.bycontract.deadline.domain.model.DeadlineStatus;
import com.beyond.bycontract.deadline.domain.model.DeadlineType;
import com.beyond.bycontract.letter.application.dto.CreateLetterCommand;
import com.beyond.bycontract.letter.application.dto.LetterResponse;
import com.beyond.bycontract.letter.application.service.LetterService;
import com.beyond.bycontract.letter.domain.model.LetterKind;
import com.beyond.bycontract.shared.exception.ConflictException;
import com.beyond.bycontract.shared.exception.ResourceNotFoundException;
import com.beyond.bycontract.shared.infrastructure.S3StorageService;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Journal des échéances et compteur d'impact. Horloge fixée au 2026-11-29 ; contrats : fin au 2027-03-31, préavis de 90 jours. */
@SpringBootTest
@Transactional
@Import(DeadlineHistoryAndImpactIntegrationTest.FixedClockConfig.class)
class DeadlineHistoryAndImpactIntegrationTest {

	static final LocalDate TODAY = LocalDate.of(2026, 11, 29);

	@TestConfiguration
	static class FixedClockConfig {
		@Bean
		@Primary
		Clock fixedClock() {
			return Clock.fixed(Instant.parse("2026-11-29T09:00:00Z"), ZoneId.of("Europe/Paris"));
		}
	}

	@MockitoBean
	private S3StorageService storageService;

	@Autowired
	private DeadlineService deadlineService;
	@Autowired
	private DeadlineEventService eventService;
	@Autowired
	private DeadlineImpactService impactService;
	@Autowired
	private DeadlineSyncService syncService;
	@Autowired
	private LetterService letterService;
	@Autowired
	private AmendmentService amendmentService;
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

	private UUID contract(LocalDate expiration, int value) {
		UUID id = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO contracts (id, name, contract_type, contract_status, id_company, id_author, effective_date, expiration_date, auto_renew,
				                       notice_period_days, renewal_period_months, value, archived, version, created_at, modified_at)
				VALUES (?, 'Contrat de prestation', 'SERVICE', 'ACTIVE', ?, ?, ?, ?, true, 90, 12, ?, false, 0, now(), now())
				""", id, company, owner, TODAY.minusYears(1), expiration, value);
		jdbc.update("INSERT INTO contract_contents (id_contract, body, plain_text, modified_at) VALUES (?, '{}'::jsonb, 't', now())", id);
		syncService.syncForContract(id);
		return id;
	}

	private DeadlineResponse find(UUID contractId, DeadlineType type, DeadlineStatus status) {
		entityManager.flush();
		return deadlineService.listForContract(contractId, owner).stream().filter(d -> d.type() == type && d.status() == status).findFirst()
				.orElseThrow(() -> new AssertionError("Aucune échéance " + type + "/" + status));
	}

	private List<DeadlineEventType> types(UUID deadlineId) {
		entityManager.flush();
		return eventService.list(deadlineId, owner).stream().map(DeadlineEventResponse::type).toList();
	}

	private DeadlineResponse patch(UUID id, DeadlineStatus status, DeadlineOutcome outcome) {
		return deadlineService.update(id, owner, new DeadlineInput(null, null, null, null, status, outcome, null));
	}

	private LetterResponse nonRenewalLetter(UUID contractId, UUID deadlineId) {
		return letterService.create(contractId, owner, new CreateLetterCommand(LetterKind.NON_RENEWAL, null, null, null, null, null, "Paris", null, null, deadlineId));
	}

	// ---------- Journal ----------

	@Test
	void theJournalTellsWhoDidWhatInOrder() {
		UUID id = contract(LocalDate.of(2027, 3, 31), 12000);
		DeadlineResponse notice = find(id, DeadlineType.NOTICE_PERIOD, DeadlineStatus.OPEN);

		List<DeadlineEventResponse> created = eventService.list(notice.id(), owner);
		assertEquals(List.of(DeadlineEventType.CREATED), created.stream().map(DeadlineEventResponse::type).toList());
		assertNull(created.get(0).actor());
		assertNotNull(created.get(0).at());

		DeadlineResponse custom = deadlineService.create(id, owner, new DeadlineInput("Devis", TODAY.plusDays(10), null, null));
		deadlineService.update(custom.id(), owner, new DeadlineInput(null, TODAY.plusDays(20), null, null));
		patch(custom.id(), DeadlineStatus.DONE, DeadlineOutcome.OTHER);
		patch(custom.id(), DeadlineStatus.OPEN, null);

		List<DeadlineEventResponse> history = eventService.list(custom.id(), owner);
		assertEquals(List.of(DeadlineEventType.CREATED, DeadlineEventType.RECALCULATED, DeadlineEventType.CLOSED, DeadlineEventType.REOPENED),
				history.stream().map(DeadlineEventResponse::type).toList());
		assertTrue(history.stream().allMatch(event -> event.actor() != null && event.actor().id().equals(owner)));
		assertTrue(history.get(1).detail().contains(TODAY.plusDays(20).toString()));
		assertTrue(history.get(2).detail().contains("DONE"));
	}

	@Test
	void onlyTheOwnerReadsTheJournalAndUnknownDeadlinesAreNotFound() {
		UUID id = contract(LocalDate.of(2027, 3, 31), 12000);
		DeadlineResponse notice = find(id, DeadlineType.NOTICE_PERIOD, DeadlineStatus.OPEN);

		assertThrows(AccessDeniedException.class, () -> eventService.list(notice.id(), other));
		assertThrows(ResourceNotFoundException.class, () -> eventService.list(UUID.randomUUID(), owner));
	}

	@Test
	void theLetterLifecycleAppearsOnTheLinkedDeadlineAndOnTheOnesItCloses() {
		UUID id = contract(LocalDate.of(2027, 3, 31), 12000);
		DeadlineResponse notice = find(id, DeadlineType.NOTICE_PERIOD, DeadlineStatus.OPEN);
		DeadlineResponse renewal = find(id, DeadlineType.RENEWAL, DeadlineStatus.OPEN);

		LetterResponse letter = nonRenewalLetter(id, notice.id());
		letterService.markSent(letter.id(), owner, null, null);

		assertEquals(List.of(DeadlineEventType.CREATED, DeadlineEventType.LETTER_CREATED, DeadlineEventType.LETTER_SENT, DeadlineEventType.CLOSED), types(notice.id()));
		assertEquals(List.of(DeadlineEventType.CREATED, DeadlineEventType.LETTER_SENT, DeadlineEventType.CLOSED), types(renewal.id()));
		assertTrue(eventService.list(notice.id(), owner).get(3).detail().contains("NOT_RENEWED"));
	}

	@Test
	void aLateLetterIsRecordedOnTheLinkedDeadlineWithoutClosingIt() {
		UUID id = contract(LocalDate.of(2026, 12, 20), 12000);
		DeadlineResponse notice = find(id, DeadlineType.NOTICE_PERIOD, DeadlineStatus.OPEN);

		letterService.markSent(nonRenewalLetter(id, notice.id()).id(), owner, null, null);

		List<DeadlineEventResponse> events = eventService.list(notice.id(), owner);
		assertEquals(List.of(DeadlineEventType.CREATED, DeadlineEventType.LETTER_CREATED, DeadlineEventType.LETTER_SENT), events.stream().map(DeadlineEventResponse::type).toList());
		assertTrue(events.get(2).detail().contains("après la date limite"));
	}

	@Test
	void theTacitRenewalAndTheNewCycleAreJournaled() {
		UUID id = contract(LocalDate.of(2026, 11, 20), 12000);
		DeadlineResponse renewal = find(id, DeadlineType.RENEWAL, DeadlineStatus.OPEN);

		scheduler.runFor(TODAY);

		assertEquals(List.of(DeadlineEventType.CREATED, DeadlineEventType.AUTO_RENEWED), types(renewal.id()));
		assertEquals(List.of(DeadlineEventType.CREATED), types(find(id, DeadlineType.RENEWAL, DeadlineStatus.OPEN).id()));
	}

	@Test
	void anAmendmentThatMovesTheEndDateClosesAndRecreatesTheDeadlinesWithTheirJournal() {
		UUID id = contract(LocalDate.of(2027, 3, 31), 12000);
		DeadlineResponse notice = find(id, DeadlineType.NOTICE_PERIOD, DeadlineStatus.OPEN);
		AmendmentResponse amendment = amendmentService.create(id, owner, new AmendmentInput(null, "Prolongation", null,
				new ContractTerms(LocalDate.of(2028, 3, 31), null, null, null, null), notice.id()));

		amendmentService.uploadSigned(amendment.id(), new MockMultipartFile("file", "signed.pdf", "application/pdf", "%PDF-1.4 signé".getBytes()), TODAY, owner);

		assertEquals(List.of(DeadlineEventType.CREATED, DeadlineEventType.AMENDMENT_CREATED, DeadlineEventType.CLOSED, DeadlineEventType.AMENDMENT_APPLIED), types(notice.id()));
		assertEquals(LocalDate.of(2028, 1, 1), find(id, DeadlineType.NOTICE_PERIOD, DeadlineStatus.OPEN).dueDate());
	}

	@Test
	void aClosureCausedByASentLetterIsDefinitive() {
		UUID id = contract(LocalDate.of(2027, 3, 31), 12000);
		DeadlineResponse notice = find(id, DeadlineType.NOTICE_PERIOD, DeadlineStatus.OPEN);
		letterService.markSent(nonRenewalLetter(id, notice.id()).id(), owner, null, null);
		DeadlineResponse closed = find(id, DeadlineType.NOTICE_PERIOD, DeadlineStatus.DONE);

		ConflictException reopening = assertThrows(ConflictException.class, () -> patch(closed.id(), DeadlineStatus.OPEN, null));
		assertTrue(reopening.getMessage().contains("lettre"), reopening.getMessage());
		assertThrows(ConflictException.class, () -> deadlineService.reopen(closed.id(), owner));
		assertThrows(ConflictException.class, () -> patch(closed.id(), DeadlineStatus.DISMISSED, DeadlineOutcome.OTHER));
		assertThrows(ConflictException.class, () -> patch(closed.id(), null, DeadlineOutcome.RENEGOTIATED));
		assertEquals(DeadlineOutcome.NOT_RENEWED, find(id, DeadlineType.NOTICE_PERIOD, DeadlineStatus.DONE).outcome());
	}

	// ---------- Compteur d'impact ----------

	@Test
	void theImpactCountsEachContractOnceAndSeparatesVerifiedFromDeclared() {
		letterService.markSent(nonRenewalLetter(contract(LocalDate.of(2027, 3, 31), 12000), null).id(), owner, null, null);

		UUID byHand = contract(LocalDate.of(2027, 3, 31), 8000);
		patch(find(byHand, DeadlineType.NOTICE_PERIOD, DeadlineStatus.OPEN).id(), DeadlineStatus.DONE, DeadlineOutcome.RENEGOTIATED);

		contract(LocalDate.of(2026, 11, 20), 5000);
		scheduler.runFor(TODAY);
		entityManager.flush();

		DeadlineImpactResponse impact = impactService.impact(owner, Period.YEAR);

		// La non-reconduction a clos deux échéances (reconduction et préavis) : le contrat n'est compté qu'une fois
		assertEquals(1L, impact.byOutcome().get(DeadlineOutcome.NOT_RENEWED));
		assertEquals(1L, impact.byOutcome().get(DeadlineOutcome.RENEGOTIATED));
		assertEquals(1L, impact.byOutcome().get(DeadlineOutcome.AUTO_RENEWED));
		assertEquals(2, impact.handledInTime());
		assertEquals(0, new BigDecimal("12000").compareTo(impact.amountConcerned().notRenewed()));
		assertEquals(0, new BigDecimal("8000").compareTo(impact.amountConcerned().renegotiated()));
		assertEquals(0, new BigDecimal("5000").compareTo(impact.amountConcerned().missed()));
		assertEquals(1, impact.evidence().verified());
		assertEquals(1, impact.evidence().declared());
		assertEquals(0, BigDecimal.ZERO.compareTo(impact.renegotiatedReduction()));
		assertEquals(LocalDate.of(2026, 1, 1), impact.period().from());
		assertEquals(TODAY, impact.period().to());
	}

	@Test
	void onlyAppliedPriceReductionsCountAsRenegotiatedReduction() {
		UUID id = contract(LocalDate.of(2027, 3, 31), 12000);

		applyValue(id, "9000");
		applyValue(id, "9500");
		entityManager.flush();
		entityManager.clear();

		DeadlineImpactResponse impact = impactService.impact(owner, Period.YEAR);

		assertEquals(0, new BigDecimal("3000").compareTo(impact.renegotiatedReduction()));
	}

	@Test
	void periodsAndOwnersAreRespected() {
		UUID id = contract(LocalDate.of(2027, 3, 31), 12000);
		letterService.markSent(nonRenewalLetter(id, null).id(), owner, null, null);
		entityManager.flush();

		assertEquals(1L, impactService.impact(owner, Period.ALL).byOutcome().get(DeadlineOutcome.NOT_RENEWED));
		assertNull(impactService.impact(owner, Period.ALL).period().from());
		assertEquals(TODAY.minusDays(90), impactService.impact(owner, Period.LAST_90_DAYS).period().from());
		assertEquals(1L, impactService.impact(owner, Period.LAST_90_DAYS).byOutcome().get(DeadlineOutcome.NOT_RENEWED));

		// Hors période : rien
		jdbc.update("UPDATE deadlines SET completed_at = ? WHERE contract_id = ?", TODAY.minusYears(2).atStartOfDay(), id);
		entityManager.clear();
		assertTrue(impactService.impact(owner, Period.YEAR).byOutcome().isEmpty());
		assertEquals(1L, impactService.impact(owner, Period.ALL).byOutcome().get(DeadlineOutcome.NOT_RENEWED));

		assertTrue(impactService.impact(other, Period.ALL).byOutcome().isEmpty());
		assertEquals(0, impactService.impact(other, Period.ALL).handledInTime());
	}

	@Test
	void periodsAreParsedFromTheirQueryValues() {
		assertEquals(Period.YEAR, Period.parse(null));
		assertEquals(Period.YEAR, Period.parse("year"));
		assertEquals(Period.LAST_90_DAYS, Period.parse("90D"));
		assertEquals(Period.ALL, Period.parse("all"));
		assertThrows(IllegalArgumentException.class, () -> Period.parse("MONTH"));
	}

	private void applyValue(UUID contractId, String newValue) {
		AmendmentResponse amendment = amendmentService.create(contractId, owner,
				new AmendmentInput(null, "Nouveau prix", null, new ContractTerms(null, new BigDecimal(newValue), null, null, null)));
		amendmentService.uploadSigned(amendment.id(), new MockMultipartFile("file", "signed.pdf", "application/pdf", "%PDF-1.4 signé".getBytes()), TODAY, owner);
		entityManager.flush();
		entityManager.clear();
	}
}
