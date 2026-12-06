package com.beyond.bycontract.deadline;

import com.beyond.bycontract.deadline.application.dto.DeadlineEventResponse;
import com.beyond.bycontract.deadline.application.service.DeadlineEmailReminderService;
import com.beyond.bycontract.deadline.application.service.DeadlineEventService;
import com.beyond.bycontract.deadline.domain.model.DeadlineEventType;
import com.beyond.bycontract.deadline.application.service.DeadlineService;
import com.beyond.bycontract.deadline.application.service.DeadlineService.DeadlineInput;
import com.beyond.bycontract.deadline.application.service.DeadlineSyncService;
import com.beyond.bycontract.deadline.domain.model.DeadlineOutcome;
import com.beyond.bycontract.deadline.domain.model.DeadlineStatus;
import com.beyond.bycontract.email.domain.model.DeadlineReminder;
import com.beyond.bycontract.email.domain.repository.EmailRepository;
import com.beyond.bycontract.user.application.service.NotificationPreferencesService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Rappels par e-mail : contrat reconduit tacitement, préavis à envoyer avant le 2026-12-31 (90 jours avant la fin au 2027-03-31).
 * Le service reçoit la date du jour en paramètre : aucune horloge à figer.
 */
@SpringBootTest(properties = "app.reminders.retry-delay-ms=0")
@Transactional
class DeadlineEmailReminderIntegrationTest {

	@MockitoBean
	private EmailRepository emailRepository;

	@Autowired
	private DeadlineEmailReminderService reminders;
	@Autowired
	private DeadlineSyncService syncService;
	@Autowired
	private DeadlineService deadlineService;
	@Autowired
	private DeadlineEventService eventService;
	@Autowired
	private NotificationPreferencesService preferences;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private EntityManager entityManager;

	private UUID owner;
	private UUID contract;

