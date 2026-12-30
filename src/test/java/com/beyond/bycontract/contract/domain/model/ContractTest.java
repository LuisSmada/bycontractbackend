package com.beyond.bycontract.contract.domain.model;

import com.beyond.bycontract.contract.domain.exception.ContractStateException;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ContractTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 6, 15);

	private static Contract contractWith(ContractStatus status, LocalDate effectiveDate) {
		ContractContent content = new ContractContent(JsonNodeFactory.instance.objectNode(), "texte", null, LocalDateTime.now());
		return new Contract(UUID.randomUUID(), "Contrat", ContractType.SERVICE, status,
				UUID.randomUUID(), null, UUID.randomUUID(), null,
				effectiveDate, effectiveDate.plusMonths(12), false, null, ContractCurrency.EUR,
				content, LocalDateTime.now(), LocalDateTime.now(), 0, false, null, null, null, null, null, null);
	}

	private static Contract contractWith(ContractStatus status) {
		return contractWith(status, TODAY.minusDays(10));
	}

	private static void rename(Contract contract, ContractStatus newStatus) {
		contract.update("Nouveau nom", null, newStatus, null, null, null, null, null, null, null, null, null, null, null);
	}

	@Test
	void createRejectsStatusesOnlyTheServerCanSet() {
		for (ContractStatus status : new ContractStatus[]{ContractStatus.SIGNED, ContractStatus.ACTIVE, ContractStatus.EXPIRED, ContractStatus.TERMINATED}) {
			assertThrows(IllegalArgumentException.class, () -> Contract.create("c", ContractType.NDA, status,
					UUID.randomUUID(), null, UUID.randomUUID(), null, TODAY, null, false, null, null, null, null,
					JsonNodeFactory.instance.objectNode(), "texte"));
		}
	}

	@Test
	void renewalPeriodRequiresAutoRenewAndStaysWithinBounds() {
		for (int invalid : new int[]{0, 121}) {
			assertThrows(IllegalArgumentException.class, () -> Contract.create("c", ContractType.SERVICE, ContractStatus.DRAFT,
					UUID.randomUUID(), null, UUID.randomUUID(), null, TODAY, TODAY.plusYears(1), true, null, invalid, null, null,
					JsonNodeFactory.instance.objectNode(), "texte"));
		}
		// Sans reconduction automatique : 400
		assertThrows(IllegalArgumentException.class, () -> Contract.create("c", ContractType.SERVICE, ContractStatus.DRAFT,
				UUID.randomUUID(), null, UUID.randomUUID(), null, TODAY, TODAY.plusYears(1), false, null, 12, null, null,
				JsonNodeFactory.instance.objectNode(), "texte"));
		assertThrows(IllegalArgumentException.class, () -> contractWith(ContractStatus.DRAFT)
				.update(null, null, null, null, null, null, null, null, null, 12, null, null, null, null));
	}

	@Test
	void switchingAutoRenewOffClearsTheStoredRenewalPeriod() {
		Contract contract = contractWith(ContractStatus.DRAFT);
		contract.update(null, null, null, null, null, null, null, true, null, 12, null, null, null, null);
		assertEquals(12, contract.getRenewalPeriodMonths());

		// Partiel : le client ne mentionne pas la durée
		contract.update(null, null, null, null, null, null, null, false, null, null, null, null, null, null);
		assertFalse(contract.getAutoRenew());
		assertNull(contract.getRenewalPeriodMonths());
	}

	@Test
	void createKeepsExpirationDateWhenAutoRenew() {
		Contract contract = Contract.create("c", ContractType.SERVICE, ContractStatus.DRAFT,
				UUID.randomUUID(), null, UUID.randomUUID(), null, TODAY, TODAY.plusYears(1), true, 30, 12, null, null,
				JsonNodeFactory.instance.objectNode(), "texte");

		assertEquals(TODAY.plusYears(1), contract.getExpirationDate());
		assertEquals(30, contract.getNoticePeriodDays());
		assertEquals(12, contract.getRenewalPeriodMonths());
		assertFalse(contract.isArchived());
	}

	@Test
	void createRejectsExpirationBeforeEffectiveDate() {
		assertThrows(IllegalArgumentException.class, () -> Contract.create("c", ContractType.NDA, ContractStatus.DRAFT,
				UUID.randomUUID(), null, UUID.randomUUID(), null, TODAY, TODAY.minusDays(1), false, null, null, null, null,
				JsonNodeFactory.instance.objectNode(), "texte"));
	}

	@Test
	void createRejectsInvalidNoticePeriod() {
		for (int invalid : new int[]{-1, Contract.MAX_NOTICE_PERIOD_DAYS + 1}) {
			assertThrows(IllegalArgumentException.class, () -> Contract.create("c", ContractType.SERVICE, ContractStatus.DRAFT,
					UUID.randomUUID(), null, UUID.randomUUID(), null, TODAY, null, false, invalid, null, null, null,
					JsonNodeFactory.instance.objectNode(), "texte"));
		}
	}

	@ParameterizedTest
	@EnumSource(value = ContractStatus.class, names = {"DRAFT", "AWAITING_SIGNATURE"})
	void userCanMoveBetweenDraftAndAwaitingSignature(ContractStatus from) {
		for (ContractStatus target : new ContractStatus[]{ContractStatus.DRAFT, ContractStatus.AWAITING_SIGNATURE}) {
			Contract contract = contractWith(from);
			rename(contract, target);
			assertEquals(target, contract.getContractStatus());
		}
	}

	@Test
	void onlyAFinalVersionCanBeSentForSignature() {
		contractWith(ContractStatus.AWAITING_SIGNATURE).assertCanRequestSignature();

		ContractStateException draft = assertThrows(ContractStateException.class, () -> contractWith(ContractStatus.DRAFT).assertCanRequestSignature());
		assertTrue(draft.getMessage().contains("Prêt à signer"));

		for (ContractStatus status : new ContractStatus[]{ContractStatus.SIGNED, ContractStatus.ACTIVE, ContractStatus.EXPIRED, ContractStatus.TERMINATED}) {
			assertThrows(ContractStateException.class, () -> contractWith(status).assertCanRequestSignature());
		}
	}

	@ParameterizedTest
	@EnumSource(value = ContractStatus.class, names = {"SIGNED", "ACTIVE", "EXPIRED", "TERMINATED"})
	void userCannotSetServerOnlyStatus(ContractStatus target) {
		Contract contract = contractWith(ContractStatus.AWAITING_SIGNATURE);
		assertThrows(IllegalArgumentException.class, () -> rename(contract, target));
		assertEquals(ContractStatus.AWAITING_SIGNATURE, contract.getContractStatus());
	}

	@ParameterizedTest
	@EnumSource(value = ContractStatus.class, names = {"SIGNED", "ACTIVE", "EXPIRED", "TERMINATED"})
	void lockedContractRejectsAnyModification(ContractStatus locked) {
		Contract contract = contractWith(locked);
		assertThrows(ContractStateException.class, () -> rename(contract, null));
		assertEquals("Contrat", contract.getName());
		assertThrows(ContractStateException.class, contract::assertDeletable);
	}

	@Test
	void updateIsPartialAndKeepsExpirationWithAutoRenew() {
		Contract contract = contractWith(ContractStatus.DRAFT);
		LocalDate expiration = contract.getExpirationDate();

		contract.update(null, null, null, null, null, null, null, true, 45, null, null, null, null, null);

		assertTrue(contract.getAutoRenew());
		assertEquals(expiration, contract.getExpirationDate());
		assertEquals(45, contract.getNoticePeriodDays());
		assertEquals("Contrat", contract.getName());
	}

	@Test
	void updateRejectsInconsistentDatesWithoutMutatingTheContract() {
		Contract contract = contractWith(ContractStatus.DRAFT);

		assertThrows(IllegalArgumentException.class, () ->
				contract.update("Autre", null, null, null, null, null, contract.getEffectiveDate().minusDays(1), null, null, null, null, null, null, null));
		assertEquals("Contrat", contract.getName());
	}

	@Test
	void currencyDefaultsToEuroAndOnlyChangesWhenProvided() {
		Contract contract = Contract.create("c", ContractType.SERVICE, ContractStatus.DRAFT,
				UUID.randomUUID(), null, UUID.randomUUID(), null, TODAY, null, false, null, null, null, null,
				JsonNodeFactory.instance.objectNode(), "texte");
		assertEquals(ContractCurrency.EUR, contract.getCurrency());

		contract.update(null, null, null, null, null, null, null, null, null, null, null, ContractCurrency.CHF, null, null);
		assertEquals(ContractCurrency.CHF, contract.getCurrency());

		contract.update("Renommé", null, null, null, null, null, null, null, null, null, null, null, null, null);
		assertEquals(ContractCurrency.CHF, contract.getCurrency());
	}

	@Test
	void parseAcceptsTheSixCurrenciesAndRejectsTheOthersInFrench() {
		for (String code : new String[]{"EUR", "gbp", " USD ", "CAD", "AUD", "chf"}) {
			assertNotNull(ContractCurrency.parse(code));
		}
		IllegalArgumentException unknown = assertThrows(IllegalArgumentException.class, () -> ContractCurrency.parse("JPY"));
		assertEquals("Devise inconnue : choisissez parmi EUR, GBP, USD, CAD, AUD, CHF.", unknown.getMessage());
		assertThrows(IllegalArgumentException.class, () -> ContractCurrency.parse(""));
	}

	@Test
	void formatKeepsTheSymbolOfEachCurrency() {
		java.math.BigDecimal amount = new java.math.BigDecimal("12000");
		assertEquals("12\u00a0000\u00a0€", ContractCurrency.EUR.format(amount));
		assertEquals("12\u00a0000\u00a0£", ContractCurrency.GBP.format(amount));
		assertEquals("12\u00a0000\u00a0$US", ContractCurrency.USD.format(amount));
		assertEquals("12\u00a0000\u00a0CHF", ContractCurrency.CHF.format(amount));
	}

	@Test
	void createAndUpdateRejectInvalidNameAndNegativeValue() {
		for (String blank : new String[]{null, "", "   "}) {
			assertThrows(IllegalArgumentException.class, () -> Contract.create(blank, ContractType.NDA, ContractStatus.DRAFT,
					UUID.randomUUID(), null, UUID.randomUUID(), null, TODAY, null, false, null, null, null, null,
					JsonNodeFactory.instance.objectNode(), "texte"));
		}
		assertThrows(IllegalArgumentException.class, () -> Contract.create("c", ContractType.SERVICE, ContractStatus.DRAFT,
				UUID.randomUUID(), null, UUID.randomUUID(), null, TODAY, null, false, null, null, new java.math.BigDecimal("-1"), null,
				JsonNodeFactory.instance.objectNode(), "texte"));

		Contract contract = contractWith(ContractStatus.DRAFT);
		assertThrows(IllegalArgumentException.class, () -> contract.update("  ", null, null, null, null, null, null, null, null, null, null, null, null, null));
		assertThrows(IllegalArgumentException.class, () -> contract.update(null, null, null, null, null, null, null, null, null, null, new java.math.BigDecimal("-0.01"), null, null, null));
		assertEquals("Contrat", contract.getName());
	}

	@Test
	void anArchivedContractCannotBeEditedUntilItIsUnarchived() {
		Contract contract = contractWith(ContractStatus.DRAFT);
		contract.changeArchived(true);

		assertThrows(ContractStateException.class, () -> rename(contract, null));
		assertThrows(ContractStateException.class, contract::assertEditable);

		contract.changeArchived(false);
		rename(contract, null);
		assertEquals("Nouveau nom", contract.getName());
	}

	@ParameterizedTest
	@EnumSource(value = ContractStatus.class, names = {"EXPIRED", "TERMINATED", "DRAFT"})
	void archivableStatuses(ContractStatus status) {
		Contract contract = contractWith(status);
		contract.changeArchived(true);
		assertTrue(contract.isArchived());
	}

	@Test
	void anAbandonedDraftCanBeUnarchived() {
		Contract contract = contractWith(ContractStatus.DRAFT);
		contract.changeArchived(true);
		contract.changeArchived(false);
		assertFalse(contract.isArchived());
	}

	@ParameterizedTest
	@EnumSource(value = ContractStatus.class, 	names = {"AWAITING_SIGNATURE", "SIGNED", "ACTIVE"})
	void nonArchivableStatuses(ContractStatus status) {
		Contract contract = contractWith(status);
		assertThrows(ContractStateException.class, () -> contract.changeArchived(true));
		assertFalse(contract.isArchived());
	}

	@Test
	void signingRecordsTheDeclaredDateAndRejectsFutureDates() {
		Contract contract = contractWith(ContractStatus.AWAITING_SIGNATURE, TODAY.plusDays(10));
		contract.markAsSigned("key.pdf", TODAY.minusDays(3), TODAY);

		assertEquals(TODAY.minusDays(3), contract.getSignedAt());
		assertEquals(ContractStatus.SIGNED, contract.getContractStatus());

		Contract other = contractWith(ContractStatus.AWAITING_SIGNATURE);
		assertThrows(IllegalArgumentException.class, () -> other.markAsSigned("key.pdf", TODAY.plusDays(1), TODAY));
		assertEquals(ContractStatus.AWAITING_SIGNATURE, other.getContractStatus());
	}

	@Test
	void signingBecomesActiveWhenEffectiveDateIsAlreadyReachedEvenIfSignedEarlier() {
		Contract contract = contractWith(ContractStatus.AWAITING_SIGNATURE, TODAY.minusDays(1));
		contract.markAsSigned("key.pdf", TODAY.minusDays(20), TODAY);

		assertEquals(ContractStatus.ACTIVE, contract.getContractStatus());
		assertEquals(TODAY.minusDays(20), contract.getSignedAt());
	}

	@Test
	void signingDefaultsTheSignatureDateToToday() {
		Contract contract = contractWith(ContractStatus.AWAITING_SIGNATURE);
		contract.markAsSigned("key.pdf", TODAY);

		assertEquals(TODAY, contract.getSignedAt());
	}

	@Test
	void signingBecomesActiveWhenEffectiveDateIsReached() {
		Contract contract = contractWith(ContractStatus.AWAITING_SIGNATURE, TODAY);
		contract.markAsSigned("key.pdf", TODAY);

		assertEquals(ContractStatus.ACTIVE, contract.getContractStatus());
		assertEquals("key.pdf", contract.getContractContent().getSignedPdfKey());
	}

	@Test
	void signingStaysSignedBeforeEffectiveDate() {
		Contract contract = contractWith(ContractStatus.AWAITING_SIGNATURE, TODAY.plusDays(1));
		contract.markAsSigned("key.pdf", TODAY);

		assertEquals(ContractStatus.SIGNED, contract.getContractStatus());
	}

	@ParameterizedTest
	@EnumSource(value = ContractStatus.class, 	names = {"DRAFT", "SIGNED", "ACTIVE", "EXPIRED", "TERMINATED"})
	void onlyAwaitingSignatureContractsCanBeSigned(ContractStatus status) {
		Contract contract = contractWith(status);
		assertThrows(ContractStateException.class, () -> contract.markAsSigned("key.pdf", TODAY));
	}

	@Test
	void terminateOnlyFromSignedOrActive() {
		Contract active = contractWith(ContractStatus.ACTIVE);
		assertTrue(active.terminate(TODAY, null, null));
		assertEquals(ContractStatus.TERMINATED, active.getContractStatus());
		assertTrue(active.isArchived());

		Contract signed = contractWith(ContractStatus.SIGNED);
		signed.terminate(TODAY, null, null);
		assertEquals(ContractStatus.TERMINATED, signed.getContractStatus());

		for (ContractStatus status : new ContractStatus[]{ContractStatus.DRAFT, ContractStatus.AWAITING_SIGNATURE, ContractStatus.EXPIRED, ContractStatus.TERMINATED}) {
			Contract contract = contractWith(status);
			assertThrows(ContractStateException.class, () -> contract.terminate(TODAY, null, null));
		}
	}

	@Test
	void terminatingRecordsTodayAsTheEndDateUnlessAnEarlierOneWasAnnounced() {
		Contract immediate = contractWith(ContractStatus.ACTIVE);
		immediate.terminate(TODAY, null, null);
		assertEquals(TODAY, immediate.getTerminationDate());

		Contract announcedLater = contractWith(ContractStatus.ACTIVE);
		announcedLater.scheduleTermination(TODAY.plusDays(30));
		announcedLater.terminate(TODAY, null, null);
		assertEquals(TODAY, announcedLater.getTerminationDate());

		Contract announcedEarlier = contractWith(ContractStatus.ACTIVE);
		announcedEarlier.scheduleTermination(TODAY.minusDays(3));
		announcedEarlier.terminate(TODAY, null, null);
		assertEquals(TODAY.minusDays(3), announcedEarlier.getTerminationDate());
	}

	@Test
	void aPastOrCurrentEndDateTerminatesNowWhileAFutureOneOnlySchedulesTheEnd() {
		Contract past = contractWith(ContractStatus.ACTIVE);
		assertTrue(past.terminate(TODAY, TODAY.minusDays(2), "Faillite du prestataire"));
		assertEquals(TODAY.minusDays(2), past.getTerminationDate());
		assertEquals("Faillite du prestataire", past.getTerminationReason());
		assertEquals(ContractStatus.TERMINATED, past.getContractStatus());

		Contract future = contractWith(ContractStatus.ACTIVE);
		assertFalse(future.terminate(TODAY, TODAY.plusDays(20), "  Fin de mission  "));
		assertEquals(TODAY.plusDays(20), future.getTerminationDate());
		assertEquals("Fin de mission", future.getTerminationReason());
		assertEquals(ContractStatus.ACTIVE, future.getContractStatus());
		assertFalse(future.isArchived());
	}

	@Test
	void anEndDateBeforeTheEffectiveDateOrAReasonThatIsTooLongIsRefusedWithoutChangingAnything() {
		Contract contract = contractWith(ContractStatus.ACTIVE);

		assertThrows(IllegalArgumentException.class, () -> contract.terminate(TODAY, TODAY.minusDays(60), null));
		assertThrows(IllegalArgumentException.class, () -> contract.terminate(TODAY, null, "x".repeat(501)));
		assertEquals(ContractStatus.ACTIVE, contract.getContractStatus());
		assertNull(contract.getTerminationDate());
	}

	@Test
	void aFinishedOrNeverScheduledEndCannotBeCancelled() {
		Contract unscheduled = contractWith(ContractStatus.ACTIVE);
		assertThrows(ContractStateException.class, () -> unscheduled.cancelScheduledTermination(TODAY));

		Contract scheduled = contractWith(ContractStatus.ACTIVE);
		scheduled.terminate(TODAY, TODAY.plusDays(10), "Motif");
		scheduled.cancelScheduledTermination(TODAY);
		assertNull(scheduled.getTerminationDate());
		assertNull(scheduled.getTerminationReason());

		Contract terminated = contractWith(ContractStatus.ACTIVE);
		terminated.terminate(TODAY, null, null);
		assertThrows(ContractStateException.class, () -> terminated.cancelScheduledTermination(TODAY));

		Contract overdue = contractWith(ContractStatus.ACTIVE);
		overdue.scheduleTermination(TODAY.minusDays(1));
		assertThrows(ContractStateException.class, () -> overdue.cancelScheduledTermination(TODAY));
	}

	@ParameterizedTest
	@EnumSource(value = ContractStatus.class, names = {"EXPIRED", "TERMINATED"})
	void aFinishedContractCannotBeUnarchived(ContractStatus status) {
		Contract contract = contractWith(status);
		contract.changeArchived(true);

		assertThrows(ContractStateException.class, () -> contract.changeArchived(false));
		assertTrue(contract.isArchived());
	}
}
