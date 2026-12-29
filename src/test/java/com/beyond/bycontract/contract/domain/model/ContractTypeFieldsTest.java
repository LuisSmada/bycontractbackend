package com.beyond.bycontract.contract.domain.model;

import com.beyond.bycontract.contract.domain.exception.ContractStateException;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Les modalités masquées ou obligatoires selon le type de contrat, à l'écriture. */
class ContractTypeFieldsTest {

	private static final LocalDate TODAY = LocalDate.of(2026, 6, 15);
	private static final BigDecimal AMOUNT = new BigDecimal("12000");

	// Tout est envoyé : les champs masqués par le type doivent être ignorés
	private static Contract create(ContractType type, ContractStatus status, LocalDate expiration) {
		return Contract.create("c", type, status, UUID.randomUUID(), null, UUID.randomUUID(), null,
				TODAY, expiration, true, 30, 12, AMOUNT, ContractCurrency.CHF,
				JsonNodeFactory.instance.objectNode(), "texte");
	}

	// Contrat antérieur aux règles : des valeurs sont stockées dans des champs désormais masqués
	private static Contract legacy(ContractType type, ContractStatus status) {
		ContractContent content = new ContractContent(JsonNodeFactory.instance.objectNode(), "texte", null, LocalDateTime.now());
		return new Contract(UUID.randomUUID(), "Ancien", type, status, UUID.randomUUID(), null, UUID.randomUUID(), null,
				TODAY, TODAY.plusYears(1), true, AMOUNT, ContractCurrency.GBP,
				content, LocalDateTime.now(), LocalDateTime.now(), 0, false, 30, null, 12, null, null, null);
	}

	private static void patchType(Contract contract, ContractType type) {
		contract.update(null, type, null, null, null, null, null, null, null, null, null, null, null, null);
	}

	@Test
	void anNdaIgnoresTheValueTheNoticeAndTheTacitRenewalItIsGiven() {
		Contract nda = create(ContractType.NDA, ContractStatus.DRAFT, TODAY.plusYears(2));

		assertNull(nda.getValue());
		assertEquals(ContractCurrency.EUR, nda.getCurrency());
		assertNull(nda.getNoticePeriodDays());
		assertFalse(nda.getAutoRenew());
		assertNull(nda.getRenewalPeriodMonths());
		// Les champs visibles sont conservés
		assertEquals(TODAY, nda.getEffectiveDate());
		assertEquals(TODAY.plusYears(2), nda.getExpirationDate());
	}

	@Test
	void aCdiIgnoresItsEndDateButKeepsValueAndNotice() {
		Contract cdi = create(ContractType.CDI, ContractStatus.DRAFT, TODAY.plusYears(2));

		assertNull(cdi.getExpirationDate());
		assertFalse(cdi.getAutoRenew());
		assertEquals(30, cdi.getNoticePeriodDays());
		assertEquals(AMOUNT, cdi.getValue());
		assertEquals(ContractCurrency.CHF, cdi.getCurrency());
	}

	@Test
	void aTypeWithoutRestrictionKeepsEverythingItIsGiven() {
		Contract service = create(ContractType.SERVICE, ContractStatus.DRAFT, TODAY.plusYears(1));

		assertEquals(TODAY.plusYears(1), service.getExpirationDate());
		assertTrue(service.getAutoRenew());
		assertEquals(30, service.getNoticePeriodDays());
		assertEquals(12, service.getRenewalPeriodMonths());
		assertEquals(AMOUNT, service.getValue());
	}

	@Test
	void hiddenValuesAreIgnoredEvenWhenTheyWouldBeInvalid() {
		// Un préavis hors bornes sur un NDA n'est pas lu : le champ n'existe pas pour ce type
		assertDoesNotThrow(() -> Contract.create("c", ContractType.NDA, ContractStatus.DRAFT, UUID.randomUUID(), null, UUID.randomUUID(), null,
				TODAY, null, true, -5, 500, new BigDecimal("-1"), null, JsonNodeFactory.instance.objectNode(), "texte"));
	}

