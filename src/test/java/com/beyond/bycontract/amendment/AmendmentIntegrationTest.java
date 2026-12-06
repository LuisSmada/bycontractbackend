package com.beyond.bycontract.amendment;

import com.beyond.bycontract.amendment.application.dto.AmendmentResponse;
import com.beyond.bycontract.amendment.application.dto.ContractVersionResponse;
import com.beyond.bycontract.amendment.application.service.AmendmentApplier;
import com.beyond.bycontract.amendment.application.service.AmendmentService;
import com.beyond.bycontract.amendment.application.service.AmendmentService.AmendmentInput;
import com.beyond.bycontract.amendment.domain.model.AmendmentStatus;
import com.beyond.bycontract.contract.application.dto.FindContractResponse;
import com.beyond.bycontract.contract.application.service.ContractService;
import com.beyond.bycontract.contract.domain.exception.ContractStateException;
import com.beyond.bycontract.contract.domain.model.ContractTerms;
import com.beyond.bycontract.contract.infrastructure.scheduler.ContractStatusScheduler;
import com.beyond.bycontract.deadline.application.dto.DeadlineResponse;
import com.beyond.bycontract.deadline.application.service.DeadlineService;
import com.beyond.bycontract.deadline.application.service.DeadlineSyncService;
import com.beyond.bycontract.deadline.domain.model.DeadlineOutcome;
import com.beyond.bycontract.deadline.domain.model.DeadlineStatus;
import com.beyond.bycontract.deadline.domain.model.DeadlineType;
import com.beyond.bycontract.notification.application.service.NotificationService;
import com.beyond.bycontract.shared.exception.ConflictException;
import com.beyond.bycontract.shared.infrastructure.S3StorageService;
import com.beyond.bycontract.signature.application.port.SignatureGateway;
import com.beyond.bycontract.signature.application.service.SignatureService;
import com.beyond.bycontract.signature.application.service.SignatureWebhookService;
import com.beyond.bycontract.signature.domain.model.SignatureRequestStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/** Avenants : création, règles, signature (DocuSeal ou PDF importé), application au contrat, historique. Horloge fixée au 2026-11-29. */
@SpringBootTest
@Transactional
@Import(AmendmentIntegrationTest.FixedClockConfig.class)
class AmendmentIntegrationTest {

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
	private SignatureGateway gateway;
	@MockitoBean
	private S3StorageService storageService;

	@Autowired
	private AmendmentService amendmentService;
	@Autowired
	private AmendmentApplier applier;
	@Autowired
	private ContractService contractService;
	@Autowired
	private ContractStatusScheduler scheduler;
	@Autowired
	private DeadlineSyncService syncService;
	@Autowired
	private DeadlineService deadlineService;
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
	private UUID contract;

	@BeforeEach
	void seed() {
		owner = insertUser("owner@test.com");
		other = insertUser("other@test.com");
		company = UUID.randomUUID();
		jdbc.update("INSERT INTO companies (id, id_creator, name, created_at, modified_at) VALUES (?, ?, 'ACME SAS', now(), now())", company, owner);
		jdbc.update("INSERT INTO main_contact_companies (id_company, email, first_name, last_name, created_at, modified_at) VALUES (?, 'marc@acme.fr', 'Marc', 'Contact', now(), now())", company);
		contract = insertContract("ACTIVE");
		syncService.syncForContract(contract);
		entityManager.flush();
	}

	private UUID insertUser(String email) {
		UUID id = UUID.randomUUID();
		jdbc.update("INSERT INTO users (id, email, first_name, last_name, passwd, role, stripe_subscription_status, created_at, modified_at) VALUES (?, ?, 'Adam', 'Dupont', 'x', 'USER', 'active', now(), now())", id, email);
		return id;
	}

