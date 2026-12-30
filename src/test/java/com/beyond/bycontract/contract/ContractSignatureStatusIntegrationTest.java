package com.beyond.bycontract.contract;

import com.beyond.bycontract.contract.application.dto.ContractResponse;
import com.beyond.bycontract.contract.application.dto.FindContractResponse;
import com.beyond.bycontract.contract.application.service.ContractService;
import com.beyond.bycontract.contract.domain.exception.ContractStateException;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Envoi en signature réservé aux contrats « Prêt à signer » et statut de la dernière demande exposé dans la liste. */
@SpringBootTest
@Transactional
class ContractSignatureStatusIntegrationTest {

	@MockitoBean
	private SignatureGateway gateway;
	@MockitoBean
	private S3StorageService storageService;

	@Autowired
	private ContractService contractService;
	@Autowired
	private SignatureService signatureService;
	@Autowired
	private SignatureWebhookService webhookService;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private EntityManager entityManager;
	@Autowired
	private ObjectMapper objectMapper;

	private UUID owner;
	private UUID company;

	@BeforeEach
	void seed() {
		owner = UUID.randomUUID();
		jdbc.update("INSERT INTO users (id, email, first_name, last_name, passwd, role, stripe_subscription_status, created_at, modified_at) VALUES (?, 'owner@test.com', 'Adam', 'Dupont', 'x', 'USER', 'active', now(), now())", owner);
		company = UUID.randomUUID();
		jdbc.update("INSERT INTO companies (id, id_creator, name, created_at, modified_at) VALUES (?, ?, 'ACME SAS', now(), now())", company, owner);
		jdbc.update("INSERT INTO main_contact_companies (id_company, email, first_name, last_name, created_at, modified_at) VALUES (?, 'marc@acme.fr', 'Marc', 'Contact', now(), now())", company);
	}

	private UUID insertContract(String status) {
		UUID id = UUID.randomUUID();
		jdbc.update("""
				INSERT INTO contracts (id, name, contract_type, contract_status, id_company, id_author, effective_date, expiration_date, auto_renew,
				                       notice_period_days, renewal_period_months, value, archived, version, created_at, modified_at)
				VALUES (?, 'Contrat de prestation', 'SERVICE', ?, ?, ?, ?, ?, false, 30, null, 1000, false, 0, now(), now())
				""", id, status, company, owner, LocalDate.of(2027, 1, 1), LocalDate.of(2028, 1, 1));
		jdbc.update("INSERT INTO contract_contents (id_contract, body, plain_text, modified_at) VALUES (?, '{}'::jsonb, 'texte', now())", id);
		return id;
	}

	private void sentToDocuSeal(String externalId) {
		when(gateway.createSubmission(any())).thenReturn(new SignatureGateway.CreatedSubmission(externalId,
				List.of(new SignatureGateway.CreatedSigner("Signataire 1", "marc@acme.fr", "42"))));
	}

	private SignatureRequestStatus listedStatus(UUID idContract) {
		entityManager.flush();
		ContractResponse listed = contractService.getAllContracts(owner).stream()
				.filter(c -> c.id().equals(idContract)).findFirst().orElseThrow();
		FindContractResponse detail = contractService.getContractById(idContract, owner);
		assertEquals(listed.signatureRequestStatus(), detail.signatureRequestStatus());
		return listed.signatureRequestStatus();
	}

	@Test
	void aTrialAccountSendsTheDocumentWithTheBycontractWatermarkAndNothingAboutEidas() {
		jdbc.update("UPDATE users SET stripe_subscription_status = 'trialing', trial_end_date = now() + interval '5 days' WHERE id = ?", owner);
		entityManager.clear();
		UUID contract = insertContract("AWAITING_SIGNATURE");
		sentToDocuSeal("sub-1");

		signatureService.sendForSignature(contract, owner, List.of(), false);

		String footer = sentFooter();
		assertNotNull(footer);
		assertTrue(footer.contains("Document édité grâce à BYCONTRACT"));
		assertTrue(footer.contains("text-align:right"));
		// Même retrait que les marges de la page : le texte ne colle pas au bord
		assertTrue(footer.contains("padding:0 0.4in"));
		assertFalse(footer.contains("eIDAS"));
	}

	@Test
	void anAccountWithAPaidSubscriptionSendsTheDocumentWithoutAnyFooter() {
		UUID contract = insertContract("AWAITING_SIGNATURE");
		sentToDocuSeal("sub-1");

		signatureService.sendForSignature(contract, owner, List.of(), false);

		assertNull(sentFooter());
	}

	@Test
	void aSubscriptionEndingWithThePeriodIsStillPaidSoThereIsNoWatermark() {
		jdbc.update("UPDATE users SET stripe_subscription_status = 'cancel_at_period_end' WHERE id = ?", owner);
		entityManager.clear();
		UUID contract = insertContract("AWAITING_SIGNATURE");
		sentToDocuSeal("sub-1");

		signatureService.sendForSignature(contract, owner, List.of(), false);

		assertNull(sentFooter());
	}

	private String sentFooter() {
		org.mockito.ArgumentCaptor<SignatureGateway.CreateSubmissionCommand> command = org.mockito.ArgumentCaptor.forClass(SignatureGateway.CreateSubmissionCommand.class);
		verify(gateway).createSubmission(command.capture());
		return command.getValue().htmlFooter();
	}

	@Test
	void aDraftCannotBeSentForSignature() {
		UUID draft = insertContract("DRAFT");

		ContractStateException error = assertThrows(ContractStateException.class,
				() -> signatureService.sendForSignature(draft, owner, List.of(), false));

		assertTrue(error.getMessage().contains("Prêt à signer"));
		verify(gateway, never()).createSubmission(any());
		assertNull(listedStatus(draft));
	}

	@Test
	void theListExposesTheStatusOfTheLatestSignatureRequest() throws Exception {
		UUID contract = insertContract("AWAITING_SIGNATURE");
		UUID neverSent = insertContract("AWAITING_SIGNATURE");
		assertNull(listedStatus(contract));

		sentToDocuSeal("sub-1");
		signatureService.sendForSignature(contract, owner, List.of(), false);
		assertEquals(SignatureRequestStatus.PENDING, listedStatus(contract));
		assertNull(listedStatus(neverSent));

		webhookService.handle(objectMapper.readTree("{\"event_type\":\"submission.expired\",\"data\":{\"id\":\"sub-1\"}}"));
		assertEquals(SignatureRequestStatus.EXPIRED, listedStatus(contract));

		// Une nouvelle demande remplace l'ancienne : seule la dernière compte
		sentToDocuSeal("sub-2");
		signatureService.sendForSignature(contract, owner, List.of(), false);
		assertEquals(SignatureRequestStatus.PENDING, listedStatus(contract));
	}

	@Test
	void cancellingTheRequestByLeavingAwaitingSignatureIsReflected() {
		UUID contract = insertContract("AWAITING_SIGNATURE");
		sentToDocuSeal("sub-3");
		signatureService.sendForSignature(contract, owner, List.of(), false);

		signatureService.cancelPendingRequest(contract);

		assertEquals(SignatureRequestStatus.CANCELED, listedStatus(contract));
	}
}
