package com.beyond.bycontract.letter;

import com.beyond.bycontract.letter.application.service.LetterGenerator;
import com.beyond.bycontract.letter.domain.model.LetterKind;
import com.beyond.bycontract.letter.domain.model.SendingMethod;
import com.beyond.bycontract.letter.infrastructure.pdf.LetterPdfRenderer;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class LetterGeneratorTest {

	private static final ObjectMapper MAPPER = new ObjectMapper();

	private LetterGenerator.Input input(LetterKind kind, String senderAddress, String recipientAddress, SendingMethod method, String reason) {
		return new LetterGenerator.Input(kind, "Contrat de prestation ACME", "Prestation de services",
				LocalDate.of(2026, 11, 29), LocalDate.of(2027, 3, 31), 90, 12,
				"Jeanne Durand", senderAddress, "ACME SAS", "Marc Contact", recipientAddress, "Paris",
				LocalDate.of(2026, 12, 10), kind == LetterKind.NON_RENEWAL ? LocalDate.of(2027, 3, 31) : LocalDate.of(2027, 5, 1), method, reason);
	}

	@Test
	void nonRenewalLetterAnnouncesTheEndDateAndTheNotice() {
		LetterGenerator.Result result = LetterGenerator.generate(input(LetterKind.NON_RENEWAL, "1 rue A, 75001 Paris", "2 rue B, 69001 Lyon", null, null), MAPPER);

		assertEquals("Non-reconduction — Contrat de prestation ACME", result.title());
		String text = result.plainText();
		assertTrue(text.contains("Jeanne Durand\n1 rue A, 75001 Paris"));
		assertTrue(text.contains("ACME SAS\nÀ l'attention de Marc Contact\n2 rue B, 69001 Lyon"));
		assertTrue(text.contains("Fait à Paris, le 10 décembre 2026"));
		assertTrue(text.contains("Objet : Notification de non-reconduction du contrat « Contrat de prestation ACME »\nLettre recommandée avec accusé de réception"));
		assertTrue(text.contains("arrive à échéance le 31 mars 2027 et se reconduit tacitement pour une période de 12 mois"));
		assertTrue(text.contains("préavis de 90 jours"));
		assertTrue(text.contains("le contrat prendra fin le 31 mars 2027 et ne sera pas renouvelé"));
		assertFalse(text.contains("["));
	}

	@Test
	void terminationLetterUsesTheEndDateAndTheReason() {
		LetterGenerator.Result result = LetterGenerator.generate(input(LetterKind.TERMINATION, "1 rue A", "2 rue B", SendingMethod.REGISTERED_EMAIL, "Cessation d'activité"), MAPPER);

		assertEquals("Résiliation — Contrat de prestation ACME", result.title());
		assertTrue(result.plainText().contains("Lettre recommandée électronique"));
		assertTrue(result.plainText().contains("la résiliation du contrat « Contrat de prestation ACME »"));
		assertTrue(result.plainText().contains("Motif : Cessation d'activité"));
		assertTrue(result.plainText().contains("Cette résiliation prend effet le 1 mai 2027"));
	}

	@Test
	void missingAddressesBecomePlaceholdersToComplete() {
		LetterGenerator.Result result = LetterGenerator.generate(input(LetterKind.NON_RENEWAL, null, "  ", null, null), MAPPER);

		assertTrue(result.plainText().contains(LetterGenerator.SENDER_ADDRESS_PLACEHOLDER));
		assertTrue(result.plainText().contains(LetterGenerator.RECIPIENT_ADDRESS_PLACEHOLDER));
	}

	@Test
	void theBodyIsAValidTipTapDocumentWithOneParagraphPerBlock() {
		LetterGenerator.Result result = LetterGenerator.generate(input(LetterKind.NON_RENEWAL, "1 rue A", "2 rue B", null, null), MAPPER);

		assertEquals("doc", result.body().get("type").asText());
		assertEquals(result.blocks().size(), result.body().get("content").size());
		assertEquals("paragraph", result.body().get("content").get(0).get("type").asText());
		// Les lignes d'un bloc (nom, adresse) sont séparées par un saut de ligne TipTap
		assertEquals("hardBreak", result.body().get("content").get(0).get("content").get(1).get("type").asText());
	}

	@Test
	void pdfContainsTheLetterTextWithAccentsAndSpansSeveralPagesWhenLong() throws Exception {
		LetterGenerator.Result result = LetterGenerator.generate(input(LetterKind.NON_RENEWAL, "1 rue A", "2 rue B", null, null), MAPPER);
		LetterPdfRenderer renderer = new LetterPdfRenderer();

		byte[] pdf = renderer.render(result.title(), result.body(), result.plainText());

		assertEquals("%PDF-", new String(pdf, 0, 5));
		try (PDDocument document = Loader.loadPDF(pdf)) {
			assertEquals(1, document.getNumberOfPages());
			String text = new PDFTextStripper().getText(document);
			assertTrue(text.contains("Notification de non-reconduction"));
			assertTrue(text.contains("« Contrat de prestation ACME »"));
			assertTrue(text.contains("salutations distinguées"));
		}

		String longText = "Un paragraphe très long. ".repeat(400);
		byte[] longPdf = renderer.render("Long", null, longText);
		try (PDDocument document = Loader.loadPDF(longPdf)) {
			assertTrue(document.getNumberOfPages() > 1);
		}
	}

	@Test
	void pdfReplacesCharactersTheStandardFontCannotEncode() throws Exception {
		LetterPdfRenderer renderer = new LetterPdfRenderer();

		byte[] pdf = renderer.render("t", null, "Montant : 12\u202f000 € \u4e2d");

		try (PDDocument document = Loader.loadPDF(pdf)) {
			String text = new PDFTextStripper().getText(document);
			assertTrue(text.contains("12 000 €"));
			assertTrue(text.contains("?"));
		}
	}
}
