package com.beyond.bycontract.amendment;

import com.beyond.bycontract.amendment.application.service.AmendmentGenerator;
import com.beyond.bycontract.contract.domain.model.ContractCurrency;
import com.beyond.bycontract.contract.domain.model.ContractTerms;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AmendmentGeneratorTest {

	private static final ObjectMapper MAPPER = new ObjectMapper();
	private static final ContractTerms BEFORE = new ContractTerms(LocalDate.of(2027, 3, 31), new BigDecimal("12000"), 90, true, 12);

	private AmendmentGenerator.Input input(ContractTerms changes, String summary, LocalDate effectiveDate) {
		return new AmendmentGenerator.Input(2, "Contrat de prestation", "Prestation de services", LocalDate.of(2026, 11, 29), ContractCurrency.EUR,
				BEFORE, changes, "Jeanne Durand", "ACME SAS", "Marc Contact", summary, effectiveDate, LocalDate.of(2026, 12, 1));
	}

	@Test
	void theAmountsOfTheAmendmentAreWrittenInTheCurrencyOfTheContract() {
		AmendmentGenerator.Input pounds = new AmendmentGenerator.Input(1, "Lease", "Bail", LocalDate.of(2026, 11, 29), ContractCurrency.GBP,
				BEFORE, new ContractTerms(null, new BigDecimal("15000"), null, null, null), "Jeanne Durand", "ACME Ltd", null, null, null, LocalDate.of(2026, 12, 1));

		String text = AmendmentGenerator.generate(pounds, MAPPER).plainText();

		assertTrue(text.contains("15\u00a0000\u00a0£ (précédemment : 12\u00a0000\u00a0£)"));
		assertFalse(text.contains("€"));
	}

	@Test
	void describeReturnsOnlyTheFieldsThatReallyChange() {
		ContractTerms after = new ContractTerms(LocalDate.of(2028, 3, 31), new BigDecimal("12000.00"), 90, false, null);

		List<AmendmentGenerator.Change> changes = AmendmentGenerator.describe(BEFORE, after);

		// 12000 et 12000.00 sont le même montant
		assertEquals(List.of("expirationDate", "autoRenew", "renewalPeriodMonths"), changes.stream().map(AmendmentGenerator.Change::field).toList());
		assertEquals(Boolean.TRUE, changes.get(1).before());
		assertEquals(Boolean.FALSE, changes.get(1).after());
	}

	@Test
	void theTextListsTheModificationsTheEffectiveDateAndKeepsTheOtherClauses() {
		ContractTerms changes = new ContractTerms(LocalDate.of(2028, 3, 31), new BigDecimal("15000"), null, null, null);

		AmendmentGenerator.Result result = AmendmentGenerator.generate(input(changes, "Prolongation d'un an", LocalDate.of(2027, 1, 1)), MAPPER);

		assertEquals("Avenant n°2 — Contrat de prestation", result.title());
		String text = result.plainText();
		assertTrue(text.contains("AVENANT N°2\nau contrat « Contrat de prestation »"));
		assertTrue(text.contains("Jeanne Durand, d'une part,\net\nACME SAS, représenté(e) par Marc Contact, d'autre part."));
		assertTrue(text.contains("Objet : Prolongation d'un an"));
		assertTrue(text.contains("Article 2 — Modifications"));
		assertTrue(text.contains("fixée au 31 mars 2028 (précédemment : 31 mars 2027)"));
		assertTrue(text.contains("15\u00a0000\u00a0€ (précédemment : 12\u00a0000\u00a0€)"));
		assertFalse(text.contains("préavis"));
		assertTrue(text.contains("Article 3 — Date d'effet\nLe présent avenant prend effet le 1 janvier 2027."));
		assertTrue(text.contains("Article 4 — Autres dispositions"));
		assertTrue(text.contains("Fait en deux exemplaires originaux, le 1 décembre 2026."));
	}

	@Test
	void withoutStructuredChangesTheModificationsArticleIsOmittedAndTheEffectIsTheSignature() {
		AmendmentGenerator.Result result = AmendmentGenerator.generate(input(new ContractTerms(null, null, null, null, null), "Ajout d'une clause de confidentialité", null), MAPPER);

		assertFalse(result.plainText().contains("Modifications"));
		assertTrue(result.plainText().contains("Article 2 — Date d'effet\nLe présent avenant prend effet à la date de sa dernière signature."));
		assertEquals(result.blocks().size(), result.body().get("content").size());
	}

	@Test
	void switchingOffTacitRenewalIsExplainedInPlainLanguage() {
		AmendmentGenerator.Result result = AmendmentGenerator.generate(input(new ContractTerms(null, null, null, false, null), null, null), MAPPER);

		assertTrue(result.plainText().contains("Le contrat n'est plus reconduit tacitement"));
	}
}
