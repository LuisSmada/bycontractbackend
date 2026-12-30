package com.beyond.bycontract.contract.domain.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** La table des modalités par type de contrat : source de référence du front (GET /contracts/types). */
class ContractFieldRulesTest {

	private static final String H = "HIDDEN";
	private static final String O = "OPTIONAL";
	private static final String R = "REQUIRED";

	private static String modes(ContractFieldRules r) {
		return String.join(",", r.value().mode().name(), r.effectiveDate().mode().name(), r.expirationDate().mode().name(),
				r.noticePeriodDays().mode().name(), r.autoRenew().mode().name());
	}

	@ParameterizedTest
	@EnumSource(value = ContractType.class, names = {"SERVICE", "MAINTENANCE", "SUBSCRIPTION", "TELECOM", "INSURANCE", "SUPPLIER", "FREELANCE_SUBCONTRACT", "RENTAL", "OTHER"})
	void mostTypesKeepEverythingOptionalWithTheDefaultLabels(ContractType type) {
		ContractFieldRules rules = type.getFieldRules();

		assertEquals(String.join(",", O, O, O, O, O), modes(rules));
		for (FieldRule rule : List.of(rules.value(), rules.effectiveDate(), rules.expirationDate(), rules.noticePeriodDays(), rules.autoRenew())) {
			assertNull(rule.label());
		}
	}

	@Test
	void aLeasingIsNeverTacitlyRenewed() {
		assertEquals(String.join(",", O, O, O, O, H), modes(ContractType.LEASING.getFieldRules()));
	}

	@Test
	void anNdaHasNoValueNoNoticeAndNoTacitRenewalAndItsEndIsTheEndOfTheConfidentiality() {
		ContractFieldRules rules = ContractType.NDA.getFieldRules();

		assertEquals(String.join(",", H, O, O, H, H), modes(rules));
		assertEquals("Fin de la confidentialité", rules.expirationDate().label());
	}

	@ParameterizedTest
	@EnumSource(value = ContractType.class, names = {"BAIL", "BAIL_COMMERCIAL", "BAIL_PROFESSIONNEL"})
	void aLeaseCallsItsValueTheRent(ContractType type) {
		assertEquals(String.join(",", O, O, O, O, O), modes(type.getFieldRules()));
		assertEquals("Loyer", type.getFieldRules().value().label());
	}

	@Test
	void aCdiHasNoEndDateButKeepsAnOptionalNotice() {
		ContractFieldRules rules = ContractType.CDI.getFieldRules();

		assertEquals(String.join(",", O, O, H, O, H), modes(rules));
		assertEquals("Rémunération annuelle brute", rules.value().label());
		assertEquals("Date d'embauche", rules.effectiveDate().label());
	}

	@Test
	void aCddRequiresItsEndDateAndHasNoNoticeNorRenewal() {
		ContractFieldRules rules = ContractType.CDD.getFieldRules();

		assertEquals(String.join(",", O, O, R, H, H), modes(rules));
		assertEquals("Rémunération annuelle brute", rules.value().label());
		assertEquals("Date d'embauche", rules.effectiveDate().label());
		assertEquals("Date de fin du CDD", rules.expirationDate().label());
		assertEquals(List.of("La date de fin du CDD est obligatoire."), rules.missingRequired(false, true, false, false, false));
	}

	@Test
	void anEmploymentAmendmentHasNoNoticeAndNoRenewal() {
		assertEquals(String.join(",", O, O, O, H, H), modes(ContractType.AVENANT.getFieldRules()));
	}

	@Test
	void onlyTheCddHasARequiredField() {
		Set<ContractType> withRequired = EnumSet.noneOf(ContractType.class);
		for (ContractType type : ContractType.values()) {
			if (!type.getFieldRules().missingRequired(false, false, false, false, false).isEmpty()) {
				withRequired.add(type);
			}
		}
		assertEquals(Set.of(ContractType.CDD), withRequired);
	}

	@Test
	void everyRequiredFieldHasAMessageToShowAsIs() {
		for (ContractType type : ContractType.values()) {
			ContractFieldRules rules = type.getFieldRules();
			for (FieldRule rule : List.of(rules.value(), rules.effectiveDate(), rules.expirationDate(), rules.noticePeriodDays(), rules.autoRenew())) {
				assertNotNull(rule.mode(), type.name());
				if (rule.isRequired()) {
					assertNotNull(rule.requiredMessage(), type.name());
				}
			}
		}
	}

	@Test
	void aContractWithoutTypeIsAllOptional() {
		assertSame(ContractFieldRules.ALL_OPTIONAL, ContractFieldRules.of(null));
		assertEquals(String.join(",", O, O, O, O, O), modes(ContractFieldRules.ALL_OPTIONAL));
	}
}
