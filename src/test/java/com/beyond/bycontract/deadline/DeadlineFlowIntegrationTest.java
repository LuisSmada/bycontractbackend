package com.beyond.bycontract.deadline;

import com.beyond.bycontract.contract.application.service.ContractService;
import com.beyond.bycontract.contract.infrastructure.scheduler.ContractStatusScheduler;
import com.beyond.bycontract.deadline.application.dto.DeadlineResponse;
import com.beyond.bycontract.deadline.application.dto.DeadlineSummaryResponse;
import com.beyond.bycontract.deadline.application.service.DeadlineReminderService;
import com.beyond.bycontract.deadline.application.service.DeadlineService;
import com.beyond.bycontract.deadline.application.service.DeadlineService.DeadlineInput;
import com.beyond.bycontract.deadline.application.service.DeadlineSyncService;
import com.beyond.bycontract.deadline.domain.model.DeadlineSource;
import com.beyond.bycontract.deadline.domain.model.DeadlineStatus;
import com.beyond.bycontract.deadline.domain.model.DeadlineType;
import com.beyond.bycontract.deadline.domain.model.DeadlineUrgency;
import com.beyond.bycontract.notification.application.dto.NotificationResponse;
import com.beyond.bycontract.notification.application.service.NotificationService;
import com.beyond.bycontract.notification.domain.model.NotificationType;
import com.beyond.bycontract.shared.exception.ConflictException;
import com.beyond.bycontract.shared.exception.ResourceNotFoundException;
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
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Critères d'acceptation des échéances, avec une horloge fixée au 2026-11-29 (Europe/Paris).
 */
@SpringBootTest
@Transactional
@Import(DeadlineFlowIntegrationTest.FixedClockConfig.class)
class DeadlineFlowIntegrationTest {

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
	private DeadlineSyncService syncService;
	@Autowired
	private DeadlineService deadlineService;
	@Autowired
	private DeadlineReminderService reminderService;
	@Autowired
	private NotificationService notificationService;
	@Autowired
	private ContractStatusScheduler scheduler;
	@Autowired
	private ContractService contractService;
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

