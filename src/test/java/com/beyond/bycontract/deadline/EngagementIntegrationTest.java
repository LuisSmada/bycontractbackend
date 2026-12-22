package com.beyond.bycontract.deadline;

import com.beyond.bycontract.contract.domain.exception.ContractStateException;
import com.beyond.bycontract.deadline.application.dto.CalendarFeedResponse;
import com.beyond.bycontract.deadline.application.dto.DeadlineResponse;
import com.beyond.bycontract.deadline.application.dto.DeadlineSummaryResponse;
import com.beyond.bycontract.deadline.application.service.CalendarService;
import com.beyond.bycontract.deadline.application.service.DeadlineService;
import com.beyond.bycontract.deadline.application.service.DeadlineSyncService;
import com.beyond.bycontract.deadline.application.service.WeeklyDigestService;
import com.beyond.bycontract.deadline.domain.model.DeadlineType;
import com.beyond.bycontract.email.domain.model.WeeklyDigest;
import com.beyond.bycontract.email.domain.repository.EmailRepository;
import com.beyond.bycontract.letter.application.dto.CreateLetterCommand;
import com.beyond.bycontract.letter.application.dto.LetterResponse;
import com.beyond.bycontract.letter.application.service.LetterService;
import com.beyond.bycontract.letter.domain.model.LetterKind;
import com.beyond.bycontract.letter.domain.model.LetterStatus;
import com.beyond.bycontract.notification.application.service.NotificationService;
import com.beyond.bycontract.shared.infrastructure.S3StorageService;
import com.beyond.bycontract.signature.application.port.SignatureGateway;
import com.beyond.bycontract.signature.application.service.SignatureService;
import com.beyond.bycontract.signature.application.service.SignatureWebhookService;
import com.beyond.bycontract.signature.domain.model.SignatureRequestStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Compteur d'argent en jeu, récapitulatif hebdomadaire, flux calendrier et lettres de non-reconduction,
 * avec une horloge fixée au 2026-11-29 (Europe/Paris).
 */
@SpringBootTest
@Transactional
@Import(EngagementIntegrationTest.FixedClockConfig.class)
class EngagementIntegrationTest {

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
	private EmailRepository emailRepository;
	@MockitoBean
	private SignatureGateway gateway;
	@MockitoBean
	private S3StorageService storageService;

	@Autowired
	private DeadlineSyncService syncService;
	@Autowired
	private DeadlineService deadlineService;
	@Autowired
	private WeeklyDigestService digestService;
	@Autowired
	private CalendarService calendarService;
	@Autowired
	private LetterService letterService;
	@Autowired
	private SignatureService signatureService;
	@Autowired
	private SignatureWebhookService webhookService;
	@Autowired
	private NotificationService notificationService;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private EntityManager entityManager;
	@Autowired
	private ObjectMapper objectMapper;

	private UUID owner;
	private UUID other;
	private UUID company;

	@BeforeEach
	void seed() {
		owner = insertUser("owner@test.com");
		other = insertUser("other@test.com");
		company = UUID.randomUUID();
		jdbc.update("INSERT INTO companies (id, id_creator, name, created_at, modified_at) VALUES (?, ?, 'ACME SAS', now(), now())", company, owner);
		jdbc.update("INSERT INTO main_contact_companies (id_company, email, first_name, last_name, created_at, modified_at) VALUES (?, 'marc@acme.fr', 'Marc', 'Contact', now(), now())", company);
	}

	private UUID insertUser(String email) {
		UUID id = UUID.randomUUID();
		jdbc.update("INSERT INTO users (id, email, first_name, last_name, passwd, role, stripe_subscription_status, created_at, modified_at) VALUES (?, ?, 'Adam', 'Dupont', 'x', 'USER', 'active', now(), now())", id, email);
		return id;
	}