	@Test
	void theRequiredEndDateOfACddIsNotNeededForADraftButIsForAContractReadyToSign() {
		assertDoesNotThrow(() -> create(ContractType.CDD, ContractStatus.DRAFT, null));

		IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () -> create(ContractType.CDD, ContractStatus.AWAITING_SIGNATURE, null));
		assertEquals("La date de fin du CDD est obligatoire.", error.getMessage());
		assertDoesNotThrow(() -> create(ContractType.CDD, ContractStatus.AWAITING_SIGNATURE, TODAY.plusMonths(6)));
	}

	@Test
	void aDraftCddCannotBeMadeReadyToSignWithoutItsEndDateAndNothingChanges() {
		Contract cdd = create(ContractType.CDD, ContractStatus.DRAFT, null);

		IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
				() -> cdd.update("Renommé", null, ContractStatus.AWAITING_SIGNATURE, null, null, null, null, null, null, null, null, null, null, null));
		assertEquals("La date de fin du CDD est obligatoire.", error.getMessage());
		assertEquals(ContractStatus.DRAFT, cdd.getContractStatus());
		assertEquals("c", cdd.getName());

		cdd.update(null, null, ContractStatus.AWAITING_SIGNATURE, null, null, null, TODAY.plusMonths(6), null, null, null, null, null, null, null);
		assertEquals(ContractStatus.AWAITING_SIGNATURE, cdd.getContractStatus());
	}

	@Test
	void sendingToSignatureReChecksTheRequiredFieldsOfAContractAlreadyWaiting() {
		// Contrat prêt à signer avant l'introduction de la règle : la date de fin manque
		Contract withoutEnd = new Contract(UUID.randomUUID(), "c", ContractType.CDD, ContractStatus.AWAITING_SIGNATURE, UUID.randomUUID(), null, UUID.randomUUID(), null,
				TODAY, null, false, null, ContractCurrency.EUR, new ContractContent(JsonNodeFactory.instance.objectNode(), "t", null, LocalDateTime.now()),
				LocalDateTime.now(), LocalDateTime.now(), 0, false, null, null, null, null, null, null);

		IllegalArgumentException error = assertThrows(IllegalArgumentException.class, withoutEnd::assertCanRequestSignature);
		assertEquals("La date de fin du CDD est obligatoire.", error.getMessage());
		assertThrows(IllegalArgumentException.class, withoutEnd::assertRequiredFieldsFilled);

		Contract complete = create(ContractType.CDD, ContractStatus.AWAITING_SIGNATURE, TODAY.plusMonths(6));
		assertDoesNotThrow(complete::assertCanRequestSignature);
	}

	@Test
	void changingTheTypeResetsTheFieldsThatBecomeHidden() {
		Contract service = create(ContractType.SERVICE, ContractStatus.DRAFT, TODAY.plusYears(1));

		patchType(service, ContractType.NDA);

		assertEquals(ContractType.NDA, service.getContractType());
		assertNull(service.getValue());
		assertEquals(ContractCurrency.EUR, service.getCurrency());
		assertNull(service.getNoticePeriodDays());
		assertFalse(service.getAutoRenew());
		assertNull(service.getRenewalPeriodMonths());
		// Visibles dans le nouveau type : conservés
		assertEquals(TODAY, service.getEffectiveDate());
		assertEquals(TODAY.plusYears(1), service.getExpirationDate());
	}

	@Test
	void changingToACdiClearsTheEndDateAndTheTacitRenewal() {
		Contract service = create(ContractType.SERVICE, ContractStatus.DRAFT, TODAY.plusYears(1));

		patchType(service, ContractType.CDI);

		assertNull(service.getExpirationDate());
		assertFalse(service.getAutoRenew());
		assertNull(service.getRenewalPeriodMonths());
		assertEquals(30, service.getNoticePeriodDays());
		assertEquals(AMOUNT, service.getValue());
	}

	@Test
	void aTypeChangeAndNewValuesInTheSameRequestKeepOnlyTheVisibleOnes() {
		Contract service = create(ContractType.SERVICE, ContractStatus.DRAFT, TODAY.plusYears(1));

		service.update(null, ContractType.NDA, null, null, null, null, TODAY.plusYears(3), true, 60, 6, new BigDecimal("5"), ContractCurrency.USD, null, null);

		assertEquals(TODAY.plusYears(3), service.getExpirationDate());
		assertNull(service.getNoticePeriodDays());
		assertNull(service.getValue());
		assertFalse(service.getAutoRenew());
	}

	@Test
	void aStoredValueInAHiddenFieldIsKeptWhenTheTypeIsUnchanged() {
		Contract nda = legacy(ContractType.NDA, ContractStatus.DRAFT);

		// Une valeur envoyée pour un champ masqué est ignorée ; celle déjà stockée n'est pas effacée
		nda.update("Renommé", null, null, null, null, null, null, false, 99, 3, new BigDecimal("1"), ContractCurrency.USD, null, null);

		assertEquals("Renommé", nda.getName());
		assertEquals(30, nda.getNoticePeriodDays());
		assertEquals(AMOUNT, nda.getValue());
		assertEquals(ContractCurrency.GBP, nda.getCurrency());
		assertTrue(nda.getAutoRenew());
		assertEquals(12, nda.getRenewalPeriodMonths());
	}

	@Test
	void changingTheTypeOfALegacyContractClearsItsHiddenValuesToo() {
		Contract nda = legacy(ContractType.SERVICE, ContractStatus.DRAFT);

		patchType(nda, ContractType.NDA);

		assertNull(nda.getNoticePeriodDays());
		assertNull(nda.getValue());
		assertEquals(ContractCurrency.EUR, nda.getCurrency());
		assertFalse(nda.getAutoRenew());
	}

	@Test
	void aSignedOrLockedContractStillCannotChangeItsType() {
		Contract active = legacy(ContractType.SERVICE, ContractStatus.ACTIVE);

		assertThrows(ContractStateException.class, () -> patchType(active, ContractType.NDA));
		assertEquals(30, active.getNoticePeriodDays());
		assertEquals(ContractType.SERVICE, active.getContractType());
	}
}