	private UUID contract(String status, LocalDate effective, LocalDate expiration, boolean autoRenew, Integer notice, Integer renewal) {
		UUID id = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO contracts (id, name, contract_type, contract_status, id_company, id_author, effective_date, expiration_date, auto_renew,
				                       notice_period_days, renewal_period_months, archived, version, created_at, modified_at)
				VALUES (?, 'Contrat de prestation', 'SERVICE', ?, ?, ?, ?, ?, ?, ?, ?, false, 0, now(), now())
				""", id, status, company, owner, effective, expiration, autoRenew, notice, renewal);
		jdbc.update("INSERT INTO contract_contents (id_contract, body, plain_text, modified_at) VALUES (?, '{}'::jsonb, 't', now())", id);
		return id;
	}

	private List<DeadlineResponse> deadlines(UUID contractId) {
		entityManager.flush();
		return deadlineService.listForContract(contractId, owner);
	}

	private DeadlineResponse find(List<DeadlineResponse> all, DeadlineType type, DeadlineStatus status) {
		return all.stream().filter(d -> d.type() == type && d.status() == status).findFirst()
				.orElseThrow(() -> new AssertionError("Aucune échéance " + type + "/" + status + " dans " + all));
	}

	private UUID signedExampleContract() {
		return contract("ACTIVE", LocalDate.of(2026, 11, 29), LocalDate.of(2027, 3, 31), true, 90, 12);
	}

	@Test
	void signingCreatesTheRenewalAndNoticeDeadlinesWithoutDuplicates() {
		UUID id = signedExampleContract();

		syncService.syncForContract(id);
		syncService.syncForContract(id);

		List<DeadlineResponse> all = deadlines(id);
		assertEquals(2, all.size());
		DeadlineResponse renewal = find(all, DeadlineType.RENEWAL, DeadlineStatus.OPEN);
		assertEquals(LocalDate.of(2027, 3, 31), renewal.dueDate());
		assertEquals("Reconduction tacite — Contrat de prestation", renewal.title());
		assertEquals(DeadlineSource.SYSTEM, renewal.source());
		assertEquals(LocalDate.of(2026, 12, 31), find(all, DeadlineType.NOTICE_PERIOD, DeadlineStatus.OPEN).dueDate());
		assertEquals("Fin du préavis — Contrat de prestation", find(all, DeadlineType.NOTICE_PERIOD, DeadlineStatus.OPEN).title());

		// Enrichissement : partie, responsable, jours restants, urgence
		assertEquals("COMPANY", renewal.party().type());
		assertEquals("ACME SAS", renewal.party().name());
		assertEquals(owner, renewal.assignee().id());
		assertEquals(122L, renewal.daysLeft());
		assertEquals(DeadlineUrgency.LATER, renewal.urgency());
		assertEquals(DeadlineUrgency.UPCOMING, find(all, DeadlineType.NOTICE_PERIOD, DeadlineStatus.OPEN).urgency());
	}

	@Test
	void expirationDeadlineWithoutAutoRenewAndNoNoticeNorExpirationDate() {
		UUID simple = contract("SIGNED", TODAY, LocalDate.of(2027, 6, 30), false, null, null);
		syncService.syncForContract(simple);
		List<DeadlineResponse> all = deadlines(simple);
		assertEquals(1, all.size());
		assertEquals(DeadlineType.EXPIRATION, all.get(0).type());
		assertEquals("Expiration — Contrat de prestation", all.get(0).title());

		UUID withoutEnd = contract("ACTIVE", TODAY, null, false, 30, null);
		syncService.syncForContract(withoutEnd);
		assertTrue(deadlines(withoutEnd).isEmpty());
	}

	@Test
	void pastNoticeDateIsStillCreatedAndShowsAsOverdue() {
		UUID id = contract("ACTIVE", TODAY.minusYears(1), TODAY.plusDays(10), false, 30, null);
		syncService.syncForContract(id);

		DeadlineResponse notice = find(deadlines(id), DeadlineType.NOTICE_PERIOD, DeadlineStatus.OPEN);
		assertEquals(TODAY.minusDays(20), notice.dueDate());
		assertEquals(DeadlineUrgency.OVERDUE, notice.urgency());
	}

	@Test
	void autoRenewalAdvancesTheContractAndRebuildsTheDeadlinesOnApril1st() {
		UUID id = signedExampleContract();
		syncService.syncForContract(id);

		scheduler.runFor(LocalDate.of(2027, 4, 1));

		entityManager.flush();
		assertEquals(LocalDate.of(2028, 3, 31), jdbc.queryForObject("SELECT expiration_date FROM contracts WHERE id = ?", LocalDate.class, id));
		assertEquals("ACTIVE", jdbc.queryForObject("SELECT contract_status FROM contracts WHERE id = ?", String.class, id));

		List<DeadlineResponse> all = deadlines(id);
		assertEquals(4, all.size());
		assertEquals(LocalDate.of(2027, 3, 31), find(all, DeadlineType.RENEWAL, DeadlineStatus.DONE).dueDate());
		assertEquals(LocalDate.of(2026, 12, 31), find(all, DeadlineType.NOTICE_PERIOD, DeadlineStatus.DONE).dueDate());
		assertEquals(LocalDate.of(2028, 3, 31), find(all, DeadlineType.RENEWAL, DeadlineStatus.OPEN).dueDate());
		assertEquals(LocalDate.of(2028, 1, 1), find(all, DeadlineType.NOTICE_PERIOD, DeadlineStatus.OPEN).dueDate());
		assertNull(find(all, DeadlineType.RENEWAL, DeadlineStatus.DONE).daysLeft());
	}

	@Test
	void renewalKeepsAdvancingWhileTheDateIsStillInThePastAndDoesNothingWithoutPeriod() {
		UUID caughtUp = contract("ACTIVE", TODAY.minusYears(5), LocalDate.of(2025, 1, 31), true, null, 12);
		UUID noPeriod = contract("ACTIVE", TODAY.minusYears(5), LocalDate.of(2025, 1, 31), true, null, null);

		scheduler.runFor(TODAY);

		entityManager.flush();
		assertEquals(LocalDate.of(2027, 1, 31), jdbc.queryForObject("SELECT expiration_date FROM contracts WHERE id = ?", LocalDate.class, caughtUp));
		assertEquals(LocalDate.of(2025, 1, 31), jdbc.queryForObject("SELECT expiration_date FROM contracts WHERE id = ?", LocalDate.class, noPeriod));
		assertEquals("ACTIVE", jdbc.queryForObject("SELECT contract_status FROM contracts WHERE id = ?", String.class, noPeriod));
	}

	@Test
	void expiredContractDismissesSystemDeadlinesButKeepsCustomOnes() {
		UUID id = contract("ACTIVE", TODAY.minusYears(1), TODAY.plusDays(2), false, 30, null);
		syncService.syncForContract(id);
		DeadlineResponse custom = deadlineService.create(id, owner, new DeadlineInput("Appeler le client", TODAY.plusDays(1), null, null));

		scheduler.runFor(TODAY.plusDays(3));

		entityManager.flush();
		assertEquals("EXPIRED", jdbc.queryForObject("SELECT contract_status FROM contracts WHERE id = ?", String.class, id));
		List<DeadlineResponse> all = deadlines(id);
		DeadlineResponse expiration = find(all, DeadlineType.EXPIRATION, DeadlineStatus.DISMISSED);
		assertNotNull(expiration.completedAt());
		assertEquals(DeadlineStatus.DISMISSED, find(all, DeadlineType.NOTICE_PERIOD, DeadlineStatus.DISMISSED).status());
		assertEquals(DeadlineStatus.OPEN, find(all, DeadlineType.CUSTOM, DeadlineStatus.OPEN).status());
		assertEquals(custom.id(), find(all, DeadlineType.CUSTOM, DeadlineStatus.OPEN).id());
	}

	@Test
	void terminatingDismissesSystemDeadlinesAndLeavesCustomOnesOpen() {
		UUID id = signedExampleContract();
		syncService.syncForContract(id);
		deadlineService.create(id, owner, new DeadlineInput("Récupérer les accès", TODAY.plusDays(20), null, null));

		contractService.terminateContract(id, owner);

		List<DeadlineResponse> all = deadlines(id);
		assertEquals(DeadlineStatus.DISMISSED, find(all, DeadlineType.RENEWAL, DeadlineStatus.DISMISSED).status());
		assertEquals(DeadlineStatus.DISMISSED, find(all, DeadlineType.NOTICE_PERIOD, DeadlineStatus.DISMISSED).status());
		assertEquals(DeadlineStatus.OPEN, find(all, DeadlineType.CUSTOM, DeadlineStatus.OPEN).status());
	}

	@Test
	void systemDeadlinesAcceptOnlyReminderAndAssigneeButCustomOnesAreFullyEditable() {
		UUID id = signedExampleContract();
		syncService.syncForContract(id);
		DeadlineResponse system = find(deadlines(id), DeadlineType.RENEWAL, DeadlineStatus.OPEN);

		assertThrows(IllegalArgumentException.class, () -> deadlineService.update(system.id(), owner, new DeadlineInput(null, TODAY.plusDays(200), null, null)));
		assertThrows(IllegalArgumentException.class, () -> deadlineService.update(system.id(), owner, new DeadlineInput("Autre titre", null, null, null)));
		DeadlineResponse withReminder = deadlineService.update(system.id(), owner, new DeadlineInput(null, null, LocalDate.of(2027, 3, 1), owner));
		assertEquals(LocalDate.of(2027, 3, 1), withReminder.reminderDate());

		DeadlineResponse custom = deadlineService.create(id, owner, new DeadlineInput("Devis", TODAY.plusDays(30), TODAY.plusDays(20), null));
		DeadlineResponse moved = deadlineService.update(custom.id(), owner, new DeadlineInput("Devis de renouvellement", TODAY.plusDays(40), null, null));
		assertEquals(TODAY.plusDays(40), moved.dueDate());
		assertEquals("Devis de renouvellement", moved.title());

		// Validations : rappel après l'échéance, échéance passée, responsable étranger
		assertThrows(IllegalArgumentException.class, () -> deadlineService.update(custom.id(), owner, new DeadlineInput(null, null, TODAY.plusDays(41), null)));
		assertThrows(IllegalArgumentException.class, () -> deadlineService.create(id, owner, new DeadlineInput("Passée", TODAY.minusDays(1), null, null)));
		assertThrows(IllegalArgumentException.class, () -> deadlineService.create(id, owner, new DeadlineInput("Mauvais responsable", TODAY.plusDays(1), null, other)));
	}

	@Test
	void completeIsIdempotentReopenRestoresAndDismissedCannotBeTouched() {
		UUID id = signedExampleContract();
		syncService.syncForContract(id);
		DeadlineResponse custom = deadlineService.create(id, owner, new DeadlineInput("À traiter", TODAY.plusDays(5), null, null));

		DeadlineResponse done = deadlineService.complete(custom.id(), owner, "fait");
		assertEquals(DeadlineStatus.DONE, done.status());
		assertNotNull(done.completedAt());
		assertNull(done.daysLeft());
		assertNull(done.urgency());
		assertEquals(DeadlineStatus.DONE, deadlineService.complete(custom.id(), owner, null).status());

		DeadlineResponse reopened = deadlineService.reopen(custom.id(), owner);
		assertEquals(DeadlineStatus.OPEN, reopened.status());
		assertNull(reopened.completedAt());

		// Réouvrir une échéance système traitée alors qu'une autre du même type est ouverte : refusé
		DeadlineResponse renewal = find(deadlines(id), DeadlineType.RENEWAL, DeadlineStatus.OPEN);
		deadlineService.complete(renewal.id(), owner, null);
		syncService.syncForContract(id);
		assertThrows(ConflictException.class, () -> deadlineService.reopen(renewal.id(), owner));

		contractService.terminateContract(id, owner);
		DeadlineResponse dismissed = find(deadlines(id), DeadlineType.NOTICE_PERIOD, DeadlineStatus.DISMISSED);
		assertThrows(ConflictException.class, () -> deadlineService.complete(dismissed.id(), owner, null));
		assertThrows(ConflictException.class, () -> deadlineService.reopen(dismissed.id(), owner));
	}

	@Test
	void onlyCustomDeadlinesCanBeDeleted() {
		UUID id = signedExampleContract();
		syncService.syncForContract(id);
		DeadlineResponse system = find(deadlines(id), DeadlineType.RENEWAL, DeadlineStatus.OPEN);
		DeadlineResponse custom = deadlineService.create(id, owner, new DeadlineInput("Perso", TODAY.plusDays(3), null, null));

		assertThrows(ConflictException.class, () -> deadlineService.delete(system.id(), owner));
		deadlineService.delete(custom.id(), owner);
		assertEquals(2, deadlines(id).size());
	}

	@Test
	void otherUsersGetForbiddenAndUnknownIdsGetNotFound() {
		UUID id = signedExampleContract();
		syncService.syncForContract(id);
		DeadlineResponse mine = find(deadlines(id), DeadlineType.RENEWAL, DeadlineStatus.OPEN);

		assertThrows(AccessDeniedException.class, () -> deadlineService.complete(mine.id(), other, null));
		assertThrows(AccessDeniedException.class, () -> deadlineService.update(mine.id(), other, new DeadlineInput(null, null, null, null)));
		assertThrows(AccessDeniedException.class, () -> deadlineService.delete(mine.id(), other));
		assertThrows(AccessDeniedException.class, () -> deadlineService.listForContract(id, other));
		assertThrows(AccessDeniedException.class, () -> deadlineService.create(id, other, new DeadlineInput("x", TODAY, null, null)));

		assertThrows(ResourceNotFoundException.class, () -> deadlineService.complete(UUID.randomUUID(), owner, null));
		assertThrows(com.beyond.bycontract.contract.domain.exception.ContractNotfoundException.class, () -> deadlineService.listForContract(UUID.randomUUID(), owner));

		// Les listes ne montrent jamais les échéances des autres
		assertTrue(deadlineService.list(other, EnumSet.allOf(DeadlineStatus.class), null, null, null, null).isEmpty());
	}

	@Test
	void summaryCountsMatchTheUrgencyThresholds() {
		UUID id = contract("ACTIVE", TODAY.minusYears(1), TODAY.plusYears(3), false, null, null);
		// en retard (système, via un contrat expirant hier avec reconduction sans durée)
		UUID late = contract("ACTIVE", TODAY.minusYears(1), TODAY.minusDays(1), true, null, null);
		syncService.syncForContract(late);
		deadlineService.create(id, owner, new DeadlineInput("J+5", TODAY.plusDays(5), null, null));
		deadlineService.create(id, owner, new DeadlineInput("J+30", TODAY.plusDays(30), null, null));
		deadlineService.create(id, owner, new DeadlineInput("J+31", TODAY.plusDays(31), null, null));
		deadlineService.create(id, owner, new DeadlineInput("J+90", TODAY.plusDays(90), null, null));
		deadlineService.create(id, owner, new DeadlineInput("J+91", TODAY.plusDays(91), null, null));
		entityManager.flush();

		DeadlineSummaryResponse summary = deadlineService.summary(owner);

		assertEquals(1, summary.overdue());
		assertEquals(2, summary.urgent());
		assertEquals(2, summary.upcoming());
		// + l'échéance d'expiration du contrat "id" dans 3 ans (LATER) n'existe pas : syncForContract n'a pas été appelé pour lui
		assertEquals(6, summary.totalOpen());
		assertEquals("J+5", summary.next().title());
		assertEquals(5L, summary.next().daysLeft());
		assertTrue(deadlineService.summary(other).next() == null);
	}

	@Test
	void archivedContractsDisappearFromTheSummaryAndDismissTheirDeadlines() {
		UUID id = contract("EXPIRED", TODAY.minusYears(2), TODAY.minusDays(1), false, null, null);
		jdbc.update("INSERT INTO deadlines (id, contract_id, owner_id, title, type, source, due_date, status, assignee_id, created_at, modified_at) VALUES (?, ?, ?, 'Ancienne', 'EXPIRATION', 'SYSTEM', ?, 'OPEN', ?, now(), now())",
				UUID.randomUUID(), id, owner, TODAY.minusDays(1), owner);
		assertEquals(1, deadlineService.summary(owner).totalOpen());

		contractService.updateContractById(new com.beyond.bycontract.contract.application.dto.UpdateContractCommand(
				id, owner, null, null, null, null, null, null, null, null, null, null, null, null, null, null, true));

		assertEquals(0, deadlineService.summary(owner).totalOpen());
		assertEquals(DeadlineStatus.DISMISSED, deadlines(id).get(0).status());
	}

	@Test
	void remindersAreSentOncePerKindAndNeverTwice() {
		UUID id = contract("ACTIVE", TODAY.minusYears(1), TODAY.plusYears(3), false, null, null);
		UUID late = contract("ACTIVE", TODAY.minusYears(1), TODAY.minusDays(1), true, null, null);
		syncService.syncForContract(late);
		deadlineService.create(id, owner, new DeadlineInput("Dans 5 jours", TODAY.plusDays(5), null, null));
		deadlineService.create(id, owner, new DeadlineInput("Dans 20 jours", TODAY.plusDays(20), null, null));
		deadlineService.create(id, owner, new DeadlineInput("Rappel du jour", TODAY.plusDays(60), TODAY, null));
		deadlineService.create(id, owner, new DeadlineInput("Échéance du jour", TODAY, null, null));
		deadlineService.create(id, owner, new DeadlineInput("Trop loin", TODAY.plusDays(200), null, null));
		entityManager.flush();

		int first = reminderService.sendReminders(TODAY);
		int second = reminderService.sendReminders(TODAY);

		assertEquals(5, first);
		assertEquals(0, second);

		List<NotificationResponse> notifications = notificationService.list(owner, false, 100);
		assertEquals(5, notifications.size());
		assertEquals(
				EnumSet.of(NotificationType.DEADLINE_OVERDUE, NotificationType.DEADLINE_7_DAYS, NotificationType.DEADLINE_30_DAYS,
						NotificationType.DEADLINE_REMINDER, NotificationType.DEADLINE_DUE_TODAY),
				notifications.stream().map(NotificationResponse::type).collect(java.util.stream.Collectors.toCollection(() -> EnumSet.noneOf(NotificationType.class))));
		assertTrue(notifications.stream().anyMatch(n -> n.title().equals("Dans 5 jours dans 5 jours")));
		assertTrue(notifications.stream().allMatch(n -> n.readAt() == null));

		// Le lendemain : seule "Échéance du jour" change de seuil (elle devient en retard). Les autres restent dans le seuil déjà notifié.
		assertEquals(1, reminderService.sendReminders(TODAY.plusDays(1)));
	}

	@Test
	void notificationsCanBeReadOneByOneOrAllAtOnceAndOnlyByTheirOwner() {
		notificationService.notify(owner, NotificationType.SIGNATURE_COMPLETED, "Contrat signé : A", "m", null, null);
		notificationService.notify(owner, NotificationType.SIGNATURE_DECLINED, "Signature refusée : B", "m", null, null);
		notificationService.notify(other, NotificationType.SIGNATURE_EXPIRED, "Expirée : C", "m", null, null);
		entityManager.flush();

		assertEquals(2, notificationService.unreadCount(owner));
		List<NotificationResponse> unread = notificationService.list(owner, true, 50);
		assertEquals(2, unread.size());
		NotificationResponse declined = unread.stream().filter(n -> n.title().equals("Signature refusée : B")).findFirst().orElseThrow();

		assertThrows(AccessDeniedException.class, () -> notificationService.markRead(declined.id(), other));
		assertThrows(ResourceNotFoundException.class, () -> notificationService.markRead(UUID.randomUUID(), owner));

		notificationService.markRead(declined.id(), owner);
		entityManager.flush();
		assertEquals(1, notificationService.unreadCount(owner));
		assertEquals(1, notificationService.list(owner, true, 50).size());
		assertNotEquals("Signature refusée : B", notificationService.list(owner, true, 50).get(0).title());
		assertEquals(2, notificationService.list(owner, false, 50).size());

		notificationService.markAllRead(owner);
		entityManager.flush();
		entityManager.clear();
		assertEquals(0, notificationService.unreadCount(owner));
		assertEquals(1, notificationService.unreadCount(other));
	}
}