	@BeforeEach
	void seed() {
		owner = UUID.randomUUID();
		jdbc.update("INSERT INTO users (id, email, first_name, last_name, passwd, role, stripe_subscription_status, created_at, modified_at) VALUES (?, 'owner@test.com', 'Adam', 'Dupont', 'x', 'USER', 'active', now(), now())", owner);
		UUID company = UUID.randomUUID();
		jdbc.update("INSERT INTO companies (id, id_creator, name, created_at, modified_at) VALUES (?, ?, 'ACME SAS', now(), now())", company, owner);
		jdbc.update("INSERT INTO main_contact_companies (id_company, email, first_name, last_name, created_at, modified_at) VALUES (?, 'c@acme.fr', 'C', 'D', now(), now())", company);
		contract = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO contracts (id, name, contract_type, contract_status, id_company, id_author, effective_date, expiration_date, auto_renew,
				                       notice_period_days, renewal_period_months, value, archived, version, created_at, modified_at)
				VALUES (?, 'Maintenance ACME', 'MAINTENANCE', 'ACTIVE', ?, ?, ?, ?, true, 90, 12, 12000, false, 0, now(), now())
				""", contract, company, owner, LocalDate.of(2026, 1, 1), LocalDate.of(2027, 3, 31));
		jdbc.update("INSERT INTO contract_contents (id_contract, body, plain_text, modified_at) VALUES (?, '{}'::jsonb, 't', now())", contract);
		syncService.syncForContract(contract);
	}

	private int run(LocalDate day) {
		entityManager.flush();
		return reminders.sendReminders(day);
	}

	private List<DeadlineReminder> sent() {
		ArgumentCaptor<DeadlineReminder> captor = ArgumentCaptor.forClass(DeadlineReminder.class);
		verify(emailRepository, atLeast(0)).sendDeadlineReminderEmail(eq("owner@test.com"), eq("Adam"), captor.capture(), anyString());
		return new ArrayList<>(captor.getAllValues());
	}

	@Test
	void eachReminderDayIsSentOnceAndTheOverdueNoticeOnceMore() {
		List<LocalDate> sendDays = new ArrayList<>();
		for (LocalDate day = LocalDate.of(2026, 10, 25); !day.isAfter(LocalDate.of(2027, 1, 10)); day = day.plusDays(1)) {
			reset(emailRepository);
			if (run(day) > 0) {
				sendDays.add(day);
			}
			// Relancer la tâche le même jour n'envoie rien de plus
			reset(emailRepository);
			assertEquals(0, run(day));
		}

		// Préavis au 2026-12-31 : J-60 (1er novembre), J-30, J-14, J-7, J-1, jour J, puis un seul rappel de retard
		assertEquals(List.of(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 17), LocalDate.of(2026, 12, 24),
				LocalDate.of(2026, 12, 30), LocalDate.of(2026, 12, 31), LocalDate.of(2027, 1, 1)), sendDays);
	}

	@Test
	void theEmailStatesTheMoneyAtStakeBothDatesAndTheLinks() {
		run(LocalDate.of(2026, 12, 17));

		DeadlineReminder reminder = sent().get(0);
		assertTrue(reminder.subject().startsWith("Maintenance ACME : "));
		assertTrue(reminder.subject().contains("se reconduisent, préavis à envoyer dans 14 jours"), reminder.subject());
		assertTrue(reminder.noticeDeadline());
		assertEquals(LocalDate.of(2026, 12, 31), reminder.dueDate());
		assertEquals(LocalDate.of(2027, 3, 31), reminder.contractEndDate());
		assertEquals(14, reminder.daysLeft());
		assertEquals(0, reminder.amountAtStake().compareTo(new java.math.BigDecimal("12000")));
		assertEquals("ACME SAS", reminder.partyName());
		assertTrue(reminder.deadlineUrl().startsWith("http://localhost:3000/deadlines/"), reminder.deadlineUrl());
		assertEquals(reminder.deadlineUrl() + "?action=letter", reminder.letterUrl());
		assertEquals(reminder.deadlineUrl() + "?action=done", reminder.doneUrl());
	}

	@Test
	void everyEmailCarriesAnUnsubscribeLinkSignedForTheRecipient() {
		run(LocalDate.of(2026, 12, 17));

		ArgumentCaptor<String> url = ArgumentCaptor.forClass(String.class);
		verify(emailRepository).sendDeadlineReminderEmail(eq("owner@test.com"), eq("Adam"), any(), url.capture());
		assertTrue(url.getValue().contains("/api/v1/email/unsubscribe?token=" + owner + "."), url.getValue());
	}

	@Test
	void aDeadlineCreatedLateGetsASingleEmailNotOneForEachMissedDay() {
		assertEquals(1, run(LocalDate.of(2026, 12, 20)));
		assertTrue(sent().get(0).subject().contains("dans 11 jours"));

		// Les jours de rappel plus lointains (J-60) n'arriveront jamais ; le suivant (J-7) arrive normalement
		reset(emailRepository);
		assertEquals(0, run(LocalDate.of(2026, 12, 21)));
		assertEquals(1, run(LocalDate.of(2026, 12, 24)));
	}

	@Test
	void anOverdueNoticeIsRemindedOnceEvenWhenFirstSeenOverdue() {
		assertEquals(1, run(LocalDate.of(2027, 1, 20)));
		DeadlineReminder reminder = sent().get(0);
		assertTrue(reminder.subject().contains("préavis dépassé"), reminder.subject());
		assertTrue(reminder.daysLeft() < 0);

		reset(emailRepository);
		assertEquals(0, run(LocalDate.of(2027, 1, 21)));
	}

	@Test
	void switchingOffEmailsOrClosingTheDeadlineStopsTheReminders() {
		preferences.update(owner, false, null, null);
		assertEquals(0, run(LocalDate.of(2026, 12, 1)));
		verify(emailRepository, never()).sendDeadlineReminderEmail(anyString(), anyString(), any(), anyString());

		preferences.update(owner, true, null, null);
		UUID notice = deadlineService.listForContract(contract, owner).stream().filter(d -> d.type().name().equals("NOTICE_PERIOD")).findFirst().orElseThrow().id();
		deadlineService.update(notice, owner, new DeadlineInput(null, null, null, null, DeadlineStatus.DONE, DeadlineOutcome.NOT_RENEWED, null));
		assertEquals(0, run(LocalDate.of(2026, 12, 1)));
	}

	@Test
	void theUsersOwnReminderDaysAreUsed() {
		preferences.update(owner, null, null, List.of(3, 14));

		assertEquals(0, run(LocalDate.of(2026, 12, 1)));
		assertEquals(1, run(LocalDate.of(2026, 12, 17)));
		reset(emailRepository);
		assertEquals(1, run(LocalDate.of(2026, 12, 28)));
	}

	@Test
	void aMovedDeadlineIsRemindedAgain() {
		assertEquals(1, run(LocalDate.of(2026, 11, 1)));

		entityManager.flush();
		jdbc.update("UPDATE deadlines SET due_date = ? WHERE contract_id = ? AND type = 'NOTICE_PERIOD'", LocalDate.of(2027, 1, 15), contract);
		entityManager.clear();

		reset(emailRepository);
		assertEquals(0, run(LocalDate.of(2026, 11, 2)));
		assertEquals(1, run(LocalDate.of(2026, 11, 16)));
	}

	@Test
	void everyReminderEmailIsJournaledOnTheDeadline() {
		run(LocalDate.of(2026, 12, 17));

		UUID notice = deadlineService.listForContract(contract, owner).stream().filter(d -> d.type().name().equals("NOTICE_PERIOD")).findFirst().orElseThrow().id();
		entityManager.flush();
		List<DeadlineEventType> types = eventService.list(notice, owner).stream().map(DeadlineEventResponse::type).toList();
		assertEquals(List.of(DeadlineEventType.CREATED, DeadlineEventType.REMINDER_SENT), types);
	}

	@Test
	void aTransientSendFailureIsRetriedImmediately() {
		doThrow(new RuntimeException("SMTP indisponible")).doNothing()
				.when(emailRepository).sendDeadlineReminderEmail(anyString(), anyString(), any(), anyString());

		assertEquals(1, run(LocalDate.of(2026, 12, 17)));
		verify(emailRepository, times(2)).sendDeadlineReminderEmail(anyString(), anyString(), any(), anyString());
		// Le rappel est bien enregistré : un nouveau passage le même jour n'envoie rien
		reset(emailRepository);
		assertEquals(0, run(LocalDate.of(2026, 12, 17)));
	}

	@Test
	void aReminderThatCouldNotBeSentIsNotLostAndGoesOutOnTheNextRun() {
		doThrow(new RuntimeException("SMTP indisponible"))
				.when(emailRepository).sendDeadlineReminderEmail(anyString(), anyString(), any(), anyString());
		assertEquals(0, run(LocalDate.of(2026, 12, 17)));

		UUID notice = deadlineService.listForContract(contract, owner).stream().filter(d -> d.type().name().equals("NOTICE_PERIOD")).findFirst().orElseThrow().id();
		entityManager.flush();
		assertFalse(eventService.list(notice, owner).stream().anyMatch(event -> event.type() == DeadlineEventType.REMINDER_SENT));

		// Le service de messagerie est rétabli : le lendemain, le rappel part (il n'est plus qu'à 13 jours)
		reset(emailRepository);
		doNothing().when(emailRepository).sendDeadlineReminderEmail(anyString(), anyString(), any(), anyString());
		assertEquals(1, run(LocalDate.of(2026, 12, 18)));
		assertTrue(sent().get(0).subject().contains("dans 13 jours"));
		assertEquals(0, run(LocalDate.of(2026, 12, 18)));
	}

	@Test
	void readOnlyAccountsStillReceiveTheirReminders() {
		jdbc.update("UPDATE users SET stripe_subscription_status = 'canceled' WHERE id = ?", owner);
		entityManager.flush();
		entityManager.clear();

		assertEquals(1, run(LocalDate.of(2026, 12, 1)));
	}
}