	private UUID contract(String name, String status, LocalDate expiration, boolean autoRenew, Integer notice, BigDecimal value) {
		UUID id = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO contracts (id, name, contract_type, contract_status, id_company, id_author, effective_date, expiration_date, auto_renew,
				                       notice_period_days, value, archived, version, created_at, modified_at)
				VALUES (?, ?, 'SERVICE', ?, ?, ?, ?, ?, ?, ?, ?, false, 0, now(), now())
				""", id, name, status, company, owner, LocalDate.of(2026, 11, 29), expiration, autoRenew, notice, value);
		jdbc.update("INSERT INTO contract_contents (id_contract, body, plain_text, modified_at) VALUES (?, '{}'::jsonb, 't', now())", id);
		return id;
	}

	private UUID exampleContract() {
		return contract("Contrat de prestation", "ACTIVE", LocalDate.of(2027, 3, 31), true, 90, new BigDecimal("12000"));
	}

	// ---------- Argent en jeu ----------

	@Test
	void renewalAndNoticeDeadlinesCarryTheContractValueButItIsCountedOnceInTheSummary() {
		UUID id = exampleContract();
		contract("Sans valeur", "ACTIVE", LocalDate.of(2027, 3, 31), true, 90, null);
		syncService.syncForContract(id);
		entityManager.flush();

		List<DeadlineResponse> all = deadlineService.listForContract(id, owner);
		DeadlineResponse renewal = all.stream().filter(d -> d.type() == DeadlineType.RENEWAL).findFirst().orElseThrow();
		DeadlineResponse notice = all.stream().filter(d -> d.type() == DeadlineType.NOTICE_PERIOD).findFirst().orElseThrow();
		assertEquals(0, new BigDecimal("12000").compareTo(renewal.amountAtStake()));
		assertEquals(0, new BigDecimal("12000").compareTo(notice.amountAtStake()));
		assertEquals(0, new BigDecimal("12000").compareTo(notice.contractValue()));

		DeadlineSummaryResponse.AmountAtStake amount = deadlineService.summary(owner).amountAtStake();
		// Le préavis (dans 32 jours) est la première échéance du contrat : il est « à venir »
		assertEquals(0, new BigDecimal("12000").compareTo(amount.upcoming()));
		assertEquals(0, new BigDecimal("12000").compareTo(amount.total()));
		assertEquals(0, BigDecimal.ZERO.compareTo(amount.urgent()));
		assertEquals(0, BigDecimal.ZERO.compareTo(amount.overdue()));
	}

	@Test
	void expirationAndCustomDeadlinesHaveNoAmountAtStake() {
		UUID id = contract("Fixe", "ACTIVE", LocalDate.of(2027, 3, 31), false, null, new BigDecimal("5000"));
		syncService.syncForContract(id);
		deadlineService.create(id, owner, new DeadlineService.DeadlineInput("Appeler", TODAY.plusDays(3), null, null));
		entityManager.flush();

		for (DeadlineResponse deadline : deadlineService.listForContract(id, owner)) {
			assertNull(deadline.amountAtStake(), deadline.type().name());
			assertEquals(0, new BigDecimal("5000").compareTo(deadline.contractValue()));
		}
		assertEquals(0, BigDecimal.ZERO.compareTo(deadlineService.summary(owner).amountAtStake().total()));
	}

	// ---------- Récapitulatif hebdomadaire ----------

	@Test
	void theDigestListsOverdueAndUpcomingDeadlinesAndCountsEachContractOnce() {
		UUID soon = contract("Contrat A", "ACTIVE", TODAY.plusDays(21), true, 10, new BigDecimal("12000"));
		UUID late = contract("Contrat B", "ACTIVE", TODAY.minusDays(9), true, null, new BigDecimal("5000"));
		contract("Contrat lointain", "ACTIVE", TODAY.plusDays(200), true, 30, new BigDecimal("999"));
		syncService.syncForContract(soon);
		syncService.syncForContract(late);
		entityManager.flush();

		int sent = digestService.sendDigests(TODAY);

		assertEquals(1, sent);
		ArgumentCaptor<WeeklyDigest> digest = ArgumentCaptor.forClass(WeeklyDigest.class);
		verify(emailRepository).sendWeeklyDigestEmail(eq("owner@test.com"), eq("Adam"), digest.capture(), anyString(), anyString());
		assertEquals(1, digest.getValue().overdue().size());
		assertEquals(-9, digest.getValue().overdue().get(0).daysLeft());
		// Contrat A : préavis (dans 11 jours) et reconduction (dans 21 jours)
		assertEquals(2, digest.getValue().upcoming().size());
		assertEquals(11, digest.getValue().upcoming().get(0).daysLeft());
		assertEquals("ACME SAS", digest.getValue().upcoming().get(0).partyName());
		// 12 000 + 5 000, sans compter deux fois le contrat A, ni le contrat lointain
		assertEquals(1, digest.getValue().amountsAtStake().size());
		assertEquals(0, new BigDecimal("17000").compareTo(digest.getValue().amountsAtStake().get(0).value()));
		verify(emailRepository, never()).sendWeeklyDigestEmail(eq("other@test.com"), anyString(), any(), anyString(), anyString());
	}

	@Test
	void noDigestIsSentToUsersWhoOptedOutOrHaveNothingToReport() {
		UUID soon = contract("Contrat A", "ACTIVE", TODAY.plusDays(21), true, 10, new BigDecimal("12000"));
		syncService.syncForContract(soon);
		entityManager.flush();
		jdbc.update("UPDATE users SET email_notifications = false WHERE id = ?", owner);

		assertEquals(0, digestService.sendDigests(TODAY));
		verifyNoInteractions(emailRepository);
	}

	@Test
	void existingAccountsWithoutAPreferenceStillReceiveTheDigest() {
		UUID soon = contract("Contrat A", "ACTIVE", TODAY.plusDays(21), true, null, null);
		syncService.syncForContract(soon);
		entityManager.flush();
		jdbc.update("UPDATE users SET email_notifications = NULL WHERE id = ?", owner);

		assertEquals(1, digestService.sendDigests(TODAY));
	}

	// ---------- Flux calendrier ----------

	@Test
	void theCalendarFeedWorksWithItsSecretUrlAndStopsWhenRegeneratedOrRevoked() {
		UUID id = exampleContract();
		syncService.syncForContract(id);
		entityManager.flush();
		assertFalse(calendarService.isFeedEnabled(owner));

		CalendarFeedResponse first = calendarService.enableFeed(owner);
		assertTrue(first.url().contains("/api/v1/calendar/") && first.url().endsWith(".ics"));
		assertTrue(first.webcalUrl().startsWith("webcal://"));
		String firstToken = tokenOf(first);
		assertTrue(calendarService.isFeedEnabled(owner));

		String ics = calendarService.buildCalendarForToken(firstToken).orElseThrow();
		assertTrue(ics.contains("BEGIN:VEVENT"));
		assertTrue(ics.replace("\r\n ", "").contains("12\u00a0000\u00a0€"));
		// Seul le hash est stocké
		assertNotEquals(firstToken, jdbc.queryForObject("SELECT calendar_token_hash FROM users WHERE id = ?", String.class, owner));

		CalendarFeedResponse second = calendarService.enableFeed(owner);
		assertTrue(calendarService.buildCalendarForToken(firstToken).isEmpty());
		assertTrue(calendarService.buildCalendarForToken(tokenOf(second)).isPresent());

		calendarService.disableFeed(owner);
		assertTrue(calendarService.buildCalendarForToken(tokenOf(second)).isEmpty());
		assertFalse(calendarService.isFeedEnabled(owner));
		assertTrue(calendarService.buildCalendarForToken("n'importe quoi").isEmpty());
	}

	@Test
	void theCalendarOnlyContainsTheUsersOwnOpenDeadlines() {
		UUID mine = exampleContract();
		syncService.syncForContract(mine);
		entityManager.flush();

		assertFalse(calendarService.buildCalendar(other).contains("BEGIN:VEVENT"));
		assertTrue(calendarService.buildCalendar(owner).contains("BEGIN:VEVENT"));
	}

	private static String tokenOf(CalendarFeedResponse feed) {
		String url = feed.url();
		return url.substring(url.lastIndexOf('/') + 1, url.length() - ".ics".length());
	}

	// ---------- Lettres ----------

	private CreateLetterCommand nonRenewal() {
		return new CreateLetterCommand(LetterKind.NON_RENEWAL, null, null, null, null, null, "Paris", null, null);
	}

	@Test
	void aNonRenewalLetterIsPrefilledWithTheNoticeDeadlineAndTheEndDate() {
		UUID id = exampleContract();

		LetterResponse letter = letterService.create(id, owner, nonRenewal());

		assertEquals(LetterStatus.DRAFT, letter.status());
		assertEquals(LocalDate.of(2026, 12, 31), letter.noticeDeadline());
		assertEquals(32, letter.daysUntilNoticeDeadline());
		assertEquals(LocalDate.of(2027, 3, 31), letter.endDate());
		assertEquals("Non-reconduction — Contrat de prestation", letter.title());
		assertTrue(letter.bodyText().contains("préavis de 90 jours"));
		assertTrue(letter.bodyText().contains("ACME SAS\nÀ l'attention de Marc Contact"));
		// Aucune adresse n'est connue : l'utilisateur doit compléter les champs entre crochets
		assertTrue(letter.warnings().stream().anyMatch(w -> w.contains("champs entre crochets")));
		assertNotNull(letter.disclaimer());
		assertNull(letter.signature());
	}

	@Test
	void theLetterWarnsWhenTheNoticeIsOverOrAboutToExpire() {
		UUID late = contract("En retard", "ACTIVE", TODAY.plusDays(16), true, 30, null);
		UUID close = contract("Presque", "ACTIVE", TODAY.plusDays(33), true, 30, null);
		UUID noNotice = contract("Sans préavis", "ACTIVE", TODAY.plusDays(60), true, null, null);

		assertTrue(letterService.create(late, owner, nonRenewal()).warnings().stream().anyMatch(w -> w.contains("préavis est dépassé")));
		assertTrue(letterService.create(close, owner, nonRenewal()).warnings().stream().anyMatch(w -> w.contains("Il reste 3 jours")));
		assertTrue(letterService.create(noNotice, owner, nonRenewal()).warnings().stream().anyMatch(w -> w.contains("Aucun préavis")));
	}

	@Test
	void lettersCanOnlyBePreparedForSignedOrActiveContractsAndNonRenewalNeedsAnExpiration() {
		UUID draft = contract("Brouillon", "DRAFT", LocalDate.of(2027, 3, 31), true, 90, null);
		UUID noEnd = contract("Sans fin", "ACTIVE", null, false, null, null);

		assertThrows(ContractStateException.class, () -> letterService.create(draft, owner, nonRenewal()));
		assertThrows(IllegalArgumentException.class, () -> letterService.create(noEnd, owner, nonRenewal()));
		assertThrows(IllegalArgumentException.class, () -> letterService.create(noEnd, owner,
				new CreateLetterCommand(LetterKind.TERMINATION, null, null, null, null, null, null, null, null)));
		assertDoesNotThrow(() -> letterService.create(noEnd, owner,
				new CreateLetterCommand(LetterKind.TERMINATION, null, TODAY.plusDays(30), null, null, null, null, null, "Fin de mission")));
		assertThrows(IllegalArgumentException.class, () -> letterService.create(noEnd, owner,
				new CreateLetterCommand(LetterKind.TERMINATION, null, TODAY.minusDays(1), null, null, null, null, null, null)));
	}

	@Test
	void aDraftLetterCanBeEditedExportedToPdfAndDeleted() {
		UUID id = exampleContract();
		LetterResponse letter = letterService.create(id, owner, nonRenewal());

		LetterResponse updated = letterService.update(letter.id(), owner, "Mon titre", null, "Texte modifié\n\nSecond paragraphe");
		assertEquals("Mon titre", updated.title());
		assertEquals("Texte modifié\n\nSecond paragraphe", updated.bodyText());

		LetterService.LetterPdf pdf = letterService.pdf(letter.id(), owner);
		assertEquals("%PDF-", new String(pdf.content(), 0, 5));
		assertTrue(pdf.filename().endsWith(".pdf"));

		assertEquals(1, letterService.listForContract(id, owner).size());
		letterService.delete(letter.id(), owner);
		assertTrue(letterService.listForContract(id, owner).isEmpty());
	}

	@Test
	void signingALetterLocksItAndLeavesTheContractAndItsOwnSignatureUntouched() {
		UUID id = exampleContract();
		LetterResponse letter = letterService.create(id, owner, nonRenewal());
		when(gateway.createSubmission(any())).thenReturn(new SignatureGateway.CreatedSubmission("sub-1",
				List.of(new SignatureGateway.CreatedSigner("Signataire 1", "owner@test.com", "42"))));

		LetterResponse sent = letterService.sendForSignature(letter.id(), owner, List.of());

		assertEquals(LetterStatus.AWAITING_SIGNATURE, sent.status());
		assertEquals(SignatureRequestStatus.PENDING, sent.signature().status());
		assertEquals("owner@test.com", sent.signature().signers().get(0).email());
		assertThrows(ContractStateException.class, () -> letterService.update(letter.id(), owner, "x", null, null));
		assertThrows(ContractStateException.class, () -> letterService.delete(letter.id(), owner));
		assertThrows(ContractStateException.class, () -> letterService.sendForSignature(letter.id(), owner, List.of()));
		// La demande de la lettre n'est pas la demande de signature du contrat
		assertTrue(signatureService.getCurrentRequest(id, owner).isEmpty());
		assertFalse(signatureService.hasPendingRequest(id));

		LetterResponse canceled = letterService.cancelSignature(letter.id(), owner);
		assertEquals(LetterStatus.DRAFT, canceled.status());
		assertEquals(SignatureRequestStatus.CANCELED, canceled.signature().status());
	}

	@Test
	void whenDocusealReportsTheLetterAsSignedItBecomesSignedWithoutChangingTheContract() throws Exception {
		UUID id = exampleContract();
		LetterResponse letter = letterService.create(id, owner, nonRenewal());
		when(gateway.createSubmission(any())).thenReturn(new SignatureGateway.CreatedSubmission("sub-2",
				List.of(new SignatureGateway.CreatedSigner("Signataire 1", "owner@test.com", "42"))));
		letterService.sendForSignature(letter.id(), owner, List.of());
		entityManager.flush();

		byte[] signedPdf = "%PDF-1.4 signé".getBytes();
		when(gateway.getSubmission("sub-2")).thenReturn(new SignatureGateway.SubmissionState("completed", "http://docuseal/signed.pdf", null));
		when(gateway.download("http://docuseal/signed.pdf")).thenReturn(signedPdf);
		when(storageService.downloadBytes(anyString())).thenReturn(Optional.of(new S3StorageService.S3ObjectContent(signedPdf, "application/pdf")));

		webhookService.handle(objectMapper.readTree("{\"event_type\":\"submission.completed\",\"data\":{\"id\":\"sub-2\"}}"));
		// Un rejeu du webhook est sans effet
		webhookService.handle(objectMapper.readTree("{\"event_type\":\"submission.completed\",\"data\":{\"id\":\"sub-2\"}}"));
		entityManager.flush();
		entityManager.clear();

		LetterResponse signed = letterService.get(letter.id(), owner);
		assertEquals(LetterStatus.SIGNED, signed.status());
		assertTrue(signed.hasSignedPdf());
		assertEquals(SignatureRequestStatus.COMPLETED, signed.signature().status());
		assertEquals("ACTIVE", jdbc.queryForObject("SELECT contract_status FROM contracts WHERE id = ?", String.class, id));
		assertArrayEquals(signedPdf, letterService.pdf(letter.id(), owner).content());
		verify(storageService).uploadBytes(eq("contracts/" + id + "/letters/" + letter.id() + "/signed_sub-2.pdf"), eq(signedPdf), eq("application/pdf"));
		assertTrue(notificationService.list(owner, false, 10).stream().anyMatch(n -> n.title().startsWith("Lettre signée")));
	}

	@Test
	void aDeclinedLetterSignatureReturnsTheLetterToDraft() throws Exception {
		UUID id = exampleContract();
		LetterResponse letter = letterService.create(id, owner, nonRenewal());
		when(gateway.createSubmission(any())).thenReturn(new SignatureGateway.CreatedSubmission("sub-3",
				List.of(new SignatureGateway.CreatedSigner("Signataire 1", "owner@test.com", "42"))));
		letterService.sendForSignature(letter.id(), owner, List.of());
		entityManager.flush();

		webhookService.handle(objectMapper.readTree(
				"{\"event_type\":\"form.declined\",\"data\":{\"role\":\"Signataire 1\",\"decline_reason\":\"Erreur\",\"submission\":{\"id\":\"sub-3\"}}}"));
		entityManager.flush();
		entityManager.clear();

		assertEquals(LetterStatus.DRAFT, letterService.get(letter.id(), owner).status());
	}

	@Test
	void lettersAreNotVisibleToOtherUsersAndDisappearWithTheirContract() {
		UUID id = exampleContract();
		LetterResponse letter = letterService.create(id, owner, nonRenewal());

		assertThrows(AccessDeniedException.class, () -> letterService.get(letter.id(), other));
		assertThrows(AccessDeniedException.class, () -> letterService.pdf(letter.id(), other));
		assertThrows(AccessDeniedException.class, () -> letterService.listForContract(id, other));
		assertThrows(AccessDeniedException.class, () -> letterService.create(id, other, nonRenewal()));
		assertThrows(AccessDeniedException.class, () -> letterService.sendForSignature(letter.id(), other, List.of()));

		letterService.deleteLettersOfContract(id);
		entityManager.flush();
		assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM letters WHERE contract_id = ?", Integer.class, id));
	}
}
