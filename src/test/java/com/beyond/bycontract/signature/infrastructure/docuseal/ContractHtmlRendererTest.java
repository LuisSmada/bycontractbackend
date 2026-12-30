package com.beyond.bycontract.signature.infrastructure.docuseal;

import com.beyond.bycontract.signature.application.port.SignatureGateway.SignerInput;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ContractHtmlRendererTest {

	private static final ObjectMapper MAPPER = new ObjectMapper();
	private static final List<SignerInput> SIGNERS = List.of(
			new SignerInput("Jean Client", "jean@client.fr", "Signataire 1"),
			new SignerInput("Awa Prestataire", "awa@presta.fr", "Signataire 2")
	);

	private final ContractHtmlRenderer renderer = new ContractHtmlRenderer();

	private String render(String bodyJson, String plainText) throws Exception {
		JsonNode body = bodyJson == null ? null : MAPPER.readTree(bodyJson);
		return renderer.render("Contrat <ACME>", body, plainText, SIGNERS, src -> src.startsWith("https://") ? src : null);
	}

	@Test
	void rendersCommonEditorNodesAndMarks() throws Exception {
		String html = render("""
				{"type":"doc","content":[
				  {"type":"heading","attrs":{"level":2},"content":[{"type":"text","text":"Article 1"}]},
				  {"type":"paragraph","attrs":{"textAlign":"center"},"content":[
				    {"type":"text","text":"Gras","marks":[{"type":"bold"}]},
				    {"type":"text","text":" et lien","marks":[{"type":"link","attrs":{"href":"https://exemple.fr/cgv"}}]}]},
				  {"type":"bulletList","content":[{"type":"listItem","content":[{"type":"paragraph","content":[{"type":"text","text":"point"}]}]}]}
				]}""", null);

		assertTrue(html.contains("<h2>Article 1</h2>"));
		assertTrue(html.contains("<p style=\"text-align:center\"><strong>Gras</strong><a href=\"https://exemple.fr/cgv\"> et lien</a></p>"));
		assertTrue(html.contains("<ul><li><p>point</p>\n</li>\n</ul>"));
	}

	@Test
	void escapesUserContentAndRejectsUnsafeLinksAndImages() throws Exception {
		String html = render("""
				{"type":"doc","content":[
				  {"type":"paragraph","content":[
				    {"type":"text","text":"<script>alert(1)</script>"},
				    {"type":"text","text":"piège","marks":[{"type":"link","attrs":{"href":"javascript:alert(1)"}}]}]},
				  {"type":"image","attrs":{"src":"http://interne.local/secret.png"}},
				  {"type":"image","attrs":{"src":"https://cdn.exemple.fr/logo.png","alt":"\\" onerror=\\"x"}}
				]}""", null);

		assertFalse(html.contains("<script>"));
		assertTrue(html.contains("&lt;script&gt;alert(1)&lt;/script&gt;"));
		assertFalse(html.contains("javascript:"));
		assertFalse(html.contains("interne.local"));
		assertTrue(html.contains("https://cdn.exemple.fr/logo.png"));
		assertFalse(html.contains("\" onerror=\"x"));
		// Le titre du contrat est échappé aussi
		assertTrue(html.contains("<title>Contrat &lt;ACME&gt;</title>"));
	}

	@Test
	void addsOneSignatureAndDateFieldPerSigner() throws Exception {
		String html = render("{\"type\":\"doc\",\"content\":[]}", "Texte brut");

		assertTrue(html.contains("<signature-field name=\"Signature Signataire 1\" role=\"Signataire 1\""));
		assertTrue(html.contains("<signature-field name=\"Signature Signataire 2\" role=\"Signataire 2\""));
		assertTrue(html.contains("<date-field name=\"Date Signataire 2\" role=\"Signataire 2\" format=\"DD/MM/YYYY\""));
		assertTrue(html.contains("Jean Client"));
	}

	@Test
	void fallsBackToPlainTextWhenEditorContentIsMissing() throws Exception {
		String html = render(null, "Première ligne\n\nSeconde <ligne>");

		assertTrue(html.contains("<p>Première ligne</p>"));
		assertTrue(html.contains("<p>Seconde &lt;ligne&gt;</p>"));
	}

	@Test
	void usesTheStylesheetOfTheFrontPdf() throws Exception {
		String html = render("{\"type\":\"doc\",\"content\":[]}", "Texte");

		assertTrue(html.contains("body { font-family: Georgia, Cambria, \"Times New Roman\", Times, serif; font-size: 14px; line-height: 1.625; color: #334155; margin: 0; }"));
		assertTrue(html.contains("h2 { font-size: 19px; color: #0f172a; margin: 32px 0 16px; padding-bottom: 8px; border-bottom: 1px solid #e2e8f0; }"));
		assertTrue(html.contains("th, td { border: 1px solid #cbd5e1; padding: 12px; vertical-align: top; }"));
		assertTrue(html.contains("table[data-borders=\"false\"] th, table[data-borders=\"false\"] td { border-color: transparent; }"));
		assertTrue(html.contains("img { display: block; max-width: 100%; height: auto; }"));
		assertTrue(html.contains("p, h1, h2, h3, ul, ol, li, table, tr, blockquote, img { page-break-inside: avoid; }"));
		// Plus aucune trace de l'ancienne feuille de style
		assertFalse(html.contains("Helvetica, Arial, sans-serif; font-size: 11pt"));
	}

	@Test
	void tablesAndQuotesCarryNoInlineStyleThatWouldOverrideTheStylesheet() throws Exception {
		String html = render("""
				{"type":"doc","content":[
				  {"type":"table","content":[
				    {"type":"tableRow","content":[
				      {"type":"tableHeader","attrs":{"colspan":2},"content":[{"type":"paragraph","content":[{"type":"text","text":"Titre"}]}]}]},
				    {"type":"tableRow","content":[
				      {"type":"tableCell","content":[{"type":"paragraph","content":[{"type":"text","text":"a"}]}]}]}]},
				  {"type":"blockquote","content":[{"type":"paragraph","content":[{"type":"text","text":"Citation"}]}]}
				]}""", null);

		assertTrue(html.contains("<table><tr><th colspan=\"2\">"));
		assertTrue(html.contains("<td><p>a</p>"));
		assertTrue(html.contains("<blockquote><p>Citation</p>\n</blockquote>"));
		assertFalse(html.contains("background:#f0f0f0"));
		assertFalse(html.contains("border-left:3px solid #bbb"));
	}

	@Test
	void aTableWithoutBordersIsFlaggedAndOtherTablesAreNot() throws Exception {
		String html = render("""
				{"type":"doc","content":[
				  {"type":"table","attrs":{"borders":false},"content":[]},
				  {"type":"table","attrs":{"borders":true},"content":[]},
				  {"type":"table","content":[]},
				  {"type":"table","attrs":{"borders":"false"},"content":[]}
				]}""", null);

		assertEquals(1, count(html, "data-borders=\"false\"\\>") );
		assertTrue(html.contains("<table data-borders=\"false\">"));
	}

	@Test
	void aPageBreakStartsANewPage() throws Exception {
		String html = render("""
				{"type":"doc","content":[
				  {"type":"paragraph","content":[{"type":"text","text":"Avant"}]},
				  {"type":"pageBreak"},
				  {"type":"paragraph","content":[{"type":"text","text":"Après"}]}
				]}""", null);

		assertTrue(html.contains("<p>Avant</p>\n<div style=\"page-break-before:always\"></div>\n<p>Après</p>"));
	}

	@Test
	void indentIsAMarginInTheSameStyleAttributeAsTheAlignment() throws Exception {
		String html = render("""
				{"type":"doc","content":[
				  {"type":"paragraph","attrs":{"textAlign":"justify","indent":2},"content":[{"type":"text","text":"a"}]},
				  {"type":"heading","attrs":{"level":2,"indent":8},"content":[{"type":"text","text":"b"}]},
				  {"type":"paragraph","attrs":{"indent":1},"content":[{"type":"text","text":"c"}]},
				  {"type":"paragraph","attrs":{"indent":0,"textAlign":"left"},"content":[{"type":"text","text":"d"}]}
				]}""", null);

		assertTrue(html.contains("<p style=\"text-align:justify;margin-left:64px\">a</p>"));
		assertTrue(html.contains("<h2 style=\"margin-left:256px\">b</h2>"));
		assertTrue(html.contains("<p style=\"margin-left:32px\">c</p>"));
		assertTrue(html.contains("<p style=\"text-align:left\">d</p>"));
	}

	@Test
	void invalidIndentValuesAreIgnored() throws Exception {
		String html = render("""
				{"type":"doc","content":[
				  {"type":"paragraph","attrs":{"indent":9},"content":[{"type":"text","text":"a"}]},
				  {"type":"paragraph","attrs":{"indent":-3},"content":[{"type":"text","text":"b"}]},
				  {"type":"paragraph","attrs":{"indent":2.5},"content":[{"type":"text","text":"c"}]},
				  {"type":"paragraph","attrs":{"indent":"2px; background:url(x)"},"content":[{"type":"text","text":"d"}]},
				  {"type":"paragraph","attrs":{"indent":99999999999},"content":[{"type":"text","text":"e"}]}
				]}""", null);

		assertFalse(html.contains("margin-left"));
		assertTrue(html.contains("<p>a</p>"));
		assertTrue(html.contains("<p>e</p>"));
		assertFalse(html.contains("background:url"));
	}

	@Test
	void imagesKeepTheirWidthAndAlignment() throws Exception {
		String html = render("""
				{"type":"doc","content":[
				  {"type":"image","attrs":{"src":"https://cdn.exemple.fr/a.png","width":320,"align":"center"}},
				  {"type":"image","attrs":{"src":"https://cdn.exemple.fr/b.png","width":150.6,"align":"right"}},
				  {"type":"image","attrs":{"src":"https://cdn.exemple.fr/c.png","align":"left"}},
				  {"type":"image","attrs":{"src":"https://cdn.exemple.fr/d.png"}}
				]}""", null);

		assertTrue(html.contains("src=\"https://cdn.exemple.fr/a.png\" alt=\"\" style=\"width:320px;margin:0 auto;\"/>"));
		assertTrue(html.contains("src=\"https://cdn.exemple.fr/b.png\" alt=\"\" style=\"width:151px;margin-left:auto;\"/>"));
		assertTrue(html.contains("src=\"https://cdn.exemple.fr/c.png\" alt=\"\"/>"));
		assertTrue(html.contains("src=\"https://cdn.exemple.fr/d.png\" alt=\"\"/>"));
	}

	@Test
	void anImageWidthIsBoundedAndInvalidValuesCannotInjectStyles() throws Exception {
		String html = render("""
				{"type":"doc","content":[
				  {"type":"image","attrs":{"src":"https://cdn.exemple.fr/a.png","width":5000}},
				  {"type":"image","attrs":{"src":"https://cdn.exemple.fr/b.png","width":-40}},
				  {"type":"image","attrs":{"src":"https://cdn.exemple.fr/c.png","width":0}},
				  {"type":"image","attrs":{"src":"https://cdn.exemple.fr/d.png","width":"100px;position:fixed"}},
				  {"type":"image","attrs":{"src":"https://cdn.exemple.fr/e.png","align":"center;position:fixed"}}
				]}""", null);

		assertTrue(html.contains("a.png\" alt=\"\" style=\"width:2000px;\"/>"));
		assertTrue(html.contains("b.png\" alt=\"\"/>"));
		assertTrue(html.contains("c.png\" alt=\"\"/>"));
		assertTrue(html.contains("d.png\" alt=\"\"/>"));
		assertTrue(html.contains("e.png\" alt=\"\"/>"));
		assertFalse(html.contains("position:fixed"));
	}

	@Test
	void theSignatureBlockFollowsTheTextInsteadOfBeingPushedToAnotherPage() throws Exception {
		String html = render("{\"type\":\"doc\",\"content\":[]}", "Texte");

		assertTrue(html.contains("<div style=\"margin-top:36px;page-break-inside:auto\">\n<table style=\"width:100%;border-collapse:collapse;page-break-inside:auto\">\n"));
		assertFalse(html.contains("margin-top:36px;page-break-inside:avoid"));
		// Chaque ligne de signataires reste entière (règle globale sur les lignes de tableau)
		assertTrue(html.contains("tr, blockquote, img { page-break-inside: avoid; }"));
		assertTrue(html.contains("<td style=\"width:50%;border:none;padding:8px\">"));
		assertTrue(html.contains("<signature-field name=\"Signature Signataire 1\" role=\"Signataire 1\" style=\"width:200px;height:60px;display:inline-block\"></signature-field>"));
		assertTrue(html.contains("<date-field name=\"Date Signataire 1\" role=\"Signataire 1\" format=\"DD/MM/YYYY\" style=\"width:100px;height:18px;display:inline-block\"></date-field>"));
	}

	@Test
	void theTrialWatermarkIsOnTheRightInsideThePageMargins() {
		String watermark = renderer.trialWatermark();

		assertTrue(watermark.contains("Document édité grâce à BYCONTRACT"));
		assertTrue(watermark.contains("text-align:right"));
		assertTrue(watermark.contains("padding:0 0.4in"));
		assertFalse(watermark.contains("eIDAS"));
	}

	private static int count(String text, String regex) {
		java.util.regex.Matcher matcher = java.util.regex.Pattern.compile(regex).matcher(text);
		int count = 0;
		while (matcher.find()) {
			count++;
		}
		return count;
	}

	@Test
	void rejectsAbusivelyDeepDocuments() {
		StringBuilder json = new StringBuilder();
		for (int i = 0; i < 60; i++) {
			json.append("{\"type\":\"blockquote\",\"content\":[");
		}
		json.append("{\"type\":\"paragraph\"}");
		json.append("]}".repeat(60));

		org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> render(json.toString(), null));
	}
}
