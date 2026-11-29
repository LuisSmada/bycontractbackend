package com.beyond.bycontract.signature.infrastructure.docuseal;

import com.beyond.bycontract.signature.application.port.SignatureGateway.SignerInput;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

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