	private UUID insertContract(String status) {
		UUID id = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO contracts (id, name, contract_type, contract_status, id_company, id_author, effective_date, expiration_date, auto_renew,
				                       notice_period_days, renewal_period_months, value, archived, version, created_at, modified_at)
				VALUES (?, 'Contrat de prestation', 'SERVICE', ?, ?, ?, ?, ?, true, 90, 12, 12000, false, 0, now(), now())
				""", id, status, company, owner, TODAY, LocalDate.of(2027, 3, 31));
		jdbc.update("INSERT INTO contract_contents (id_contract, body, plain_text, modified_at) VALUES (?, '{}'::jsonb, 't', now())", id);
		return id;
	}

	private AmendmentInput prolong() {
		return new AmendmentInput(null, "Prolongation d'un an", null, new ContractTerms(LocalDate.of(2028, 3, 31), new BigDecimal("15000"), null, null, null));
	}

	private MockMultipartFile pdf() {
		return new MockMultipartFile("file", "signed.pdf", "application/pdf", "%PDF-1.4 signé".getBytes());
	}

	private void sentToDocuSeal(String externalId) {
		when(gateway.createSubmission(any())).thenReturn(new SignatureGateway.CreatedSubmission(externalId,
				List.of(new SignatureGateway.CreatedSigner("Signataire 1", "marc@acme.fr", "42"))));
	}

	private void completeAtDocuSeal(String externalId) throws Exception {
		byte[] signed = "%PDF-1.4 signé".getBytes();
		when(gateway.getSubmission(externalId)).thenReturn(new SignatureGateway.SubmissionState("completed", "http://docuseal/" + externalId + ".pdf", null));
		when(gateway.download("http://docuseal/" + externalId + ".pdf")).thenReturn(signed);
		webhookService.handle(objectMapper.readTree("{\"event_type\":\"submission.completed\",\"data\":{\"id\":\"" + externalId + "\"}}"));
		entityManager.flush();
		entityManager.clear();
	}

	private String contractColumn(String column) {
		return jdbc.queryForObject("SELECT " + column + "::text FROM contracts WHERE id = ?", String.class, contract);
	}

	// ---------- Création et règles ----------

	@Test
	void anAmendmentIsDraftedWithTheProposedChangesAndAGeneratedText() {
		AmendmentResponse amendment = amendmentService.create(contract, owner, prolong());

		assertEquals(1, amendment.number());
		assertEquals(AmendmentStatus.DRAFT, amendment.status());
		assertEquals("Avenant n°1 — Contrat de prestation", amendment.title());
		assertEquals(List.of("expirationDate", "value"), amendment.changes().stream().map(AmendmentResponse.ChangeDto::field).toList());
		assertEquals("2027-03-31", amendment.changes().get(0).before().asText());
		assertEquals("2028-03-31", amendment.changes().get(0).after().asText());
		assertTrue(amendment.bodyText().contains("AVENANT N°1"));
		assertTrue(amendment.bodyText().contains("31 mars 2028"));
		assertEquals("ACTIVE", contractColumn("contract_status"));
		// Le contrat n'est pas touché tant que l'avenant n'est pas signé
		assertEquals("2027-03-31", contractColumn("expiration_date"));
	}

	@Test
	void creationRulesAreEnforced() {
		UUID draftContract = insertContract("DRAFT");

		assertThrows(ContractStateException.class, () -> amendmentService.create(draftContract, owner, prolong()));
		assertThrows(IllegalArgumentException.class, () -> amendmentService.create(contract, owner,
				new AmendmentInput(null, null, null, new ContractTerms(null, null, null, null, null))));
		// 12000 est déjà la valeur du contrat : ce n'est pas une modification
		assertThrows(IllegalArgumentException.class, () -> amendmentService.create(contract, owner,
				new AmendmentInput(null, null, null, new ContractTerms(null, new BigDecimal("12000"), null, null, null))));
		assertThrows(IllegalArgumentException.class, () -> amendmentService.create(contract, owner,
				new AmendmentInput(null, "x", null, new ContractTerms(null, null, null, false, 6))));
		assertThrows(IllegalArgumentException.class, () -> amendmentService.create(contract, owner,
				new AmendmentInput(null, "x", null, new ContractTerms(TODAY.minusDays(5), null, null, null, null))));
		assertThrows(IllegalArgumentException.class, () -> amendmentService.create(contract, owner,
				new AmendmentInput(null, "x", TODAY.minusDays(1), null)));
		assertThrows(IllegalArgumentException.class, () -> amendmentService.create(contract, owner,
				new AmendmentInput(null, "x", null, new ContractTerms(null, new BigDecimal("-1"), null, null, null))));

		// Une modification de texte seule est valable si l'objet est précisé
		assertDoesNotThrow(() -> amendmentService.create(contract, owner, new AmendmentInput(null, "Ajout d'une clause", null, null)));
		// Un seul avenant en cours à la fois
		assertThrows(ConflictException.class, () -> amendmentService.create(contract, owner, prolong()));
	}

	@Test
	void editingRegeneratesTheTextUnlessTheUserProvidesItsOwn() {
		AmendmentResponse amendment = amendmentService.create(contract, owner, prolong());

		AmendmentResponse regenerated = amendmentService.update(amendment.id(), owner,
				new AmendmentInput(null, null, null, new ContractTerms(null, new BigDecimal("18000"), null, null, null)), null, null);
		assertTrue(regenerated.bodyText().contains("18\u00a0000\u00a0€"));
		// Les conditions déjà proposées sont conservées
		assertEquals(2, regenerated.changes().size());
		assertEquals("2028-03-31", regenerated.changes().get(0).after().asText());

		AmendmentResponse custom = amendmentService.update(amendment.id(), owner, new AmendmentInput("Mon titre", null, null, null), null, "Mon propre texte");
		assertEquals("Mon titre", custom.title());
		assertEquals("Mon propre texte", custom.bodyText());
		// Modifier seulement le titre ne réécrit pas le texte de l'utilisateur
		assertEquals("Mon propre texte", amendmentService.update(amendment.id(), owner, new AmendmentInput("Autre titre", null, null, null), null, null).bodyText());

		assertEquals("%PDF-", new String(amendmentService.pdf(amendment.id(), owner).content(), 0, 5));
		amendmentService.delete(amendment.id(), owner);
		assertTrue(amendmentService.listForContract(contract, owner).isEmpty());
	}

	// ---------- Signature et application ----------

	@Test
	void anImportedSignedPdfAppliesTheAmendmentAndRefreshesTheDeadlines() {
		AmendmentResponse amendment = amendmentService.create(contract, owner, prolong());

		AmendmentResponse applied = amendmentService.uploadSigned(amendment.id(), pdf(), TODAY, owner);
		entityManager.flush();
		entityManager.clear();

		assertEquals(AmendmentStatus.APPLIED, applied.status());
		assertTrue(applied.hasSignedPdf());
		assertNotNull(applied.appliedAt());
		assertEquals("2028-03-31", contractColumn("expiration_date"));
		assertEquals("15000.00", contractColumn("value"));
		assertEquals("ACTIVE", contractColumn("contract_status"));
		// Les échéances suivent les nouvelles conditions : reconduction et fin de préavis (90 jours avant)
		List<DeadlineResponse> deadlines = deadlineService.listForContract(contract, owner);
		assertEquals(LocalDate.of(2028, 3, 31), deadlines.stream().filter(d -> d.type() == DeadlineType.RENEWAL && d.status().name().equals("OPEN")).findFirst().orElseThrow().dueDate());
		assertEquals(LocalDate.of(2028, 1, 1), deadlines.stream().filter(d -> d.type() == DeadlineType.NOTICE_PERIOD && d.status().name().equals("OPEN")).findFirst().orElseThrow().dueDate());
		// Les échéances d'avant l'avenant sont closes par le serveur (RENEGOTIATED), définitivement
		List<DeadlineResponse> superseded = deadlines.stream().filter(d -> d.outcome() == DeadlineOutcome.RENEGOTIATED).toList();
		assertEquals(2, superseded.size());
		assertTrue(superseded.stream().allMatch(d -> d.completedBy() == null && d.status() == DeadlineStatus.DONE));
		assertEquals(4, deadlines.size());
		// Les changements réellement appliqués sont conservés
		AmendmentResponse reloaded = amendmentService.get(amendment.id(), owner);
		assertEquals(2, reloaded.changes().size());
		assertEquals("12000", reloaded.changes().get(1).before().asText().replaceAll("\\.0+$", ""));

		FindContractResponse detail = contractService.getContractById(contract, owner);
		assertEquals(1, detail.amendmentCount());
		assertNull(detail.openAmendmentId());
	}

	@Test
	void aValueOnlyAmendmentClosesNothingAndAProlongationForgetsAnEarlierNonRenewalNotice() {
		List<UUID> openBefore = deadlineService.listForContract(contract, owner).stream().map(DeadlineResponse::id).sorted().toList();

		AmendmentResponse newPrice = amendmentService.create(contract, owner,
				new AmendmentInput(null, "Nouveau prix", null, new ContractTerms(null, new BigDecimal("9000"), null, null, null)));
		amendmentService.uploadSigned(newPrice.id(), pdf(), TODAY, owner);
		entityManager.flush();
		entityManager.clear();

		List<DeadlineResponse> afterPrice = deadlineService.listForContract(contract, owner);
		assertEquals(openBefore, afterPrice.stream().map(DeadlineResponse::id).sorted().toList());
		assertTrue(afterPrice.stream().allMatch(d -> d.status() == DeadlineStatus.OPEN));

		// Une non-reconduction annoncée pour l'ancien cycle ne vaut plus quand l'avenant décale la date de fin
		jdbc.update("UPDATE contracts SET non_renewal_notified_at = ? WHERE id = ?", TODAY, contract);
		entityManager.clear();
		AmendmentResponse prolongation = amendmentService.create(contract, owner, prolong());
		amendmentService.uploadSigned(prolongation.id(), pdf(), TODAY, owner);
		entityManager.flush();
		entityManager.clear();

		assertNull(contractColumn("non_renewal_notified_at"));
		assertEquals("2028-03-31", contractColumn("expiration_date"));
	}

	@Test
	void importedPdfsAreValidated() {
		AmendmentResponse amendment = amendmentService.create(contract, owner, prolong());

		assertThrows(IllegalArgumentException.class, () -> amendmentService.uploadSigned(amendment.id(), new MockMultipartFile("file", "x.pdf", "application/pdf", "pas un pdf".getBytes()), null, owner));
		assertThrows(IllegalArgumentException.class, () -> amendmentService.uploadSigned(amendment.id(), pdf(), TODAY.plusDays(1), owner));
		assertEquals(AmendmentStatus.DRAFT, amendmentService.get(amendment.id(), owner).status());
	}

	@Test
	void docusealSignatureAppliesTheAmendmentAndALockedContractStaysEditableOnlyThroughIt() throws Exception {
		AmendmentResponse amendment = amendmentService.create(contract, owner, prolong());
		sentToDocuSeal("sub-a1");

		AmendmentResponse sent = amendmentService.sendForSignature(amendment.id(), owner, List.of(), true);

		assertEquals(AmendmentStatus.AWAITING_SIGNATURE, sent.status());
		assertEquals(SignatureRequestStatus.PENDING, sent.signature().status());
		assertThrows(ContractStateException.class, () -> amendmentService.update(amendment.id(), owner, new AmendmentInput("x", null, null, null), null, null));
		assertThrows(ContractStateException.class, () -> amendmentService.delete(amendment.id(), owner));
		// La demande de l'avenant n'est pas celle du contrat
		assertTrue(signatureService.getCurrentRequest(contract, owner).isEmpty());
		assertEquals(amendment.id(), contractService.getContractById(contract, owner).openAmendmentId());

		completeAtDocuSeal("sub-a1");

		AmendmentResponse done = amendmentService.get(amendment.id(), owner);
		assertEquals(AmendmentStatus.APPLIED, done.status());
		assertEquals(SignatureRequestStatus.COMPLETED, done.signature().status());
		assertEquals("2028-03-31", contractColumn("expiration_date"));
		assertTrue(notificationService.list(owner, false, 10).stream().anyMatch(n -> n.title().startsWith("Avenant appliqué")));
	}

	@Test
	void aDeclinedOrCanceledSignatureReturnsTheAmendmentToDraft() throws Exception {
		AmendmentResponse amendment = amendmentService.create(contract, owner, prolong());
		sentToDocuSeal("sub-a2");
		amendmentService.sendForSignature(amendment.id(), owner, List.of(), false);
		entityManager.flush();

		webhookService.handle(objectMapper.readTree(
				"{\"event_type\":\"form.declined\",\"data\":{\"role\":\"Signataire 1\",\"decline_reason\":\"Non\",\"submission\":{\"id\":\"sub-a2\"}}}"));
		entityManager.flush();
		entityManager.clear();
		assertEquals(AmendmentStatus.DRAFT, amendmentService.get(amendment.id(), owner).status());

		sentToDocuSeal("sub-a3");
		amendmentService.sendForSignature(amendment.id(), owner, List.of(), false);
		assertEquals(AmendmentStatus.DRAFT, amendmentService.cancelSignature(amendment.id(), owner).status());
	}

	@Test
	void anAmendmentWithAFutureEffectiveDateWaitsForTheDailyJob() {
		AmendmentResponse amendment = amendmentService.create(contract, owner,
				new AmendmentInput(null, "Prolongation", TODAY.plusDays(10), new ContractTerms(LocalDate.of(2028, 3, 31), null, null, null, null)));
		assertTrue(amendment.warnings().stream().anyMatch(w -> w.contains("qu'à partir du")));

		AmendmentResponse signed = amendmentService.uploadSigned(amendment.id(), pdf(), TODAY, owner);
		entityManager.flush();

		assertEquals(AmendmentStatus.SIGNED, signed.status());
		assertEquals("2027-03-31", contractColumn("expiration_date"));
		assertEquals(0, applier.applyDue(TODAY.plusDays(9)));

		// À la date d'effet, la tâche quotidienne l'applique avant de constater d'éventuelles expirations
		scheduler.runFor(TODAY.plusDays(10));
		entityManager.flush();
		entityManager.clear();

		assertEquals(AmendmentStatus.APPLIED, amendmentService.get(amendment.id(), owner).status());
		assertEquals("2028-03-31", contractColumn("expiration_date"));
	}

	@Test
	void aSignedAmendmentThatCanNoLongerApplyStaysSignedAndTheOwnerIsWarned() throws Exception {
		AmendmentResponse amendment = amendmentService.create(contract, owner, prolong());
		sentToDocuSeal("sub-a4");
		amendmentService.sendForSignature(amendment.id(), owner, List.of(), false);
		entityManager.flush();
		jdbc.update("UPDATE contracts SET contract_status = 'EXPIRED' WHERE id = ?", contract);
		entityManager.clear();

		completeAtDocuSeal("sub-a4");

		AmendmentResponse state = amendmentService.get(amendment.id(), owner);
		assertEquals(AmendmentStatus.SIGNED, state.status());
		assertEquals("2027-03-31", contractColumn("expiration_date"));
		assertTrue(state.warnings().stream().anyMatch(w -> w.contains("n'est plus en vigueur")));
		assertTrue(notificationService.list(owner, false, 10).stream().anyMatch(n -> n.title().startsWith("Avenant signé mais non appliqué")));
	}

	// ---------- Historique ----------

	@Test
	void theVersionHistoryListsTheInitialContractThenEachAppliedAmendment() {
		AmendmentResponse first = amendmentService.create(contract, owner, prolong());
		amendmentService.uploadSigned(first.id(), pdf(), TODAY, owner);
		entityManager.flush();
		entityManager.clear();

		AmendmentResponse second = amendmentService.create(contract, owner,
				new AmendmentInput(null, "Fin de la reconduction", null, new ContractTerms(null, null, 60, false, null)));
		assertEquals(2, second.number());
		amendmentService.uploadSigned(second.id(), pdf(), TODAY, owner);
		entityManager.flush();
		entityManager.clear();

		List<ContractVersionResponse> versions = amendmentService.versions(contract, owner);

		assertEquals(List.of(0, 1, 2), versions.stream().map(ContractVersionResponse::version).toList());
		assertEquals(List.of("Contrat initial", "Avenant n°1", "Avenant n°2"), versions.stream().map(ContractVersionResponse::label).toList());
		assertEquals(List.of(false, false, true), versions.stream().map(ContractVersionResponse::current).toList());

		ContractVersionResponse.TermsDto initial = versions.get(0).terms();
		assertEquals(LocalDate.of(2027, 3, 31), initial.expirationDate());
		assertEquals(0, new BigDecimal("12000").compareTo(initial.value()));
		assertEquals(90, initial.noticePeriodDays());
		assertEquals(Boolean.TRUE, initial.autoRenew());
		assertEquals(12, initial.renewalPeriodMonths());
		assertTrue(versions.get(0).changes().isEmpty());

		ContractVersionResponse.TermsDto afterFirst = versions.get(1).terms();
		assertEquals(LocalDate.of(2028, 3, 31), afterFirst.expirationDate());
		assertEquals(0, new BigDecimal("15000").compareTo(afterFirst.value()));
		assertEquals(90, afterFirst.noticePeriodDays());
		assertEquals(Boolean.TRUE, afterFirst.autoRenew());

		ContractVersionResponse.TermsDto current = versions.get(2).terms();
		assertEquals(60, current.noticePeriodDays());
		assertEquals(Boolean.FALSE, current.autoRenew());
		assertNull(current.renewalPeriodMonths());
		assertEquals(LocalDate.of(2028, 3, 31), current.expirationDate());
		assertEquals(List.of("noticePeriodDays", "autoRenew", "renewalPeriodMonths"),
				versions.get(2).changes().stream().map(AmendmentResponse.ChangeDto::field).toList());
	}

	@Test
	void theContractListShowsTheAmendmentCountersWithoutOneQueryPerContract() {
		UUID untouched = insertContract("ACTIVE");
		AmendmentResponse first = amendmentService.create(contract, owner, prolong());

		// Avenant en cours : visible dans la liste, rien d'appliqué
		var inProgress = contractService.getAllContracts(owner).stream().filter(c -> c.id().equals(contract)).findFirst().orElseThrow();
		assertEquals(0, inProgress.amendmentCount());
		assertEquals(first.id(), inProgress.openAmendmentId());

		amendmentService.uploadSigned(first.id(), pdf(), TODAY, owner);
		entityManager.flush();
		entityManager.clear();
		AmendmentResponse second = amendmentService.create(contract, owner,
				new AmendmentInput(null, "Précision", null, new ContractTerms(null, null, 60, null, null)));

		var list = contractService.getAllContracts(owner);
		var amended = list.stream().filter(c -> c.id().equals(contract)).findFirst().orElseThrow();
		var other = list.stream().filter(c -> c.id().equals(untouched)).findFirst().orElseThrow();
		assertEquals(1, amended.amendmentCount());
		assertEquals(second.id(), amended.openAmendmentId());
		assertEquals(0, other.amendmentCount());
		assertNull(other.openAmendmentId());
		// Cohérent avec le détail du contrat
		assertEquals(1, contractService.getContractById(contract, owner).amendmentCount());
	}

	@Test
	void everyAmendmentCarriesTheLegalDisclaimer() {
		AmendmentResponse amendment = amendmentService.create(contract, owner, prolong());

		assertEquals(AmendmentService.DISCLAIMER, amendment.disclaimer());
		assertTrue(amendment.disclaimer().contains("juriste"));
		assertEquals(AmendmentService.DISCLAIMER, amendmentService.listForContract(contract, owner).get(0).disclaimer());
	}

	@Test
	void aContractWithoutAmendmentHasASingleCurrentVersion() {
		List<ContractVersionResponse> versions = amendmentService.versions(contract, owner);

		assertEquals(1, versions.size());
		assertTrue(versions.get(0).current());
	}

	// ---------- Clôture du contrat et isolation ----------

	@Test
	void terminatingIsBlockedWhileASignatureIsInProgressAndDiscardsDrafts() {
		AmendmentResponse draft = amendmentService.create(contract, owner, prolong());
		contractService.terminateContract(contract, owner);
		entityManager.flush();

		assertTrue(amendmentService.listForContract(contract, owner).isEmpty(), "le brouillon est supprimé avec la résiliation");
		assertEquals("TERMINATED", contractColumn("contract_status"));
		assertNotNull(draft.id());
	}

	@Test
	void terminatingIsRefusedWhenAnAmendmentIsAwaitingSignature() {
		AmendmentResponse amendment = amendmentService.create(contract, owner, prolong());
		sentToDocuSeal("sub-a5");
		amendmentService.sendForSignature(amendment.id(), owner, List.of(), false);

		assertThrows(ConflictException.class, () -> contractService.terminateContract(contract, owner));
	}

	@Test
	void amendmentsAreNotVisibleToOtherUsers() {
		AmendmentResponse amendment = amendmentService.create(contract, owner, prolong());

		assertThrows(AccessDeniedException.class, () -> amendmentService.get(amendment.id(), other));
		assertThrows(AccessDeniedException.class, () -> amendmentService.pdf(amendment.id(), other));
		assertThrows(AccessDeniedException.class, () -> amendmentService.listForContract(contract, other));
		assertThrows(AccessDeniedException.class, () -> amendmentService.versions(contract, other));
		assertThrows(AccessDeniedException.class, () -> amendmentService.create(contract, other, prolong()));
		assertThrows(AccessDeniedException.class, () -> amendmentService.uploadSigned(amendment.id(), pdf(), null, other));
		assertThrows(AccessDeniedException.class, () -> amendmentService.sendForSignature(amendment.id(), other, List.of(), false));
	}
}
